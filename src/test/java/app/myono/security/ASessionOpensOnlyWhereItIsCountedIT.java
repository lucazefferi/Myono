package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.catalina.Context;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.util.RateLimiter;

/**
 * Chi non è entrato non ha una sessione, mai (14/11, «fai come Fedelix»): il gettone CSRF sta in un cookie
 * ({@link FormTokens}), e nessuna risposta a uno sconosciuto apre una sessione per tenerlo, per un flash o per un rifiuto.
 *
 * <p><b>Prima</b> il gettone stava nella sessione: il modulo di accesso e quello di registrazione ne aprivano una a ogni
 * visita (contata, S-202), un accesso sbagliato ne apriva una per il flash dell'indirizzo, e la registrazione scaduta
 * con {@code Sec-Fetch-Site: same-origin} ne apriva una per il flash dei campi - un ciclo da un indirizzo solo, senza
 * gettone, riempiva la memoria. Ogni sessione vive mezz'ora.
 *
 * <p><b>Contro il Tomcat vero, per HTTP</b>, e non con MockMvc: MockMvc non scrive {@code Set-Cookie: JSESSIONID} quando
 * nasce una sessione, e non esegue gli inoltri - e un accesso rifiutato e una registrazione scaduta si disegnano proprio
 * con un inoltro. Qui si leggono le intestazioni che il browser riceverebbe, e si contano le sessioni che il gestore di
 * Tomcat tiene. E nessun {@code csrf()} di spring-security-test: il gettone si prende dalla pagina, come fa un browser.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.public-base-url=https://app.myono.example")
@RequiresDocker
class ASessionOpensOnlyWhereItIsCountedIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "una frase lunga che nessuno indovina";
    private static final Pattern META_TOKEN = Pattern.compile("<meta name=\"_csrf\" content=\"([^\"]+)\"");

    @Autowired
    private ServletWebServerApplicationContext context;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwords;

    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .proxy(HttpClient.Builder.NO_PROXY).connectTimeout(Duration.ofSeconds(5)).build();

    @BeforeEach
    void resetRateLimits() {
        rateLimiter.reset();
    }

    /**
     * Ogni strada di chi non è entrato: le pagine, i rifiuti, i gettoni morti o mancanti, le pagine d'errore. Nessuna
     * risposta scrive {@code Set-Cookie: JSESSIONID} con una sessione dentro, e il gestore di Tomcat ne tiene quante
     * prima.
     */
    @Test
    @DisplayName("nessuna strada di chi non è entrato apre una sessione, né la manda al browser")
    void noAnonymousRouteOpensASession() throws Exception {
        int before = sessions();
        Map<String, HttpResponse<String>> answers = new LinkedHashMap<>();

        answers.put("GET /login", send(get("/login")));
        answers.put("HEAD /login", send(request("/login").method("HEAD", HttpRequest.BodyPublishers.noBody())));
        answers.put("GET /register", send(get("/register")));
        answers.put("HEAD /register", send(request("/register").method("HEAD", HttpRequest.BodyPublishers.noBody())));
        answers.put("GET /", send(get("/")));
        answers.put("GET /login/throttled", send(get("/login/throttled")));
        answers.put("GET /error/403", send(get("/error/403")));
        answers.put("GET /error/404", send(get("/error/404")));
        answers.put("GET /error/500", send(get("/error/500")));
        answers.put("GET /pagina-che-non-c-e", send(get("/pagina-che-non-c-e")));

        Page login = page("/login");
        answers.put("POST /login, password sbagliata", send(post("/login", login, "username", "nessuno@example.com",
                "password", "sbagliata")));
        Page register = page("/register");
        answers.put("POST /register rifiutato", send(post("/register", register, "email", "giulia@example.com",
                "displayName", "Giulia", "password", PASSWORD, "confirmPassword", "un'altra")));
        answers.put("POST /login senza gettone", send(form("/login", null, "username", "a@b.c", "password", "x")
                .header("Sec-Fetch-Site", "same-origin")));
        answers.put("POST /register senza gettone", send(form("/register", null, "email", "g@example.com")
                .header("Sec-Fetch-Site", "same-origin")));
        answers.put("POST /register gettone morto", send(form("/register", login.cookie(), "email", "g@example.com",
                "_csrf", "gettone-di-una-pagina-di-prima").header("Sec-Fetch-Site", "same-origin")));
        answers.put("POST /qualunque senza gettone", send(form("/qualunque", null, "x", "1")));
        answers.put("GET /dashboard cookie morto", send(get("/dashboard").header("Cookie", "JSESSIONID=morta")));
        answers.put("POST /dashboard da un altro sito", send(form("/dashboard", null, "x", "1")
                .header("Sec-Fetch-Site", "cross-site")));

        List<String> opened = new ArrayList<>();
        answers.forEach((what, answer) -> {
            for (String cookie : answer.headers().allValues("Set-Cookie")) {
                boolean aSession = cookie.startsWith("JSESSIONID=") && !cookie.startsWith("JSESSIONID=;")
                        && !cookie.contains("Max-Age=0");
                if (aSession) {
                    opened.add(what + ": " + cookie);
                }
            }
        });
        assertThat(opened).as("le risposte che mandano una sessione al browser").isEmpty();
        assertThat(sessions()).as("le sessioni che Tomcat tiene").isEqualTo(before);

        // E le risposte sono quelle giuste, non un 500 che per caso non apre niente.
        assertThat(answers.get("POST /login, password sbagliata").body()).contains("Credenziali non valide")
                .contains("value=\"nessuno@example.com\"").doesNotContain("sbagliata\"");
        assertThat(answers.get("POST /register rifiutato").body()).contains("value=\"Giulia\"")
                .doesNotContain(PASSWORD);
        assertThat(answers.get("POST /login senza gettone").headers().firstValue("Location").orElseThrow())
                .endsWith("/login?expired");
        assertThat(answers.get("POST /dashboard da un altro sito").statusCode()).isEqualTo(403);
        assertThat(answers.get("POST /dashboard da un altro sito").headers().allValues("Set-Cookie"))
                .as("un modulo da un altro sito: nessun cookie, nemmeno il gettone").isEmpty();
        assertThat(answers.get("GET /dashboard cookie morto").headers().allValues("Set-Cookie"))
                .as("il cookie morto si cancella (Tomcat scrive una data passata)")
                .anySatisfy(cookie -> assertThat(cookie).startsWith("JSESSIONID=;"));
    }

    /**
     * Il cookie del gettone, come lo riceve il browser: il prefisso {@code __Host-} lo fa accettare solo {@code Secure},
     * con {@code Path=/} e senza dominio.
     */
    @Test
    @DisplayName("il cookie del gettone è __Host-XSRF, HttpOnly, Secure, SameSite=Lax, Path=/")
    void theTokenCookieHasEveryFlag() throws Exception {
        String cookie = send(get("/login")).headers().allValues("Set-Cookie").stream()
                .filter(written -> written.startsWith(FormTokens.COOKIE + "=")).findFirst().orElseThrow();
        assertThat(cookie).contains("Path=/").contains("Secure").contains("HttpOnly").contains("SameSite=Lax")
                .doesNotContain("Domain").doesNotContain("Max-Age");
    }

    /**
     * La registrazione rifiutata per il gettone si ridisegna dalla richiesta, con i campi e la frase, e il secondo invio
     * passa: la pagina porta il gettone del cookie che la risposta ha scritto (taglio 10, D1, senza sessione dal 14/11).
     */
    @Test
    @DisplayName("una registrazione senza gettone torna con i campi, senza sessione, e il secondo invio passa il gettone")
    void aStaleSignUpComesBackAndTheSecondTryPasses() throws Exception {
        HttpResponse<String> refused = send(form("/register", null, "email", "giulia@example.com",
                "displayName", "Giulia Rossi", "birthDate", "1990-01-01", "confirmEmail", "giulia@example.com",
                "password", PASSWORD, "confirmPassword", PASSWORD, "privacyAccepted", "true", "healthConsent", "true", "aiConsent", "true")
                .header("Sec-Fetch-Site", "same-origin").header("Accept-Language", "it"));

        assertThat(refused.statusCode()).isEqualTo(200);
        assertThat(refused.body()).contains("Il modulo è scaduto").contains("value=\"Giulia Rossi\"")
                .contains("value=\"giulia@example.com\"").contains("value=\"1990-01-01\"")
                .doesNotContain(PASSWORD);
        Page again = Page.of(refused);
        assertThat(again.cookie()).as("la risposta scrive il cookie del gettone").isNotNull();

        HttpResponse<String> second = send(post("/register", again, "email", "giulia@example.com",
                "displayName", "Giulia Rossi", "password", PASSWORD, "confirmPassword", "diversa"));
        assertThat(second.statusCode()).as("il gettone passa: è il modulo, non la sicurezza, a rifiutare").isEqualTo(200);
        assertThat(second.body()).doesNotContain("Il modulo è scaduto");
    }

    /**
     * L'accesso con la password cambia l'id della sessione e il gettone, come fa Spring; il rientro del «ricordami» cambia
     * l'id e tiene il gettone, così la pagina già aperta sul telefono non risponde «scaduta» al primo gesto (14/11, come
     * Fedelix l'8/11).
     */
    @Test
    @DisplayName("l'accesso cambia sessione e gettone; il rientro del «ricordami» cambia la sessione e tiene il gettone")
    void theTokenRotatesAtSignInAndNotAtRememberMe() throws Exception {
        String email = anAthlete();

        Page first = page("/login");
        HttpResponse<String> signedIn = send(post("/login", first, "username", email, "password", PASSWORD,
                "remember-me", "on"));
        assertThat(signedIn.statusCode()).isEqualTo(302);
        String session = cookieValue(signedIn, "JSESSIONID");
        String remembered = cookieValue(signedIn, GracefulRememberMeServices.COOKIE);
        assertThat(session).isNotBlank();
        assertThat(remembered).isNotBlank();
        // Come fa Spring: il gettone di prima si cancella, e il primo modulo disegnato dopo ne scrive uno nuovo.
        assertThat(signedIn.headers().allValues("Set-Cookie")).as("il gettone di prima dell'accesso si cancella")
                .anySatisfy(cookie -> assertThat(cookie).startsWith(FormTokens.COOKIE + "=;"));

        // Un secondo accesso con la sessione in mano: l'id cambia anche lui. Il gettone lo dà una pagina dell'atleta, il
        // profilo: dal 21/11 chi è dentro e apre /login va alla Home, e il rimando non disegna un modulo.
        Page signedInPage = page("/profile", "JSESSIONID=" + session);
        assertThat(signedInPage.cookie()).as("un gettone nuovo").isNotBlank().isNotEqualTo(first.cookie());
        HttpResponse<String> again = send(postWithCookies("/login", signedInPage, "JSESSIONID=" + session + "; ",
                "username", email, "password", PASSWORD));
        assertThat(cookieValue(again, "JSESSIONID")).as("l'id della sessione cambia all'accesso").isNotBlank()
                .isNotEqualTo(session);

        // Trenta minuti dopo, o un rilascio: la sessione non c'è più, il cookie del gettone e il «ricordami» sì.
        String latest = signedInPage.cookie();
        HttpResponse<String> back = send(get("/profile").header("Cookie", "JSESSIONID=morta; "
                + GracefulRememberMeServices.COOKIE + "=" + remembered + "; " + FormTokens.COOKIE + "=" + latest));
        assertThat(cookieValue(back, "JSESSIONID")).as("il «ricordami» apre una sessione nuova").isNotBlank();
        assertThat(back.headers().allValues("Set-Cookie"))
                .as("e non tocca il gettone: la pagina aperta lo ha ancora buono")
                .noneMatch(cookie -> cookie.startsWith(FormTokens.COOKIE + "="));
    }

    /** Un atleta attivo, con una password vera, e il suo indirizzo. */
    private String anAthlete() {
        UUID id = ItUsers.insert(jdbc, "gettone");
        jdbc.update("UPDATE users SET password_hash = ?, onboarding_done_at = now() WHERE id = ?",
                passwords.encode(PASSWORD), id);
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id);
    }

    /** Le sessioni che il gestore di Tomcat tiene adesso. */
    private int sessions() {
        Context app = (Context) ((TomcatWebServer) context.getWebServer()).getTomcat().getHost().findChildren()[0];
        return app.getManager().getActiveSessions();
    }

    /** Una pagina con il suo cookie del gettone e il gettone (mascherato) che porta. */
    private record Page(String cookie, String token) {

        static Page of(HttpResponse<String> answer) {
            Matcher token = META_TOKEN.matcher(answer.body());
            return new Page(cookieValue(answer, FormTokens.COOKIE), token.find() ? token.group(1) : null);
        }
    }

    private Page page(String path) throws Exception {
        return Page.of(send(get(path)));
    }

    private Page page(String path, String cookies) throws Exception {
        HttpResponse<String> answer = send(get(path).header("Cookie", cookies));
        Matcher token = META_TOKEN.matcher(answer.body());
        String written = cookieValue(answer, FormTokens.COOKIE);
        return new Page(written, token.find() ? token.group(1) : null);
    }

    /** The value a response gives this cookie, or null when it writes none. */
    private static String cookieValue(HttpResponse<String> answer, String name) {
        for (String cookie : answer.headers().allValues("Set-Cookie")) {
            if (cookie.startsWith(name + "=")) {
                String value = cookie.substring(name.length() + 1, cookie.indexOf(';') < 0 ? cookie.length()
                        : cookie.indexOf(';'));
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + context.getWebServer().getPort() + path))
                .timeout(Duration.ofSeconds(20));
    }

    private HttpRequest.Builder get(String path) {
        return request(path).GET();
    }

    /** A form sent from the page, with its cookie and its token, as the browser sends it. */
    private HttpRequest.Builder post(String path, Page from, String... fields) {
        return postWithCookies(path, from, "", fields);
    }

    /** The same, with other cookies in front of the token's ({@code "JSESSIONID=…; "}). */
    private HttpRequest.Builder postWithCookies(String path, Page from, String otherCookies, String... fields) {
        String[] all = java.util.Arrays.copyOf(fields, fields.length + 2);
        all[fields.length] = "_csrf";
        all[fields.length + 1] = from.token();
        return formWithCookies(path, otherCookies, from.cookie(), all).header("Sec-Fetch-Site", "same-origin");
    }

    private HttpRequest.Builder form(String path, String tokenCookie, String... fields) {
        return formWithCookies(path, "", tokenCookie, fields);
    }

    private HttpRequest.Builder formWithCookies(String path, String otherCookies, String tokenCookie,
            String... fields) {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i + 1 < fields.length; i += 2) {
            body.append(body.isEmpty() ? "" : "&").append(URLEncoder.encode(fields[i], StandardCharsets.UTF_8))
                    .append('=').append(URLEncoder.encode(fields[i + 1], StandardCharsets.UTF_8));
        }
        HttpRequest.Builder builder = request(path).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
        if (tokenCookie != null) {
            builder.header("Cookie", otherCookies + FormTokens.COOKIE + "=" + tokenCookie);
        } else if (!otherCookies.isEmpty()) {
            builder.header("Cookie", otherCookies);
        }
        return builder;
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
