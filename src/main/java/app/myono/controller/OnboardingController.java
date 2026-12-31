package app.myono.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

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
import app.myono.dto.DisciplineChoice;
import app.myono.dto.GoalsForm;
import app.myono.dto.ProfileForm;
import app.myono.model.Experience;
import app.myono.model.OnboardingStep;
import app.myono.model.Sex;
import app.myono.model.SignupPhone;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;

/**
 * The guided setup: two screens, then the Home ({@link OnboardingStep}).
 *
 * <p>Every screen is a real page with a real form: where the athlete is comes from the URL, and «Indietro» shows the screen
 * before with its answers. What was typed and not sent is kept by the page ({@code steps.js}).
 *
 * <p><b>The forms are the ones the rest of the application uses</b>, {@link ProfileForm} and {@link GoalsForm}, written by
 * {@link UserService}: a setup with its own copy of a rule is a second definition of it. Both are seeded from what is already
 * stored before the request binds over them, so a screen erases nothing it does not ask.
 */
@Controller
public class OnboardingController {

    /** What «Chi sei?» asks: a step writes what it asked, and nothing else (taglio 10, D5). */
    static final List<String> BODY_FIELDS = List.of("displayName", "birthDate", "sex", "weightKg", "heightCm");

    /** They come from the registration: the page shows their fields only when one is missing, and otherwise does not send them. */
    private static final List<String> WHO_FIELDS = List.of("displayName", "birthDate");

    /** The constraints of {@link ProfileForm} the body answers to; the sixteen years are the service's. */
    private static final List<String> BODY_CHECKED = List.of("displayName", "birthDate", "weightKg", "heightCm");

    private final OnboardingService onboarding;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final LocaleResolver locales;
    private final Validator validator;

    public OnboardingController(OnboardingService onboarding, UserService users, CurrentUserProvider currentUser,
            LocaleResolver locales, Validator validator) {
        this.onboarding = onboarding;
        this.users = users;
        this.currentUser = currentUser;
        this.locales = locales;
        this.validator = validator;
    }

    /**
     * The two forms, seeded from what is already stored, before any request binds over them: without it a screen that shows
     * three of the profile's fifteen fields would write null over the others.
     */
    @ModelAttribute("bodyForm")
    public ProfileForm bodyForm() {
        return ProfileForm.from(users.getProfile(currentUser.get().id()));
    }

    @ModelAttribute("goalsForm")
    public GoalsForm goalsForm() {
        return users.getGoalsForm(currentUser.get().id());
    }

    /** The door, where the sign-in, the gate and the menu point: the first screen without an answer, or the Home when it is over. */
    @GetMapping("/welcome")
    public String start() {
        UUID userId = currentUser.get().id();
        return onboarding.isOpen(userId) ? to(onboarding.resumeAt(userId)) : "redirect:/dashboard";
    }

    /**
     * One screen, by name. An unknown name - a mistyped address, a screen of the setup of before 28/12 - goes to the door; one
     * with a question unanswered behind it goes back to that question.
     */
    @GetMapping("/welcome/{step}")
    public String step(@PathVariable String step, Model model) {
        return OnboardingStep.fromId(step).map(wanted -> {
            OnboardingStep gate = onboarding.gateBefore(currentUser.get().id(), wanted);
            return gate == null ? render(wanted, model) : to(gate);
        }).orElse("redirect:/welcome");
    }

    /**
     * The commands of the setup of before 28/12 (goals, notes, the plan, the phone): a page still open during the deploy goes on
     * from the first question without an answer, instead of an error.
     */
    @PostMapping({"/welcome/{step}", "/welcome/{step}/**"})
    public String before(RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        return HtmxRedirect.answer("redirect:/welcome", redirect, request, response);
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
        // The sports said at sign-up are not asked again: the setup ends here (31/12).
        if (onboarding.isAnswered(user.id(), OnboardingStep.SPORTS)) {
            return onboarding.close(user.id()) ? INSIDE : "redirect:/welcome";
        }
        return forward(user.id(), OnboardingStep.BODY);
    }

    /** «Sei dentro.», the page after the setup of who signed up in the browser. */
    private static final String INSIDE = "redirect:/welcome/dentro";

    /**
     * «Sei dentro.» (31/12): how the app for their phone arrives, and the first thing to do meanwhile. In the app itself, and
     * for who never said a phone, there is nothing to announce: the Home.
     */
    @GetMapping("/welcome/dentro")
    public String inside(HttpServletRequest request, Model model) {
        UUID userId = currentUser.get().id();
        if (onboarding.isOpen(userId)) {
            return "redirect:/welcome";
        }
        SignupPhone phone = users.signupPhoneOf(userId);
        if (phone == null || NativeAppAdvice.isNative(request.getHeader("User-Agent"))) {
            return "redirect:/dashboard";
        }
        model.addAttribute("phone", phone.name().toLowerCase(java.util.Locale.ROOT));
        model.addAttribute("duringSetup", true);
        model.addAttribute("footerHidden", true);
        return "onboarding/dentro";
    }

