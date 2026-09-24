package app.hybrx.controller;



import app.hybrx.dto.RegistrationForm;
import app.hybrx.dto.RegistrationResult;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.RegistrationService;
import app.hybrx.util.ClientIpResolver;
import app.hybrx.util.RateLimiter;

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
import org.springframework.web.bind.annotation.RequestMapping;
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

    /**
     * The sign-in page, saying that too many attempts have been made.
     *
     * <p>Only reached by a forward from {@link app.hybrx.security.LoginThrottleFilter}, which is why
     * it is mapped for every method rather than for GET: the request being forwarded is the POST that
     * was refused, and a dispatcher forward keeps the method.
     *
     * <p>The flag is a model attribute rather than a query parameter on purpose. A parameter would
     * survive a bookmark and a reload, and show somebody a warning about a minute that passed long
     * ago.
     */
    @RequestMapping("/login/throttled")
    public String throttledLoginPage(Model model) {
        model.addAttribute("throttled", true);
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

        // Rate limit per network (spec §7.9) — checked before any database work so that a flood of
        // signups cannot be used to probe the system or fill the table. Per network and not per
        // address: an IPv6 subscriber has a whole /64, and counted per address every request was a
        // fresh bucket (scan round 3, GDPR-2).
        String network = ClientIpResolver.networkOf(clientIpResolver.resolve(request));
        if (!rateLimiter.tryConsume("register:net:" + network, registrationsPerHour, Duration.ofHours(1))) {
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
        //
        // E, finche' Hybrx e' una beta chiusa, non potrebbe comunque: l'account nasce PENDING e
        // qualcuno lo attiva a mano. Il messaggio lo dice, perche' l'alternativa e' un beta tester
        // che si registra, prova ad accedere e crede di aver sbagliato la password.
        redirectAttributes.addFlashAttribute("successKey", "registration.pending");
        return "redirect:/login";
    }
}
