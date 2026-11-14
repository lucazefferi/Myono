package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

import app.myono.dto.TextLimits;

/**
 * Le regole di {@link StaleVisit} che {@code WebSecurityIT} non guardava, provate sull'oggetto vero con il gestore
 * dei flash vero e la lista vera delle pagine pubbliche (verifica delle prove del taglio 10, V1-V6, 27/09): sei
 * mutazioni di {@code StaleVisit} restavano verdi sulla catena vera, perché nessuna richiesta la provava in quel
 * punto. Un {@code Origin} di un altro sito senza {@code Sec-Fetch-Site}, un valore lungo, una richiesta htmx con
 * il cookie morto, il {@code GET /login}, una pagina pubblica con la sua query, il flash senza pagina di arrivo.
 * La catena vera resta la prova delle due porte (la strategia e il gestore degli accessi negati), che una catena
 * costruita a mano non ha.
 */
class AStaleVisitAnswersByItsRulesTest {

    private static final String HERE = "https://app.myono.example";

    private final BoundedFlashMaps flashMaps = new BoundedFlashMaps();
    private final StaleVisit stale = new StaleVisit(flashMaps, SecurityConfig.publicPages(), HERE + "/");

    /** V1: con il solo {@code Origin} - un browser senza {@code Sec-Fetch-Site} - vale solo il nostro. */
    @Test
    @DisplayName("un Origin di un altro sito non vale «da qui», anche senza Sec-Fetch-Site; il nostro sì")
    void onlyOurOriginKeepsTheFields() throws Exception {
        MockHttpServletRequest foreign = signUp();
        foreign.addHeader("Origin", "https://attacker.example");
        assertThat(answer(foreign).kept).isNull();

        MockHttpServletRequest ours = signUp();
        ours.addHeader("Origin", HERE);
        assertThat(answer(ours).kept).containsEntry("email", "giulia@example.com");
    }

    /**
     * Dal 12/11 gli indirizzi pubblici sono due, e le app installate prima del cambio di nome aprono ancora il
     * vecchio: un modulo mandato da uno dei due è «da qui», e non «da un altro sito».
     */
    @Test
    @DisplayName("con due indirizzi pubblici l'Origin di ognuno dei due vale «da qui», e un terzo no")
    void eitherPublicOriginIsOurs() {
        StaleVisit two = new StaleVisit(flashMaps, SecurityConfig.publicPages(),
                "https://www.myono.example, https://www.altro.example/");
        for (String ours : new String[] {"https://www.myono.example", "https://www.altro.example"}) {
            MockHttpServletRequest request = signUp();
            request.addHeader("Origin", ours);
            assertThat(two.fromHere(request)).as(ours).isTrue();
            assertThat(two.fromElsewhere(request)).as(ours).isFalse();
        }
        MockHttpServletRequest foreign = signUp();
        foreign.addHeader("Origin", "https://attacker.example");
        assertThat(two.fromHere(foreign)).isFalse();
        assertThat(two.fromElsewhere(foreign)).isTrue();
    }

    /** V2, V6: ogni valore al suo campo (S-087), e il flash dice la sua pagina (E3). */
    @Test
    @DisplayName("ogni valore tenuto è tagliato al suo campo, e il flash è della registrazione")
    void theKeptValuesAreCutAndAddressed() throws Exception {
        MockHttpServletRequest huge = signUp();
        huge.addHeader("Sec-Fetch-Site", "same-origin");
        huge.setParameter("email", "a".repeat(100_000));
        huge.setParameter("displayName", "b".repeat(100_000));
        Answer answer = answer(huge);
        assertThat(answer.kept.get("email")).hasSize(TextLimits.EMAIL);
        assertThat(answer.kept.get("displayName")).hasSize(TextLimits.DISPLAY_NAME);
        assertThat(answer.flash.getTargetRequestPath()).isEqualTo("/register");
    }

