package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionForm;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SkipReason;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * <b>Una seduta passata si cambia per tre giorni, poi è definitiva</b> (Luca, 04/11: «Sedute passate nel calendario
 * possono essere modificabili per 3 giorni, dopodiché diventano definitive»).
 *
 * <p>Fino al 04/11 nessun gesto guardava il giorno della seduta: dal foglio di una riga fuori settimana, dalla carta di un
 * giorno sulla home o dal coach una seduta di un mese fa si correggeva, si saltava, si rimetteva e si toglieva. La regola
 * sta nel servizio, e la pagina toglie i comandi.
 */
class APastSessionIsFinalAfterThreeDaysTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 4);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlannedSessionService planned;

    APastSessionIsFinalAfterThreeDaysTest() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        planned = new PlannedSessionService(sessions, mock(ActivityRepository.class), mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class));
    }

    private PlannedSession on(LocalDate day) {
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, day, null, null, null, null, "lento");
        when(sessions.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        return run;
    }

    private static PlannedSessionForm form(LocalDate day, String note) {
        return new PlannedSessionForm(day.toString(), null, "RUNNING", null, null, null, note, null);
    }

    @Test
    @DisplayName("tre giorni fa si corregge, si salta e si rimette")
    void threeDaysAgoStillChanges() {
        LocalDate threeDaysAgo = TODAY.minusDays(3);
        assertThat(PlannedSession.isFinal(threeDaysAgo, TODAY)).isFalse();

        PlannedSession run = on(threeDaysAgo);
        assertThat(planned.update(ATHLETE, run.getId(), form(threeDaysAgo, "corretta"))).isNull();
        assertThat(run.getNote()).isEqualTo("corretta");
        assertThat(planned.skip(ATHLETE, run.getId())).isNull();
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
        assertThat(planned.reopen(ATHLETE, run.getId())).isNull();
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(1))).isNull();
        assertThat(run.getPlannedOn()).isEqualTo(TODAY.plusDays(1));

        PlannedSession other = on(threeDaysAgo);
        planned.remove(ATHLETE, other.getId());
        verify(sessions).delete(other);
    }

    @Test
    @DisplayName("quattro giorni fa è definitiva: niente cambia, e il servizio dice perché")
    void fourDaysAgoIsFinal() {
        LocalDate fourDaysAgo = TODAY.minusDays(4);
        assertThat(PlannedSession.isFinal(fourDaysAgo, TODAY)).isTrue();

        PlannedSession run = on(fourDaysAgo);
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY, "spostata"))).isEqualTo("planned.error.final");
        assertThat(run.getNote()).isEqualTo("lento");
        assertThat(run.getPlannedOn()).isEqualTo(fourDaysAgo);
        assertThat(planned.skip(ATHLETE, run.getId())).isEqualTo("planned.error.final");
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(1))).isEqualTo("planned.error.final");
        assertThat(run.getPlannedOn()).isEqualTo(fourDaysAgo);

        PlannedSession skipped = on(fourDaysAgo);
        skipped.skip();
        assertThat(planned.reopen(ATHLETE, skipped.getId())).isEqualTo("planned.error.final");
        assertThat(skipped.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
    }

    @Test
    @DisplayName("una seduta non si sposta nel passato definitivo, neanche dal foglio «Quando»")
    void nothingIsMovedIntoTheFinalPast() {
        PlannedSession run = on(TODAY.plusDays(2));
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY.minusDays(4), "lento")))
                .isEqualTo("planned.error.final");
        assertThat(run.getPlannedOn()).isEqualTo(TODAY.plusDays(2));
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY.minusDays(3), "lento"))).isNull();
    }

    /**
     * Il foglio «Quando» che cambia il giorno è l'atleta che sposta la seduta (30/11, Luca: le sedute spostate a mano
     * restano in ogni riscrittura del piano): fino ad allora spostava senza segnarlo, e una riscrittura la rimetteva. Il
     * coach che cambia la seduta in chat no: il giorno è suo.
     */
    @Test
    @DisplayName("il foglio «Quando» che cambia il giorno la segna spostata a mano; lo stesso giorno, o il coach, no")
    void theSheetMovesByHand() {
        PlannedSession run = on(TODAY.plusDays(2));
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY.plusDays(2), "lento"))).isNull();
        assertThat(run.isMovedByHand()).as("lo stesso giorno: niente spostato").isFalse();
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY.plusDays(3), "lento"))).isNull();
        assertThat(run.isMovedByHand()).as("un giorno nuovo dal foglio dell'atleta").isTrue();

        PlannedSession byTheCoach = on(TODAY.plusDays(2));
        assertThat(planned.update(ATHLETE, byTheCoach.getId(), form(TODAY.plusDays(4), "lento"), false)).isNull();
        assertThat(byTheCoach.isMovedByHand()).as("il giorno l'ha scelto il coach").isFalse();
        // E una già spostata a mano, poi spostata dal coach: il giorno ora è suo (revisione del 30/11).
        assertThat(planned.update(ATHLETE, run.getId(), form(TODAY.plusDays(5), "lento"), false)).isNull();
        assertThat(run.isMovedByHand()).as("spostata dal coach dopo l'atleta").isFalse();
    }

    /**
     * «Elimina» resta, come per una gara passata (DECISIONI 2026-11-04 (8), confermato da Luca il 04/11): non è una
     * correzione, e una seduta scritta per sbaglio nel passato altrimenti non se ne andrebbe più.
     */
    @Test
    @DisplayName("una seduta definitiva si toglie ancora")
    void aFinalSessionStillGoes() {
        PlannedSession run = on(TODAY.minusDays(10));
        planned.remove(ATHLETE, run.getId());
        verify(sessions).delete(run);
    }

    /**
     * Il riquadro «perché l'hai saltata?» resta: è il racconto di com'è andata, come il risultato di una gara passata, e
     * «l'ho spostata» la porta a oggi o dopo - come fa il riorganizzatore con una seduta saltata da recuperare.
     */
    @Test
    @DisplayName("il «perché l'hai saltata?» risponde anche su una seduta definitiva")
    void theWhyBoxStillAnswers() {
        PlannedSession run = on(TODAY.minusDays(5));
        assertThat(planned.explainSkip(ATHLETE, run.getId(), SkipReason.UNEXPECTED, "imprevisto", null)).isTrue();
        assertThat(run.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
    }
}
