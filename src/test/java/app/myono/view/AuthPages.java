package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.AuthController;
import app.myono.dto.RegistrationResult;
import app.myono.security.PasswordPolicy;
import app.myono.service.RegistrationService;
import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;

/**
 * L'accesso e la registrazione resi davvero, da anonimi (taglio 10, 27/09): il controller vero chiamato per
 * HTTP, con il binder e la validazione veri, e la pagina resa con il layout ({@link LayoutPages}).
 */
public final class AuthPages {

    public final RegistrationService registration = mock(RegistrationService.class);
    private final MockMvc mvc;

    public AuthPages() {
        this(app.myono.security.Turnstiles.off());
    }

    /** Con la verifica di Cloudflare data: spenta, o accesa con una chiave pubblica (21/11, Turnstile). */
    public AuthPages(app.myono.security.Turnstile turnstile) {
        this(turnstile, new app.myono.security.SignInCheck(new RateLimiter(), app.myono.security.Turnstiles.off()));
    }

    /** E con il conto degli accessi della rete dato: quando la pagina d'accesso mostra la verifica (21/11). */
    public AuthPages(app.myono.security.Turnstile turnstile, app.myono.security.SignInCheck signInCheck) {
        when(registration.register(any())).thenReturn(RegistrationResult.ok());
        when(registration.latestBirthDate()).thenReturn(LocalDate.of(2010, 9, 27));
        ClientIpResolver ips = mock(ClientIpResolver.class);
        when(ips.resolve(any())).thenReturn("203.0.113.9");
        mvc = MockMvcBuilders.standaloneSetup(new AuthController(registration, new PasswordPolicy(),
                new RateLimiter(), ips, 3, 20, turnstile, new app.myono.security.CurrentUserProvider(), signInCheck,
                org.mockito.Mockito.mock(app.myono.security.SignInAtSignUp.class))).setValidator(TestValidators.withTheMessages()).build();
    }

    /** {@code /login} con questi parametri a coppie e questo flash, resa intera. */
    public String login(Map<String, ?> flash, String... params) {
        return get("/login", flash, params);
    }

    /**
     * {@code /login} dentro l'app nativa: il modello porta {@code nativeApp}, come lo mette {@code NativeAppAdvice} quando lo user
     * agent ha il segno del contenitore.
     */
    public String loginInTheApp(Map<String, ?> flash) {
        return fetch("/login", flash, null, java.util.Map.of("nativeApp", true));
    }

    /**
     * L'accesso rifiutato, reso com'è dal 14/11: il {@code POST} rifiutato inoltrato a {@code /login/refused}, con la
     * frase nell'attributo che scrive {@code FailedLoginHandler} (o {@code LoginThrottleFilter}) e i campi a coppie.
     */
    public String refusedSignIn(String notice, String... fields) {
        AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders
                .post(app.myono.security.FailedLoginHandler.REFUSED_VIEW).locale(java.util.Locale.ITALIAN)
                .requestAttr(app.myono.security.FailedLoginHandler.NOTICE, notice)
                .with(request -> {
                    request.setDispatcherType(jakarta.servlet.DispatcherType.FORWARD);
                    return request;
                });
        for (int i = 0; i + 1 < fields.length; i += 2) {
            post = post.param(fields[i], fields[i + 1]);
        }
        try {
            ModelAndView view = mvc.perform(post).andReturn().getModelAndView();
            Map<String, Object> model = new HashMap<>(view.getModel());
            model.putIfAbsent("accents", java.util.List.of(app.myono.model.Accent.values()));
            model.putIfAbsent("currentPath", "/login");
            return LayoutPages.render(view.getViewName(), model, false, Map.of());
        } catch (Exception broken) {
            throw new IllegalStateException("/login/refused non risponde", broken);
        }
    }

    /** {@code /register}, lo stesso. */
    public String register(Map<String, ?> flash, String... params) {
        return get("/register", flash, params);
    }

    /**
     * {@code /register} per chi porta già questa tavolozza: quella che {@code ThemeAdvice.currentAccent} mette nel
     * modello di chi non ha fatto l'accesso, letta dal cookie dell'aspetto.
     */
    public String registerWearing(String accent) {
        return fetch("/register", Map.of(), accent, Map.of());
    }

