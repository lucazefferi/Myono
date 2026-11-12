package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Activity;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TelemetryQueryRepository;

/**
 * Chi legge il tempo dall'attività stessa legge quello in movimento.
 *
 * <p>Davide, 25/09, con una ripetuta: «ho stoppato il timer nei riposi tra ripetute. Garmin legge
 * effettivi 28 min ma app prende il tempo totale». Ogni attività ha due tempi, il trascorso con le
 * pause ({@code duration_s}, 36:23) e quello del timer ({@code moving_time_s}, 28:59); il passo
 * usava già il secondo, la pagina e i minuti della seduta chiusa il primo. Le query hanno la loro
 * prova sul database vero ({@code TheWorkingTimeIsReadFromTheDatabaseIT}).
 */
class TheWorkingTimeIsTheOneShownTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static Activity theRepeats() {
        Activity run = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-09-25T06:00:00Z"), "RUNNING");
        run.setDistanceMeters(new BigDecimal("6000.0"));
        run.setDurationSeconds(2183);
        run.setMovingTimeSeconds(1739);
        run.setAvgPaceSecondsPerKm(new BigDecimal("289.8"));
        return run;
    }

    @Test
    @DisplayName("the activity page shows the moving time")
    void theActivityPage() {
        Activity run = theRepeats();
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(run.getId(), ATHLETE)).thenReturn(run);
        UserService users = mock(UserService.class);
        app.myono.dto.AthleteProfile profile = mock(app.myono.dto.AthleteProfile.class);
        when(profile.effectiveMaxHr()).thenReturn(190);
        when(users.getProfile(ATHLETE)).thenReturn(profile);
        TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
        when(telemetry.secondsPerHeartRateZone(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any())).thenReturn(new int[5]);
        ActivityQueryService queries = new ActivityQueryService(mock(ActivityQueryRepository.class),
                telemetry, activities, users, new HeartRateZoneCalculator(),
                mock(app.myono.repository.ActivityLapRepository.class));

        assertThat(queries.detail(run.getId(), ATHLETE).durationSeconds()).isEqualTo(1739);
    }

    @Test
    @DisplayName("the session closed by that workout records its moving minutes")
    void theClosedSession() {
        Activity run = theRepeats();

        assertThat(PlannedSessionService.minutesOf(run)).isEqualTo(29);
        assertThat(PlannedSessionService.RecordedActivity.of(run).durationMin()).isEqualTo(29);
    }
}
