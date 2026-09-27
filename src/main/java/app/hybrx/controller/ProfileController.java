package app.hybrx.controller;



import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.ChangePasswordForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.dto.ProfileNumbers;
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
import jakarta.validation.Validator;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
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
    /** The scales of {@link ProfileForm}, asked of the numbers after their shape was read (D2). */
    private final Validator validator;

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
            SessionTerminator sessionTerminator,
            Validator validator) {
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
        this.validator = validator;
    }

    /**
     * The five numbers with a decimal part are not bound: the converter registered for every form reads
     * «+62», «٦٢» and «6.25e1», which the field stops, and «abc» became a conversion error with a
     * sentence of Spring's. The handler reads them as typed, shape first ({@link ProfileNumbers}, D2).
     */
    @InitBinder("form")
    void numbersAsTyped(WebDataBinder binder) {
        binder.setDisallowedFields(ProfileNumbers.FIELDS.toArray(String[]::new));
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
     * <p>The page is drawn by the GET alone since every POST here redirects (taglio 9, D3): one read of
     * the row, shared with the layout, and nothing rendered after a write that the snapshot could be
     * older than.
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

    /**
     * The page. A refused save comes back with the form as it was sent, its errors and the numbers as
     * typed (flash, taglio 9, D3); otherwise the form is the stored profile, the numbers written as they
     * are read («62,5»).
     */
    @GetMapping("/profile")
    public String profilePage(Model model, Locale locale) {
        CurrentUser user = currentUserProvider.get();
        AthleteProfile profile = profileOf(user);

        model.addAttribute("profile", profile);
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", ProfileForm.from(profile));
        }
        if (!model.containsAttribute("profileTyped")) {
            model.addAttribute("profileTyped", ProfileNumbers.forInput(ProfileForm.from(profile), locale));
        }
        model.addAttribute("passwordForm", new ChangePasswordForm());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        addBiometrics(model, profile);
        addPhoto(model, user);
        return "user/profile";
    }

    /**
     * Saves the profile.
     *
     * <p><b>A refusal comes back as typed, and in view</b> (taglio 9, D2 and D3, 27/09). It used to render
     * the page from the POST: the sentence 1.093 points above the screen, the address left on a POST route,
     * and a number typed with the comma - «62,5», which the number field turned into 625 - refused with
     * «Inserisci un peso tra 25 e 400 kg», the wrong reason. Now the numbers are read as typed, shape first
     * ({@link ProfileNumbers}), then their scale; a refusal redirects with the form, its errors and the
     * numbers in the flash, to the section of the first error, where the sentence carries
     * {@code data-arrive-here}. Nothing is written.
     */
    @PostMapping("/profile")
    public String updateProfile(
            @Valid @ModelAttribute("form") ProfileForm form,
            BindingResult bindingResult,
            @RequestParam Map<String, String> typed,
            HttpServletRequest request,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();
        readTheNumbers(form, typed, bindingResult);

        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("form", form);
            redirectAttributes.addFlashAttribute(BindingResult.MODEL_KEY_PREFIX + "form", bindingResult);
            redirectAttributes.addFlashAttribute("profileTyped",
                    ProfileNumbers.forTheFlash(typed, ProfileNumbers.FIELDS));
            return "redirect:/profile#" + sectionOf(bindingResult.getFieldErrors().get(0).getField());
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

    /**
     * The five numbers as typed: the shape first, then the scale of {@link ProfileForm}. An unreadable
     * one is an error with the typed text as its rejected value; a readable one is written on the form.
     */
    private void readTheNumbers(ProfileForm form, Map<String, String> typed, BindingResult errors) {
        for (String field : ProfileNumbers.FIELDS) {
            String text = typed.get(field);
            if (ProfileNumbers.unreadable(field, text)) {
                errors.addError(new FieldError("form", field, text, true,
                        new String[] {ProfileNumbers.UNREADABLE}, null, ProfileNumbers.UNREADABLE));
                continue;
            }
            ProfileNumbers.apply(form, field, ProfileNumbers.parse(field, text));
            for (var violation : validator.validateProperty(form, field)) {
                String key = violation.getMessageTemplate().replaceAll("^\\{|\\}$", "");
                // The typed text as the rejected value, marked as a binding failure so the page shows
                // it as it is and does not try to format a String as the field's BigDecimal.
                errors.addError(new FieldError("form", field, text, true, new String[] {key}, null, key));
            }
        }
    }

    /** The anchor of the part of the page a field is in, for a refusal to land next to its sentence. */
    private static String sectionOf(String field) {
        return switch (field) {
            case "displayName" -> "identity";
            case "maxHr", "waistCm", "neckCm", "hipCm", "preferredLanguage" -> "biometrics-optional";
            default -> "biometrics-required";
        };
    }

    /**
     * Changes the password. A refusal redirects to the card with the sentence in view (taglio 9, D3):
     * it rendered the page from the POST, the sentence 2.540 points from the top, and a reload read «Non
     * trovato». The passwords are never in the flash: only the sentence's key (critica al piano, E9).
     */
    @PostMapping("/profile/password")
    public String changePassword(
            @Valid @ModelAttribute("passwordForm") ChangePasswordForm passwordForm,
            BindingResult bindingResult,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        String errorKey = validatePasswordChange(passwordForm, bindingResult);
        if (errorKey == null && !passwordAttempts.allow(user.id())) {
            errorKey = "password.tooManyAttempts";
        }
        if (errorKey == null && !userService.changePassword(
                user.id(), passwordForm.getCurrentPassword(), passwordForm.getNewPassword())) {
            errorKey = "password.current.invalid";
        }
        if (errorKey != null) {
            redirectAttributes.addFlashAttribute("passwordErrorKey", errorKey);
            return "redirect:/profile#password";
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
     * <p>A redirect either way (taglio 9, D3, 27/09). A refusal rendered the page from the POST with its
     * sentence inside a closed fold at the bottom of a page that stood at the top: the refusal of an
     * irreversible action could not be seen at all, and whoever tried again spent the five attempts of
     * the minute. Now it goes back to the card with the fold open and the sentence in view. And success
     * lands at the top, without the anchor that took it to the bottom of the page while «I tuoi dati
     * sono stati azzerati» stood at the top: half of what the page draws has just gone, and the honest
     * way to show it is the page again, from the sentence that says so.
     */
    @PostMapping("/profile/reset")
    public String resetData(
            @RequestParam String password,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        boolean allowed = passwordAttempts.allow(user.id());
        if (!allowed || !gdpr.resetRecordedData(user.id(), password)) {
            redirectAttributes.addFlashAttribute("resetErrorKey",
                    allowed ? "reset.wrongPassword" : "password.tooManyAttempts");
            return "redirect:/profile#reset";
        }

        redirectAttributes.addFlashAttribute("successKey", "reset.done");
        return "redirect:/profile";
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
}
