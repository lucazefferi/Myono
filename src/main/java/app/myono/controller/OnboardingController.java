package app.myono.controller;

import app.myono.dto.TextLimits;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.LocaleResolver;

import app.myono.dto.GoalsForm;
import app.myono.dto.ProfileForm;
import app.myono.model.AthleteGoal;
import app.myono.model.Lifestyle;
import app.myono.model.OnboardingStep;
import app.myono.model.Sex;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GoalTextReader;
import app.myono.model.GymFocus;
import app.myono.model.GymSplit;
import app.myono.service.SelfReportNotes;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;

/**
 * The guided setup: seven questions, in the order in which the answers become useful, and at the end the
 * way to the first plan (31/10: the measurements, the athlete type, the maximum heart rate and the picture
 * left it - they live in the profile).
 *
 * <p>Every screen is a real page with a real form. No wizard state in the session, no step counter in
 * a hidden field: where the athlete is comes from the URL, and what to ask next is derived from what
 * the account already contains. Close the tab at question three and the next login lands on question
 * three; answer question two from the profile page instead and the setup skips it.
 *
 * <p><b>The forms are the ones the rest of the application uses.</b> {@link ProfileForm} and
 * {@link GoalsForm} carry the validation, {@link UserService} does the writing, and this controller
 * only decides what to show and where to go next. A wizard with its own copy of "how to save a
 * profile" is a second definition of the rules, and the two drift the first time one of them changes.
 * The same goes for everything the later steps touch: the schedule's photos go through the ordinary
 * {@code POST /plans/import} and its editor.
 *
 * <p>Both forms are seeded from what is already stored before the request binds over them. Without
 * that, a screen that asks for four of the profile's fifteen fields would write null over the other
 * eleven — which is how a "guided setup" run twice could quietly erase a maximum heart rate.
 *
 * <p>Three ways off a screen, and none of them leaves the setup half done (DECISIONI 30/08): <b>Avanti</b>
 * answers, <b>Lo inserisco dopo</b> moves on and leaves the setup running, <b>Indietro</b> goes back a step.
 * The required steps have no «dopo», and there the form refuses an empty answer — see
 * {@link OnboardingService#hasEssentials}. Only the last screen closes the setup.
 */
@Controller
public class OnboardingController {

    /**
     * Where the closing button may send the athlete.
     *
     * <p>The target arrives in a form field because every way off the last screen is a button of the one
     * form that closes the setup (taglio 10, T10-D21 and D25): «Vai alla home», «Dal profilo» and «dagli
     * obiettivi» in the note, and on that screen the brand and the profile of the top bar
     * (verifiche del taglio 10, D-3). A link would leave the setup open, and the next sign-in would land
     * on {@code /welcome} again. A path from a request is exactly the shape of an open redirect, so it is
     * matched against this list rather than validated: anything else is the dashboard.
     */
    private static final List<String> EXITS = List.of("/dashboard", "/profile", "/goals", "/notifiche");

    /**
     * How many lines one screenful may hand to the reader.
     *
     * <p>Ten is more than anybody types in a setup, so it is a ceiling on a paste rather than a limit on
     * an athlete: somebody who drops a page of text into the box would otherwise spend a hundred
     * readings on it, in the note-reading lane that has its own daily ceiling.
     */
    // Dieci. Il numero sta in TextLimits.ONBOARDING_NOTES, che ne ricava quanto lascia scrivere la
    // pagina (dieci note intere con i loro a capo): scritto qui e li' sarebbero due numeri da tenere
    // in pari.
    private static final int MOST_NOTES = TextLimits.ONBOARDING_NOTES / (TextLimits.MEMORY_NOTE + 1);

    private final OnboardingService onboarding;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final LocaleResolver locales;
    private final GoalTextReader goalReader;
    /** Le schede della palestra: i giorni gia' fatti del passo della scheda (31/10). */
    private final app.myono.service.TrainingPlanService plans;
    private final app.myono.service.GymBuilder gymBuilder;
    /** Legge le righe di «Altro che dovrei sapere?» per i fatti durevoli, come il check-up (03/10). */
    private final SelfReportNotes selfReports;
    /** I piani aperti, sul passo «Il tuo allenamento» (31/10). */
    private final app.myono.service.PlanBookService book;
    /** The scales of {@link ProfileForm}, asked of the body's numbers after their shape was read (D6). */
    private final jakarta.validation.Validator validator;
    private final app.myono.service.WeightGuardrail guardrail;

    public OnboardingController(OnboardingService onboarding, UserService users,
            CurrentUserProvider currentUser,
            LocaleResolver locales, GoalTextReader goalReader, app.myono.service.TrainingPlanService plans,
            app.myono.service.GymBuilder gymBuilder, SelfReportNotes selfReports,
            app.myono.service.PlanBookService book,
            jakarta.validation.Validator validator, app.myono.service.WeightGuardrail guardrail) {
        this.onboarding = onboarding;
        this.users = users;
        this.currentUser = currentUser;
        this.locales = locales;
        this.goalReader = goalReader;
        this.plans = plans;
        this.gymBuilder = gymBuilder;
        this.selfReports = selfReports;
        this.book = book;
        this.validator = validator;
        this.guardrail = guardrail;
    }

    /** I consensi delle letture del telefono, per il passo «Sincronizza» (29/11). */
    private app.myono.service.HealthConsentService consents;

    /** Con un setter, come chi lo usa in più: le prove che costruiscono il controller a mano restano com'erano. */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConsents(app.myono.service.HealthConsentService consents) {
        this.consents = consents;
    }

    /**
     * What «Parlami di te» sends and writes: the four essentials, the name, and the optional lifestyle (31/10: athlete type and maximum heart rate left for the profile).
     * Only these: a step writes what it asked (taglio 10, D5), and a field it did not send is not erased.
     */
    static final List<String> BODY_FIELDS = List.of("displayName", "birthDate", "weightKg", "heightCm", "sex",
            "lifestyle");

    /** Di quanti giorni puo' essere la scheda della palestra, nel passo del piano: sei, come i giorni di «Nuova scheda». */
    static final int GYM_MOST_CARDS = 6;