    /** V3: un 302 l'XHR lo seguirebbe, e la pagina d'accesso finirebbe dentro al suo bersaglio. */
    @Test
    @DisplayName("una richiesta htmx riceve HX-Redirect, non un 302 che l'XHR seguirebbe")
    void htmxGetsHxRedirect() throws Exception {
        MockHttpServletRequest htmx = new MockHttpServletRequest("GET", "/dashboard/nutrition");
        htmx.addHeader("HX-Request", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stale.answer(htmx, response);
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/login?expired");
        assertThat(response.getRedirectedUrl()).isNull();
    }

    /**
     * V4, V5, e F2 della verifica del server: sull'accesso «scaduta» è vero; una pagina pubblica torna a sé stessa
     * con la sua query, cancella il cookie morto e non apre una sessione - una per ogni cookie inventato era la
     * memoria riempita da chiunque.
     */
    @Test
    @DisplayName("GET /login con un cookie morto dice «scaduta»; una pagina pubblica torna con la sua query, senza sessione")
    void signInSaysExpiredAndPublicPagesKeepTheirQuery() throws Exception {
        MockHttpServletResponse login = new MockHttpServletResponse();
        stale.answer(new MockHttpServletRequest("GET", "/login"), login);
        assertThat(login.getRedirectedUrl()).isEqualTo("/login?expired");

        MockHttpServletRequest withQuery = dead(new MockHttpServletRequest("GET", "/register"));
        withQuery.setQueryString("lang=en");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stale.answer(withQuery, response);
        assertThat(response.getRedirectedUrl()).isEqualTo("/register?lang=en");
        assertThat(withQuery.getSession(false)).as("nessuna sessione per una pagina pubblica").isNull();
        assertThat(response.getCookie("JSESSIONID")).as("il cookie morto si cancella").isNotNull()
                .extracting(jakarta.servlet.http.Cookie::getMaxAge).isEqualTo(0);
    }

    /**
     * Il rimando alla stessa pagina pubblica copia il percorso della richiesta (13/11, SpotBugs, UNVALIDATED_REDIRECT):
     * un percorso che comincia con {@code //} sarebbe un indirizzo di un altro sito. Oggi non arriva fin qui, perché il
     * firewall di Spring Security rifiuta un indirizzo non normalizzato; il controllo è anche qui, dove si scrive il
     * rimando, perché una protezione sola che sta da un'altra parte è quella che si perde. Con una lista di pagine
     * pubbliche che prende tutto, così il caso arriva davvero al rimando.
     */
    @Test
    @DisplayName("un percorso che comincia con // non diventa un rimando a un altro sito: va all'accesso")
    void aDoubleSlashIsNotFollowed() throws Exception {
        StaleVisit everythingPublic = new StaleVisit(flashMaps, request -> true, HERE + "/");
        for (String path : new String[] {"//altro-sito.example/register", "/\\altro-sito.example/register"}) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            everythingPublic.answer(dead(new MockHttpServletRequest("GET", path)), response);
            assertThat(response.getRedirectedUrl()).as(path).isEqualTo("/login?expired");
        }
    }

