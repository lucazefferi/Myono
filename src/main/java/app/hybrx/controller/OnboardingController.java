package app.hybrx.controller;

import app.hybrx.dto.TextLimits;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.LocaleResolver;

import app.hybrx.dto.UploadedImage;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.OnboardingStep;
import app.hybrx.model.Sex;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.GoalTextReader;
import app.hybrx.model.GymFocus;
import app.hybrx.model.GymSplit;
import app.hybrx.service.GymPlanWriter;
import app.hybrx.service.MemoryService;
import app.hybrx.service.OnboardingService;
import app.hybrx.service.PlanProposalService;
import app.hybrx.service.ProfilePhotoService;
import app.hybrx.service.UserService;
import app.hybrx.service.strava.StravaProperties;

/**
 * The guided setup: eight questions, in the order in which the answers become useful, ending with the
 * week of training they are all for.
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
 * The same goes for everything the later steps touch: the photograph goes through
 * {@link ProfilePhotoService}, the schedule through the ordinary {@code POST /plans}, the week through
 * {@link PlanProposalService}.
 *
 * <p>Both forms are seeded from what is already stored before the request binds over them. Without
 * that, a screen that asks for four of the profile's fifteen fields would write null over the other
 * eleven — which is how a "guided setup" run twice could quietly erase a maximum heart rate.
 *
 * <p>Three ways off a screen, and they are three different intentions: <b>Continue</b> answers,
 * <b>skip this step</b> moves on and leaves the setup running, and <b>I'll do this later</b> closes the
 * setup altogether. Only the first two exist on the required steps, and there the form refuses an empty
 * answer — see {@link OnboardingService#hasEssentials}.
 */
@Controller
public class OnboardingController {

    private static final Logger log = LoggerFactory.getLogger(OnboardingController.class);

    /**
     * Where the closing button may send the athlete.
     *
     * <p>The target arrives in a form field so the last screen can offer "see my plan" when there is a
     * plan to see, and the dashboard otherwise. A path from a request is exactly the shape of an open
     * redirect, so it is matched against this list rather than validated: anything else is the
     * dashboard.
     */
    private static final List<String> EXITS = List.of("/dashboard", "/planned");

    /**
     * How many notes one screenful may add.
     *
     * <p>Ten is more than anybody types in a setup, so it is a ceiling on a paste rather than a limit on
     * an athlete: somebody who drops a page of text into the box would otherwise spend a hundred
     * embeddings on it, and {@link MemoryService} has its own per-account ceiling to defend as well.
     */
    // Dieci. Il numero sta in TextLimits.ONBOARDING_NOTES, che ne ricava quanto lascia scrivere la
    // pagina (dieci note intere con i loro a capo): scritto qui e li' sarebbero due numeri da tenere
    // in pari.
    private static final int MOST_NOTES = TextLimits.ONBOARDING_NOTES / (TextLimits.MEMORY_NOTE + 1);

    private final OnboardingService onboarding;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final StravaProperties strava;
    private final LocaleResolver locales;
    private final GoalTextReader goalReader;
    private final ProfilePhotoService photos;
    private final PlanProposalService proposals;
    private final GymPlanWriter gymWriter;
    private final MemoryService memory;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;

    public OnboardingController(OnboardingService onboarding, UserService users,
            CurrentUserProvider currentUser, CurrentAthlete athlete, StravaProperties strava,
            LocaleResolver locales, GoalTextReader goalReader, ProfilePhotoService photos,
            PlanProposalService proposals, GymPlanWriter gymWriter, MemoryService memory,
            PhotoUploadLimit photoLimit, PhotoIntake intake) {
        this.onboarding = onboarding;
        this.users = users;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.strava = strava;
        this.locales = locales;
        this.goalReader = goalReader;
        this.photos = photos;
        this.proposals = proposals;
        this.gymWriter = gymWriter;
        this.memory = memory;
        this.photoLimit = photoLimit;
        this.intake = intake;
    }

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
    public String step(@PathVariable String step, Model model) {
        return OnboardingStep.fromId(step)
                .map(wanted -> gateOr(wanted, () -> render(wanted, model)))
                .orElse("redirect:/welcome");
    }

