package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.TrainingPlanView;
import app.hybrx.dto.WorkoutStart;
import app.hybrx.view.GymPages;
import app.hybrx.view.TemplatePages;

/**
 * <b>«Esegui» su una scheda vuota torna alla scheda, e dice perché.</b>
 *
 * <p>Il servizio non avvia niente ({@code WorkoutSessionServiceTest.anEmptyScheduleStartsNothing});
 * qui la risposta: non la libreria in silenzio, ma la scheda - dove si aggiunge il primo esercizio -
 * con la frase in cima, portata in vista. Ci si arriva solo da una pagina aperta prima che la scheda
 * si svuotasse, o con una richiesta a mano: sulla riga il bottone è spento (verifiche del taglio 4a,
 * 26/09).
 */
class AnEmptyScheduleIsNotRunTest {

    @Test
    @DisplayName("la risposta torna alla scheda con «una scheda senza esercizi non si esegue»")
    void itComesBackToTheScheduleSayingWhy() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView empty = GymPages.vuota();
        when(server.sessions.start(GymPages.ATHLETE, empty.id())).thenReturn(WorkoutStart.emptyPlan());

        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.execute(empty.id(), null, null, flash)).isEqualTo("redirect:/plans/" + empty.id());
        Map<String, Object> carried = new HashMap<>(flash.getFlashAttributes());
        assertThat(carried).containsEntry("builderError", "plan.run.empty");

        String page = GymPages.planPage(server.open(empty, null, carried));
        String top = page.substring(0, page.indexOf("id=\"plan-read\""));
        assertThat(TemplatePages.element(top, "data-arrive-here")).as("in cima, portata in vista")
                .contains("Una scheda senza esercizi non si esegue");
    }

    @Test
    @DisplayName("una scheda che non c'è torna a «Scegli la scheda» (era la libreria, fino al 24/10)")
    void aMissingScheduleGoesToTheChoice() {
        GymPages.Server server = new GymPages.Server();
        UUID gone = UUID.randomUUID();
        when(server.sessions.start(GymPages.ATHLETE, gone)).thenReturn(WorkoutStart.noSuchPlan());
        RedirectAttributesModelMap flash = new RedirectAttributesModelMap();
        assertThat(server.controller.execute(gone, null, null, flash)).isEqualTo("redirect:/allenamento");
        assertThat(flash.getFlashAttributes()).isEmpty();
    }
}
