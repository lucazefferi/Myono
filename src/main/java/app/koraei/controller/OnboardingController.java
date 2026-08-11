package app.koraei.controller;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.LocaleResolver;

import app.koraei.dto.GoalsForm;
import app.koraei.dto.ProfileForm;
import app.koraei.model.AthleteGoal;
import app.koraei.model.Lifestyle;
import app.koraei.model.OnboardingStep;
import app.koraei.model.Sex;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.OnboardingService;
import app.koraei.service.UserService;
import app.koraei.service.strava.StravaProperties;

/**
 * The guided setup: four questions, in the order in which the answers become useful.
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
 *
 * <p>Both forms are seeded from what is already stored before the request binds over them. Without
 * that, a screen that asks for four of the profile's fifteen fields would write null over the other
 * eleven — which is how a "guided setup" run twice could quietly erase a maximum heart rate.
 */
@Controller
public class OnboardingController {

    private final OnboardingService onboarding;
    private final UserService users;
    private final CurrentUserProvider currentUser;
    private final StravaProperties strava;
    private final LocaleResolver locales;

    public OnboardingController(OnboardingService onboarding, UserService users,
            CurrentUserProvider currentUser, StravaProperties strava, LocaleResolver locales) {
        this.onboarding = onboarding;
        this.users = users;
        this.currentUser = currentUser;
        this.strava = strava;
        this.locales = locales;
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
     */
    @GetMapping("/welcome/{step}")
    public String step(@PathVariable String step, Model model) {
        return OnboardingStep.fromId(step)
                .map(wanted -> render(wanted, model))
                .orElse("redirect:/welcome");
    }

    /**
     * The body figures, saved through the same form and service the profile page uses.
     *
     * <p>On a validation error the step is re-rendered with what they typed still in the fields. The
     * alternative — bouncing to the next question and losing it — would teach an athlete that this
     * form eats input, on their first two minutes with the application.
     */
    @PostMapping("/welcome/body")
    public String saveBody(@Valid @ModelAttribute("bodyForm") ProfileForm form, BindingResult errors,
            HttpServletRequest request, HttpServletResponse response, Model model) {

        CurrentUser user = currentUser.get();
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
     * The disciplines and their weekly targets — the goals form, carrying only its discipline half.
     *
     * <p>One form object for two screens, because the two halves are stored together and splitting the
     * command would mean two ways to write the same table. Each screen posts the half it shows; the
     * other half is seeded from what is stored, so neither erases the other.
     */
    @PostMapping("/welcome/sports")
    public String saveSports(@ModelAttribute("goalsForm") GoalsForm form, Model model) {
        return saveGoalsForm(OnboardingStep.SPORTS, form, model);
    }

    /** What they are training for, and a target weight if they have one. Same form, other half. */
    @PostMapping("/welcome/goals")
    public String saveGoals(@ModelAttribute("goalsForm") GoalsForm form, Model model) {
        return saveGoalsForm(OnboardingStep.GOALS, form, model);
    }

    /**
     * The data step asks nothing that can be typed: it offers three routes and moves on.
     *
     * <p>Connecting Strava leaves the application and comes back on its own URL, so this cannot wait
     * for it. The step is satisfied the moment the account holds any workout, whichever way it arrived,
     * which is why nothing here needs to be recorded.
     */
    @PostMapping("/welcome/data")
    public String leaveData() {
        return forward(currentUser.get().id(), OnboardingStep.DATA);
    }

    /**
     * Finished, or "later" — the same thing to the database, on purpose.
     *
     * <p>Both mean "do not put this in front of me again". What is still missing keeps being said by
     * the setup banners, which say it in place and without blocking anything.
     */
    @PostMapping("/welcome/close")
    public String close() {
        onboarding.close(currentUser.get().id());
        return "redirect:/dashboard";
    }

    /** Saves whichever half of the goals form was posted, then moves to the next open question. */
    private String saveGoalsForm(OnboardingStep step, GoalsForm form, Model model) {
        UUID userId = currentUser.get().id();
        String refusal = users.updateGoals(userId, form);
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
        var progress = onboarding.progress(userId, step);
        model.addAttribute("progress", progress);
        // The unanswered ones, picked out here rather than with a selection expression in the
        // template: a filter written in the view is a rule the view now owns, and this one is read by
        // the closing screen to say what was skipped and what it costs.
        model.addAttribute("missing", progress.stream().filter(dot -> !dot.satisfied()).toList());
        model.addAttribute("stepNumber", step.number());
        model.addAttribute("stepCount", OnboardingStep.asking());
        model.addAttribute("profile", users.getProfile(userId));
        model.addAttribute("stravaEnabled", strava.enabled());
        // The vocabularies the two forms are drawn from. The same enums the profile and goals pages
        // read: the wizard asks the same questions in fewer words, never different ones.
        model.addAttribute("sexes", Sex.values());
        model.addAttribute("lifestyles", Lifestyle.values());
        model.addAttribute("categories", AthleteGoal.Category.values());
        return "onboarding/" + step.id();
    }
}
