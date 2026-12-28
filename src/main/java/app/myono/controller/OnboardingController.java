package app.myono.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.BodyWeightField;
import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.dto.ProfileForm;
import app.myono.dto.TextLimits;
import app.myono.model.Lifestyle;
import app.myono.model.OnboardingStep;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.OnboardingService;
import app.myono.service.SelfReportNotes;
import app.myono.service.UserService;
import app.myono.service.WeightGuardrail;

/**
 * The guided setup: four screens, then the Home ({@link OnboardingStep}).
 *
 * <p>Every screen is a real page with a real form: where the athlete is comes from the URL. «Continua» answers and goes on,
 * «Salta» goes on, «Indietro» shows the screen before with its answers; each of the first two is where the setup opens next
 * time ({@link OnboardingService#resumeAt}). What was typed and not sent is kept by the page ({@code steps.js}).
 *
 * <p><b>The forms are the ones the rest of the application uses</b>, {@link ProfileForm} and {@link GoalsForm}, written by
 * {@link UserService}, and the pieces of the page are those of «Obiettivi»: a setup with its own copy of a rule is a second
 * definition of it. Both forms are seeded from what is already stored before the request binds over them, so a screen that
 * asks two of a discipline's fields erases none of the others.
 */
@Controller
public class OnboardingController {

    /**
     * How many lines one screenful may hand to the reader: ten, a ceiling on a paste rather than on an athlete. From
     * {@link TextLimits#ONBOARDING_NOTES}, which says how much the page lets one write.
     */
    private static final int MOST_NOTES = TextLimits.ONBOARDING_NOTES / (TextLimits.MEMORY_NOTE + 1);

    /** What «Tu» asks: a step writes what it asked, and nothing else (taglio 10, D5). */
    static final List<String> BODY_FIELDS = List.of("displayName", "birthDate", "weightKg", "heightCm", "sex",
            "lifestyle");

    /** They come from the registration: the page shows their fields only when one is missing, and otherwise does not send them. */
    private static final List<String> WHO_FIELDS = List.of("displayName", "birthDate");

    /** The constraints of {@link ProfileForm} the body answers to; the sixteen years are the service's. */
    private static final List<String> BODY_CHECKED = List.of("displayName", "birthDate", "weightKg", "heightCm");

    private final OnboardingService onboarding;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final LocaleResolver locales;
    /** Reads the lines of «Altro che dovrei sapere?» for lasting facts, as it reads the check-up's text (03/10). */
    private final SelfReportNotes selfReports;
    private final Validator validator;
    private final WeightGuardrail guardrail;

    public OnboardingController(OnboardingService onboarding, UserService users, CurrentUserProvider currentUser,
            LocaleResolver locales, SelfReportNotes selfReports, Validator validator, WeightGuardrail guardrail) {
        this.onboarding = onboarding;
        this.users = users;
        this.currentUser = currentUser;
        this.locales = locales;
        this.selfReports = selfReports;
        this.validator = validator;
        this.guardrail = guardrail;
    }

    /**
     * The two forms, seeded from what is already stored, before any request binds over them: without it a screen that shows
     * four of the profile's fifteen fields would write null over the others.
     */
    @ModelAttribute("bodyForm")
    public ProfileForm bodyForm() {
        return ProfileForm.from(users.getProfile(currentUser.get().id()));
    }

    @ModelAttribute("goalsForm")
    public GoalsForm goalsForm() {
        return users.getGoalsForm(currentUser.get().id());
    }

    /** The door, where the sign-in, the gate and the menu point: the screen the athlete got to, or the Home when it is over. */
    @GetMapping("/welcome")
    public String start() {
        UUID userId = currentUser.get().id();
        return onboarding.isOpen(userId) ? to(onboarding.resumeAt(userId)) : "redirect:/dashboard";
    }

    /**
     * One screen, by name. An unknown name - a mistyped address, a screen of the setup of before 28/12 - goes to the door; one
     * with a required question unanswered behind it goes back to that question.
     */
    @GetMapping("/welcome/{step}")
    public String step(@PathVariable String step, Model model) {
        return OnboardingStep.fromId(step)
                .map(wanted -> gateOr(wanted, () -> render(wanted, model)))
                .orElse("redirect:/welcome");
    }

