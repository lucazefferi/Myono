package app.koraei.auth.web;

import app.koraei.auth.dto.RegistrationForm;
import app.koraei.auth.dto.RegistrationResult;
import app.koraei.auth.service.PasswordPolicy;
import app.koraei.auth.service.RegistrationService;
import app.koraei.common.ratelimit.RateLimiter;
import app.koraei.common.web.ClientIpResolver;

import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


/**
 * Login and registration pages (RF-01, RF-02).
 *
 * <p>A thin adapter, as all MVC controllers here are (spec §4.6): bind the form, call the service,
 * pick a view. Keeping business logic out of controllers is what will make extracting a separate
 * frontend later a refactor rather than a rewrite.
 *
 * <p>The actual login POST is handled by Spring Security's filter chain, not by a method here.
 */
@Controller
public class AuthController {

    private final RegistrationService registrationService;
    private final PasswordPolicy passwordPolicy;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final long registrationsPerHour;

    public AuthController(
            RegistrationService registrationService,
            PasswordPolicy passwordPolicy,
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.registration-per-hour-per-ip:3}") long registrationsPerHour) {
        this.registrationService = registrationService;
        this.passwordPolicy = passwordPolicy;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.registrationsPerHour = registrationsPerHour;
    }

    @GetMapping("/login")
    public String loginPage() {
        return "auth/login";
    }

    @GetMapping("/register")
    public String registerPage(Model model) {
        model.addAttribute("form", new RegistrationForm());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute("form") RegistrationForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {

        model.addAttribute("passwordMinLength", passwordPolicy.minLength());

        // Rate limit per IP (spec §7.9) — checked before any database work so that a flood of
        // signups cannot be used to probe the system or fill the table.
        String ip = clientIpResolver.resolve(request);
        if (!rateLimiter.tryConsume("register:ip:" + ip, registrationsPerHour, Duration.ofHours(1))) {
            model.addAttribute("errorKey", "registration.failed.rate-limited");
            return "auth/register";
        }

        if (bindingResult.hasErrors()) {
            return "auth/register";
        }

        RegistrationResult result = registrationService.register(form);
        if (!result.success()) {
            model.addAttribute("errorKey", result.messageKey());
            return "auth/register";
        }

        // The user is intentionally not logged in automatically: they land on the login page and
        // authenticate once, which also confirms the password they just chose actually works.
        redirectAttributes.addFlashAttribute("successKey", "registration.success");
        return "redirect:/login";
    }
}