    /**
     * The body figures, saved through the same form and service the profile page uses.
     *
     * <p>Four of them are refused when empty: the birth date, the weight, the height and the sex. Every
     * estimate in the application reads them, and the plan this setup ends with cannot be shaped without
     * them — so this is the one screen that insists, and it says so in the field that is missing rather
     * than in a sentence at the top.
     *
     * <p>The profile page stays permissive on purpose. There, clearing a field is an athlete editing
     * their own record; here it is a question going unanswered on the way to a plan.
     *
     * <p>On a validation error the step is re-rendered with what they typed still in the fields. The
     * alternative — bouncing to the next question and losing it — would teach an athlete that this
     * form eats input, on their first two minutes with the application.
     */
    @PostMapping("/welcome/body")
    public String saveBody(@Valid @ModelAttribute("bodyForm") ProfileForm form, BindingResult errors,
            HttpServletRequest request, HttpServletResponse response, Model model) {

        CurrentUser user = currentUser.get();
        requireEssentials(form, errors);
        if (errors.hasErrors()) {
            return render(OnboardingStep.BODY, model);
        }
        users.updateProfile(user.id(), form);
        // The language can be part of this form, and applying it only at the next login would make the
        // rest of the setup answer in the language they just stopped using.
        locales.setLocale(request, response, users.getPreferredLanguage(user.id()).toLocale());
        return forward(user.id(), OnboardingStep.BODY);
    }

    /**
     * The three circumferences, on the same form and through the same service.
     *
     * <p>Optional, all of them, and the screen says what they buy: a body-fat percentage, which is a
     * different figure from the BMI the height and weight already give. Nothing is refused here — an
     * athlete who fills in the waist and not the neck has given us a measurement to keep and one
     * question still open, which is a better outcome than an error page.
     */
    @PostMapping("/welcome/shape")
    public String saveShape(@Valid @ModelAttribute("bodyForm") ProfileForm form, BindingResult errors,
            Model model) {

        UUID userId = currentUser.get().id();
        if (errors.hasErrors()) {
            return render(OnboardingStep.SHAPE, model);
        }
        users.updateProfile(userId, form);
        return forward(userId, OnboardingStep.SHAPE);
    }

    /**
     * The disciplines and their weekly targets — the goals form, carrying only its discipline half.
     *
     * <p>One form object for two screens, because the two halves are stored together and splitting the
     * command would mean two ways to write the same table. Each screen posts the half it shows; the
     * other half is seeded from what is stored, so neither erases the other.
     *
     * <p>At least one discipline, refused when there is none. This is the denominator of every
     * percentage the application prints and the list the coach is allowed to plan from, so an empty
     * answer here is what produces a plan with nothing in it two screens later.
     */
    @PostMapping("/welcome/sports")
    public String saveSports(@ModelAttribute("goalsForm") GoalsForm form, Model model) {
        if (form.selectedDisciplines().isEmpty()) {
            model.addAttribute("goalsForm", form.complete());
            model.addAttribute("errorKey", "onboarding.sports.error.none");
            return render(OnboardingStep.SPORTS, model);
        }
        return saveGoalsForm(OnboardingStep.SPORTS, form, model);
    }

