package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.dto.ResultPrompt;
import app.myono.model.EventKind;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * «Non hai fatto questo allenamento» è la prima carta della Home (13/11).
 *
 * <p>Luca, con la cattura della carta in fondo a «Piano di allenamento» e della carta «Risultato» del test di forza sopra:
 * <i>«Questo messaggio deve stare in alto in home prima della card così se utente inserisce di non averlo fatto sparisce la
 * card dei risultati»</i>. Prima la domanda, poi le carte che la sua risposta cambia; che la risposta tolga la carta lo prova
 * {@code ATestAsksForItsResultTest.aCalledOffTestAsksNothing}.
 */
class TheSkipBoxComesFirstTest {

    @Test
    @DisplayName("la domanda sulla seduta saltata viene prima di «Oggi» e della carta del risultato")
    void theQuestionComesFirst() throws Exception {
        HomePages home = new HomePages();
        when(home.planned.missed(any())).thenReturn(List.of(new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LocalDate.of(2026, 11, 12), null, null, null, null, null, null, PlannedStatus.PLANNED, null, null)));
        when(home.racesWaiting.waitingFor(any(), any())).thenReturn(List.of(new ResultPrompt(UUID.randomUUID(),
                "Test di forza", LocalDate.of(2026, 11, 12), 1, EventKind.TEST, SportType.STRENGTH)));

        String page = home.render(Map.of());

        int question = page.indexOf("class=\"card skip-box\"");
        assertThat(question).as("la domanda c'è").isPositive();
        assertThat(page.indexOf("id=\"sezione-oggi\"")).as("«Oggi» viene dopo").isGreaterThan(question);
        int result = page.indexOf("result-card test-card");
        assertThat(result).as("la carta del risultato c'è").isPositive().isGreaterThan(question);
        assertThat(TemplatePages.element(page, "id=\"sezione-programma\"")).as("e non sta più in «Piano di allenamento»")
                .doesNotContain("skip-box");
    }
}
