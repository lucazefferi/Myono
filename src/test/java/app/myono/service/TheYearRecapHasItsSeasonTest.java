package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.NoSuchElementException;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import app.myono.config.CacheConfig;
import app.myono.dto.AthleteNow;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.YearRecapRepository;

/** «Il tuo 2026» (27/12): the days it is shown, the year it tells on each, and the workouts it needs. */
class TheYearRecapHasItsSeasonTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ANOTHER = UUID.randomUUID();

    private static final YearRecapRepository YEAR = mock(YearRecapRepository.class);

    @Configuration
    @EnableCaching
    @Import(CacheConfig.class)
    static class Recaps {
        @Bean
        YearRecapService yearRecapService() {
            return service();
        }

        @Bean
        DashboardService dashboardService() {
            return mock(DashboardService.class);
        }
    }

    private static YearRecapService service() {
        return new YearRecapService(YEAR, mock(TelemetryQueryRepository.class), mock(UserService.class),
                mock(HeartRateZoneCalculator.class), mock(MuscleWork.class), mock(HistoryAndRecordsService.class));
    }

    @BeforeEach
    void anEmptyYear() {
        reset(YEAR);
    }

    @Test
    @DisplayName("dal 27 dicembre al 15 gennaio compresi, e a gennaio racconta l'anno prima")
    void theSeason() {
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2026, 12, 26))).isEmpty();
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2026, 12, 27))).hasValue(2026);
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2026, 12, 31))).hasValue(2026);
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2027, 1, 1))).hasValue(2026);
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2027, 1, 15))).hasValue(2026);
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2027, 1, 16))).isEmpty();
        assertThat(YearRecapService.yearToldOn(LocalDate.of(2027, 7, 1))).isEmpty();
    }

    @Test
    @DisplayName("nello stesso istante vale il giorno di ciascun atleta")
    void theDayIsTheAthletes() {
        Instant evening = Instant.parse("2026-12-26T23:30:00Z");

        assertThat(YearRecapService.yearToldOn(AthleteNow.at(ROME, evening).today())).hasValue(2026);
        assertThat(YearRecapService.yearToldOn(AthleteNow.at(ZoneId.of("America/New_York"), evening).today())).isEmpty();
    }

    @Test
    @DisplayName("fuori stagione non c'è un anno da raccontare")
    void outsideTheSeason() {
        AthleteNow summer = AthleteNow.at(ROME, Instant.parse("2026-07-01T10:00:00Z"));

        assertThatThrownBy(() -> service().of(ATHLETE, summer)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("servono dieci allenamenti, contati da una mezzanotte all'altra dell'atleta")
    void tenWorkouts() {
        Instant from = Instant.parse("2025-12-31T23:00:00Z");
        Instant to = Instant.parse("2026-12-31T23:00:00Z");
        when(YEAR.workoutsUpTo(ATHLETE, from, to, 10)).thenReturn(9);
        when(YEAR.workoutsUpTo(ANOTHER, from, to, 10)).thenReturn(10);

        assertThat(service().enough(ATHLETE, 2026, ROME)).isFalse();
        assertThat(service().enough(ANOTHER, 2026, ROME)).isTrue();
    }

    @Test
    @DisplayName("la Home lo chiede una volta sola per atleta, e di nuovo quando i suoi numeri cambiano: un allenamento, una gara")
    void theAnswerIsKeptUntilTheWorkoutsChange() {
        when(YEAR.workoutsUpTo(any(), any(), any(), anyInt())).thenReturn(10);
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Recaps.class)) {
            YearRecapService recaps = context.getBean(YearRecapService.class);
            assertThat(recaps.enough(ATHLETE, 2026, ROME)).isTrue();
            assertThat(recaps.enough(ATHLETE, 2026, ROME)).isTrue();
            assertThat(recaps.enough(ANOTHER, 2026, ROME)).isTrue();
            verify(YEAR, times(1)).workoutsUpTo(eq(ATHLETE), any(), any(), anyInt());

            when(YEAR.workoutsUpTo(any(), any(), any(), anyInt())).thenReturn(0);
            Cache pages = context.getBean(CacheManager.class).getCache(CacheConfig.YEAR_RECAP);
            pages.put(ATHLETE, "the page of before");
            pages.put(ANOTHER, "the page of before");
            context.getBean(DashboardService.class).invalidate(ATHLETE);

            assertThat(pages.get(ATHLETE)).as("anche la pagina si rifà").isNull();
            assertThat(pages.get(ANOTHER)).isNotNull();

            assertThat(recaps.enough(ATHLETE, 2026, ROME)).as("dopo «Ricomincia da zero»").isFalse();
            assertThat(recaps.enough(ANOTHER, 2026, ROME)).as("l'altro atleta resta in memoria").isTrue();
        }
    }
}