    /** The constraints of {@link ProfileForm} the body answers to; the sixteen years are the service's. */
    private static final List<String> BODY_CHECKED = List.of("displayName", "birthDate", "weightKg", "heightCm");

    /**
     * The two forms, seeded from what is already stored, before any request binds over them.
     *
     * <p>This is the part that has to be right. A step that shows four of the profile's fifteen fields
     * binds onto a <em>fresh</em> object unless one is seeded here, and saving it would write null over
     * the other eleven - so a guided setup run a second time would quietly erase a maximum heart rate
     * and a waist measurement. Seeded, the fields a step does not show keep the values they had.
     *
     * <p>Spring calls both on every request to this controller, which is two small reads on a page
     * nobody opens twice. Cheaper to pay that than to have a rule about which handler seeds what.
     *
     * <p>Two names rather than one "form": the steps use two different types, and a single name would
     * hand a GoalsForm to a handler expecting a ProfileForm the moment the model outlived one request.
     */
    @ModelAttribute("bodyForm")
    public ProfileForm bodyForm() {
        return ProfileForm.from(users.getProfile(currentUser.get().id()));
    }

    @ModelAttribute("goalsForm")
    public GoalsForm goalsForm() {
        return users.getGoalsForm(currentUser.get().id());
    }

    /** The door. Also where the setup banner and the menu entry point. */
    @GetMapping("/welcome")
    public String start(Model model) {
        return render(OnboardingStep.WELCOME, model);
    }

    /**
     * One step, by name.
     *
     * <p>An unknown name goes to the door rather than to an error page: this URL is short enough to be
     * typed and mistyped, and a 404 in the middle of a welcome is a poor welcome.
     *
     * <p>A step reached with a required question still unanswered behind it goes back to that question.
     * This is what stops a step being skipped — by a typed URL, a stale tab, or a bookmark — and it
     * matters because the setup ends by asking the coach for a week of training: without the body
     * figures and the disciplines, that week would be built on nothing.
     */
    @GetMapping("/welcome/{step}")
    public String step(@PathVariable String step, @RequestParam(required = false) Integer giorni,
            @RequestParam(value = "consenso", required = false) String consenso,
            @RequestParam(value = "telefono", required = false) String telefono, Model model) {
        // Il passo «Sincronizza» (29/11): ?consenso= lo disegna con il pop-up di quella lettura aperto, per chi non ha lo
        // script, come «I tuoi consensi»; ?telefono dopo «Accendi tutti», perché l'app chieda il permesso di Salute.
        model.addAttribute("asking", consenso);
        model.addAttribute("askPhone", telefono != null);
        // Di quanti giorni e' la scheda della palestra (31/10): un numero da 1 a GYM_MOST_CARDS, il resto si ignora.
        if (giorni != null && giorni >= 1 && giorni <= GYM_MOST_CARDS) {
            model.addAttribute("gymCardDaysAsked", giorni);
        }
        return OnboardingStep.fromId(step)
                .map(wanted -> gateOr(wanted, () -> render(wanted, model)))
                .orElse("redirect:/welcome");
    }

    /**
     * The body figures, saved through the same reading and the same service the profile page uses.
     *
     * <p>Four of them are refused when empty: the birth date, the weight, the height and the sex. Every
     * estimate in the application reads them, and a plan cannot be shaped without them — so this is the
     * one screen that insists, and it says so in the field that is missing rather
     * than in a sentence at the top.
     *
     * <p><b>The fields arrive as text</b> (taglio 10, D6, 27/09): in a number field Chromium in Italian lost
     * the comma, and «39,5» was saved as 395 kg, in the profile and as today's weigh-in. The shape is read
     * before the number ({@code ProfileController.readFields}, the profile's reading), and what cannot be read
     * comes back in its field as typed, with the sentence under it. The sixteen years are the service's rule
     * ({@code UserService.ageRefusal}, on the service's day), said under the date: they were an annotation
     * whose error no template drew, and «Avanti» brought the screen back with nothing to read (D5).
     *
     * <p>On a refusal the step is re-rendered with what they typed still in the fields. The alternative —
     * bouncing to the next question and losing it — would teach an athlete that this form eats input, on
     * their first two minutes with the application.
     */
    @PostMapping("/welcome/body")
    public String saveBody(@RequestParam Map<String, String> typed, HttpServletRequest request,
            HttpServletResponse response, Model model) {

        CurrentUser user = currentUser.get();
        ProfileForm form = bodyForm();
        Map<String, String> errors = ProfileController.readFields(BODY_FIELDS, BODY_CHECKED, typed, form, validator);
        requireEssentials(form, errors);
        if (!errors.containsKey("birthDate") && users.ageRefusal(form.getBirthDate()) != null) {
            errors.put("birthDate", users.ageRefusal(form.getBirthDate()));
        }
        String refused = errors.isEmpty() ? users.updateProfile(user.id(), form, BODY_FIELDS) : null;
        if (refused != null) {
            errors.put("birthDate", refused);
        }
        if (!errors.isEmpty()) {
            return refuseBody(OnboardingStep.BODY, BODY_FIELDS, typed, errors, model);
        }
        // The stored language, applied: the rest of the setup answers in the language of the account.
        locales.setLocale(request, response, users.getPreferredLanguage(user.id()).toLocale());
        return forward(user.id(), OnboardingStep.BODY);
    }