    /**
     * S-238, giro 10: un modulo che un altro sito invia dal browser dell'atleta è un 403 dov'è, senza sessione e
     * senza cookie - anche con il solo {@code Origin} - perché il cookie dell'atleta non è partito e qualunque
     * cookie scritto sotto quel nome sostituirebbe il suo. Un collegamento da un altro sito ({@code GET}) invece
     * passa: dopo un rilascio deve arrivare alla sua pagina.
     */
    @Test
    @DisplayName("un modulo da un altro sito: 403 senza sessione né cookie; un link da un altro sito passa")
    void aFormFromAnotherSiteIsRefusedWhereItStands() throws Exception {
        for (String[] foreign : new String[][] {{"Sec-Fetch-Site", "cross-site"}, {"Sec-Fetch-Site", "same-site"},
                {"Origin", "https://attacker.example"}, {"Origin", "null"}}) {
            for (String path : new String[] {"/dashboard", "/register", "/logout"}) {
                MockHttpServletRequest form = new MockHttpServletRequest("POST", path);
                form.addHeader(foreign[0], foreign[1]);
                MockHttpServletResponse response = new MockHttpServletResponse();
                stale.answer(form, response);
                String what = foreign[1] + " POST " + path;
                assertThat(response.getStatus()).as(what).isEqualTo(403);
                assertThat(response.getForwardedUrl()).as(what).isEqualTo("/error/403");
                assertThat(form.getSession(false)).as(what).isNull();
                assertThat(response.getCookies()).as(what).isEmpty();
            }
        }

        MockHttpServletRequest link = dead(new MockHttpServletRequest("GET", "/dashboard"));
        link.addHeader("Sec-Fetch-Site", "cross-site");
        MockHttpServletResponse followed = new MockHttpServletResponse();
        stale.answer(link, followed);
        assertThat(followed.getRedirectedUrl()).isEqualTo("/login?expired");
    }

    /**
     * S-238: un {@code POST} senza cookie non apre una sessione e non cancella niente - un {@code Max-Age=0} scritto
     * a una richiesta che il cookie non l'ha portato cancellerebbe quello che il browser tiene; con un cookie morto,
     * lo cancella invece di sostituirlo con una sessione nuova, anche sulla registrazione che non dice da dove viene.
     */
    @Test
    @DisplayName("un POST senza cookie: nessuna sessione e nessun cookie toccato; con un cookie morto, si cancella")
    void aPostClearsOnlyTheCookieItBrought() throws Exception {
        MockHttpServletRequest bare = new MockHttpServletRequest("POST", "/qualunque");
        MockHttpServletResponse untouched = new MockHttpServletResponse();
        stale.answer(bare, untouched);
        assertThat(untouched.getRedirectedUrl()).isEqualTo("/login?expired");
        assertThat(bare.getSession(false)).isNull();
        assertThat(untouched.getCookies()).isEmpty();

        MockHttpServletRequest refused = dead(new MockHttpServletRequest("POST", "/register"));
        MockHttpServletResponse cleared = new MockHttpServletResponse();
        stale.answer(refused, cleared);
        assertThat(cleared.getRedirectedUrl()).isEqualTo("/register?scaduta");
        assertThat(refused.getSession(false)).as("nessun flash da tenere: nessuna sessione").isNull();
        assertThat(cleared.getCookie("JSESSIONID")).isNotNull()
                .extracting(jakarta.servlet.http.Cookie::getMaxAge).isEqualTo(0);
    }

    /** Una richiesta con il cookie di una sessione che il server non ha più. */
    private static MockHttpServletRequest dead(MockHttpServletRequest request) {
        request.setRequestedSessionId("morta");
        request.setRequestedSessionIdValid(false);
        return request;
    }

    private record Answer(FlashMap flash, Map<String, String> kept) {
    }

    @SuppressWarnings("unchecked")
    private Answer answer(MockHttpServletRequest request) throws Exception {
        request.setSession(new MockHttpSession());
        stale.answer(request, new MockHttpServletResponse());
        List<FlashMap> maps = (List<FlashMap>) request.getSession().getAttribute(
                SessionFlashMapManager.class.getName() + ".FLASH_MAPS");
        FlashMap flash = maps == null || maps.isEmpty() ? null : maps.get(0);
        return new Answer(flash, flash == null ? null : (Map<String, String>) flash.get(StaleVisit.KEPT));
    }

    private static MockHttpServletRequest signUp() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/register");
        request.setParameter("email", "giulia@example.com");
        request.setParameter("displayName", "Giulia Rossi");
        request.setParameter("password", "una frase lunga che nessuno indovina");
        return request;
    }
}
