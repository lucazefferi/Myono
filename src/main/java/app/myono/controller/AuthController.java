package app.myono.controller;



import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.model.Accent;
import app.myono.model.SignupPhone;
import app.myono.model.SignupSport;
import app.myono.security.PasswordPolicy;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

import java.io.IOException;
import java.time.Duration;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;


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
    private final app.myono.security.Turnstile turnstile;
    private final app.myono.security.CurrentUserProvider currentUserProvider;
    private final app.myono.security.SignInCheck signInCheck;
    private final app.myono.security.SignInAtSignUp signInAtSignUp;

    /**
     * Chi è già entrato e apre l'accesso o la registrazione va alla Home (21/11, Luca: *«riesca a raggiungere register anche
     * quando sono loggato»*). Non era un buco - le due pagine sono pubbliche, e da lì si creava al più un secondo account o si
     * entrava con un altro - ma una porta d'ingresso per chi è già dentro. Chi è dentro lo dice {@code CurrentUserProvider},
     * come per la pagina iniziale ({@code LandingController}): una domanda, una risposta. Solo le due pagine: un invio che
     * arriva da collegato (un doppio tocco su «Accedi», una scheda rimasta aperta) fa quello che faceva, perché rimandarlo
     * alla Home a metà confonderebbe.
     */
    static final String ALREADY_IN = "redirect:/dashboard";

    public AuthController(
            RegistrationService registrationService,
            PasswordPolicy passwordPolicy,
            RateLimiter rateLimiter,
            ClientIpResolver clientIpResolver,
            @Value("${app.ratelimit.registration-per-hour-per-ip:3}") long registrationsPerHour,
            @Value("${app.ratelimit.registration-refusals-per-hour-per-ip:20}") long refusalsPerHour,
            app.myono.security.Turnstile turnstile,
            app.myono.security.CurrentUserProvider currentUserProvider,
            app.myono.security.SignInCheck signInCheck,
            app.myono.security.SignInAtSignUp signInAtSignUp) {
        this.registrationService = registrationService;
        this.passwordPolicy = passwordPolicy;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
        this.registrationsPerHour = registrationsPerHour;
        this.refusalsPerHour = refusalsPerHour;
        this.turnstile = turnstile;
        this.currentUserProvider = currentUserProvider;
        this.signInCheck = signInCheck;
        this.signInAtSignUp = signInAtSignUp;
    }

    /**
     * The sign-in page. A refused sign-in is drawn by {@link #signInAgain}, from the refused request: the address in its
     * field and the tick in «Mantieni l'accesso» (taglio 10, D2).
     */
    @GetMapping("/login")
    public String loginPage(HttpServletRequest request, Model model) {
        if (currentUserProvider.find().isPresent()) {
            return ALREADY_IN;
        }
        chooseTheNotice(request, model);
        showTheCheckIfAsked(request, model);
        // Sempre magenta e ciano, come la vetrina (Luca, 09/11: «Anche questa pagina deve avere colore vincolato magenta
        // ciano»): la porta d'ingresso e' del marchio, non della tavolozza che il browser ricorda dall'ultima volta
        // (ThemeAdvice.currentAccent, che qui e' scritta sopra: il gestore viene dopo i @ModelAttribute).
        model.addAttribute("accent", Accent.DEFAULT.id());
        return "auth/login";
    }

    /**
     * The one notice the sign-in page shows above its fields, chosen here (taglio 10, mock 50): too many
     * attempts, a refused sign-in (the server too busy, a suspended account, one waiting to be activated, the wrong
     * credentials), the session gone, an account deleted, a registration just done - in this order, the first that
     * applies. The page used to test each parameter by itself, and {@code ?error&expired} showed two. Whether it is an
     * alert (something to do now) or a notice (something to know) goes with it: never the notice that fades, which is
     * for «salvato».
     *
     * <p>The refusal comes in a request attribute, from the forward of {@code FailedLoginHandler} or of
     * {@code LoginThrottleFilter}, and not in the address (14/11): {@code ?error} and its companions were the redirect of
     * a flash kept in a session, and no request of a stranger opens one any more.
     */
    static void chooseTheNotice(HttpServletRequest request, Model model) {
        java.util.Map<String, String[]> asked = request.getParameterMap();
        String key = null;
        boolean alert = false;
        if (Boolean.TRUE.equals(model.getAttribute("throttled"))) {
            // Un minuto, o il quarto d'ora della rete (SignInCheck): lo dice il filtro che ha rifiutato.
            key = request.getAttribute(app.myono.security.LoginThrottleFilter.THROTTLED_NOTICE) instanceof String told
                    ? told : "login.throttled";
            alert = true;
        } else if (request.getAttribute(app.myono.security.FailedLoginHandler.NOTICE) instanceof String refused) {
            key = refused;
            alert = ALERTS.contains(refused);
        } else if (asked.containsKey("expired")) {
            key = "login.expired";
            alert = true;
        } else if (asked.containsKey("deleted")) {
            key = "login.accountDeleted";
        } else if (asked.containsKey("registered")) {
            key = "registration.pending";
        }
        model.addAttribute("signInNotice", key);
        model.addAttribute("signInNoticeIsAlert", alert);
    }

    /** The refusals that ask for something now: type again, wait a few seconds. Pending and suspended are to know. */
    private static final java.util.Set<String> ALERTS = java.util.Set.of(
            "login.error", "login.failed.check", app.myono.exception.ServerBusyException.SENTENCE);

    /**
     * Il widget di Cloudflare sulla pagina d'accesso, solo quando il prossimo invio lo deve portare: la rete ha speso i
     * dieci accessi liberi del quarto d'ora ({@code SignInCheck}, 21/11). Chi entra come sempre non lo vede mai.
     */
    private void showTheCheckIfAsked(HttpServletRequest request, Model model) {
        String network = ClientIpResolver.networkOf(clientIpResolver.resolve(request));
        model.addAttribute("turnstileSiteKey", signInCheck.siteKeyFor(network));
    }

    /**
     * The sign-in page, saying that too many attempts have been made.
     *
     * <p>Reached by a forward from {@link app.myono.security.LoginThrottleFilter}, which keeps the method: the request
     * forwarded is the POST that was refused, and it lands on {@link #throttledLoginForward}. This one answers GET and
     * HEAD, for the page opened by hand. Two handlers rather than one for every method (13/11, SpotBugs): one that
     * reads, one that takes the refused POST.
     *
     * <p>The flag is a model attribute rather than a query parameter on purpose. A parameter would
     * survive a bookmark and a reload, and show somebody a warning about a minute that passed long
     * ago.
     */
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

    /**
     * The sign-in page after a sign-in that did not pass - the wrong credentials, an account waiting or suspended, the
     * password slot busy - drawn from the refused POST itself, forwarded here by {@code FailedLoginHandler} or by
     * {@code LoginThrottleFilter} with the sentence in a request attribute (14/11). No redirect and no flash, so no
     * session: until 14/11 each wrong password of a stranger kept half an hour of memory for the address to come back.
     * Opened by hand it is the plain sign-in page.
     */
    @PostMapping(app.myono.security.FailedLoginHandler.REFUSED_VIEW)
    public String signInAgain(@RequestParam(name = "username", required = false) String username,
            @RequestParam(name = "remember-me", required = false) String remember, HttpServletRequest request,
            Model model) {
        return drawnAgain(username, remember, request, model);
    }

    private String throttled(String username, String remember, HttpServletRequest request, Model model) {
        model.addAttribute("throttled", true);
        return drawnAgain(username, remember, request, model);
    }

    private String drawnAgain(String username, String remember, HttpServletRequest request, Model model) {
        chooseTheNotice(request, model);
        showTheCheckIfAsked(request, model);
        // The forward is the refused POST itself, so what was typed is still in it: the address goes back
        // into its field, cut where the field stops, and never anything from the password (D2). Only from the
        // forward: the page opens with a GET too, and /login/throttled?username=… opened by hand - a link anybody
        // can prepare - showed «Troppi tentativi» with an address already written (verifica del server, F5).
        if (request.getDispatcherType() == jakarta.servlet.DispatcherType.FORWARD) {
            model.addAttribute("signInEmail", app.myono.dto.TextLimits.clip(username, app.myono.dto.TextLimits.EMAIL));
            model.addAttribute("signInRemember", remember != null);
        }
        // I colori della porta d'ingresso, come loginPage: il rifiuto è la stessa pagina.
        model.addAttribute("accent", Accent.DEFAULT.id());
        return "auth/login";
    }

    /**
     * The registration page, one form asked a screen at a time (31/12). {@code passo=sport}, from the buttons of the landing
     * page, starts past the promise: the landing has just told it. The phone starts from the one in hand, when it says so.
     */
    @GetMapping("/register")
    public String registerPage(@RequestParam(name = "passo", required = false) String step, HttpServletRequest request,
            Model model) {
        if (currentUserProvider.find().isPresent()) {
            return ALREADY_IN;
        }
        RegistrationForm form = new RegistrationForm();
        SignupPhone inHand = phoneOf(request);
        form.setPhone(inHand == null ? null : inHand.name());
        model.addAttribute("form", form);
        prepare("sport".equals(step) ? "sport" : "promessa", model);
        return "auth/register";
    }

    /** The phone this request comes from, or null on a computer. */
    private static SignupPhone phoneOf(HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        if (agent == null) {
            return null;
        }
        return agent.contains("Android") ? SignupPhone.ANDROID
                : agent.contains("iPhone") || agent.contains("iPad") ? SignupPhone.IPHONE : null;
    }

    /**
     * The registration page after a submission refused for its token - the page left open while the browser was
     * closed, the cookies cleared - drawn from the refused POST, forwarded here by {@code StaleVisit} (taglio 10, D1;
     * without a session since 14/11): the name, the addresses, the date, the sports and the phone as they were, never the
     * passwords and never the consents, and the sentence that says what happened. The fields come in a request
     * attribute, which only {@code StaleVisit} writes, and only for a request that says it comes from here. The date is
     * read from text a request can write by hand, so what is not a date is an empty field, not an error page.
     */
    @PostMapping(app.myono.config.StaleVisit.SIGN_UP_AGAIN)
    public String signUpAgain(HttpServletRequest request, Model model) {
        RegistrationForm form = new RegistrationForm();
        if (request.getAttribute(app.myono.config.StaleVisit.KEPT) instanceof java.util.Map<?, ?> kept) {
            form.setDisplayName((String) kept.get("displayName"));
            form.setEmail((String) kept.get("email"));
            form.setConfirmEmail((String) kept.get("confirmEmail"));
            form.setOtherSport((String) kept.get("otherSport"));
            form.setPhone((String) kept.get("phone"));
            form.setSports(kept.get("sports") instanceof String sports ? java.util.List.of(sports.split(",")) : null);
            try {
                form.setBirthDate(kept.get("birthDate") == null ? null
                        : java.time.LocalDate.parse((String) kept.get("birthDate")));
            } catch (java.time.format.DateTimeParseException notADate) {
                form.setBirthDate(null);
            }
        }
        model.addAttribute("errorKey", "register.expired");
        model.addAttribute("form", form);
        prepare(ACCOUNT_STEP, model);
        return "auth/register";
    }

    /** Where a refused form opens again: the passwords come back empty, so this screen has to be filled whatever was wrong. */
    private static final String ACCOUNT_STEP = "account";

    /**
     * What the page needs besides the form: the screen it opens on, the ten sports, the password's length, the newest birth
     * date (D14). Always in the brand's colours, like the sign-in (31/12: the colour is chosen inside, no longer here).
     */
    private void prepare(String openStep, Model model) {
        model.addAttribute("openStep", openStep);
        model.addAttribute("signupSports", SignupSport.values());
        model.addAttribute("accent", Accent.DEFAULT.id());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        model.addAttribute("latestBirthDate", registrationService.latestBirthDate());
        // La chiave pubblica del widget di Cloudflare, vuota quando la verifica è spenta: allora la pagina non lo mostra.
        model.addAttribute("turnstileSiteKey", turnstile.siteKey());
    }

    /**
     * Registrations an hour from one IPv6 /48, all its /64s together ({@code ClientIpResolver.siteOf}, 14/11): a tunnel
     * hands out a /48 to anybody, and counted per /64 only it was 65.536 networks of three. Ten, about three networks
     * full, because a /48 may hold several families of one provider; for IPv4 it is the network's bucket with a wider
     * ceiling, and never the one that refuses.
     */
    static final int REGISTRATIONS_PER_SITE = 10;

    /** Forms refused before the database an hour from one /48: three networks full, like the line above. */
    static final int REFUSALS_PER_SITE = 60;

    /**
     * A submitted registration. A refused one is drawn again from the POST itself, with what was typed and never the
     * passwords (the form's password fields carry no value): no redirect, no session. A new account that is active is signed
     * in here and goes on to its setup (31/12, {@link app.myono.security.SignInAtSignUp}); one that waits goes to the sign-in
     * page with {@code ?registered}, not a flash: no request of somebody who has not signed in keeps anything on the server.
     * Who is already in with another account is not switched to the new one.
     */
    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute("form") RegistrationForm form,
            BindingResult bindingResult,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) throws IOException, ServletException {

        prepare(ACCOUNT_STEP, model);
        if (NativeAppAdvice.isNative(request.getHeader("User-Agent"))) {
            // In the app nobody is asked which phone they use.
            SignupPhone inHand = phoneOf(request);
            form.setPhone(inHand == null ? null : inHand.name());
        }
        String ip = clientIpResolver.resolve(request);
        String network = ClientIpResolver.networkOf(ip);
        String site = ClientIpResolver.siteOf(ip);

        // A form that cannot become an account is refused before the network's hour is spent (taglio 10,
        // D4, 27/09): three typing mistakes - the passwords that differ, a date under sixteen, a password the
        // policy refuses, a consent left unticked - closed the registration for a whole family's network for an
        // hour, the right form included. None of these touches the database, computes a hash or says anything
        // about an address, so there is nothing for the bucket to protect. They have a ceiling of their own,
        // wider: a person gets it wrong three times, not twenty, and a «too young» writes a SECURITY line - only
        // once the bucket has let it through, so the log has the ceiling too (verifica del server, F1).
        String refused = bindingResult.hasErrors() ? "" : registrationService.refusal(form);
        if (refused != null) {
            boolean counted = rateLimiter.tryConsume("register:refused:" + network, refusalsPerHour, Duration.ofHours(1))
                    & rateLimiter.tryConsume("register:refused:site:" + site, REFUSALS_PER_SITE, Duration.ofHours(1));
            if (!counted) {
                model.addAttribute("errorKey", "registration.failed.rate-limited");
            } else if (!refused.isEmpty()) {
                registrationService.recordRefusal(refused);
                model.addAttribute("errorKey", refused);
            }
            return "auth/register";
        }

        // La verifica di Cloudflare (21/11, Turnstile), prima del conto della rete e del tetto della piattaforma: un
        // programma che non la passa non spende i tre posti di una famiglia, né i cinquanta dell'ora di tutti (scan giro 4).
        // Ogni verifica è una chiamata a Cloudflare, quindi passa prima dal tetto dei rifiuti della rete: un ciclo di
        // gettoni falsi non diventa un ciclo di chiamate. Cloudflare che non risponde non lascia passare niente.
        if (turnstile.enabled()) {
            boolean asked = rateLimiter.tryConsume("register:refused:" + network, refusalsPerHour, Duration.ofHours(1))
                    & rateLimiter.tryConsume("register:refused:site:" + site, REFUSALS_PER_SITE, Duration.ofHours(1));
            if (!asked) {
                model.addAttribute("errorKey", "registration.failed.rate-limited");
                return "auth/register";
            }
            if (turnstile.check(request.getParameter(app.myono.security.Turnstile.FIELD), ip)
                    != app.myono.security.Turnstile.Result.PASSED) {
                model.addAttribute("errorKey", "registration.failed.check");
                return "auth/register";
            }
            // Passata: il posto torna, il tetto dei rifiuti conta i rifiuti (revisione del 21/11). Su un indirizzo condiviso
            // da tanti, un operatore mobile, le iscrizioni vere di tutti lo spendevano.
            rateLimiter.giveBack("register:refused:" + network, Duration.ofHours(1));
            rateLimiter.giveBack("register:refused:site:" + site, Duration.ofHours(1));
        }

        // Rate limit per network (spec §7.9) — counted on the forms that go to the database, and checked
        // before any database work so that a flood of signups cannot be used to probe the system or fill
        // the table. Per network and not per address: an IPv6 subscriber has a whole /64, and counted per
        // address every request was a fresh bucket (scan round 3, GDPR-2).
        // And per /48 beside it, charged together (a non-short-circuit &): see REGISTRATIONS_PER_SITE.
        boolean counted = rateLimiter.tryConsume("register:net:" + network, registrationsPerHour, Duration.ofHours(1))
                & rateLimiter.tryConsume("register:site:" + site, REGISTRATIONS_PER_SITE, Duration.ofHours(1));
        if (!counted) {
            model.addAttribute("errorKey", "registration.failed.rate-limited");
            return "auth/register";
        }

        RegistrationResult result;
        try {
            result = registrationService.register(form);
        } catch (app.myono.exception.ServerBusyException busy) {
            // The password was never hashed: not a registration, and the network's three an hour are not spent on it
            // (14/11, revisione del lotto B) - the sign-in gives its tokens back the same way (LoginThrottleFilter). The
            // busy answer has a limit of its own, one hashing in line per network, so this opens nothing.
            rateLimiter.giveBack("register:net:" + network, Duration.ofHours(1));
            rateLimiter.giveBack("register:site:" + site, Duration.ofHours(1));
            throw busy;
        }
        if (!result.success()) {
            model.addAttribute("errorKey", result.messageKey());
            return "auth/register";
        }

        if (result.opened() && currentUserProvider.find().isEmpty()) {
            try {
                signInAtSignUp.enter(form.getEmail().strip(), request, response);
                return null;
            } catch (AuthenticationException notIn) {
                // The account is there: the sign-in page lets them in with what they have just written.
                return "redirect:/login?registered";
            }
        }
        // One sentence for a new account that waits and for an address that already had one (scan S-026).
        return "redirect:/login?registered";
    }
}
