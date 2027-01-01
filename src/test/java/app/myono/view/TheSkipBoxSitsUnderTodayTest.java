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
 * «Non hai fatto questo allenamento» sta sotto il contenuto di «Oggi», dentro la sua carta dal 14/12, prima di «In programma» e della
 * carta del risultato (13/11); dal 15/12 sotto gli avvisi con il bordo magenta.
 *
 * <p>Luca, con la cattura della carta in fondo a «Piano di allenamento» e della carta «Risultato» del test di forza sopra:
 * <i>«Questo messaggio deve stare in alto in home prima della card così se utente inserisce di non averlo fatto sparisce la
 * card dei risultati»</i>, e viste le catture con la carta sopra «Oggi»: <i>«sotto la scheda home»</i>. Prima la domanda, poi
 * le carte che la sua risposta cambia; che la risposta tolga la carta lo prova
 * {@code ATestAsksForItsResultTest.aCalledOffTestAsksNothing}.
 */
class TheSkipBoxSitsUnderTodayTest {

    @Test
    @DisplayName("la domanda sulla seduta saltata sta sotto il contenuto di «Oggi», prima di «In programma» e della carta del risultato")
    void theQuestionComesFirst() throws Exception {
        HomePages home = new HomePages();
        when(home.planned.missed(any())).thenReturn(List.of(new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LocalDate.of(2026, 9, 25), null, null, null, null, null, PlannedStatus.PLANNED, null, null)));
        when(home.racesWaiting.waitingFor(any(), any())).thenReturn(List.of(new ResultPrompt(UUID.randomUUID(),
                "Test di forza", LocalDate.of(2026, 9, 25), 1, EventKind.TEST, SportType.STRENGTH)));

        String page = home.render(Map.of());

        int question = page.indexOf("class=\"card skip-box\"");
        assertThat(question).as("la domanda c'è").isPositive();
        String today = TemplatePages.element(page, "id=\"sezione-oggi\"");
        assertThat(today).as("dentro la carta «Oggi» (14/12)").contains("skip-box");
        assertThat(TheNoticesSitUnderTodayTest.endOfToday(page)).as("sotto il suo contenuto").isLessThan(question);
        int comingUp = page.indexOf("id=\"in-programma\"");
        assertThat(comingUp < 0 || comingUp > question).as("le carte in programma, sotto la settimana, vengono dopo").isTrue();
        int result = page.indexOf("result-card test-card");
        assertThat(result).as("la carta del risultato c'è").isPositive().isGreaterThan(question);
        assertThat(TemplatePages.element(page, "id=\"sezione-programma\"")).as("e non sta più in «Piano di allenamento»")
                .doesNotContain("skip-box");
    }

    /** Luca, 15/12: «I messaggi con bordo magenta sono più importanti, non hai fatto questo allenamento va sotto». */
    @Test
    @DisplayName("la domanda sulla seduta saltata sta sotto gli avvisi con il bordo magenta")
    void theMagentaNoticesComeFirst() throws Exception {
        HomePages home = new HomePages();
        when(home.planned.missed(any())).thenReturn(List.of(new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LocalDate.of(2026, 9, 25), null, null, null, null, null, PlannedStatus.PLANNED, null, null)));
        when(home.planNudge.asksFor(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), any())).thenReturn(app.myono.service.PlanNudge.Ask.A_PLAN);
        Map<String, Object> flash = Map.of("setupBanners", List.of(new app.myono.dto.SetupBanner("dashboard.weightReminder.title",
                "dashboard.weightReminder", "dashboard.weightReminder.action", "/weight?pesa=true#pesa")));

        String page = home.render(flash);

        int question = page.indexOf("class=\"card skip-box\"");
        assertThat(question).as("la domanda c'è").isPositive();
        assertThat(page.indexOf("class=\"setup-banners\"")).as("la pila della configurazione sopra").isPositive()
                .isLessThan(question);
        assertThat(page.indexOf("id=\"imposta-piano\"")).as("«Imposta il tuo piano» sopra").isPositive().isLessThan(question);
    }
}
