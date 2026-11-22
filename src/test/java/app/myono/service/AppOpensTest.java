package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.model.UsedFeature;
import app.myono.repository.AppUsageRepository;

/**
 * Un'apertura dell'app è la prima pagina intera dopo mezz'ora di silenzio (V246, {@link AppOpens}): una scrittura per
 * apertura, mai una per richiesta, e un errore del database non rompe la pagina.
 */
class AppOpensTest {

    private final AppUsageRepository usage = mock(AppUsageRepository.class);
    private final FeatureUses uses = mock(FeatureUses.class);
    private final AtomicLong nanos = new AtomicLong();
    private final Cache<UUID, Boolean> heard = Caffeine.newBuilder().maximumSize(100)
            .expireAfterWrite(AppOpens.SILENCE).ticker(nanos::get).build();
    private final AppOpens opens = new AppOpens(usage, uses,
            Clock.fixed(Instant.parse("2026-11-22T10:00:00Z"), AppOpens.ZONE), heard);
    private final UUID athlete = UUID.randomUUID();

    private void wait(Duration time) {
        nanos.addAndGet(time.toNanos());
    }

    @Test
    @DisplayName("dieci pagine di fila sono un'apertura; dopo mezz'ora di silenzio, un'altra")
    void oneOpeningPerSilence() {
        assertThat(opens.heard(athlete, true, AppOpens.Device.IPHONE)).isTrue();
        for (int i = 0; i < 9; i++) {
            wait(Duration.ofMinutes(5));
            assertThat(opens.heard(athlete, true, AppOpens.Device.IPHONE)).isFalse();
        }
        wait(Duration.ofMinutes(31));
        assertThat(opens.heard(athlete, true, AppOpens.Device.WEB)).isTrue();

        verify(usage, times(2)).countAnOpening(athlete, LocalDate.of(2026, 11, 22));
        verify(uses).count(UsedFeature.OPEN_IPHONE);
        verify(uses).count(UsedFeature.OPEN_WEB);
    }

    @Test
    @DisplayName("uno scambio o una richiesta dello script dopo il silenzio non è un'apertura, e non la consuma")
    void aSwapIsNotAnOpening() {
        assertThat(opens.heard(athlete, false, AppOpens.Device.WEB)).isFalse();
        verify(usage, never()).countAnOpening(any(), any());
        assertThat(opens.heard(athlete, true, AppOpens.Device.WEB)).as("la pagina subito dopo sì").isTrue();
    }

    @Test
    @DisplayName("gli scambi tengono vivo il silenzio: chi resta su una pagina un'ora toccando non apre di nuovo")
    void swapsKeepTheVisitAlive() {
        opens.heard(athlete, true, AppOpens.Device.WEB);
        for (int i = 0; i < 6; i++) {
            wait(Duration.ofMinutes(20));
            opens.heard(athlete, false, AppOpens.Device.WEB);
        }
        assertThat(opens.heard(athlete, true, AppOpens.Device.WEB)).isFalse();
        verify(usage, times(1)).countAnOpening(any(), any());
    }

    @Test
    @DisplayName("un database che non risponde non rompe la pagina")
    void aFailureIsNotAPageError() {
        doThrow(new QueryTimeoutException("lento")).when(usage).countAnOpening(any(), any());
        assertThat(opens.heard(athlete, true, AppOpens.Device.ANDROID)).isFalse();
        verify(uses, never()).count(any());
    }
}
