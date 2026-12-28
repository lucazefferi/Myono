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
 * lascia nella sessione dov'era il foglio, e solo «Crea scheda» lo consumava: chi da lì andava a «Me la
 * scrive Myono», o metteva la scheda in calendario, lo lasciava lì, e la scheda scritta dopo, entro mezz'ora, finiva sul
 * foglio invece che sulla sua pagina.
 */
class ACardMadeElsewhereForgetsTheSheetTest {

    @Test
    @DisplayName("una scheda messa nel piano dimentica il foglio: quella dopo va alla sua pagina")
    void theCalendarForgetsTheSheet() {
        GymPages.Server server = new GymPages.Server();
        UUID created = UUID.randomUUID();
        when(server.plans.createStarted(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of(created));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(ManualActivityController.LOADING_A_CARD,
                new ManualActivityController.LoadingACard("/sessions", Instant.now()));
        GymBriefForm calendar = new GymBriefForm();
        calendar.setGymCalendar(true);

        server.controller.createStarted(new PlanSaveForm(), calendar, new RedirectAttributesModelMap(), session);

        assertThat(session.getAttribute(ManualActivityController.LOADING_A_CARD)).isNull();
        assertThat(server.controller.createStarted(new PlanSaveForm(), new GymBriefForm(), new RedirectAttributesModelMap(),
                session)).isEqualTo("redirect:/plans/" + created);
    }
}