    /** True while a request is sent as the native app sends it, with its mark in the User-Agent. */
    private boolean appAgent;

    /** {@code /register} inside the native app. */
    public String registerInTheApp() {
        appAgent = true;
        try {
            return fetch("/register", Map.of(), null, Map.of("nativeApp", true));
        } finally {
            appAgent = false;
        }
    }

    /** {@code /login} per chi porta già questa tavolozza, come {@link #registerWearing}. */
    public String loginWearing(String accent) {
        return fetch("/login", Map.of(), accent, Map.of());
    }

    private String get(String path, Map<String, ?> flash, String... params) {
        return fetch(path, flash, null, Map.of(), params);
    }

    private String fetch(String path, Map<String, ?> flash, String accent, Map<String, Object> advice, String... params) {
        AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get(path).locale(java.util.Locale.ITALIAN);
        for (int i = 0; i + 1 < params.length; i += 2) {
            get = get.param(params[i], params[i + 1]);
        }
        if (!flash.isEmpty()) {
            get = get.flashAttrs(new HashMap<>(flash));
        }
        if (appAgent) {
            get = get.header("User-Agent", "Mozilla/5.0 (iPhone) Mobile/15E148 MyonoApp/1");
        }
        Map<String, String> query = new HashMap<>();
        for (int i = 0; i + 1 < params.length; i += 2) {
            query.put(params[i], params[i + 1]);
        }
        try {
            ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
            Map<String, Object> model = new HashMap<>(view.getModel());
            // Quello che ThemeAdvice mette su ogni pagina.
            model.putIfAbsent("accents", java.util.List.of(app.myono.model.Accent.values()));
            // E il percorso della pagina (ThemeAdvice.currentPath): il piè di pagina non ripete la lingua su /login.
            model.putIfAbsent("currentPath", path);
            // Come ThemeAdvice: i @ModelAttribute vengono prima del gestore, quindi una tavolozza che il gestore scrive vince.
            if (accent != null) {
                model.putIfAbsent("accent", accent);
            }
            advice.forEach(model::putIfAbsent);
            return LayoutPages.render(view.getViewName(), model, false, query);
        } catch (Exception broken) {
            throw new IllegalStateException(path + " non risponde", broken);
        }
    }

    /** Un invio, con i campi a coppie. */
    public MvcResult post(String path, String... fields) {
        AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path).locale(java.util.Locale.ITALIAN);
        for (int i = 0; i + 1 < fields.length; i += 2) {
            post = post.param(fields[i], fields[i + 1]);
        }
        try {
            return mvc.perform(post).andReturn();
        } catch (Exception broken) {
            throw new IllegalStateException(path + " non risponde", broken);
        }
    }

    /** La pagina che una risposta ha reso, da anonimi. */
    public static String render(MvcResult result) {
        ModelAndView view = result.getModelAndView();
        if (view == null || view.getViewName() == null || view.getViewName().startsWith("redirect:")) {
            throw new IllegalStateException("nessuna pagina resa: " + (view == null ? null : view.getViewName()));
        }
        return LayoutPages.render(view.getViewName(), new HashMap<>(view.getModel()), false);
    }

    /** Un modulo di registrazione compilato, con i campi a coppie da cambiare in coda. */
    public static String[] signUp(String... changed) {
        Map<String, String> fields = new java.util.LinkedHashMap<>();
        fields.put("displayName", "Giulia Rossi");
        fields.put("email", "giulia@example.com");
        fields.put("confirmEmail", "Giulia@example.com ");
        fields.put("birthDate", "1993-04-12");
        fields.put("sports", "RUNNING");
        fields.put("phone", "IPHONE");
        fields.put("password", "una frase lunga che nessuno indovina");
        fields.put("confirmPassword", "una frase lunga che nessuno indovina");
        fields.put("privacyAccepted", "true");
        fields.put("healthConsent", "true");
        fields.put("aiConsent", "true");
        for (int i = 0; i + 1 < changed.length; i += 2) {
            if (changed[i + 1] == null) {
                fields.remove(changed[i]);
            } else {
                fields.put(changed[i], changed[i + 1]);
            }
        }
        return fields.entrySet().stream().flatMap(e -> java.util.stream.Stream.of(e.getKey(), e.getValue()))
                .toArray(String[]::new);
    }
}
