package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistryImpl;

import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;

/**
 * Le regole del cancello dei caricamenti, una per una (14/11): chi, dove, quanto lungo, quanti insieme.
 *
 * <p>Il filtro vero con richieste finte: le proprietà che si vedono solo su un Tomcat vero - lo spool che resta vuoto, il
 * posto nella catena prima del {@code CsrfFilter} - le prova {@code AStrangerDoesNotFillTheSpoolIT}. Qui il resto: la
 * risposta di una sessione scaduta per chi non ha fatto l'accesso, il dispositivo ricordato che passa, 415 fuori dagli
 * indirizzi dei file, la richiesta senza lunghezza contata per la più grande, un caricamento per atleta, il tetto dei KB
 * in arrivo, e che quello che si libera si liberi.
 */
class UploadGateTest {

    private static final long MB = 1024L * 1024L;

    private final SessionRegistryImpl registry = new SessionRegistryImpl();
    /** Il dispositivo che il registro dei dispositivi riconoscerebbe: il cookie {@code ricordato}, dell'atleta. */
    private static final String REMEMBERED = "ricordato";

    private final UploadGate gate = new UploadGate(registry, SecurityConfig.expiredSession(), request -> {
        jakarta.servlet.http.Cookie[] cookies = request.getCookies();
        return cookies != null && cookies.length > 0 && REMEMBERED.equals(cookies[0].getValue())
                ? java.util.Optional.of("atleta@example.test") : java.util.Optional.empty();
    });
    private final List<String> passed = new ArrayList<>();

    @AfterEach
    void forget() {
        SecurityContextHolder.clearContext();
    }

