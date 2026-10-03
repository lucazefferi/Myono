package app.hybrx.config;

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

import app.hybrx.dto.TextLimits;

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

    private static final String HERE = "https://app.hybrx.example";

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

        MockHttpServletRequest withQuery = new MockHttpServletRequest("GET", "/register");
        withQuery.setQueryString("lang=en");
        MockHttpServletResponse response = new MockHttpServletResponse();
        stale.answer(withQuery, response);
        assertThat(response.getRedirectedUrl()).isEqualTo("/register?lang=en");
        assertThat(withQuery.getSession(false)).as("nessuna sessione per una pagina pubblica").isNull();
        assertThat(response.getCookie("JSESSIONID")).as("il cookie morto si cancella").isNotNull()
                .extracting(jakarta.servlet.http.Cookie::getMaxAge).isEqualTo(0);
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
