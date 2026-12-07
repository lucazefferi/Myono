package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * La posizione si chiede solo dalla pagina della corsa dal vivo (10/10), e ogni risposta ha un'intestazione sola.
 *
 * <p>Il primo progetto aggiungeva uno scrittore per la corsa accanto a quello di Spring: Spring scrive solo se
 * l'intestazione non c'e', e il suo viene prima, quindi la corsa usciva con {@code geolocation=()} e ogni corsa sarebbe
 * stata «senza GPS» (revisione di sicurezza del lotto 1). Qui lo scrittore vero, sulla risposta: la catena intera la
 * prova {@code WebSecurityIT}.
 */
class TheLocationIsOnlyForTheRunTest {

    private static String policyFor(String method, String uri, String query) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setQueryString(query);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new PagePermissions().writeHeaders(request, response);
        assertThat(response.getHeaders(PagePermissions.HEADER)).as("un'intestazione sola").hasSize(1);
        return response.getHeader(PagePermissions.HEADER);
    }

    @Test
    @DisplayName("la pagina della corsa, con o senza parametri, puo' chiedere la posizione e non il microfono")
    void theRunPageMayAskForTheLocation() {
        assertThat(policyFor("GET", "/allenamento/corsa", null))
                .isEqualTo("geolocation=(self), microphone=(), camera=()");
        assertThat(policyFor("GET", "/allenamento/corsa", "sport=TRAIL&seduta=0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b"))
                .isEqualTo(PagePermissions.DURING_A_RUN);
    }

    @Test
    @DisplayName("la pagina delle ripetute dal vivo (lotto 2) chiede la posizione come la corsa")
    void theIntervalsPageMayAskForTheLocation() {
        assertThat(policyFor("GET", "/allenamento/ripetute", "scheda=0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b"))
                .isEqualTo(PagePermissions.DURING_A_RUN);
    }

    @Test
    @DisplayName("ogni altra risposta, la scelta e il salvataggio compresi, ha la regola di sempre: il microfono e la fotocamera")
    void everythingElseKeepsTheRuleOfAlways() {
        for (String[] request : new String[][] {{"GET", "/dashboard"}, {"GET", "/allenamento"}, {"POST", "/allenamento"},
                {"POST", "/api/allenamento/corsa"}, {"POST", "/allenamento/corsa"},
                {"POST", "/api/allenamento/ripetute"}, {"GET", "/allenamento/ripetute/x"}, {"GET", "/allenamento/corsa/x"},
                {"GET", "/error/404"}}) {
            assertThat(policyFor(request[0], request[1], null)).as(request[1])
                    .as("la fotocamera del pasto dal 07/12, su ogni pagina: la home arriva anche senza ricaricare, e tiene "
                            + "l'intestazione della pagina da cui si parte")
                    .isEqualTo("microphone=(self), geolocation=(), camera=(self)");
        }
    }

    @Test
    @DisplayName("un'intestazione gia' scritta non si raddoppia")
    void anExistingHeaderIsNotDoubled() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/allenamento/corsa");
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setHeader(PagePermissions.HEADER, PagePermissions.EVERYWHERE);
        new PagePermissions().writeHeaders(request, response);
        assertThat(response.getHeaders(PagePermissions.HEADER)).containsExactly(PagePermissions.EVERYWHERE);
    }
}