    /**
     * The body figures, through the same reading and the same service as the profile page.
     *
     * <p>Four are refused when empty: the birth date, the weight, the height and the sex. The numbers arrive as text and
     * their shape is read before the number (taglio 10, D6: in a number field Chromium in Italian lost the comma, and «39,5»
     * was saved as 395). On a refusal the screen comes back with what was typed, and each sentence under its field.
     */
    @PostMapping("/welcome/body")
    public String saveBody(@RequestParam Map<String, String> typed, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        CurrentUser user = currentUser.get();
        List<String> asked = BODY_FIELDS.stream()
                .filter(field -> !WHO_FIELDS.contains(field) || typed.containsKey(field)).toList();
        ProfileForm form = bodyForm();
        Map<String, String> errors = ProfileController.readFields(asked, BODY_CHECKED, typed, form, validator);
        requireEssentials(form, errors);
        if (!errors.containsKey("birthDate") && users.ageRefusal(form.getBirthDate()) != null) {
            errors.put("birthDate", users.ageRefusal(form.getBirthDate()));
        }
        String refused = errors.isEmpty() ? users.updateProfile(user.id(), form, asked) : null;
        if (refused != null) {
            errors.put("birthDate", refused);
        }
        if (!errors.isEmpty()) {
            Map<String, String> shown = new HashMap<>(
                    ProfileController.asTyped(bodyForm(), LocaleContextHolder.getLocale()));
            asked.forEach(field -> shown.put(field, typed.get(field)));
            model.addAttribute("bodyTyped", shown);
            model.addAttribute("bodyErrors", errors);
            return refused(OnboardingStep.BODY, model);
        }
        // The stored language, applied: the rest of the setup answers in the language of the account.
        locales.setLocale(request, response, users.getPreferredLanguage(user.id()).toLocale());
        return forward(user.id(), OnboardingStep.BODY);
    }

    /** The disciplines and for how long: at least one, because it is what every plan is drawn from. */
    @PostMapping("/welcome/sports")
    public String saveSports(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding, Model model) {
        String refusal = form.selectedDisciplines().isEmpty() ? "onboarding.sports.error.none"
                : save(form, binding, AthleteDiscipline.Asked.LEVEL);
        return refusal == null ? forward(currentUser.get().id(), OnboardingStep.SPORTS)
                : refuseGoals(OnboardingStep.SPORTS, form, refusal, model);
    }

    /** A weight goal, and the target weight if they have one: the other half of the same form. */
    @PostMapping("/welcome/goals")
    public String saveGoals(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding,
            @RequestParam(required = false) String targetWeightKg, Model model) {
        String refusal = BodyWeightField.unreadable(targetWeightKg) ? "goals.error.targetWeightInvalid"
                : save(form, binding, AthleteDiscipline.Asked.NOTHING);
        if (refusal == null) {
            return forward(currentUser.get().id(), OnboardingStep.GOALS);
        }
        if (targetWeightKg != null && !targetWeightKg.isBlank()) {
            model.addAttribute("goalsTyped", Map.of("targetWeightKg", BodyWeightField.forTheFlash(targetWeightKg)));
        }
        return refuseGoals(OnboardingStep.GOALS, form, refusal, model);
    }

    /** Writes the goals form; the refusal's key, or null. A binding error is a field written by hand: nothing is saved. */
    private String save(GoalsForm form, BindingResult binding, AthleteDiscipline.Asked asked) {
        return binding.hasErrors() ? "goals.error.unreadable" : users.updateGoals(currentUser.get().id(), form, asked);
    }

