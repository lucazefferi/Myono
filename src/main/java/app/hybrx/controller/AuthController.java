package app.hybrx.controller;



import app.hybrx.dto.BetaRequestForm;
import app.hybrx.dto.RegistrationForm;
import app.hybrx.dto.RegistrationResult;
import app.hybrx.model.HeardAbout;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.BetaAccessService;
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
    private final BetaAccessService beta;
    private final PasswordPolicy passwordPolicy;
    private final RateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;
    private final long registrationsPerHour;
    private final long betaRequestsPerHour;

    public AuthController(
            RegistrationService registrationService,
            BetaAccessService beta,
            PasswordPolicy passwordPolicy,
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.registration-per-hour-per-ip:3}") long registrationsPerHour,
            @Value("${app.ratelimit.beta-requests-per-hour-per-ip:5}") long betaRequestsPerHour) {
        this.registrationService = registrationService;
        this.beta = beta;
        this.passwordPolicy = passwordPolicy;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.registrationsPerHour = registrationsPerHour;
        this.betaRequestsPerHour = betaRequestsPerHour;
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
        model.addAttribute("betaForm", new BetaRequestForm());
        model.addAttribute("heardAboutChoices", HeardAbout.values());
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
        model.addAttribute("heardAboutChoices", HeardAbout.values());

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
            // Rifiutata perche' l'indirizzo non e' fra i beta tester: la pagina torna con il modulo
            // per chiedere l'accesso gia' aperto e l'indirizzo gia' scritto dentro, che e' l'unica
            // cosa da riportare avanti. La password no: quello che si e' scritto in un campo
            // password non viene ridisegnato in una pagina, nemmeno per comodita'.
            if ("registration.failed.notInBeta".equals(result.messageKey())) {
                BetaRequestForm asking = new BetaRequestForm();
                asking.setEmail(form.getEmail());
                asking.setName(form.getDisplayName());
                model.addAttribute("betaForm", asking);
                model.addAttribute("askForAccess", true);
            } else {
                model.addAttribute("betaForm", new BetaRequestForm());
            }
            return "auth/register";
        }

        // The user is intentionally not logged in automatically: they land on the login page and
        // authenticate once, which also confirms the password they just chose actually works.
        redirectAttributes.addFlashAttribute("successKey", "registration.success");
        return "redirect:/login";
    }

    /**
     * Somebody asking to be let into the closed beta.
     *
     * <p>Answers the same thing every time — received, we will write to you — whatever was already
     * known about the address. A form that said "you have already asked" or "you were turned down"
     * would be a way to ask the application which addresses it knows, one guess at a time.
     *
     * <p>Rate limited per IP like the registration beside it, and refused outright when the field a
     * person cannot see comes back filled. Both are bounded before any database work, so a flood
     * cannot be used to fill the table or to measure how long a lookup takes.
     *
     * <p>Redirect after post, so a reload does not send the request again.
     */
    @PostMapping("/register/request-access")
    public String requestAccess(
            @Valid @ModelAttribute("betaForm") BetaRequestForm betaForm,
            BindingResult bindingResult,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {

        String ip = clientIpResolver.resolve(request);
        if (!rateLimiter.tryConsume("beta:ip:" + ip, betaRequestsPerHour, Duration.ofHours(1))) {
            return answerTheSameWay(redirectAttributes);
        }
        if (bindingResult.hasErrors() || betaForm.looksAutomated()) {
            // Un modulo compilato male e un modulo compilato da uno script escono di qui allo stesso
            // modo di uno buono: chi sta provando non impara niente, e chi ha sbagliato un carattere
            // riceve comunque una risposta - poi non gli rispondiamo, che e' meno grave che dirgli
            // che non ci interessa.
            return answerTheSameWay(redirectAttributes);
        }

        beta.request(betaForm.getEmail(), betaForm.getName(),
                HeardAbout.fromIdOrUnspecified(betaForm.getHeardAbout()), betaForm.getNote());
        return answerTheSameWay(redirectAttributes);
    }

    /** One answer for every outcome, which is the point. */
    private String answerTheSameWay(RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("successKey", "beta.request.received");
        return "redirect:/register";
    }
}