    /**
     * The disciplines, at least one because every plan is drawn from them, and for how long: one answer for all of them, among
     * the three the page offers. Left as the page showed it, it is for the disciplines that had none: a level said one by one in
     * «Obiettivi» stays. A field written by hand that does not read saves nothing.
     */
    @PostMapping("/welcome/sports")
    public String saveSports(@ModelAttribute("goalsForm") GoalsForm form, BindingResult binding,
            @RequestParam(required = false) String level, Model model) {
        UUID userId = currentUser.get().id();
        Experience said = Experience.fromForm(level);
        String refusal = binding.hasErrors() ? "goals.error.unreadable"
                : form.selectedDisciplines().isEmpty() ? "onboarding.sports.error.none"
                : said == null || !Experience.AT_THE_DOOR.contains(said) ? "onboarding.sports.error.level" : null;
        if (refusal == null) {
            boolean asShown = said == levelShown(goalsForm());
            form.getDisciplines().stream().filter(DisciplineChoice::isSelected)
                    .filter(one -> !asShown || Experience.fromForm(one.getExperience()) == null)
                    .forEach(one -> one.setExperience(said.name()));
            users.updateDisciplines(userId, form, AthleteDiscipline.Asked.LEVEL);
            return forward(userId, OnboardingStep.SPORTS);
        }
        // Rebuilt, because Spring grows a posted list with holes in it.
        model.addAttribute("goalsForm", form.complete());
        model.addAttribute("level", said);
        model.addAttribute("errorKey", refusal);
        return refused(OnboardingStep.SPORTS, model);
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

    /** The next screen, or past the last one the end of the setup and the Home, which takes it from there. */
    private String forward(UUID userId, OnboardingStep from) {
        return from.next().map(OnboardingController::to)
                .orElseGet(() -> onboarding.close(userId) ? "redirect:/dashboard" : "redirect:/welcome");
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
        // One screen is all that is left when the sports were said at the sign-up (31/12): no bars to count.
        if (step != OnboardingStep.BODY || !onboarding.isAnswered(currentUser.get().id(), OnboardingStep.SPORTS)) {
            model.addAttribute("stepNumber", step.ordinal() + 1);
            model.addAttribute("stepCount", OnboardingStep.values().length);
        }
        model.addAttribute("backTo", step.previous().map(before -> "/welcome/" + before.id()).orElse(null));
        // The shell draws neither the bottom bar nor the footer: the setup is one road, with its command at the end of it.
        model.addAttribute("duringSetup", true);
        model.addAttribute("footerHidden", true);
        model.addAttribute("profile", users.getProfile(currentUser.get().id()));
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
                model.addAttribute("sexes", List.of(Sex.FEMALE, Sex.MALE));
            }
            case SPORTS -> {
                GoalsForm form = Objects.requireNonNull((GoalsForm) model.getAttribute("goalsForm"));
                model.addAttribute("tileOrder", tileOrder(form));
                model.addAttribute("levels", Experience.AT_THE_DOOR);
                if (!model.containsAttribute("level")) {
                    model.addAttribute("level", levelShown(form));
                }
            }
        }
        return "onboarding/" + step.id();
    }

    /** The answer already given to «for how long», among the three of this screen; null when there is none. */
    private static Experience levelShown(GoalsForm form) {
        return form.selectedDisciplines().stream().map(AthleteDiscipline::level).filter(Objects::nonNull)
                .map(AthleteDiscipline.Level::band).filter(Objects::nonNull).findFirst().map(Experience::atTheDoor).orElse(null);
    }

    /**
     * The rows of the form this screen draws, in its order: the ones of the door, the others the athlete already has - a trail
     * ticked in the setup of before stayed in the plan with no tile to take it away - and the one written by hand last.
     */
    private static List<Integer> tileOrder(GoalsForm form) {
        List<SportType> sports = form.getDisciplines().stream()
                .map(DisciplineChoice::getSport).map(SportType::normalize).toList();
        Stream<SportType> theirs = form.selectedDisciplines().stream().map(AthleteDiscipline::sport);
        return Stream.of(DisciplineChoice.AT_THE_DOOR.stream(), theirs.filter(one -> one != SportType.OTHER),
                Stream.of(SportType.OTHER)).flatMap(one -> one).distinct().map(sports::indexOf).filter(at -> at >= 0).toList();
    }
}
