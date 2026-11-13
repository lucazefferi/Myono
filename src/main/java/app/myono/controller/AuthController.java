package app.myono.controller;



import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.model.Accent;
import app.myono.security.PasswordPolicy;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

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
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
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
    private final long refusalsPerHour;

    public AuthController(
            RegistrationService registrationService,
            PasswordPolicy passwordPolicy,
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.registration-per-hour-per-ip:3}") long registrationsPerHour,
            @Value("${app.ratelimit.registration-refusals-per-hour-per-ip:20}") long refusalsPerHour) {
        this.registrationService = registrationService;
        this.passwordPolicy = passwordPolicy;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.registrationsPerHour = registrationsPerHour;
        this.refusalsPerHour = refusalsPerHour;
    }

    /**
     * The sign-in page. After a refused sign-in the address comes back in its field and the tick in
     * «Mantieni l'accesso», from the flash {@code FailedLoginHandler} leaves (taglio 10, D2), which Spring puts
     * in the model before this runs.
     */
    @GetMapping("/login")
    public String loginPage(HttpServletRequest request, Model model) {
        chooseTheNotice(request, model);
        // Sempre magenta e ciano, come la vetrina (Luca, 09/11: «Anche questa pagina deve avere colore vincolato magenta
        // ciano»): la porta d'ingresso e' del marchio, non della tavolozza che il browser ricorda dall'ultima volta
        // (ThemeAdvice.currentAccent, che qui e' scritta sopra: il gestore viene dopo i @ModelAttribute).
        model.addAttribute("accent", Accent.DEFAULT.id());
        return "auth/login";
    }

    /**
     * The one notice the sign-in page shows above its fields, chosen here (taglio 10, mock 50): too many
     * attempts, the session gone, a suspended account, one waiting to be activated, the wrong credentials, an
     * account deleted, a registration just done - in this order, the first that applies. The page used to test
     * each parameter by itself, and {@code ?error&expired} showed two. Whether it is an alert (something to do
     * now) or a notice (something to know) goes with it: never the notice that fades, which is for «salvato».
     */
    static void chooseTheNotice(HttpServletRequest request, Model model) {
        java.util.Map<String, String[]> asked = request.getParameterMap();
        String key = null;
        boolean alert = false;
        if (Boolean.TRUE.equals(model.getAttribute("throttled"))) {
            key = "login.throttled";
            alert = true;
        } else if (asked.containsKey("expired")) {
            key = "login.expired";
            alert = true;
        } else if (asked.containsKey("suspended")) {
            key = "login.suspended";
        } else if (asked.containsKey("pending")) {
            key = "login.pending";
        } else if (asked.containsKey("error")) {
            key = "login.error";
            alert = true;
        } else if (asked.containsKey("deleted")) {
            key = "login.accountDeleted";
        } else if (model.getAttribute("successKey") instanceof String done) {
            key = done;
        }
        model.addAttribute("signInNotice", key);
        model.addAttribute("signInNoticeIsAlert", alert);
    }

    /**
     * The sign-in page, saying that too many attempts have been made.
     *
     * <p>Only reached by a forward from {@link app.myono.security.LoginThrottleFilter}, which is why
     * it is mapped for every method rather than for GET: the request being forwarded is the POST that
     * was refused, and a dispatcher forward keeps the method.
     *
     * <p>The flag is a model attribute rather than a query parameter on purpose. A parameter would
     * survive a bookmark and a reload, and show somebody a warning about a minute that passed long
     * ago.
     */
    // Due gestori, non uno che accetta tutto (13/11, SpotBugs SPRING_CSRF_UNRESTRICTED_REQUEST_MAPPING): GET e HEAD per
    // chi la apre, POST per l'accesso rifiutato dal limite, che LoginThrottleFilter inoltra qui. Nessun altro metodo.
    @RequestMapping(value = "/login/throttled", method = {RequestMethod.GET, RequestMethod.HEAD})
    public String throttledLoginPage(@RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "remember-me", required = false) String remember, HttpServletRequest request,
            Model model) {
        return throttled(username, remember, request, model);
    }

    /** The refused sign-in, forwarded here as the POST it was. */
    @PostMapping("/login/throttled")
    public String throttledLoginForward(@RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "remember-me", required = false) String remember, HttpServletRequest request,
            Model model) {
        return throttled(username, remember, request, model);
    }

    private String throttled(String username, String remember, HttpServletRequest request, Model model) {
        model.addAttribute("throttled", true);
        chooseTheNotice(request, model);
        // The forward is the refused POST itself, so what was typed is still in it: the address goes back
        // into its field, cut where the field stops, and never anything from the password (D2). Only from the
        // forward: the page opens with a GET too, and /login/throttled?username=… opened by hand - a link anybody
        // can prepare - showed «Troppi tentativi» with an address already written (verifica del server, F5).
        if (request.getDispatcherType() == jakarta.servlet.DispatcherType.FORWARD) {
            model.addAttribute("signInEmail", app.myono.dto.TextLimits.clip(username, app.myono.dto.TextLimits.EMAIL));
            model.addAttribute("signInRemember", remember != null);
        }
        return "auth/login";
    }

    /**
     * The registration page.
     *
     * <p>{@code ?scaduta}: a submission refused for its token - the page left open too long, or a release in
     * the middle - comes back here with what was typed ({@code StaleVisit}, taglio 10, D1): the name, the address,
     * the date and the colour, never the passwords and never the consents. The date is read from text a
     * request can write by hand, so what is not a date is an empty field, not an error page.
     */
    @GetMapping("/register")
    public String registerPage(HttpServletRequest request, Model model) {
        RegistrationForm form = new RegistrationForm();
        if (model.getAttribute(app.myono.config.StaleVisit.KEPT) instanceof java.util.Map<?, ?> kept) {
            form.setDisplayName((String) kept.get("displayName"));
            form.setEmail((String) kept.get("email"));
            form.setPreferredAccent((String) kept.get("preferredAccent"));
            try {
                form.setBirthDate(kept.get("birthDate") == null ? null
                        : java.time.LocalDate.parse((String) kept.get("birthDate")));
            } catch (java.time.format.DateTimeParseException notADate) {
                form.setBirthDate(null);
            }
        }
        // The parameter has no value (?scaduta), so it is asked whether it is there, not what it says.
        if (request.getParameterMap().containsKey("scaduta")) {
            model.addAttribute("errorKey", "register.expired");
        }
        model.addAttribute("form", form);
        addFormLimits(model);
        return "auth/register";
    }

    /** What the form's fields say before they are sent: the password's length, the newest birth date (D14). */
    private void addFormLimits(Model model) {
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        model.addAttribute("latestBirthDate", registrationService.latestBirthDate());
    }

    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute("form") RegistrationForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            Model model,
            RedirectAttributes redirectAttributes) {

        addFormLimits(model);
        String network = ClientIpResolver.networkOf(clientIpResolver.resolve(request));

        // A form that cannot become an account is refused before the network's hour is spent (taglio 10,
        // D4, 27/09): three typing mistakes - the passwords that differ, a date under sixteen, a password the
        // policy refuses, a consent left unticked - closed the registration for a whole family's network for an
        // hour, the right form included. None of these touches the database, computes a hash or says anything
        // about an address, so there is nothing for the bucket to protect. They have a ceiling of their own,
        // wider: a person gets it wrong three times, not twenty, and a «too young» writes a SECURITY line - only
        // once the bucket has let it through, so the log has the ceiling too (verifica del server, F1).
        String refused = bindingResult.hasErrors() ? "" : registrationService.refusal(form);
        if (refused != null) {
            if (!rateLimiter.tryConsume("register:refused:" + network, refusalsPerHour, Duration.ofHours(1))) {
                model.addAttribute("errorKey", "registration.failed.rate-limited");
            } else if (!refused.isEmpty()) {
                registrationService.recordRefusal(refused);
                model.addAttribute("errorKey", refused);
            }
            return "auth/register";
        }

        // Rate limit per network (spec §7.9) — counted on the forms that go to the database, and checked
        // before any database work so that a flood of signups cannot be used to probe the system or fill
        // the table. Per network and not per address: an IPv6 subscriber has a whole /64, and counted per
        // address every request was a fresh bucket (scan round 3, GDPR-2).
        if (!rateLimiter.tryConsume("register:net:" + network, registrationsPerHour, Duration.ofHours(1))) {
            model.addAttribute("errorKey", "registration.failed.rate-limited");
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