    /** The screen again, with the ticks and the sentence. Rebuilt, because Spring grows a posted list with holes in it. */
    private String refuseGoals(OnboardingStep step, GoalsForm form, String refusal, Model model) {
        model.addAttribute("goalsForm", form.complete());
        model.addAttribute("errorKey", refusal);
        return refused(step, model);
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

    /** «Salta»: on to the next screen, and nothing written. A required step has no such command, and the gate stops one sent anyway. */
    @PostMapping("/welcome/{step}/skip")
    public String skip(@PathVariable String step) {
        UUID userId = currentUser.get().id();
        return OnboardingStep.fromId(step)
                .map(from -> gateOr(from, () -> from.required() && !onboarding.isAnswered(userId, from)
                        ? to(from) : forward(userId, from)))
                .orElse("redirect:/welcome");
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

    /** The gate, in front of anything that renders or leaves a screen: back to the required question left behind, if any. */
    private String gateOr(OnboardingStep wanted, Supplier<String> otherwise) {
        OnboardingStep gate = onboarding.gateBefore(currentUser.get().id(), wanted);
        return gate == null ? otherwise.get() : to(gate);
    }

    /** The next screen, or past the last one the end of the setup and the Home, which takes it from there. */
    private String forward(UUID userId, OnboardingStep from) {
        return from.next().map(next -> {
            onboarding.moveTo(userId, next);
            return to(next);
        }).orElseGet(() -> onboarding.close(userId) ? "redirect:/dashboard" : "redirect:/welcome");
    }

    private static String to(OnboardingStep step) {
        return "redirect:/welcome/" + step.id();
    }

    /** A screen drawn again after a refusal: its answers are the server's, and win over the ones the page keeps. */
    private String refused(OnboardingStep step, Model model) {
        model.addAttribute("refused", true);
        return render(step, model);
    }

    /** Everything a screen needs to draw itself. The two forms are already in the model, seeded or as they were typed. */
    private String render(OnboardingStep step, Model model) {
        UUID userId = currentUser.get().id();
        var progress = onboarding.progress(userId, step);
        model.addAttribute("step", step);
        model.addAttribute("stepId", step.id());
        model.addAttribute("progress", progress);
        model.addAttribute("stepCount", progress.size());
        model.addAttribute("stepNumber", step.ordinal() + 1);
        model.addAttribute("previousStepId", step.previous().map(OnboardingStep::id).orElse(null));
        // The shell draws neither the bottom bar nor the footer: the setup is one road, with «Continua» at the end of it.
        model.addAttribute("duringSetup", true);
        model.addAttribute("footerHidden", true);

        var profile = users.getProfile(userId);
        model.addAttribute("profile", profile);
        switch (step) {
            case BODY -> {
                // The fields as they are written: «62,5», not «62.50»; after a refusal, as they were typed.
                if (!model.containsAttribute("bodyTyped") && model.getAttribute("bodyForm") instanceof ProfileForm seeded) {
                    model.addAttribute("bodyTyped",
                            ProfileController.asTyped(seeded, LocaleContextHolder.getLocale()));
                }
                if (!model.containsAttribute("bodyErrors")) {
                    model.addAttribute("bodyErrors", Map.of());
                }
                model.addAttribute("sexes", Sex.values());
                model.addAttribute("lifestyles", Lifestyle.values());
            }
            case SPORTS -> model.addAttribute("tileOrder", tileOrder(model));
            case GOALS -> {
                // The floor the target weight is refused under, for the refusal to name it as /goals does.
                model.addAttribute("minimumSafeWeightKg", guardrail.minimumSafeWeightKg(profile.heightCm()));
                model.addAttribute("targetStepFrom", profile.weightKg() == null ? null
                        : BodyWeightField.forInput(profile.weightKg(), LocaleContextHolder.getLocale()));
            }
            case NOTES -> { }
        }
        return "onboarding/" + step.id();
    }

    /** The rows of the form in Davide's order for this screen (28/11), with the discipline written by hand last. */
    private static List<Integer> tileOrder(Model model) {
        List<Integer> order = new ArrayList<>();
        if (model.getAttribute("goalsForm") instanceof GoalsForm form) {
            List<SportType> sports = form.getDisciplines().stream()
                    .map(DisciplineChoice::getSport).map(SportType::normalize).toList();
            DisciplineChoice.ONBOARDING_GRID.forEach(sport -> order.add(sports.indexOf(sport)));
            order.add(sports.indexOf(SportType.OTHER));
        }
        return order;
    }
}
