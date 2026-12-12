package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.PlannedSessionForm;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * <b>Ogni disciplina chiede le sue cose</b> (Luca, 05/10: <i>«Per certe discipline non ha senso chiedere la distanza e i
 * minuti tipo CrossFit (al massimo la durata) palestra o OCR. Ogni disciplina deve chiedere le informazioni corrette
 * (corsa camminata trail trekking e nuoto distanza, palestra la scheda da fare, Hyrox numero di stazioni ecc)»</i>).
 * Il foglio mostra i campi della disciplina; il server butta quello che la disciplina non chiede, perche' senza script
 * il foglio li manda tutti.
 */
class EachDisciplineAsksItsOwnTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 5);

    @Test
    @DisplayName("chilometri alle discipline a distanza, una scheda a tutte, stazioni a Hyrox, durata a tutte")
    void theRuleIsOne() {
        for (SportType sport : SportType.plannable()) {
            assertThat(sport.asksDistance()).as(sport.name()).isEqualTo(java.util.Set.of(SportType.RUNNING,
                    SportType.TRAIL, SportType.WALKING, SportType.HIKING).contains(sport));
            assertThat(sport.asksSchedule()).as(sport.name() + ": dal 09/10 ogni disciplina ha le sue schede").isTrue();
            assertThat(sport.asksStations()).as(sport.name()).isEqualTo(sport == SportType.HYROX);
        }
        assertThat(SportType.askedBy("stations")).isEqualTo("HYROX");
        assertThat(SportType.askedBy("distance").split(" ")).contains("RUNNING", "TRAIL")
                .doesNotContain("SWIMMING", "CROSSFIT", "OCR", "HYROX", "STRENGTH");
    }

    @Test
    @DisplayName("un CrossFit con i chilometri rimasti nel modulo si salva con la sola durata")
    void whatTheDisciplineDoesNotAskIsDropped() {
        PlannedSession saved = schedule(new PlannedSessionForm(TODAY.plusDays(1).toString(), null, "CROSSFIT", "8",
                "50", null, null, "6"));
        assertThat(saved.getDistanceKm()).isNull();
        assertThat(saved.getStations()).isNull();
        assertThat(saved.getDurationMin()).isEqualTo((short) 50);
    }

    @Test
    @DisplayName("un Hyrox tiene le stazioni, da 1 a 8")
    void hyroxKeepsItsStations() {
        PlannedSession saved = schedule(new PlannedSessionForm(TODAY.plusDays(1).toString(), null, "HYROX", "8",
                "60", null, null, "4"));
        assertThat(saved.getStations()).isEqualTo((short) 4);
        assertThat(saved.getDistanceKm()).as("i chilometri non li chiede").isNull();

        assertThat(service().schedule(ATHLETE, new PlannedSessionForm(TODAY.plusDays(1).toString(), null, "HYROX",
                null, null, null, null, "9"))).isEqualTo("planned.error.stations");
    }

    @Test
    @DisplayName("una corsa si lega a una scheda di corsa, e una scheda di palestra la rifiuta con la frase (V149)")
    void aSessionTakesAScheduleOfItsSport() {
        java.util.UUID running = java.util.UUID.randomUUID();
        java.util.UUID gym = java.util.UUID.randomUUID();
        PlannedSessionService planned = service();
        when(plans.find(ATHLETE, running)).thenReturn(java.util.Optional.of(new app.myono.dto.TrainingPlanView(running,
                "Ripetute", null, java.util.List.of(), 0, SportType.RUNNING, java.util.List.of())));
        when(plans.find(ATHLETE, gym)).thenReturn(java.util.Optional.of(new app.myono.dto.TrainingPlanView(gym,
                "Gambe", null, java.util.List.of(), 0)));

        assertThat(planned.schedule(ATHLETE, new PlannedSessionForm(TODAY.plusDays(1).toString(), null, "RUNNING",
                "10", "55", gym.toString(), null, null))).isEqualTo("planned.error.planSport");
        assertThat(planned.schedule(ATHLETE, new PlannedSessionForm(TODAY.plusDays(1).toString(), null, "RUNNING",
                "10", "55", running.toString(), null, null))).isNull();
        ArgumentCaptor<PlannedSession> written = ArgumentCaptor.forClass(PlannedSession.class);
        verify(sessions).save(written.capture());
        assertThat(written.getValue().getPlanId()).isEqualTo(running);
    }

    /**
     * Il nuoto è uscito dalle scelte il 12/12, e una nuotata salvata prima si modifica ancora (la disciplina che la seduta ha
     * già passa): la sua scheda di nuoto deve restare. Trovato dalla revisione del ramo: salvare il foglio la staccava.
     */
    @Test
    @DisplayName("una nuotata salvata prima del 12/12 tiene la sua scheda di nuoto quando la si modifica")
    void aSavedSwimKeepsItsCard() {
        java.util.UUID swimCard = java.util.UUID.randomUUID();
        PlannedSessionService planned = service();
        when(plans.find(ATHLETE, swimCard)).thenReturn(java.util.Optional.of(new app.myono.dto.TrainingPlanView(swimCard,
                "Tecnica", null, java.util.List.of(), 0, SportType.SWIMMING, java.util.List.of())));
        PlannedSession swim = new PlannedSession(ATHLETE);
        swim.describe(SportType.SWIMMING, TODAY.plusDays(1), null, null, (short) 45, swimCard, null, null);
        java.util.UUID id = java.util.UUID.randomUUID();
        when(sessions.findByIdAndUserId(id, ATHLETE)).thenReturn(java.util.Optional.of(swim));

        assertThat(planned.update(ATHLETE, id, new PlannedSessionForm(TODAY.plusDays(2).toString(), null, "SWIMMING",
                null, "45", swimCard.toString(), null, null))).isNull();
        assertThat(swim.getSport()).isEqualTo(SportType.SWIMMING);
        assertThat(swim.getPlanId()).isEqualTo(swimCard);
    }

    private PlannedSessionRepository sessions;
    private TrainingPlanService plans;

    private PlannedSessionService service() {
        sessions = mock(PlannedSessionRepository.class);
        plans = mock(TrainingPlanService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        return new PlannedSessionService(sessions, mock(ActivityRepository.class), plans,
                clock, mock(DashboardService.class), mock(MemoryService.class));
    }

    private PlannedSession schedule(PlannedSessionForm form) {
        PlannedSessionService planned = service();
        assertThat(planned.schedule(ATHLETE, form)).isNull();
        ArgumentCaptor<PlannedSession> written = ArgumentCaptor.forClass(PlannedSession.class);
        verify(sessions).save(written.capture());
        return written.getValue();
    }
}
