package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * <b>Una seduta sull'agenda si disegna una volta sola, qualunque settimana si stia guardando.</b>
 *
 * <p>Davide, dell'agenda: <i>«questa schermata è un casino, ripete le stesse cose e non si capisce a
 * cosa dovrebbe servire»</i>. La griglia della settimana e l'elenco sotto di lei si sono divisi le
 * sedute per giorni (R1): la griglia ha la sua settimana, l'elenco quello che lei non mostra.
 *
 * <p><b>Ma il confine era scritto sulla settimana di oggi</b>, e la griglia da settembre si sfoglia:
 * sulla settimana prossima le sue sedute stavano nella griglia, con il loro cerchio, e anche
 * nell'elenco «oltre la settimana», con una seconda serie di comandi — il difetto di Davide, rinato
 * a una freccia di distanza. Il confine lo decide adesso la settimana in pagina, in Java e in un
 * posto solo (la critica del piano, S2): una seconda regola nel template avrebbe letto un secondo
 * «oggi».
 *
 * <p><b>E le sedute rimaste indietro restano</b>: sulla settimana scorsa la griglia disegna il
 * consuntivo, senza cerchio e senza comandi, e una seduta né fatta né saltata ha solo l'elenco per
 * essere chiusa.
 */
class NothingOnTheAgendaIsDrawnTwiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Mercoledì 7 ottobre 2026: la settimana di oggi va da lunedì 5 a domenica 11. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 7);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions,
            mock(ActivityRepository.class), mock(TrainingPlanService.class), clock(),
            mock(DashboardService.class), mock(MemoryService.class));

    private static AthleteClock clock() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        return clock;
    }

    private static PlannedSession run(LocalDate on) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(SportType.RUNNING, on, null, new BigDecimal("8"), null, null, null);
        return session;
    }

    private static PlannedSession done(LocalDate on) {
        PlannedSession session = run(on);
        session.fulfilledBy(UUID.randomUUID());
        return session;
    }

    private static PlannedSession skipped(LocalDate on) {
        PlannedSession session = run(on);
        session.skip();
        return session;
    }

    /**
     * Martedì della settimana scorsa: una mai chiusa, una fatta, una saltata; giovedì di questa
     * settimana; giovedì e sabato della prossima; fra tre settimane.
     *
     * <p>La fatta, la saltata e quella di questa settimana sono il primo filtro dell'elenco, che una
     * riscrittura aveva lasciato senza prova (verifica delle prove, 26/09): senza di loro ogni seduta
     * delle fixture era {@code PLANNED} e {@code isOverdue}, e togliere il filtro restava verde.
     */
    @BeforeEach
    void theSessions() {
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(
                run(LocalDate.of(2026, 9, 29)),
                done(LocalDate.of(2026, 9, 29)),
                skipped(LocalDate.of(2026, 9, 29)),
                run(LocalDate.of(2026, 10, 8)),
                run(LocalDate.of(2026, 10, 15)),
                run(LocalDate.of(2026, 10, 17)),
                run(LocalDate.of(2026, 10, 29))));
    }

    /** L'elenco accanto alla griglia che mostra la settimana {@code weekOffset} da quella di oggi. */
    private List<LocalDate> outside(int weekOffset) {
        LocalDate shownMonday = LocalDate.of(2026, 10, 5).plusWeeks(weekOffset);
        return planned.outsideTheWeek(ATHLETE, shownMonday).stream()
                .map(PlannedSessionView::plannedOn)
                .toList();
    }

    @Test
    @DisplayName("sulla settimana di oggi l'elenco tiene la settimana prossima e la seduta rimasta indietro")
    void onThisWeekTheListKeepsTheRest() {
        assertThat(outside(0))
                .as("né giovedì 8 (la griglia lo disegna), né la fatta e la saltata (sono storia)")
                .containsExactly(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 15),
                        LocalDate.of(2026, 10, 17), LocalDate.of(2026, 10, 29));
    }

    @Test
    @DisplayName("sfogliata la settimana prossima, le sue sedute stanno nella griglia e non anche nell'elenco")
    void onNextWeekItsSessionsAreDrawnOnce() {
        assertThat(outside(1))
                .as("giovedì 15 e sabato 17 hanno il loro cerchio nella griglia")
                .doesNotContain(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 17))
                .containsExactly(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 29));
        assertThat(outside(3))
                .as("e fra tre settimane lo stesso, con la sua")
                .containsExactly(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 15),
                        LocalDate.of(2026, 10, 17));
    }

    @Test
    @DisplayName("sulla settimana scorsa la seduta rimasta indietro resta nell'elenco: la griglia non ha il suo cerchio")
    void onLastWeekTheOverdueSessionStays() {
        assertThat(outside(-1))
                .as("solo quella mai chiusa: la fatta e la saltata non sono cose da fare")
                .containsExactly(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 10, 15),
                        LocalDate.of(2026, 10, 17), LocalDate.of(2026, 10, 29));
    }
}
