package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «In programma» mostra la giornata intera, non la prima seduta di essa.
 *
 * <p><b>Segnalato cerchiando il riquadro:</b> <i>"perché oggi ho programmato sia camminata che
 * palestra ma mi mostra solo camminata? Più attività programmate nella stessa giornata vanno
 * condensate in una singola pillola"</i>.
 *
 * <p>Il servizio leggeva tre righe e ne restituiva una, {@code get(0)}. Non è un dettaglio di
 * completezza: <i>«oggi — camminata 2 km»</i> è una frase compiuta, si legge come <b>la</b> risposta
 * alla domanda che quel riquadro pone, e chi aveva anche la palestra ci andava senza che niente
 * gliel'avesse ricordato. Una risposta parziale che sembra intera è peggio di nessuna risposta.
 */
class OneDayOnePillTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 15);
    /**
     * Il riquadro si e' trasferito nel frammento della striscia insieme alle colonne che lo aprono —
     * <i>"cliccando le varie giornate nella home deve aprirmi un box uguale a quello «in programma
     * oggi»"</i>. Non e' un ordine diverso: l'etichetta e il riquadro si legano per id, ma la regola
     * che lo mostra e' un {@code +} fra fratelli, quindi i riquadri devono stare tutti insieme — e
     * stanno dove sta il ciclo che li genera.
     */
    private static final Path CARD =
            Path.of("src/main/resources/templates/fragments/week-strip.html");

    private PlannedSessionRepository sessions;
    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        service = new PlannedSessionService(sessions, mock(ActivityRepository.class),
                mock(TrainingPlanService.class), clock, mock(DashboardService.class),
                mock(MemoryService.class));
    }

    private static PlannedSession planned(LocalDate day, LocalTime at, SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, at, null, null, null, null);
        return session;
    }

    /** Il difetto, com'è stato segnalato: due sedute oggi, una sola sullo schermo. */
    @Test
    @DisplayName("due sedute oggi arrivano tutte e due")
    void bothOfTodaysSessionsArrive() {
        when(sessions.nextOpen(eq(ATHLETE), any(LocalDate.class))).thenReturn(List.of(
                planned(TODAY, LocalTime.of(8, 0), SportType.WALKING),
                planned(TODAY, LocalTime.of(18, 30), SportType.STRENGTH)));

        List<PlannedSessionView> day = service.next(ATHLETE);

        assertThat(day).hasSize(2);
        assertThat(day).extracting(PlannedSessionView::sport)
                .as("e nell'ordine in cui la giornata succede")
                .containsExactly(SportType.WALKING, SportType.STRENGTH);
    }

    /**
     * Una giornata e non le tre righe successive. La pillola parla di <b>un giorno</b> — ha una data,
     * un «oggi», un «fra tre giorni» — e due giorni dentro un riquadro che ne nomina uno sarebbero
     * sedute attribuite alla data sbagliata.
     */
    @Test
    @DisplayName("si ferma al primo giorno: quelle di domani non entrano nella pillola di oggi")
    void itStopsAtTheFirstDay() {
        when(sessions.nextOpen(eq(ATHLETE), any(LocalDate.class))).thenReturn(List.of(
                planned(TODAY, LocalTime.of(8, 0), SportType.WALKING),
                planned(TODAY, LocalTime.of(18, 30), SportType.STRENGTH),
                planned(TODAY.plusDays(1), null, SportType.RUNNING)));

        assertThat(service.next(ATHLETE))
                .as("la corsa di domani è un'altra giornata")
                .hasSize(2);
    }

    /** Il primo giorno con qualcosa, che non è per forza oggi. */
    @Test
    @DisplayName("senza niente oggi, la pillola è il prossimo giorno che ha qualcosa")
    void withNothingTodayItIsTheNextDayThatHasSomething() {
        when(sessions.nextOpen(eq(ATHLETE), any(LocalDate.class))).thenReturn(List.of(
                planned(TODAY.plusDays(3), null, SportType.RUNNING),
                planned(TODAY.plusDays(3), null, SportType.STRENGTH),
                planned(TODAY.plusDays(5), null, SportType.RUNNING)));

        assertThat(service.next(ATHLETE)).hasSize(2);
        assertThat(service.next(ATHLETE).get(0).plannedOn()).isEqualTo(TODAY.plusDays(3));
    }

    @Test
    @DisplayName("senza niente in programma, nessuna pillola e nessun errore")
    void withNothingPlannedThereIsNoPill() {
        when(sessions.nextOpen(eq(ATHLETE), any(LocalDate.class))).thenReturn(List.of());

        assertThat(service.next(ATHLETE)).isEmpty();
    }

    /**
     * Il limite della lettura non è più «quante se ne disegnano»: è quante sedute può avere un giorno
     * prima che tagliarne una si veda. Tre erano poche — corsa, palestra e camminata sono una
     * giornata normale, e la quarta riga sarebbe già del giorno dopo.
     */
    @Test
    @DisplayName("la lettura ne prende abbastanza per una giornata piena")
    void theReadFetchesEnoughForAFullDay() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/hybrx/repository/PlannedSessionRepository.java"),
                        StandardCharsets.UTF_8))
                .contains("limit 5");
    }

    /**
     * Una pillola sola, e il giorno scritto una volta: due riquadri che dicono tutti e due «oggi»
     * sono due volte la stessa intestazione per sapere la stessa cosa.
     */
    @Test
    @DisplayName("una carta per seduta (dal 29/09), tutte nel contenitore del giorno")
    void onePillWithARowPerSession() throws IOException {
        String card = Files.readString(CARD, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        assertThat(card)
                .as("un riquadro per giorno, e il giorno e' scritto una volta sola in cima")
                .contains("<div class=\"card next-planned week-plan\"")
                .contains("${plan.nearnessKey(today)}")
                .contains("${plan.dayName(#locale)} + ' ' + ${plan.dayLabel()}");
        // Il ciclo sta su un th:block che non emette un tag suo: da quando ogni seduta porta anche
        // la propria nota, dentro al ciclo ci sono DUE righe e un solo <span> non le conterrebbe
        // entrambe senza metterle sulla stessa riga.
        assertThat(card)
                .as("e il ciclo delle sedute e' dentro, non intorno al riquadro")
                // Dal 10/10 con la condizione accanto: in «In programma» una seduta fatta non c'e' piu'.
                .contains("<th:block th:each=\"booked : ${plan.sessions()}\" th:unless=\"${lead and booked.isDone()}\">")
                // Dal 04/10 ogni seduta apre i dettagli dell'agenda, dallo stesso frammento del pannello: dal 06/10 le
                // sue caselle.
                .contains("~{fragments/planned-actions :: cells(${booked})}");
        assertThat(card)
                .as("un giorno vuoto lo dice, invece di aprire un riquadro senza righe")
                .contains("th:if=\"${plan.isEmpty()}\"");
        // "booked" e non "session": ${session} e' un oggetto di contesto di Thymeleaf, e una
        // variabile di ciclo con quel nome lo copre in silenzio. ReservedTemplateVariableTest lo
        // sorveglia, e ha fermato questa stessa riga.
        assertThat(card).doesNotContain("th:each=\"session :");
    }
}