    /** What they are training for, and a target weight if they have one. Same form, other half. */
    @PostMapping("/welcome/goals")
    public String saveGoals(@ModelAttribute("goalsForm") GoalsForm form, Model model) {
        return saveGoalsForm(OnboardingStep.GOALS, form, model);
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
    public String readGoalText(@ModelAttribute("goalsForm") GoalsForm form,
            @RequestParam(required = false) String goalText, Model model) {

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
        return render(OnboardingStep.GOALS, model);
    }

    /**
     * Whatever else the coach should know, one note per line.
     *
     * <p>Asked for by Davide, and it is the question none of the fields can hold: a bad shoulder, a
     * night shift, coeliac disease, "my knee hurts on the stairs". Every one of those changes what the
     * coach should propose, and an athlete who is never asked assumes there is nowhere to say it.
     *
     * <p><b>One line, one note.</b> Not one note holding four facts, because a note is what gets recalled
     * against a question later: "do I have anything to worry about in this athlete's shoulder" finds a
     * note about the shoulder, and would have to find and then re-read a paragraph about the shoulder,
     * the night shift and the gluten. The screen says so plainly, and the split is the line break -
     * mechanical, visible while typing, and never a surprise. It costs no interaction of its own to
     * decide: an AI that separated the facts would be a call spent on punctuation.
     *
     * <p>Each note goes through {@link MemoryService}, which embeds it so the coach can recall it, and
     * which has its own rules about how many and how long. A line it refuses is reported and the rest
     * are still kept: losing four notes because the fifth was too long would be the worst of both.
     */
    @PostMapping("/welcome/notes")
    public String saveNotes(@RequestParam(required = false) String notes, Model model) {
        UUID userId = currentUser.get().id();
        String refusal = null;
        int kept = 0;

        // Tagliate dove la pagina smette di lasciar scrivere: una richiesta scritta a mano non fa
        // spezzare in righe un testo di qualunque lunghezza.
        String written = TextLimits.clip(notes, TextLimits.ONBOARDING_NOTES);
        for (String line : written == null ? new String[0] : written.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            if (kept >= MOST_NOTES) {
                break;
            }
            String problem = memory.addNote(userId, line.strip());
            if (problem == null) {
                kept++;
            } else if (refusal == null) {
                refusal = problem;
            }
        }

        if (kept == 0 && refusal != null) {
            // Nothing was kept and there is a reason. Their text stays in the box: it is theirs, and
            // the reason is usually one they can act on - too long, too many, one moment please.
            model.addAttribute("notesText", notes);
            model.addAttribute("errorKey", refusal);
            return render(OnboardingStep.NOTES, model);
        }
        return forward(userId, OnboardingStep.NOTES);
    }

    /**
     * The profile picture, through the same service as the profile page.
     *
     * <p>Its own handler rather than a reuse of {@code POST /profile/photo} for one reason: that one
     * redirects to {@code /profile#identity}, and an athlete halfway through the setup would find
     * themselves on the profile page with the wizard abandoned behind them. The saving is the service's;
     * only where to go next is different.
     *
     * <p>The picture is also the one screen here that answers a refusal with a redirect.
     *
     * <p>Every other failure on this walk re-renders its own screen, which is right when the form has
     * a dozen fields the athlete would otherwise lose. This one has a file input, and a file input
     * cannot be refilled by the server anyway — so re-rendering bought nothing and cost the whole
     * step: {@link #render} rebuilds the progress, the profile, the connector state, the schedule
     * writer and the plan, and a load test measured 3,58 s at p95 with five concurrent requests, on
     * the first path a new athlete ever takes, at the moment their photograph is being rejected.
     *
     * <p>Post/Redirect/Get instead. The reason travels as a flash attribute, the GET below draws the
     * step once, and a reload does not repost the file.
     */
    @PostMapping("/welcome/photo")
    public String savePhoto(MultipartFile photo, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();

        if (photo == null || photo.isEmpty()) {
            return refusePhoto(redirect, "photo.error.missing");
        }
        // Prima di leggere il file, non dopo: vedi PhotoUploadLimit e PhotoIntake.
        if (photoLimit.blocks(userId, java.util.List.of(photo))) {
            return refusePhoto(redirect, "photo.error.tooMany");
        }
        PhotoIntake.Taken taken = intake.from(java.util.List.of(photo));
        if (taken.refused()) {
            return refusePhoto(redirect, taken.errorKey());
        }
        if (taken.images().isEmpty()) {
            return refusePhoto(redirect, "photo.error.missing");
        }

        UploadedImage picture = taken.images().get(0);
        String errorKey = photos.replace(userId, picture.contentType(), picture.content());
        if (errorKey != null) {
            return refusePhoto(redirect, errorKey);
        }
        return forward(userId, OnboardingStep.PHOTO);
    }

    /** Back to the question with the reason, without rebuilding the step to say it. */
    private static String refusePhoto(RedirectAttributes redirect, String errorKey) {
        redirect.addFlashAttribute("errorKey", errorKey);
        return "redirect:/welcome/" + OnboardingStep.PHOTO.id();
    }

    /**
     * "Scrivila tu": the coach writes the gym schedule, on the step that asks for one.
     *
     * <p>Reported by Davide, and it is the gap that made this step a dead end: it offered to photograph
     * a schedule or to type one in, and an athlete who has never had a schedule can do neither. They are
     * exactly the athlete this application is for, and they were the one it could not help.
     *
     * <p>As many days as they declared strength sessions a week - the figure the proposed week is also
     * built from, so the two agree. Each day becomes its own schedule, so the tracker has a card to open
     * on every gym day.
     *
     * <p>On success the walk goes on: the step is answered, because the account now holds schedules.
     */
    @PostMapping("/welcome/gym/ai")
    public String writeGymPlan(
            @RequestParam(name = "days", required = false) Integer days,
            @RequestParam(name = "split", required = false) String split,
            @RequestParam(name = "focus", required = false) String focus, Model model) {
        UUID userId = currentUser.get().id();
        // Quello che l'atleta ha scelto, o quello che aveva dichiarato. Nessuno dei due si fida
        // del modulo: i giorni li stringe il writer fra 1 e il suo massimo, e una divisione che
        // non esiste torna "decide il coach" invece di sollevare - e' un parametro facoltativo,
        // e un valore inventato non puo' essere un 500.
        GymPlanWriter.Written written = gymWriter.write(userId, null,
                days == null ? gymWriter.suggestedDays(userId) : days,
                GymSplit.fromId(split), GymFocus.fromId(focus));
        if (written.failed()) {
            model.addAttribute("errorKey", written.errorKey());
            return render(OnboardingStep.GYM, model);
        }
        return forward(userId, OnboardingStep.GYM);
    }

    /**
     * The week of training, asked for by a button.
     *
     * <p>A button and not the page load, deliberately. It is the one step that spends an interaction
     * from the athlete's allowance and takes several seconds, and a wizard that made the call on its own
     * would spend it for somebody who was only passing through.
     *
     * <p>On success the setup goes to its closing screen, which offers the plan to look at. The proposal
     * is a proposal: nothing is in their week until they accept it on {@code /planned}, session by
     * session.
     */
    @PostMapping("/welcome/plan")
    public String proposePlan(Model model) {
        UUID userId = currentUser.get().id();
        String refusal = proposals.propose(userId);
        if (refusal != null) {
            model.addAttribute("errorKey", refusal);
            return render(OnboardingStep.PLAN, model);
        }
        return forward(userId, OnboardingStep.PLAN);
    }

    /**
     * "Skip this step" — move on, and leave the setup running.
     *
     * <p>Different from the "later" at the bottom of the screen, which closes the setup altogether.
     * Davide's request was for optional questions to carry an "I'll add it later" that does not cost the
     * athlete the rest of the walk, and this is it: one handler, because every optional step means the
     * same thing by it.
     *
     * <p>Required steps have no skip button on them. One arriving anyway — a stale page, a hand-made
     * request — meets the same gate as everything else and comes back to the question.
     */
    @PostMapping("/welcome/{step}/skip")
    public String skip(@PathVariable String step) {
        UUID userId = currentUser.get().id();
        return OnboardingStep.fromId(step)
                .map(from -> gateOr(from, () -> forward(userId, from)))
                .orElse("redirect:/welcome");
    }

    /**
     * Finished, or "later" — the same thing to the database, on purpose.
     *
     * <p>Both mean "do not put this in front of me again". What is still missing keeps being said by
     * the setup banners, which say it in place and without blocking anything.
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
     * rispondere false. Il bottone "esci dalla configurazione" non manda nessun {@code to} - non ha
     * un posto preferito dove andare - quindi ogni singola pressione finiva in una pagina di errore.
     * Segnalato cosi': <i>"il tasto esci dalla configurazione mi porta su una pagina di errore"</i>.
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

    /** Saves whichever half of the goals form was posted, then moves to the next open question. */
    private String saveGoalsForm(OnboardingStep step, GoalsForm form, Model model) {
        UUID userId = currentUser.get().id();
        // La pagina degli sport chiede il livello: li' svuotarlo lo svuota (scan S-148).
        String refusal = users.updateGoals(userId, form, step == OnboardingStep.SPORTS
                ? app.hybrx.dto.AthleteDiscipline.Asked.LEVEL : app.hybrx.dto.AthleteDiscipline.Asked.NOTHING);
        if (refusal != null) {
            // Rebuilt rather than re-rendered as it arrived: Spring grows a posted list to reach
            // whichever indices it names, so the object can have holes in it. Same reasoning, and the
            // same past 500, as the goals page.
            model.addAttribute("goalsForm", form.complete());
            model.addAttribute("errorKey", refusal);
            return render(step, model);
        }
        return forward(userId, step);
    }

    /**
     * Refuses the four figures the setup cannot continue without, each on its own field.
     *
     * <p>Field by field rather than one message at the top, because "fill in the required fields" on a
     * form with eight of them is a puzzle. The rule itself lives in {@link OnboardingService} for the
     * gate; what is here is which field to attach the complaint to.
     */
    private static void requireEssentials(ProfileForm form, BindingResult errors) {
        if (form.getBirthDate() == null) {
            errors.rejectValue("birthDate", "validation.birthDate.required", "Required");
        }
        if (form.getWeightKg() == null) {
            errors.rejectValue("weightKg", "validation.weight.required", "Required");
        }
        if (form.getHeightCm() == null) {
            errors.rejectValue("heightCm", "validation.height.required", "Required");
        }
        if (form.getSex() == null || form.getSex().isBlank()) {
            errors.rejectValue("sex", "validation.sex.required", "Required");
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
        // Il guscio lo legge per non disegnare la barra in basso: la configurazione e' una strada
        // sola, e cinque destinazioni in mezzo allo schermo sono un invito ad abbandonarla.
        model.addAttribute("duringSetup", true);
        var progress = onboarding.progress(userId, step);
        model.addAttribute("progress", progress);
        // The unanswered ones, picked out here rather than with a selection expression in the
        // template: a filter written in the view is a rule the view now owns, and this one is read by
        // the closing screen to say what was skipped and what it costs.
        model.addAttribute("missing", progress.stream().filter(dot -> !dot.satisfied()).toList());
        // "Step 3 of 7", counted over the steps this athlete is actually asked - the gym schedule is
        // not one of them for somebody who only runs. A fixed total would promise a question that
        // never comes.
        model.addAttribute("stepCount", progress.size());
        model.addAttribute("stepNumber", numberOf(progress, step));
        // Whether this screen's own question is already answered, for the steps that can say so:
        // "you already have a schedule", "your picture is set".
        model.addAttribute("stepDone", onboarding.isSatisfied(userId, step));
        // Il passo precedente, quando c'e': "devo poter fare anche indietro nei vari step della
        // configurazione". L'id e non il passo, perche' al template serve solo per costruire il
        // collegamento - e null quando siamo alla prima domanda, cosi' il bottone non viene disegnato
        // invece di essere disegnato e non fare niente.
        model.addAttribute("previousStepId", onboarding.previousBefore(userId, step)
                .map(OnboardingStep::id).orElse(null));

        var profile = users.getProfile(userId);
        model.addAttribute("profile", profile);
        model.addAttribute("stravaEnabled", strava.enabled());
        model.addAttribute("stravaConnected",
                strava.enabled() && athlete.stravaConnection() != null);
        // Only a woman is asked for the hip, because only her body-fat estimate uses it. Decided here
        // rather than in the template: a comparison against an enum in a view is a rule living in the
        // view, and this one is the formula's.
        model.addAttribute("askHip", profile.sex() == Sex.FEMALE);
        model.addAttribute("goalTextAvailable", goalReader.isAvailable());
        model.addAttribute("gymWriteAvailable", gymWriter.isAvailable());
        model.addAttribute("gymWriteDays", gymWriter.suggestedDays(userId));
        model.addAttribute("gymSplits", GymSplit.values());
        model.addAttribute("gymFocuses", GymFocus.values());
        model.addAttribute("gymMostDays", GymPlanWriter.MOST_DAYS);
        if (step == OnboardingStep.GOALS) {
            model.addAttribute("openCategories", openCategories(model));
            model.addAttribute("chosenPerArea", chosenPerArea(model));
        }
        // The same ceiling the reader enforces, so the box stops where the service would refuse
        // rather than letting somebody type a paragraph that comes back as an error.
        model.addAttribute("goalTextMax", GoalTextReader.MAX_TEXT_LENGTH);
        // The closing screen offers the plan to look at when there is one waiting. Read only there:
        // on the other eight screens it would be a query nobody looks at.
        if (step == OnboardingStep.DONE) {
            model.addAttribute("hasProposal", proposals.current(userId).isPresent());
        }
        // The vocabularies the two forms are drawn from. The same enums the profile and goals pages
        // read: the wizard asks the same questions in fewer words, never different ones.
        model.addAttribute("sexes", Sex.values());
        model.addAttribute("lifestyles", Lifestyle.values());
        model.addAttribute("athleteTypes", app.hybrx.model.AthleteType.values());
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
        // screen where one area is open and three are closed says otherwise. When Hybrx has just had
        // an opinion is exactly the moment everything it did NOT tick has to be in reach.
        if (model.containsAttribute("suggested")) {
            for (AthleteGoal.Category category : AthleteGoal.Category.values()) {
                open.add(category.messageSuffix());
            }
            return open;
        }
        if (model.getAttribute("goalsForm") instanceof GoalsForm form) {
            form.selected().forEach(goal -> open.add(goal.category().messageSuffix()));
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