    /** The body step again, with what was typed in its fields and each sentence under its own. */
    private String refuseBody(OnboardingStep step, List<String> fields, Map<String, String> typed,
            Map<String, String> errors, Model model) {
        Map<String, String> shown = new java.util.HashMap<>(
                ProfileController.asTyped(bodyForm(), org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        for (String field : fields) {
            shown.put(field, typed.get(field));
        }
        model.addAttribute("bodyTyped", shown);
        model.addAttribute("bodyErrors", errors);
        return render(step, model);
    }

    /**
     * The disciplines and their weekly targets — the goals form, carrying only its discipline half.
     *
     * <p>One form object for two screens, because the two halves are stored together and splitting the
     * command would mean two ways to write the same table. Each screen posts the half it shows; the
     * other half is seeded from what is stored, so neither erases the other.
     *
     * <p>At least one discipline, refused when there is none. This is the denominator of every
     * percentage the application prints and the list a plan is drawn from, so an empty answer here is
     * what produces a plan with nothing in it.
     */
    @PostMapping("/welcome/sports")
    public String saveSports(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding,
            @RequestParam Map<String, String> typed, Model model) {
        if (form.selectedDisciplines().isEmpty()) {
            model.addAttribute("goalsForm", form.complete());
            model.addAttribute("errorKey", "onboarding.sports.error.none");
            return render(OnboardingStep.SPORTS, model);
        }
        return saveGoalsForm(OnboardingStep.SPORTS, form, binding, typed, model);
    }
    /** What they are training for, and a target weight if they have one. Same form, other half. */
    @PostMapping("/welcome/goals")
    public String saveGoals(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding,
            @RequestParam Map<String, String> typed, Model model) {
        return saveGoalsForm(OnboardingStep.GOALS, form, binding, typed, model);
    }

    /**
     * "I'll write it instead": the athlete's own sentence, read back as ticks to confirm.
     *
     * <p>Nothing is saved by this. The goals the reading found are ticked on the form and shown as a
     * suggestion; they are stored only when the athlete presses Continue, which is the difference
     * between a suggestion and the application deciding what somebody is training for. Their sentence
     * is kept as a coach note by {@link GoalTextReader}, because "the Rome marathon in March" is a date
     * and a race no checkbox carries.
     *
     * <p>It costs one interaction from their daily allowance, as every call to the model does.
     */
    @PostMapping("/welcome/goals/read")
    public String readGoalText(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding,
            @RequestParam(required = false) String goalText, @RequestParam Map<String, String> typed, Model model) {

        UUID userId = currentUser.get().id();
        GoalTextReader.Reading reading = goalReader.read(userId, goalText);

        // Rebuilt rather than re-rendered as it arrived: Spring grows a posted list to reach whichever
        // indices it names, so the object can have holes in it. Same reasoning as the goals page.
        GoalsForm rebuilt = form.complete();
        if (reading.failed()) {
            // The text stays in the box: it is theirs, they may want to fix a word and try again, and
            // the checkboxes underneath were never taken away.
            model.addAttribute("goalText", goalText);
            model.addAttribute("errorKey", reading.errorKey());
        } else {
            tick(rebuilt, reading.goals());
            model.addAttribute("suggested", reading.goals());
        }
        model.addAttribute("goalsForm", rebuilt);
        // The target weight as typed: nothing is saved by a reading, and a number the binder could not read
        // (the BindingResult above keeps it from being a 400) goes back into its field as it was.
        String target = typed.get("targetWeightKg");
        if (target != null && !target.isBlank()) {
            model.addAttribute("goalsTyped", Map.of("targetWeightKg", app.myono.dto.BodyWeightField.forTheFlash(target)));
        }
        return render(OnboardingStep.GOALS, model);
    }

    /**
     * Whatever else the coach should know, one thing per line - read, not stored.
     *
     * <p>Asked for by Davide, and it is the question none of the fields can hold: a bad shoulder, a
     * night shift, coeliac disease, "my knee hurts on the stairs". Every one of those changes what the
     * coach should propose, and an athlete who is never asked assumes there is nowhere to say it.
     *
     * <p><b>One line, one thing</b>, and the split is the line break - mechanical, visible while typing,
     * never a surprise. Until 03/10 each line became a note as typed; since Luca's rule that day (<i>«le
     * abitudini derivate da AI non devono poter essere aggiunte dallo user, ma può solo toglierle»</i>) no
     * note is written by hand anywhere, and the lines go to {@link SelfReportNotes#readEveryLine}, all in one job - each however
     * short: «Celiaco» is a fact for life, and the chat's floor of twenty characters is not for a line typed
     * on purpose (analisi del 03/10) - like the check-up's
     * text: the reader keeps what will still be true in a month as a note of the athlete's, on another
     * thread and in its own lane, and lets a line about today go. Nothing comes back refused, because
     * nothing is written here; only the lines past the tenth come back into the box with the reason.
     *
     * <p>Post/Redirect/Get: a page rendered on the POST would be reloaded with the whole text again, and
     * the lines already read would be read - and paid for - a second time (critica del server, E10).
     */
    @PostMapping("/welcome/notes")
    public String saveNotes(@RequestParam(required = false) String notes, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        String refusal = null;
        int kept = 0;
        List<String> back = new java.util.ArrayList<>();
        List<String> read = new java.util.ArrayList<>();

        // Tagliate dove la pagina smette di lasciar scrivere: una richiesta scritta a mano non fa
        // spezzare in righe un testo di qualunque lunghezza.
        String written = TextLimits.clip(notes, TextLimits.ONBOARDING_NOTES);
        for (String line : written == null ? new String[0] : written.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            if (kept >= MOST_NOTES) {
                back.add(line.strip());
                refusal = refusal == null ? "onboarding.notes.tooMany" : refusal;
                continue;
            }
            // Letta, non salvata com'e' (03/10): il lettore tiene solo quello che restera' vero fra un
            // mese - la spalla, i turni, la celiachia - e lo scrive come nota dell'atleta; la riga
            // che parla di oggi non diventa niente. Su un altro thread, nella corsia delle note.
            read.add(line.strip());
            kept++;
        }
        // Tutte le righe in un lavoro solo: la coda tiene al più tre lavori dello stesso tipo per atleta, e una riga per
        // lavoro perdeva dalla quarta in poi (14/11).
        if (!read.isEmpty()) {
            selfReports.readEveryLine(userId, read, "onboarding");
        }

        if (!back.isEmpty()) {
            // The lines that did not become notes, in the box again, with the reason: they are theirs, and
            // the reason is usually one they can act on - too long, too many, one moment please.
            redirect.addFlashAttribute("notesText", TextLimits.clip(String.join("\n", back), TextLimits.ONBOARDING_NOTES));
            redirect.addFlashAttribute("errorKey", refusal);
            return "redirect:/welcome/" + OnboardingStep.NOTES.id();
        }
        return forward(userId, OnboardingStep.NOTES);
    }

    /**
     * "Scrivila tu": the coach writes the gym schedule, in the plan section (31/10; it was a step of its own).
     *
     * <p>Reported by Davide, and it is the gap that made this step a dead end: it offered to photograph
     * a schedule or to type one in, and an athlete who has never had a schedule can do neither. They are
     * exactly the athlete this application is for, and they were the one it could not help.
     *
     * <p>As many days as they declared strength sessions a week - the figure the plans are also built
     * from, so the two agree. Each day becomes its own schedule, so the tracker has a card to open
     * on every gym day.
     *
     * <p>On success back to the section, where the schedules are now listed and a plan can still be made.
     */
    @PostMapping("/welcome/plan/ai")
    public String writeGymPlan(
            @RequestParam(name = "days", required = false) Integer days,
            @RequestParam(name = "split", required = false) String split,
            @RequestParam(name = "focus", required = false) String focus, Model model) {
        UUID userId = currentUser.get().id();
        // Quello che l'atleta ha scelto, o quello che aveva dichiarato. Nessuno dei due si fida
        // del modulo: i giorni li stringe il writer fra 1 e il suo massimo, e una divisione che
        // non esiste torna "decide il coach" invece di sollevare - e' un parametro facoltativo,
        // e un valore inventato non puo' essere un 500.
        app.myono.dto.GymBrief brief = app.myono.dto.GymBrief.forOnboarding(
                days == null ? gymBuilder.suggestedTimes(userId) : days, GymSplit.fromId(split), GymFocus.fromId(focus));
        app.myono.dto.GymDraft draft = gymBuilder.propose(userId, brief);
        String problem = draft.failed() ? draft.errorKey() : gymBuilder.createAll(userId, draft.cards()).errorKey();
        if (problem != null) {
            model.addAttribute("errorKey", problem);
            return render(OnboardingStep.PLAN, model);
        }
        return "redirect:/welcome/" + OnboardingStep.PLAN.id() + "#giorni-scheda";
    }

    /**
     * «Avanti» del passo «Sincronizza» (29/11): i consensi che l'atleta ha acceso restano accesi, gli altri spenti, e la
     * scelta è fatta - anche tutta «no». Luca: «deve esserci una schermata obbligatoria che dice all'utente seleziona i tuoi
     * consensi, poi lui non è obbligato ad accettarli». Il passo non si salta: questo è l'unico modo di andare avanti.
     */
    @PostMapping("/welcome/sync")
    public String choosePhoneReads() {
        UUID userId = currentUser.get().id();
        return gateOr(OnboardingStep.SYNC, () -> {
            onboarding.choosePhoneReads(userId, java.time.Instant.now());
            return forward(userId, OnboardingStep.SYNC);
        });
    }

    /**
     * «Accendi tutti» (29/11), dopo il pop-up che le nomina una per una: il consenso a ogni lettura del telefono che Myono
     * chiede, e la scelta fatta. Si torna al passo con {@code ?telefono}, perché nell'app il telefono chieda il suo permesso
     * di Salute (il permesso è suo, e lo chiede lui), e poi «Avanti».
     */
    @PostMapping("/welcome/sync/tutti")
    public String grantAllPhoneReads() {
        UUID userId = currentUser.get().id();
        return gateOr(OnboardingStep.SYNC, () -> {
            java.time.Instant now = java.time.Instant.now();
            if (consents != null) {
                for (app.myono.model.PhoneRead read : app.myono.model.PhoneRead.values()) {
                    if (read.consentScope() != null) {
                        consents.grantFrom(userId, read, now);
                    }
                }
            }
            onboarding.choosePhoneReads(userId, now);
            return "redirect:/welcome/sync?telefono#consensi-telefono";
        });
    }

    /**
     * Un interruttore delle righe del passo «Sincronizza» (29/11): lo stesso di «I tuoi consensi», ma dentro l'ingresso. Con
     * l'ingresso aperto il cancello fa passare solo {@code /welcome}, e {@code /consensi} tornava al passo senza cambiare
     * niente (la revisione del 29/11). Con lo script la risposta è la carta, senza un ricaricamento.
     */
    @PostMapping("/welcome/sync/lettura/{read}")
    public String switchPhoneRead(@PathVariable("read") String slug, @RequestParam("acceso") String on,
            jakarta.servlet.http.HttpServletRequest request, Model model) {
        app.myono.model.PhoneRead read = app.myono.model.PhoneRead.ofSlug(slug)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND));
        if (!"true".equals(on) && !"false".equals(on)) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        UUID userId = currentUser.get().id();
        return gateOr(OnboardingStep.SYNC, () -> {
            consents.switchTo(userId, read, Boolean.parseBoolean(on), java.time.Instant.now());
            if (request.getHeader("HX-Request") == null) {
                return "redirect:/welcome/sync#consensi-telefono";
            }
            phoneRows(userId, model);
            model.addAttribute("changed", read);
            return "user/consents :: phone";
        });
    }