    /** Un multipart verso {@code path}, che dice di essere lungo {@code length} byte (-1: nessuna lunghezza). */
    private static MockHttpServletRequest upload(String path, long length) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path) {
            @Override
            public long getContentLengthLong() {
                return length;
            }

            @Override
            public int getContentLength() {
                return (int) Math.min(Integer.MAX_VALUE, length);
            }
        };
        request.setContentType("multipart/form-data; boundary=x");
        return request;
    }

    /** L'atleta entra nel contesto, con la sua sessione registrata come fa l'accesso. */
    private MockHttpServletRequest signedIn(MockHttpServletRequest request, UUID athlete) {
        CurrentUserPrincipal principal = new CurrentUserPrincipal(
                new CurrentUser(athlete, athlete + "@example.test", "Atleta", Role.USER), "x", AccountStatus.ACTIVE);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        registry.registerNewSession(session.getId(), principal);
        return request;
    }

    private FilterChain recording(String name) {
        return (request, response) -> passed.add(name);
    }

    @Test
    @DisplayName("senza accesso: la risposta di una sessione scaduta, mai la richiesta avanti")
    void aStrangerGetsTheExpiredAnswer() throws Exception {
        MockHttpServletResponse page = new MockHttpServletResponse();
        gate.doFilter(upload("/nutrition", 40 * MB), page, recording("pagina"));
        assertThat(page.getStatus()).isEqualTo(302);
        assertThat(page.getRedirectedUrl()).isEqualTo("/login?expired");

        MockHttpServletRequest htmx = upload("/chat/messages", 40 * MB);
        htmx.addHeader("HX-Request", "true");
        MockHttpServletResponse partial = new MockHttpServletResponse();
        gate.doFilter(htmx, partial, recording("htmx"));
        assertThat(partial.getStatus()).isEqualTo(204);
        assertThat(partial.getHeader("HX-Redirect")).isEqualTo("/login?expired");

        MockHttpServletResponse unknownPath = new MockHttpServletResponse();
        gate.doFilter(upload("/qualunque", 1024), unknownPath, recording("altrove"));
        assertThat(unknownPath.getStatus()).as("niente «non è un indirizzo per i file» a uno sconosciuto").isEqualTo(302);

        assertThat(passed).isEmpty();
    }

    /**
     * «Mantieni l'accesso» con la sessione scaduta (revisione del lotto B): il cancello gira prima del filtro che fa
     * l'accesso dal cookie, e la foto finiva sulla pagina d'accesso. Il dispositivo che il registro riconosce passa; un
     * cookie che non riconosce, no; e una sessione chiusa dal registro resta chiusa anche con il cookie.
     */
    @Test
    @DisplayName("una sessione scaduta con il dispositivo ricordato manda il file; un cookie inventato no")
    void aRememberedDeviceSends() throws Exception {
        MockHttpServletRequest remembered = upload("/nutrition", MB);
        remembered.setCookies(new jakarta.servlet.http.Cookie("myono-remember", REMEMBERED));
        gate.doFilter(remembered, new MockHttpServletResponse(), recording("ricordato"));
        assertThat(passed).containsExactly("ricordato");

        MockHttpServletRequest forged = upload("/nutrition", MB);
        forged.setCookies(new jakarta.servlet.http.Cookie("myono-remember", "inventato"));
        MockHttpServletResponse refused = new MockHttpServletResponse();
        gate.doFilter(forged, refused, recording("inventato"));
        assertThat(refused.getRedirectedUrl()).isEqualTo("/login?expired");

        MockHttpServletRequest closedButRemembered = signedIn(upload("/nutrition", MB), UUID.randomUUID());
        closedButRemembered.setCookies(new jakarta.servlet.http.Cookie("myono-remember", REMEMBERED));
        registry.getSessionInformation(closedButRemembered.getSession().getId()).expireNow();
        MockHttpServletResponse closed = new MockHttpServletResponse();
        gate.doFilter(closedButRemembered, closed, recording("chiusa"));
        assertThat(closed.getRedirectedUrl()).as("la quarta sessione non rientra dal cookie").isEqualTo("/login?expired");

        assertThat(passed).containsExactly("ricordato");
    }

    @Test
    @DisplayName("una sessione chiusa dal registro non manda file")
    void aSessionTheRegistryClosedIsAStranger() throws Exception {
        MockHttpServletRequest request = signedIn(upload("/nutrition", MB), UUID.randomUUID());
        registry.getSessionInformation(request.getSession().getId()).expireNow();

        MockHttpServletResponse response = new MockHttpServletResponse();
        gate.doFilter(request, response, recording("scaduta"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/login?expired");
        assertThat(passed).isEmpty();
    }

    @Test
    @DisplayName("un modulo che non è un multipart passa com'è, anche senza accesso")
    void aFormThatIsNotAnUploadPasses() throws Exception {
        MockHttpServletRequest form = new MockHttpServletRequest("POST", "/login");
        form.setContentType("application/x-www-form-urlencoded");
        gate.doFilter(form, new MockHttpServletResponse(), recording("modulo"));
        assertThat(passed).containsExactly("modulo");
    }

    @Test
    @DisplayName("un multipart fuori dagli indirizzi dei file: 415, e niente avanti")
    void theWrongPath() throws Exception {
        MockHttpServletResponse elsewhere = new MockHttpServletResponse();
        gate.doFilter(signedIn(upload("/profile", MB), UUID.randomUUID()), elsewhere, recording("altrove"));
        assertThat(elsewhere.getStatus()).isEqualTo(415);
        assertThat(passed).isEmpty();
    }

    /**
     * Senza {@code Content-Length} - un corpo a pezzi, come può mandarlo un proxy davanti - il caricamento passa e conta
     * per la richiesta più grande: era un 411, e con un proxy così ogni caricamento si sarebbe fermato (revisione del
     * lotto B).
     */
    @Test
    @DisplayName("senza lunghezza: passa, e tiene i KB della richiesta più grande")
    void noLengthCountsAsTheLargest() throws Exception {
        MockHttpServletResponse tooMany = new MockHttpServletResponse();
        gate.doFilter(signedIn(upload("/nutrition", -1), UUID.randomUUID()), new MockHttpServletResponse(),
                (request, response) -> {
                    passed.add("a pezzi");
                    long left = (UploadGate.SPOOL_BUDGET_KB - UploadGate.UNKNOWN_LENGTH_KB) * 1024L;
                    gate.doFilter(signedIn(upload("/nutrition", left + MB), UUID.randomUUID()), tooMany,
                            recording("non ci sta"));
                    gate.doFilter(signedIn(upload("/nutrition", left), UUID.randomUUID()), new MockHttpServletResponse(),
                            recording("ci sta"));
                });
        assertThat(passed).containsExactly("a pezzi", "ci sta");
        assertThat(tooMany.getForwardedUrl()).isEqualTo("/error/503");
    }

    @Test
    @DisplayName("più grande dello spool intero: la pagina delle foto troppo grandi, senza leggere")
    void largerThanTheSpoolIsTooLarge() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        gate.doFilter(signedIn(upload("/nutrition", UploadGate.SPOOL_BUDGET_KB * 1024L + 1), UUID.randomUUID()),
                response, recording("enorme"));
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getForwardedUrl()).isEqualTo("/error/413");
        assertThat(passed).isEmpty();
    }

    @Test
    @DisplayName("un caricamento alla volta per atleta: il secondo dello stesso è un 503, quello di un altro passa")
    void oneAtATimePerAthlete() throws Exception {
        UUID first = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        MockHttpServletResponse second = new MockHttpServletResponse();
        MockHttpServletRequest outer = signedIn(upload("/chat/messages", MB), first);

        gate.doFilter(outer, new MockHttpServletResponse(), (request, response) -> {
            passed.add("primo");
            var outerContext = SecurityContextHolder.getContext().getAuthentication();
            gate.doFilter(signedIn(upload("/nutrition", MB), first), second, recording("secondo dello stesso"));
            gate.doFilter(signedIn(upload("/nutrition", MB), other), new MockHttpServletResponse(),
                    recording("di un altro"));
            SecurityContextHolder.getContext().setAuthentication(outerContext);
        });

        assertThat(passed).containsExactly("primo", "di un altro");
        assertThat(second.getStatus()).isEqualTo(503);
        assertThat(second.getForwardedUrl()).isEqualTo("/error/503");
        assertThat(second.getHeader("Retry-After")).isEqualTo(String.valueOf(UploadGate.RETRY_AFTER_SECONDS));

        gate.doFilter(signedIn(upload("/nutrition", MB), first), new MockHttpServletResponse(), recording("dopo"));
        assertThat(passed).as("finito il primo, l'atleta manda di nuovo").endsWith("dopo");
    }

    @Test
    @DisplayName("il tetto dei KB in arrivo: oltre, 503; liberato, si passa")
    void theSpoolBudget() throws Exception {
        long most = UploadGate.SPOOL_BUDGET_KB * 1024L;
        MockHttpServletResponse refused = new MockHttpServletResponse();

        gate.doFilter(signedIn(upload("/import", most - 10 * MB), UUID.randomUUID()), new MockHttpServletResponse(),
                (request, response) -> {
                    passed.add("grande");
                    var outerContext = SecurityContextHolder.getContext().getAuthentication();
                    gate.doFilter(signedIn(upload("/nutrition", 11 * MB), UUID.randomUUID()), refused,
                            recording("non ci sta"));
                    gate.doFilter(signedIn(upload("/nutrition", 9 * MB), UUID.randomUUID()),
                            new MockHttpServletResponse(), recording("ci sta"));
                    SecurityContextHolder.getContext().setAuthentication(outerContext);
                });

        assertThat(passed).containsExactly("grande", "ci sta");
        assertThat(refused.getForwardedUrl()).isEqualTo("/error/503");
        assertThat(refused.getHeader("Retry-After")).isNotNull();

        gate.doFilter(signedIn(upload("/nutrition", most), UUID.randomUUID()), new MockHttpServletResponse(),
                recording("tutto lo spool"));
        assertThat(passed).as("finiti quelli di prima, i KB sono tornati tutti").endsWith("tutto lo spool");
    }

    @Test
    @DisplayName("una richiesta che solleva restituisce i suoi KB e il posto dell'atleta")
    void aFailureGivesEverythingBack() throws Exception {
        UUID athlete = UUID.randomUUID();
        long most = UploadGate.SPOOL_BUDGET_KB * 1024L;
        try {
            gate.doFilter(signedIn(upload("/import", most), athlete), new MockHttpServletResponse(),
                    (request, response) -> {
                        throw new java.io.IOException("connessione caduta");
                    });
        } catch (java.io.IOException expected) {
            // la richiesta è finita male: quello che teneva deve tornare
        }
        gate.doFilter(signedIn(upload("/import", most), athlete), new MockHttpServletResponse(), recording("di nuovo"));
        assertThat(passed).containsExactly("di nuovo");
    }

    @Test
    @DisplayName("la pagina del rifiuto si disegna da un GET senza tipo, senza corpo e senza parametri")
    void theRefusalPageSeesNoUpload() throws Exception {
        MockHttpServletRequest request = upload("/nutrition", 5 * MB);
        request.setParameter("_csrf", "gettone");
        request.setContent(new byte[] {1, 2, 3});
        HttpServletRequest seen = new UploadGate.NotAnUpload(request);

        assertThat(seen.getMethod()).isEqualTo("GET");
        assertThat(seen.getContentType()).isNull();
        assertThat(seen.getHeader("Content-Type")).isNull();
        assertThat(seen.getContentLengthLong()).isZero();
        assertThat(seen.getParameter("_csrf")).isNull();
        assertThat(seen.getParameterMap()).isEmpty();
        assertThat(seen.getInputStream().read()).isEqualTo(-1);
        assertThat(UploadGate.isMultipart(seen)).isFalse();
    }
}
