package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.PlannedSessionForm;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * <b>Uno sport che l'app non ha si scrive col suo nome</b> (Luca, 08/11: <i>«deve esserci la possibilità anche di aggiungere
 * uno sport che non è presente in app, in cui l'atleta scrive il nome dello sport. Esempio, io domenica farò motocross»</i>).
 * «Altro» con il nome: il server lo chiede, lo tiene (V222), le pagine lo scrivono al posto di «Altro sport», il coach lo
 * legge, e la pagina dal vivo lo misura a tempo, senza km.
 */
class AnotherSportHasItsNameTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate SUNDAY = LocalDate.of(2026, 11, 15);

    private PlannedSessionRepository sessions;
    private PlannedSessionService planned;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(SUNDAY.minusDays(1));
        planned = new PlannedSessionService(sessions, mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
                mock(DashboardService.class), mock(MemoryService.class));
    }

    private static PlannedSessionForm other(String name) {
        return new PlannedSessionForm(SUNDAY.toString(), null, "OTHER", null, "90", null, null, null, name);
    }

    @Test
    @DisplayName("«Altro» senza nome si rifiuta con la frase; col nome si scrive, tagliato al limite del campo")
    void theNameIsAskedAndKept() {
        assertThat(planned.schedule(ATHLETE, other(null))).isEqualTo("planned.error.sportName");
        assertThat(planned.schedule(ATHLETE, other("   "))).isEqualTo("planned.error.sportName");
        verify(sessions, never()).save(any());

        assertThat(planned.schedule(ATHLETE, other("  Motocross "))).isNull();
        assertThat(planned.schedule(ATHLETE, other("x".repeat(TextLimits.OTHER_SPORT_NAME + 9)))).isNull();
        ArgumentCaptor<PlannedSession> saved = ArgumentCaptor.forClass(PlannedSession.class);
        verify(sessions, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getSport()).isEqualTo(SportType.OTHER);
        assertThat(saved.getAllValues().get(0).getSportName()).isEqualTo("Motocross");
        assertThat(saved.getAllValues().get(1).getSportName()).hasSize(TextLimits.OTHER_SPORT_NAME);
    }

    @Test
    @DisplayName("una corsa non tiene un nome scritto: il nome e' solo di «Altro»")
    void onlyOtherHasAName() {
        assertThat(planned.schedule(ATHLETE, new PlannedSessionForm(SUNDAY.toString(), null, "RUNNING", "8", null, null,
                null, null, "Motocross"))).isNull();
        ArgumentCaptor<PlannedSession> saved = ArgumentCaptor.forClass(PlannedSession.class);
        verify(sessions).save(saved.capture());
        assertThat(saved.getValue().getSportName()).isNull();

        PlannedSession row = new PlannedSession(ATHLETE);
        row.describe(SportType.OTHER, SUNDAY, null, null, (short) 90, null, null);
        row.nameTheSport("Motocross");
        assertThat(PlannedSessionView.of(row, null).ownName()).isEqualTo("Motocross");
        assertThat(PlannedSessionView.of(row, null).photo(null)).as("la foto «Custom activity»").isEqualTo("other");
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, SUNDAY, null, null, (short) 40, null, null);
        run.nameTheSport("Motocross");
        assertThat(PlannedSessionView.of(run, null).ownName()).isNull();
    }

    @Test
    @DisplayName("il coach legge il nome, con la consegna di giudicarlo per lo sport che e' e di chiedere se non lo riconosce")
    void theCoachReadsTheName() {
        PlannedSession row = new PlannedSession(ATHLETE);
        row.describe(SportType.OTHER, SUNDAY, null, null, (short) 90, null, null);
        row.nameTheSport("Motocross");
        assertThat(ScheduledSessions.ownSport(row)).contains("\"Motocross\"").contains("named by the athlete")
                .contains("ask what it is");
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, SUNDAY, null, null, (short) 60, null, null);
        assertThat(ScheduledSessions.ownSport(gym)).isEmpty();
    }

    @Test
    @DisplayName("dal vivo «Altro sport» si misura a tempo: senza metri si salva, con dei metri e' un corpo che nessuna pagina manda")
    void theLiveOtherSportIsTimeOnly() {
        Instant now = Instant.parse("2026-11-15T12:00:00Z");
        LiveWorkoutService.LiveRun timed = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.OTHER,
                now.minusSeconds(3600), now.minusSeconds(60), 3500, null, 0, now, false);
        assertThat(LiveWorkoutService.check(timed, now)).isEmpty();
        LiveWorkoutService.LiveRun withMeters = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.OTHER,
                now.minusSeconds(3600), now.minusSeconds(60), 3500, 20_000, 0, now, false);
        assertThat(LiveWorkoutService.check(withMeters, now)).contains(LiveWorkoutService.Refusal.INVALID);
    }
}