    /**
     * Il sì del pop-up di una lettura mai concessa, nel passo «Sincronizza» (29/11): il consenso a quella lettura sola, come
     * in «I tuoi consensi» ({@code HealthConsentService#grantFrom}), e si torna al passo.
     */
    @PostMapping("/welcome/sync/consenso/{read}")
    public String grantPhoneRead(@PathVariable("read") String slug) {
        app.myono.model.PhoneRead read = app.myono.model.PhoneRead.ofSlug(slug)
                .orElseThrow(() -> new app.myono.exception.NotFoundException("lettura"));
        UUID userId = currentUser.get().id();
        return gateOr(OnboardingStep.SYNC, () -> {
            if (!consents.grantFrom(userId, read, java.time.Instant.now())) {
                throw new app.myono.exception.NotFoundException("lettura senza consenso");
            }
            return "redirect:/welcome/sync#consensi-telefono";
        });
    }

    /** Le righe di «Dal telefono» per il passo, e se qualcuna è ancora da concedere. */
    private void phoneRows(UUID userId, Model model) {
        var rows = consents.phoneRows(userId);
        model.addAttribute("rows", rows);
        model.addAttribute("stepsNotGiven", rows.stream().anyMatch(row -> row.read() == app.myono.model.PhoneRead.STEPS
                && row.state() == app.myono.dto.ConsentRow.State.NOT_GIVEN));
        model.addAttribute("anyNotGiven", rows.stream()
                .anyMatch(row -> row.state() == app.myono.dto.ConsentRow.State.NOT_GIVEN));
        model.addAttribute("consentsBack", "welcome");
    }

