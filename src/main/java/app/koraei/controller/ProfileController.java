package app.koraei.controller;



import app.koraei.dto.AthleteProfile;
import app.koraei.dto.ChangePasswordForm;
import app.koraei.dto.ProfileForm;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.security.PasswordPolicy;
import app.koraei.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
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

    public ProfileController(
            UserService userService,
            CurrentUserProvider currentUserProvider,
            PasswordPolicy passwordPolicy,
            LocaleResolver localeResolver,
            CurrentAthlete athlete) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
        this.passwordPolicy = passwordPolicy;
        this.localeResolver = localeResolver;
        this.athlete = athlete;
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

    @GetMapping("/profile")
    public String profilePage(Model model) {
        CurrentUser user = currentUserProvider.get();
        AthleteProfile profile = profileOf(user);

        model.addAttribute("profile", profile);
        model.addAttribute("form", ProfileForm.from(profile, userService.getDisciplines(user.id())));
        model.addAttribute("passwordForm", new ChangePasswordForm());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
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
            model.addAttribute("passwordForm", new ChangePasswordForm());
            model.addAttribute("passwordMinLength", passwordPolicy.minLength());
            return "user/profile";
        }

        userService.updateProfile(user.id(), form);

        // Apply the language right away rather than only at the next login, otherwise saving the
        // form would appear to have done nothing.
        localeResolver.setLocale(request, response, userService.getPreferredLanguage(user.id()).toLocale());

        redirectAttributes.addFlashAttribute("successKey", "profile.saved");
        return "redirect:/profile";
    }

    @PostMapping("/profile/password")
    public String changePassword(
            @Valid @ModelAttribute("passwordForm") ChangePasswordForm passwordForm,
            BindingResult bindingResult,
            Model model,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        String errorKey = validatePasswordChange(passwordForm, bindingResult);
        if (errorKey != null) {
            return renderWithPasswordError(model, user, errorKey);
        }

        boolean changed = userService.changePassword(
                user.id(), passwordForm.getCurrentPassword(), passwordForm.getNewPassword());
        if (!changed) {
            return renderWithPasswordError(model, user, "password.current.invalid");
        }

        redirectAttributes.addFlashAttribute("successKey", "password.changed");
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

    private String renderWithPasswordError(Model model, CurrentUser user, String errorKey) {
        AthleteProfile profile = profileOf(user);
        model.addAttribute("profile", profile);
        model.addAttribute("form", ProfileForm.from(profile, userService.getDisciplines(user.id())));
        model.addAttribute("passwordErrorKey", errorKey);
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        return "user/profile";
    }
}
