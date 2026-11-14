package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

/**
 * <b>Un rimando di HTMX verso la stessa pagina, con un'altra ancora, la ricarica</b> (Luca, 08/11: <i>«Quando creo una
 * scheda con foto o upload la lettura è buggata e va all'infinito, devo ricaricare la pagina per vedere la scheda»</i>).
 *
 * <p>La foto parte da {@code /plans/new?sport=STRENGTH}, e la scheda letta torna a
 * {@code /plans/new?sport=STRENGTH#plan-create-steps}. htmx segue {@code HX-Redirect} con {@code location.href} e tiene
 * accesa l'attesa: verso la stessa pagina con un'altra ancora il browser scorre e basta, e «Sto leggendo il tuo
 * allenamento…» restava lì. Con {@code HX-Refresh} htmx ricarica dopo aver cambiato l'indirizzo, e la scheda letta - nel
 * flash, salvato per quella pagina - arriva.
 */
class ARedirectToTheSamePageReloadsItTest {

    private static MockHttpServletResponse answer(String view, String from) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/plans/import");
        request.addHeader("HX-Request", "true");
        if (from != null) {
            request.addHeader("HX-Current-URL", from);
        }
        FlashMapManager flash = new SessionFlashMapManager();
        request.setAttribute(DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE, flash);
        request.setAttribute(DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE, new org.springframework.web.servlet.FlashMap());
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(HtmxRedirect.answer(view, new RedirectAttributesModelMap(), request, response)).isNull();
        return response;
    }

    @Test
    @DisplayName("dalla pagina della scheda alla stessa pagina con un'altra ancora: HX-Redirect e HX-Refresh")
    void theSamePageIsReloaded() {
        MockHttpServletResponse response = answer("redirect:/plans/new?sport=STRENGTH#plan-create-steps",
                "https://myono.app/plans/new?sport=STRENGTH#foto");

        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(response.getHeader("HX-Redirect")).isEqualTo("/plans/new?sport=STRENGTH#plan-create-steps");
        assertThat(response.getHeader("HX-Refresh")).isEqualTo("true");
    }

    @Test
    @DisplayName("verso un'altra pagina, o senza sapere da dove si parte, solo HX-Redirect: il browser la carica da sé")
    void anotherPageIsJustFollowed() {
        assertThat(answer("redirect:/plans/new?sport=STRENGTH#plan-create-steps", "https://myono.app/plans/new")
                .getHeader("HX-Refresh")).as("un parametro diverso è un'altra pagina").isNull();
        assertThat(answer("redirect:/diet#piano", "https://myono.app/plans/new?sport=STRENGTH")
                .getHeader("HX-Refresh")).isNull();
        assertThat(answer("redirect:/plans/new?sport=STRENGTH#x", null).getHeader("HX-Refresh"))
                .as("senza la pagina di partenza").isNull();
        assertThat(HtmxRedirect.samePage("/plans/new?strada=foto#foto", "non è un indirizzo")).isFalse();
    }
}