    /**
     * «Continua» del passo del piano (17/12): avanti con un piano, e senza torna al passo con la frase. Il piano non si salta,
     * quindi non è più il «salta» del passo.
     */
    @PostMapping("/welcome/plan/avanti")
    public String planDone(org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        if (!onboarding.planMade(userId)) {
            redirect.addFlashAttribute("planNeeded", true);
            return "redirect:/welcome/" + OnboardingStep.PLAN.id() + "#piano";
        }
        return gateOr(OnboardingStep.PLAN, () -> forward(userId, OnboardingStep.PLAN));
    }

    /**
     * «Lo inserisco dopo» — move on, and leave the setup running.
     *
     * <p>It writes nothing, and it does not close the setup: nothing on the walk does but the last screen
     * (DECISIONI 30/08). Davide's request was for optional questions to carry an "I'll add it later" that
     * does not cost the athlete the rest of the walk, and this is it: one handler, because every optional
     * step means the same thing by it.
     *
     * <p>Required steps have no skip button on them. One arriving anyway — a stale page, a hand-made
     * request — meets the same gate as everything else and comes back to the question.
     */
    @PostMapping("/welcome/{step}/skip")
    public String skip(@PathVariable String step) {
        UUID userId = currentUser.get().id();
        return OnboardingStep.fromId(step)
                // I consensi del telefono non si saltano (29/11): si sceglie, anche tutto «no», con «Avanti».
                .map(from -> from == OnboardingStep.SYNC ? "redirect:/welcome/sync"
                        : gateOr(from, () -> forward(userId, from)))
                .orElse("redirect:/welcome");
    }

    /**
     * Finished: the last screen's way out, and the only way the setup closes.
     *
     * <p>It means "do not put this in front of me again", whatever was skipped on the way. What is still
     * missing keeps being said by the setup banners, which say it in place and without blocking anything.
     *
     * @param to where to land, matched against {@link #EXITS} because a path from a request is the
     *     shape of an open redirect
     */
    @PostMapping("/welcome/close")
    public String close(@RequestParam(required = false) String to) {
        UUID userId = currentUser.get().id();
        if (!onboarding.close(userId)) {
            // Refused while a required question is open: back to the question, which is where the
            // athlete has to be anyway. The button that got here is not drawn in that state — this
            // catches the stale tab and the hand-made request, like every other gate in this walk.
            return "redirect:/welcome/" + onboarding.firstMissingRequired(userId)
                    .map(OnboardingStep::id).orElse("body");
        }
        return "redirect:" + exitTo(to);
    }

    /**
     * Where "leave the setup" lands.
     *
     * <p>Il controllo su null non e' una cautela di stile: {@code EXITS} e' una {@code List.of}, e
     * {@code contains(null)} su una lista immutabile del JDK lancia NullPointerException invece di
     * rispondere false. Il bottone che usciva dalla configurazione non mandava nessun {@code to} - non
     * aveva un posto preferito dove andare - quindi ogni singola pressione finiva in una pagina di errore.
     * Segnalato cosi': <i>"il tasto esci dalla configurazione mi porta su una pagina di errore"</i>. Oggi
     * «Vai alla home» dell'ultima schermata fa lo stesso.
     *
     * <p>Un metodo suo perche' cosi' e' verificabile senza montare il controller, ed e' la stessa
     * ragione per cui il difetto era invisibile: era un'espressione dentro a un return.
     *
     * <p>Il confronto con un elenco chiuso resta il punto: un percorso che arriva da una richiesta e
     * finisce in un redirect e' un open redirect finche' qualcuno non lo confronta con qualcosa.
     */
    static String exitTo(String to) {
        return to != null && EXITS.contains(to) ? to : "/dashboard";
    }

    /**
     * Saves whichever half of the goals form was posted, then moves to the next open question.
     *
     * <p><b>The numbers are read as typed first</b> (taglio 10, D6, 27/09), as {@code GoalsController.save}
     * does: the target weight with {@link app.myono.dto.BodyWeightField}, and for each discipline <b>that is
     * ticked</b> the sessions, the kilometres and the years. They are text fields with no constraint the browser
     * can check - they sit in rows the page can hide, and a hidden invalid field stops «Avanti» without a word
     * (critica della pagina, E1 and E2) - so the server refuses what it cannot read, with the sentence and the
     * text back in its field, bound to the discipline and not to the index. Twenty-two sessions are refused, not
     * turned into «not said» ({@code DisciplineChoice.within}, which is silent). An unticked row is not stored
     * and not shown, so nothing typed in it can refuse the step (E3).
     */
    private String saveGoalsForm(OnboardingStep step, GoalsForm form, BindingResult binding,
            Map<String, String> typed, Model model) {
        UUID userId = currentUser.get().id();
        Map<String, String> kept = new LinkedHashMap<>();
        Map<String, String> errors = new LinkedHashMap<>();
        String refusal = readTheNumbers(form, typed, binding, kept, errors);
        if (refusal == null) {
            // La pagina degli sport chiede il livello: li' svuotarlo lo svuota (scan S-148).
            refusal = users.updateGoals(userId, form, step == OnboardingStep.SPORTS
                    ? app.myono.dto.AthleteDiscipline.Asked.LEVEL : app.myono.dto.AthleteDiscipline.Asked.NOTHING);
        }
        if (refusal != null) {
            // Rebuilt rather than re-rendered as it arrived: Spring grows a posted list to reach
            // whichever indices it names, so the object can have holes in it. Same reasoning, and the
            // same past 500, as the goals page.
            model.addAttribute("goalsForm", form.complete());
            model.addAttribute("errorKey", refusal);
            model.addAttribute("goalsTyped", kept);
            model.addAttribute("goalsErrors", errors);
            if (typed.get("targetWeightKg") != null && !typed.get("targetWeightKg").isBlank()) {
                kept.putIfAbsent("targetWeightKg", app.myono.dto.BodyWeightField.forTheFlash(typed.get("targetWeightKg")));
            }
            return render(step, model);
        }
        return forward(userId, step);
    }

