package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.GymBriefForm;
import app.myono.dto.PlanSaveForm;
import app.myono.view.GymPages;

/**
 * <b>Una scheda fatta per un'altra strada dimentica il foglio</b> (revisione dell'08/12). «Carica la scheda che hai fatto»
 * lascia nella sessione dov'era il foglio, e solo «Crea scheda» lo consumava: chi da lì andava all'ingresso - o a «Me la
 * scrive Myono», o metteva la scheda in calendario - lo lasciava lì, e la scheda scritta dopo, entro mezz'ora, finiva sul
 * foglio invece che sulla sua pagina.
 */
class ACardMadeElsewhereForgetsTheSheetTest {

    @Test
    @DisplayName("una scheda creata per l'ingresso dimentica il foglio: quella dopo va alla sua pagina")
    void theWelcomeForgetsTheSheet() {
        GymPages.Server server = new GymPages.Server();
        UUID created = UUID.randomUUID();
        when(server.plans.createStarted(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of(created));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ManualActivityController.LOADING_A_CARD,
                new ManualActivityController.LoadingACard("/sessions", Instant.now()));

        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), 2,
                new RedirectAttributesModelMap(), session)).isEqualTo("redirect:/welcome/plan?giorni=2#giorni-scheda");
        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), null,
                new RedirectAttributesModelMap(), session)).isEqualTo("redirect:/plans/" + created);
    }
}
