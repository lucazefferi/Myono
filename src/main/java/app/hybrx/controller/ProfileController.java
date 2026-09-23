package app.hybrx.controller;



import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.ChangePasswordForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.model.OnboardingStep;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.security.PasswordAttempts;
import app.hybrx.security.SessionTerminator;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.BodyComposition;
import app.hybrx.service.GdprService;
import app.hybrx.service.ProfilePhotoService;
import app.hybrx.service.OnboardingService;
import app.hybrx.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


/**
 * Athlete profile screen: personal data, goals and password change (RF-03).
 *
 * <p>Note that no method takes a user id parameter. The id always comes from {@link
 * CurrentUserProvider} — that is the rule that makes it impossible to edit someone else's profile
 * by tampering with a request (spec §7.6).
 */
@Controller
public class ProfileController {

    private final UserService userService;
    private final CurrentUserProvider currentUserProvider;
    private final PasswordPolicy passwordPolicy;
    private final LocaleResolver localeResolver;
    private final CurrentAthlete athlete;
    private final BodyComposition body;
    private final ProfilePhotoService photos;
    private final GdprService gdpr;
    private final OnboardingService onboarding;
    /** A limit on typing the password again: see {@link PasswordAttempts}. */
    private final PasswordAttempts passwordAttempts;
    /** Closes the athlete's other sessions after a password change. */
    private final SessionTerminator sessionTerminator;