    /**
     * A discipline's number field, with its index as the binder reads it - any index, the zeros in front
     * ignored: the binder reads {@code disciplines[001]} as row 1 (verifica del server del taglio 6, M1).
     */
    private static final java.util.regex.Pattern DISCIPLINE_NUMBER =
            java.util.regex.Pattern.compile("disciplines\\[0*(\\d+)]\\.(weeklySessions|weeklyKm|yearsTraining)");

    /** A discipline's field of any kind, for a binding error: which row it belongs to. */
    private static final java.util.regex.Pattern DISCIPLINE_FIELD =
            java.util.regex.Pattern.compile("disciplines\\[0*(\\d+)]\\..*");

    /**
     * The numbers of the goals form as they were typed: the refusal's key, or null. What cannot be read is
     * kept in {@code kept} and its sentence in {@code errors}, both by name - {@code targetWeightKg}, or the
     * discipline's sport and the field ({@code RUNNING.weeklyKm}) - for the page to put back where it was.
     *
     * <p>Which rows are ticked is read from the bound form, as the binder read it, and not from the text: the
     * binder takes {@code on}, {@code 1} and {@code yes} for a tick as well as {@code true}, and a test on
     * {@code "true"} alone let a request written by hand save twenty-two sessions as «not said» (verifica del
     * server del taglio 10, F4) - the row was stored as ticked, and its numbers were never looked at.
     */
    private static String readTheNumbers(GoalsForm form, Map<String, String> typed, BindingResult binding,
            Map<String, String> kept, Map<String, String> errors) {
        String target = typed.get("targetWeightKg");
        if (app.myono.dto.BodyWeightField.unreadable(target)) {
            kept.put("targetWeightKg", app.myono.dto.BodyWeightField.forTheFlash(target));
            errors.put("targetWeightKg", "goals.error.targetWeightInvalid");
        }
        Set<String> ticked = new LinkedHashSet<>();
        List<app.myono.dto.DisciplineChoice> rows = form.getDisciplines();
        for (int i = 0; rows != null && i < rows.size(); i++) {
            if (rows.get(i) != null && rows.get(i).isSelected()) {
                ticked.add(String.valueOf(i));
            }
        }
        Set<String> read = new LinkedHashSet<>();
        typed.forEach((name, value) -> {
            java.util.regex.Matcher number = DISCIPLINE_NUMBER.matcher(name);
            if (!number.matches() || !ticked.contains(number.group(1))) {
                return;
            }
            read.add(name);
            String field = number.group(2);
            String key = switch (field) {
                case "weeklySessions" -> wholeUpTo(value, app.myono.dto.DisciplineChoice.MAX_WEEKLY_SESSIONS)
                        ? null : "onboarding.sports.error.sessions";
                case "yearsTraining" -> wholeUpTo(value, 80) ? null : "onboarding.sports.error.years";
                default -> app.myono.dto.DisciplineChoice.unreadableKm(value) ? "goals.error.kmInvalid" : null;
            };
            if (key != null) {
                String sport = typed.getOrDefault("disciplines[" + number.group(1) + "].sport", "");
                kept.put(sport + "." + field, value.length() > TextLimits.WEEKLY_KM + 1
                        ? value.substring(0, TextLimits.WEEKLY_KM + 1) : value);
                errors.put(sport + "." + field, key);
            }
        });
        // Un passo della corsa è obbligatorio per corsa e trail (26/11, Luca): il chilometro secco o i 5 km, da cui si ricava.
        // Solo sulle righe spuntate, come i numeri sopra; tutti e due vuoti o illeggibili, la riga lo dice sotto al titolo.
        for (int i = 0; rows != null && i < rows.size(); i++) {
            app.myono.dto.DisciplineChoice row = rows.get(i);
            if (row != null && ticked.contains(String.valueOf(i)) && !row.saysARunPace()) {
                errors.put(row.getSport() + ".paceOneKm", "onboarding.sports.error.paceOneKm");
            }
        }
        if (!errors.isEmpty()) {
            return errors.values().iterator().next();
        }
        // A binding error the reading above does not explain - a hidden field written by hand - refuses the form
        // rather than writing a half of it. One in a row that is not ticked is nothing: that row is not stored.
        for (org.springframework.validation.FieldError wrong : binding.getFieldErrors()) {
            java.util.regex.Matcher row = DISCIPLINE_FIELD.matcher(wrong.getField());
            boolean untickedRow = row.matches() && !ticked.contains(row.group(1));
            if (!untickedRow && !read.contains(wrong.getField())) {
                return "goals.error.unreadable";
            }
        }
        return null;
    }

    /** Empty (not said), or a whole number from 0 to {@code most}, as typed: «3», not «3,5» nor «19» for 18. */
    private static boolean wholeUpTo(String typed, int most) {
        if (typed == null || typed.isBlank()) {
            return true;
        }
        String text = typed.strip();
        return text.matches("[0-9]{1," + TextLimits.WHOLE_COUNT + "}") && Integer.parseInt(text) <= most;
    }

    /**
     * Refuses the four figures the setup cannot continue without, each on its own field.
     *
     * <p>Field by field rather than one message at the top, because "fill in the required fields" on a
     * form with eight of them is a puzzle. The rule itself lives in {@link OnboardingService} for the
     * gate; what is here is which field to attach the complaint to. A field already refused for its shape
     * keeps that sentence: «Scrivi il peso come 62,5» says more than «Inserisci il peso».
     */
    private static void requireEssentials(ProfileForm form, Map<String, String> errors) {
        if (form.getBirthDate() == null) {
            errors.putIfAbsent("birthDate", "validation.birthDate.required");
        }
        if (form.getWeightKg() == null) {
            errors.putIfAbsent("weightKg", "validation.weight.required");
        }
        if (form.getHeightCm() == null) {
            errors.putIfAbsent("heightCm", "validation.height.required");
        }
        if (form.getSex() == null || form.getSex().isBlank()) {
            errors.putIfAbsent("sex", "validation.sex.required");
        }
    }

    /** Ticks the goals a reading found, leaving everything else as it was. */
    private static void tick(GoalsForm form, List<AthleteGoal> goals) {
        for (GoalsForm.Row row : form.getGoals()) {
            if (row.getGoal() != null && goals.contains(row.getGoal())) {
                row.setSelected(true);
            }
        }
    }

