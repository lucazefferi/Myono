package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.SleepAverage;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.HealthSleepRepository;
import app.myono.repository.HealthStepsRepository;

/**
 * Passi e sonno si tengono dodici mesi, e il sonno si mostra come media di quei dodici mesi.
 *
 * <p>S-188, Davide 25/09. Prima si leggevano le ultime 14 righe e le altre restavano per sempre
 * senza lettori: 365 notti l'anno per atleta, e il sonno è un dato sanitario (art. 9).
 */
class StepsAndSleepAreKeptTwelveMonthsTest {

    private static final LocalDate A_YEAR_AGO = LocalDate.now(ZoneId.of("Europe/Rome")).minusMonths(12);

    @Test
    @DisplayName("the nightly purge drops steps older than twelve months")
    void stepsOlderThanAYearGo() {
        HealthStepsRepository steps = mock(HealthStepsRepository.class);

        new HealthStepsService(steps, mock(HealthConsentRepository.class), true).purgeOld();

        verify(steps).deleteBefore(eq(A_YEAR_AGO), anyInt());
    }

    @Test
    @DisplayName("and sleep older than twelve months, the same twelve")
    void sleepOlderThanAYearGoes() {
        HealthSleepRepository sleep = mock(HealthSleepRepository.class);

        new HealthSleepService(sleep, mock(HealthConsentRepository.class), true).purgeOld();

        verify(sleep).deleteBefore(eq(A_YEAR_AGO), anyInt());
    }

    @Test
    @DisplayName("the sleep average covers the twelve months kept, and nothing with the pilot off")
    void theAverageCoversTheYearKept() {
        UUID athlete = UUID.randomUUID();
        HealthSleepRepository sleep = mock(HealthSleepRepository.class);
        when(sleep.averageSince(athlete, A_YEAR_AGO)).thenReturn(Optional.of(new SleepAverage(432, 200)));

        assertThat(new HealthSleepService(sleep, mock(HealthConsentRepository.class), true)
                .yearAverage(athlete)).contains(new SleepAverage(432, 200));
        assertThat(new HealthSleepService(sleep, mock(HealthConsentRepository.class), false)
                .yearAverage(athlete)).isEmpty();
        assertThat(new SleepAverage(432, 200).hours()).isEqualTo(7);
        assertThat(new SleepAverage(432, 200).minutesPastTheHour()).isEqualTo(12);
    }

    /** Revisione del 22/11: il grafico del check-up leggeva le notti anche a pilota spento, e diceva «Rilevato». */
    @Test
    @DisplayName("the nights of the check-up chart follow the pilot too: none with the pilot off")
    void theChartNightsFollowThePilot() {
        UUID athlete = UUID.randomUUID();
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 22);
        HealthSleepRepository sleep = mock(HealthSleepRepository.class);
        when(sleep.nightsBetween(athlete, from, to))
                .thenReturn(java.util.List.of(new app.myono.dto.HealthSleepView("apple-health", to, "Europe/Rome", 420)));

        assertThat(new HealthSleepService(sleep, mock(HealthConsentRepository.class), true)
                .nightsBetween(athlete, from, to)).hasSize(1);
        assertThat(new HealthSleepService(sleep, mock(HealthConsentRepository.class), false)
                .nightsBetween(athlete, from, to)).isEmpty();
    }
}