    public ProfileController(
            UserService userService,
            CurrentUserProvider currentUserProvider,
            PasswordPolicy passwordPolicy,
            LocaleResolver localeResolver,
            CurrentAthlete athlete,
            BodyComposition body,
            ProfilePhotoService photos,
            GdprService gdpr,
            OnboardingService onboarding,
            PasswordAttempts passwordAttempts,
            SessionTerminator sessionTerminator) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
        this.passwordPolicy = passwordPolicy;
        this.localeResolver = localeResolver;
        this.athlete = athlete;
        this.body = body;
        this.photos = photos;
        this.gdpr = gdpr;
        this.onboarding = onboarding;
        this.passwordAttempts = passwordAttempts;
        this.sessionTerminator = sessionTerminator;
    }

    /**
     * The vocabularies the biometric block renders, and what the athlete's own numbers work out to.
     *
     * <p>Derived here rather than in the template because the template's job is to lay them out, and
     * because {@code BodyComposition} is where the formulas and their limits are documented.
     */
    private void addBiometrics(Model model, AthleteProfile profile) {
        model.addAttribute("sexes", Sex.values());
        model.addAttribute("lifestyles", Lifestyle.values());
        model.addAttribute("athleteTypes", app.hybrx.model.AthleteType.values());
        model.addAttribute("bmi", body.bmi(profile));
        model.addAttribute("bodyFat", body.bodyFatPercent(profile));
        model.addAttribute("bodyFatMargin", BodyComposition.BODY_FAT_ERROR_POINTS);
        model.addAttribute("missingForBodyFat", body.missingForBodyFat(profile));
    }

    /**
     * The athlete's own row, from the snapshot the layout already loaded.
     *
     * <p>Every render path here wanted it, and each was fetching it again: three reads of the same
     * row to draw one page. Safe on the failure paths too, because a rejected form and a rejected
     * password change write nothing, and a successful save redirects - so nothing renders a value
     * this snapshot could be older than.
     */
    private AthleteProfile profileOf(CurrentUser user) {
        return athlete.profile().orElseGet(() -> userService.getProfile(user.id()));
    }

    /**
     * Whether there is a picture to draw, rather than the picture itself.
     *
     * <p>An EXISTS, not a fetch: the page needs to choose between an image and an initial, and
     * pulling fifteen kilobytes of JPEG through the model to answer a yes-or-no question would be
     * the wrong way round. The bytes are served by their own route when the browser asks for them.
     *
     * <p>Only on this page. The picture could sit in the top bar of every page too, and it would
     * cost one more query on every render to know whether to draw it - which is exactly the kind of
     * per-page read that made this application feel slow. It belongs here first.
     */
    private void addPhoto(Model model, CurrentUser user) {
        model.addAttribute("hasPhoto", photos.hasPhoto(user.id()));
    }

    @GetMapping("/profile")
    public String profilePage(Model model) {
        CurrentUser user = currentUserProvider.get();
        AthleteProfile profile = profileOf(user);

        model.addAttribute("profile", profile);
        model.addAttribute("form", ProfileForm.from(profile));
        model.addAttribute("passwordForm", new ChangePasswordForm());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        addBiometrics(model, profile);
        addPhoto(model, user);
        return "user/profile";
    }

    @PostMapping("/profile")
    public String updateProfile(
            @Valid @ModelAttribute("form") ProfileForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        if (bindingResult.hasErrors()) {
            model.addAttribute("profile", profileOf(user));
            addBiometrics(model, profileOf(user));
            addPhoto(model, user);
            model.addAttribute("passwordForm", new ChangePasswordForm());
            model.addAttribute("passwordMinLength", passwordPolicy.minLength());
            return "user/profile";
        }

        userService.updateProfile(user.id(), form);

        // Apply the language right away rather than only at the next login, otherwise saving the
        // form would appear to have done nothing.
        localeResolver.setLocale(request, response, userService.getPreferredLanguage(user.id()).toLocale());

        // The setup, if it is still open, rather than back to the page they just filled in. Asked
        // for by Davide: "completata la fase di onboarding dopo aver salvato il profilo deve
        // automaticamente portare alla sezione obiettivi e poi alla pianificazione settimanale".
        // From here the wizard's own order carries them on - goals, then the week.
        //
        // Only while it is open. An athlete who has been using the application for months and comes
        // here to correct their weight is not starting anything, and dropping them into a wizard for
        // it would be the application deciding it knows better.
        if (onboarding.isOpen(user.id())) {
            return "redirect:/welcome/"
                    + onboarding.nextAfter(user.id(), OnboardingStep.SPORTS).id();
        }
        redirectAttributes.addFlashAttribute("successKey", "profile.saved");
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(
            @Valid @ModelAttribute("passwordForm") ChangePasswordForm passwordForm,
            BindingResult bindingResult,
            Model model,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        String errorKey = validatePasswordChange(passwordForm, bindingResult);
        if (errorKey != null) {
            return renderWithPasswordError(model, user, errorKey);
        }

        if (!passwordAttempts.allow(user.id())) {
            return renderWithPasswordError(model, user, "password.tooManyAttempts");
        }
        boolean changed = userService.changePassword(
                user.id(), passwordForm.getCurrentPassword(), passwordForm.getNewPassword());
        if (!changed) {
            return renderWithPasswordError(model, user, "password.current.invalid");
        }

        // Whoever the athlete was shutting out keeps no session either (S-024).
        sessionTerminator.endOtherSessions(request);
        redirectAttributes.addFlashAttribute("successKey", "password.changed");
        return "redirect:/profile";
    }

    /**
     * Erases everything the athlete has recorded, and keeps the account.
     *
     * <p>The password is re-entered here rather than trusted from the session, exactly as for
     * deleting the account: this is irreversible and there is no copy.
     *
     * <p>A redirect on success, not a rendered page. Half of what this page draws comes from the
     * data that has just gone, and the honest way to show that is to fetch it again.
     */
    @PostMapping("/profile/reset")
    public String resetData(
            @RequestParam String password,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        boolean allowed = passwordAttempts.allow(user.id());
        if (!allowed || !gdpr.resetRecordedData(user.id(), password)) {
            AthleteProfile profile = profileOf(user);
            model.addAttribute("profile", profile);
            addBiometrics(model, profile);
            model.addAttribute("form", ProfileForm.from(profile));
            model.addAttribute("passwordForm", new ChangePasswordForm());
            model.addAttribute("passwordMinLength", passwordPolicy.minLength());
            addPhoto(model, user);
            model.addAttribute("resetErrorKey", allowed ? "reset.wrongPassword" : "password.tooManyAttempts");
            return "user/profile";
        }

        redirectAttributes.addFlashAttribute("successKey", "reset.done");
        return "redirect:/profile#reset";
    }

    /** @return the message key of the first problem found, or {@code null} when the form is fine */
    private String validatePasswordChange(ChangePasswordForm form, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return "password.form.invalid";
        }
        if (!form.isNewPasswordConfirmed()) {
            return "registration.failed.password-mismatch";
        }
        PasswordPolicy.ValidationResult check = passwordPolicy.validate(form.getNewPassword());
        return check.valid() ? null : check.messageKey();
    }

    private String renderWithPasswordError(Model model, CurrentUser user, String errorKey) {
        AthleteProfile profile = profileOf(user);
        model.addAttribute("profile", profile);
        addBiometrics(model, profile);
        model.addAttribute("form", ProfileForm.from(profile));
        model.addAttribute("passwordErrorKey", errorKey);
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        addPhoto(model, user);
        return "user/profile";
    }
}