    /**
     * The gate, in front of anything that renders or advances a step.
     *
     * <p>One place, so a handler added later cannot forget it: the answer is either the redirect back to
     * the unanswered question or whatever the handler was going to do.
     */
    private String gateOr(OnboardingStep wanted, java.util.function.Supplier<String> otherwise) {
        OnboardingStep gate = onboarding.gateBefore(currentUser.get().id(), wanted);
        return gate == null ? otherwise.get() : "redirect:/welcome/" + gate.id();
    }

    /** Where to go once a step is answered: the next one with a question left in it. */
    private String forward(UUID userId, OnboardingStep from) {
        return "redirect:/welcome/" + onboarding.nextAfter(userId, from).id();
    }

    /**
     * Everything a step needs to draw itself.
     *
     * <p>The forms are not added here: they are seeded above and, after a failed submit, already hold
     * what the athlete typed. Adding them again would replace their input with what is stored, which is
     * the opposite of the intent.
     */
    private String render(OnboardingStep step, Model model) {
        UUID userId = currentUser.get().id();

        model.addAttribute("step", step);
        model.addAttribute("stepId", step.id());
        if (step == OnboardingStep.SYNC && consents != null) {
            // Le righe di «I tuoi consensi», con i loro interruttori, qui dentro: si sceglie senza uscire dall'ingresso
            // (29/11; fino ad allora «Salute di Apple» portava a Sincronizzazioni, e da lì alla Home).
            phoneRows(userId, model);
        }
        // Il guscio lo legge per non disegnare la barra in basso: la configurazione e' una strada
        // sola, e cinque destinazioni in mezzo allo schermo sono un invito ad abbandonarla.
        model.addAttribute("duringSetup", true);
        // E senza il pie' di pagina (il ridisegno del 28/11): una schermata per volta, con «Avanti» in fondo.
        model.addAttribute("footerHidden", true);
        var progress = onboarding.progress(userId, step);
        model.addAttribute("progress", progress);
        // The unanswered ones, picked out here rather than with a selection expression in the
        // template: a filter written in the view is a rule the view now owns, and this one is read by
        // the closing screen to say what was skipped and what it costs.
        model.addAttribute("missing", progress.stream().filter(dot -> !dot.satisfied()).toList());
        // And what is set up, for the last screen's «Cosa hai impostato» (taglio 10, mock 43): a step whose
        // essentials are there. One rule each, so a body with its four figures and no lifestyle is in both - set
        // up, and with «Manca lo stile di vita» among what is left (D11) - which is what it is.
        model.addAttribute("setUp", progress.stream().filter(OnboardingService.StepState::essentialsDone).toList());
        // "Step 3 of 7", counted over the steps that ask something: the same seven for everybody since 31/10.
        model.addAttribute("stepCount", progress.size());
        model.addAttribute("stepNumber", numberOf(progress, step));
        // Whether this screen's own question is already answered, for the steps that can say so:
        // "you already have a plan".
        model.addAttribute("stepDone", onboarding.isSatisfied(userId, step));
        // Il passo precedente, quando c'e': "devo poter fare anche indietro nei vari step della
        // configurazione". L'id e non il passo, perche' al template serve solo per costruire il
        // collegamento - e null quando siamo alla prima domanda, cosi' il bottone non viene disegnato
        // invece di essere disegnato e non fare niente.
        model.addAttribute("previousStepId", onboarding.previousBefore(userId, step)
                .map(OnboardingStep::id).orElse(null));
        // The two questions that cannot be left, by name, for the welcome: «le prime due» was false - the
        // second is the optional measures, the required ones are the first and the third (taglio 10, D12).
        model.addAttribute("requiredSteps", progress.stream().map(OnboardingService.StepState::step)
                .filter(OnboardingStep::required).map(OnboardingStep::id).toList());
        // The fields of the body and the measures as they are written: «62,5», not «62.50» - and after a
        // refusal as they were typed (refuseBody). The birth date has no max here, on purpose: it sits in the
        // fold of the name row, where a constraint the browser refuses stops «Avanti» without a word, and the
        // sixteen years are said by the server under the field (SixteenIsSaidUnderTheDateTest).
        if (!model.containsAttribute("bodyTyped") && model.getAttribute("bodyForm") instanceof ProfileForm seeded) {
            model.addAttribute("bodyTyped", ProfileController.asTyped(seeded,
                    org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        }
        if (!model.containsAttribute("bodyErrors")) {
            model.addAttribute("bodyErrors", Map.of());
        }
        if (!model.containsAttribute("goalsTyped")) {
            model.addAttribute("goalsTyped", Map.of());
        }
        if (!model.containsAttribute("goalsErrors")) {
            model.addAttribute("goalsErrors", Map.of());
        }
        if (step == OnboardingStep.WELCOME) {
            // The three rows of the welcome and the steps under each, as this athlete will be asked them.
            List<List<String>> rows = new java.util.ArrayList<>(List.of(
                    new java.util.ArrayList<>(), new java.util.ArrayList<>(), new java.util.ArrayList<>()));
            progress.forEach(dot -> rows.get(dot.step().welcomeRow() - 1).add(dot.step().id()));
            model.addAttribute("welcomeRows", rows);
        }

        var profile = users.getProfile(userId);
        model.addAttribute("profile", profile);
        // The floor the target weight is refused under, for the refusal to name it as /goals does: the key is the
        // same, and without its argument the sentence read «il minimo è {0} kg» (verifiche del taglio 10, D-1).
        if (step == OnboardingStep.GOALS) {
            model.addAttribute("minimumSafeWeightKg", guardrail.minimumSafeWeightKg(profile.heightCm()));
        }
        // The birth date as the athlete reads it, written by the server in the language of the page: the row of
        // the name on the body step (taglio 10, mock 41). No #temporals in the view, whose zone is not ours.
        model.addAttribute("birthDateShown", profile.birthDate() == null ? null
                : profile.birthDate().format(java.time.format.DateTimeFormatter
                        .ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                        .withLocale(org.springframework.context.i18n.LocaleContextHolder.getLocale())));
        model.addAttribute("goalTextAvailable", goalReader.isAvailable());
        model.addAttribute("gymWriteAvailable", gymBuilder.isAvailable());
        model.addAttribute("gymWriteDays", gymBuilder.suggestedTimes(userId));
        model.addAttribute("gymSplits", GymSplit.values());
        model.addAttribute("gymFocuses", GymFocus.values());
        model.addAttribute("gymMostDays", app.myono.dto.GymBrief.MOST_DAYS);
        if (step == OnboardingStep.PLAN) {
            // Il piano o i piani gia' fatti, e la palestra solo a chi l'ha dichiarata.
            model.addAttribute("openPlans", book.openPlans(userId, org.springframework.context.i18n.LocaleContextHolder.getLocale()));
            model.addAttribute("gymAsked", onboarding.trainsInAGym(userId));
            // Le schede di ogni disciplina dichiarata (12/12), nell'ordine delle schede; la palestra ha la sua sezione.
            java.util.Set<app.myono.model.SportType> declared = onboarding.declaredSports(userId);
            model.addAttribute("scheduleSports", app.myono.model.SportType.forSchedules().stream()
                    .filter(declared::contains).filter(sport -> sport != app.myono.model.SportType.STRENGTH).toList());
        }
        if (step == OnboardingStep.PLAN && onboarding.trainsInAGym(userId)) {
            // La scheda per giorni (31/10): quanti giorni dall'indirizzo, o quante schede ci sono gia', o i giorni dichiarati;
            // le schede di palestra gia' fatte sono i primi giorni, e i giorni che mancano hanno le loro foto.
            List<app.myono.dto.TrainingPlanView> cards = plans.library(userId).stream()
                    .filter(card -> card.sport() == app.myono.model.SportType.STRENGTH).toList();
            Object asked = model.getAttribute("gymCardDaysAsked");
            int days = asked instanceof Integer wanted ? wanted
                    : Math.max(cards.size(), gymBuilder.suggestedTimes(userId));
            days = Math.max(1, Math.min(GYM_MOST_CARDS, days));
            model.addAttribute("gymCards", cards);
            model.addAttribute("gymCardDays", days);
            model.addAttribute("gymMostCards", GYM_MOST_CARDS);
            model.addAttribute("gymMissingDays", java.util.stream.IntStream.rangeClosed(cards.size() + 1, days)
                    .boxed().toList());
        }
        if (step == OnboardingStep.GOALS) {
            model.addAttribute("openCategories", openCategories(model));
            model.addAttribute("chosenPerArea", chosenPerArea(model));
        }
        // The same ceiling the reader enforces, so the box stops where the service would refuse
        // rather than letting somebody type a paragraph that comes back as an error.
        model.addAttribute("goalTextMax", GoalTextReader.MAX_TEXT_LENGTH);
        // The vocabularies the two forms are drawn from. The same enums the profile and goals pages
        // read: the wizard asks the same questions in fewer words, never different ones.
        model.addAttribute("sexes", Sex.values());
        model.addAttribute("lifestyles", Lifestyle.values());
        model.addAttribute("categories", AthleteGoal.Category.values());
        return "onboarding/" + step.id();
    }

    /**
     * Which areas of the goals screen start open: the ones that already hold a tick, and no others.
     *
     * <p>All four closed on a first visit, which is the point of them — eighteen checkboxes at once was
     * a screen and a half of small print, and the athlete had to read all of it to find the two that
     * were theirs. Opening the areas that match their declared sports was tried and undoes exactly what
     * closing them achieved: somebody who trains running and weights would arrive at thirteen
     * checkboxes again.
     *
     * <p>An area holding an answer has to be open, though, and that is not a convenience: a screen
     * re-drawn after a refused save — or after the coach has read their sentence and ticked what it
     * understood — would otherwise hide the very ticks it just put there, and the athlete would confirm
     * goals they never saw.
     *
     * <p>The form is read from the model rather than from the database for the same reason: after a
     * reading it holds ticks that are not stored yet, and those are the ones that must be visible.
     */
    private Set<String> openCategories(Model model) {
        Set<String> open = new LinkedHashSet<>();
        // After a reading, everything. Reported from the live setup: the coach read "mi alleno per
        // tenere un bel fisico" as a gym goal, left the other three areas shut, and the athlete - who
        // also cycles - read that as "I am only allowed to choose from the gym". They were not, but a
        // screen where one area is open and three are closed says otherwise. When Myono has just had
        // an opinion is exactly the moment everything it did NOT tick has to be in reach.
        if (model.containsAttribute("suggested")) {
            for (AthleteGoal.Category category : AthleteGoal.Category.values()) {
                open.add(category.messageSuffix());
            }
            return open;
        }
        if (model.getAttribute("goalsForm") instanceof GoalsForm form) {
            form.selected().forEach(goal -> open.add(goal.category().messageSuffix()));
            // The target weight is an answer too, and it sits inside the weight area: a target stored, or
            // one refused and put back as typed, keeps that area open - closed, the refusal would be under a
            // fold, and the field that holds it hidden (taglio 10, critica della pagina E1).
            boolean targetTyped = model.getAttribute("goalsTyped") instanceof Map<?, ?> typed
                    && typed.get("targetWeightKg") != null;
            if (form.getTargetWeightKg() != null || targetTyped) {
                open.add(AthleteGoal.Category.WEIGHT.messageSuffix());
            }
        }
        return open;
    }

    /**
     * How many goals are chosen in each area, for the count on its row.
     *
     * <p>What makes a closed area safe. Without it, an area with two goals ticked and then collapsed
     * would look exactly like an empty one, and the athlete would submit answers they can no longer
     * see. app.js keeps the figure right while they tick; this is the value it starts from.
     */
    private Map<String, Integer> chosenPerArea(Model model) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (model.getAttribute("goalsForm") instanceof GoalsForm form) {
            form.selected().forEach(goal ->
                    counts.merge(goal.category().messageSuffix(), 1, Integer::sum));
        }
        return counts;
    }

    /** Which question this is, 1-based, among the ones this athlete is asked. Zero for the others. */
    private static int numberOf(List<OnboardingService.StepState> progress, OnboardingStep step) {
        for (int i = 0; i < progress.size(); i++) {
            if (progress.get(i).step() == step) {
                return i + 1;
            }
        }
        return 0;
    }
}
