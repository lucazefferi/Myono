package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * La barra «per seduta» della home porta il giorno dell'atleta (scan, giro 3, S-165).
 *
 * <p>La stampava in UTC: una corsa alle 00:30 di Roma del 24 usciva «23/09», accanto al grafico
 * settimanale che usa già il fuso dell'atleta.
 */
class ASessionBarCarriesTheAthletesDayTest {

    @Test
    void aRunAfterMidnightInRomeIsLabelledWithRomesDay() {
        UUID athlete = UUID.randomUUID();
        ZoneId rome = ZoneId.of("Europe/Rome");
        ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
        when(activities.recentSessionDistances(eq(athlete), anyInt(), anyInt())).thenReturn(List.of(
                new ActivityQueryRepository.SessionDistance(
                        ZonedDateTime.of(2026, 9, 24, 0, 30, 0, 0, rome).toInstant(), 8_000)));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(athlete)).thenReturn(rome);

        var bars = new DashboardService(activities, mock(UserDisciplineRepository.class),
                mock(app.hybrx.repository.PlannedSessionRepository.class), clock, mock(app.hybrx.repository.WeekProgressRepository.class))
                .recentSessionVolumes(athlete);

        assertThat(bars).singleElement().extracting(bar -> bar.weekLabel()).isEqualTo("24/09");
    }
}
