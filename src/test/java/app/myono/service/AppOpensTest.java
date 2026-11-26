package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
    private final Cache<AppOpens.Visit, Boolean> heard = Caffeine.newBuilder().maximumSize(100)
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

        verify(usage).countAnOpening(athlete, LocalDate.of(2026, 11, 22), Instant.parse("2026-11-22T10:00:00Z"), "IPHONE");
        verify(usage).countAnOpening(athlete, LocalDate.of(2026, 11, 22), Instant.parse("2026-11-22T10:00:00Z"), "WEB");
        verify(uses).count(any(), eq(UsedFeature.OPEN_IPHONE));
        verify(uses).count(any(), eq(UsedFeature.OPEN_WEB));
    }

    @Test
    @DisplayName("uno scambio o una richiesta dello script dopo il silenzio non è un'apertura, e non la consuma")
    void aSwapIsNotAnOpening() {
        assertThat(opens.heard(athlete, false, AppOpens.Device.WEB)).isFalse();
        verify(usage, never()).countAnOpening(any(), any(), any(), any());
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
        verify(usage, times(1)).countAnOpening(any(), any(), any(), any());
    }

    /**
     * Lo stesso iPhone di Davide alternava Safari e l'app (22/11 sera, i log HTTP di Railway: Safari alle 19:36, l'app alle
     * 19:41): con la mezz'ora per atleta l'app aperta cinque minuti dopo non contava, e la pagina «App» diceva iPhone 0.
     */
    @Test
    @DisplayName("la mezz'ora è per atleta e dispositivo: l'app aperta dopo Safari conta, come iPhone")
    void theSilenceIsPerDevice() {
        assertThat(opens.heard(athlete, true, AppOpens.Device.WEB)).isTrue();
        wait(Duration.ofMinutes(5));
        assertThat(opens.heard(athlete, true, AppOpens.Device.IPHONE)).as("l'app, cinque minuti dopo Safari").isTrue();
        wait(Duration.ofMinutes(5));
        assertThat(opens.heard(athlete, true, AppOpens.Device.IPHONE)).as("la stessa app, ancora dentro").isFalse();
        assertThat(opens.heard(athlete, true, AppOpens.Device.WEB)).isFalse();

        verify(uses).count(any(), eq(UsedFeature.OPEN_WEB));
        verify(uses).count(any(), eq(UsedFeature.OPEN_IPHONE));
        verify(usage, times(2)).countAnOpening(any(), any(), any(), any());
    }

    @Test
    @DisplayName("un accesso con la password scrive l'ora dell'ultimo accesso e da dove, e un errore non lo ferma")
    void aSignInIsSeen() {
        opens.signedIn(athlete, AppOpens.Device.ANDROID);
        verify(usage).markSeen(athlete, Instant.parse("2026-11-22T10:00:00Z"), "ANDROID");
        opens.signedIn(athlete, null);
        verify(usage).markSeen(athlete, Instant.parse("2026-11-22T10:00:00Z"), "WEB");
        doThrow(new QueryTimeoutException("lento")).when(usage).markSeen(any(), any(), any());
        opens.signedIn(athlete, AppOpens.Device.IPHONE);
        verify(usage, never()).countAnOpening(any(), any(), any(), any());
    }

    @Test
    @DisplayName("un database che non risponde non rompe la pagina")
    void aFailureIsNotAPageError() {
        doThrow(new QueryTimeoutException("lento")).when(usage).countAnOpening(any(), any(), any(), any());
        assertThat(opens.heard(athlete, true, AppOpens.Device.ANDROID)).isFalse();
        verify(uses, never()).count(any(), any());
    }
}
