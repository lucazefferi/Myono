package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import app.myono.repository.DatabaseSizeRepository;

/**
 * Il volume del database quasi pieno ferma le scritture che fanno crescere i dati (S-008, 14/11), e una sola lettura
 * della misura al minuto basta per tutte le richieste. La query vera la prova {@code TheDatabaseSizeIsReadIT}.
 */
class TheDiskSaysWhenItIsAlmostFullTest {

    private static final long VOLUME = 500L * 1024 * 1024;

    private final AtomicLong nanos = new AtomicLong(1);
    private final DatabaseSizeRepository sizes = mock(DatabaseSizeRepository.class);
    private final DiskSpace disk = new DiskSpace(sizes, VOLUME, nanos::get);

    @Test
    @DisplayName("sotto l'85% del volume non blocca, dall'85% sì")
    void fromEightyFivePercentItIsFull() {
        when(sizes.bytes()).thenReturn(VOLUME * DiskSpace.FULL_FROM_PERCENT / 100 - 1);
        assertThat(disk.almostFull()).isFalse();

        when(sizes.bytes()).thenReturn(VOLUME * DiskSpace.FULL_FROM_PERCENT / 100);
        nanos.addAndGet(DiskSpace.READ_EVERY.toNanos());
        assertThat(disk.almostFull()).isTrue();
    }

    @Test
    @DisplayName("la misura si legge una volta al minuto, non a ogni richiesta")
    void theSizeIsReadOnceAMinute() {
        when(sizes.bytes()).thenReturn(1L);
        for (int i = 0; i < 50; i++) {
            disk.almostFull();
            nanos.addAndGet(Duration.ofSeconds(1).toNanos());
        }
        verify(sizes, times(1)).bytes();

        nanos.addAndGet(Duration.ofSeconds(11).toNanos());
        disk.almostFull();
        verify(sizes, times(2)).bytes();
    }

    @Test
    @DisplayName("una misura che non si legge lascia quella di prima, e non diventa un 500")
    void anUnreadableSizeKeepsTheLastOne() {
        when(sizes.bytes()).thenReturn(VOLUME);
        assertThat(disk.almostFull()).isTrue();

        when(sizes.bytes()).thenThrow(new DataAccessResourceFailureException("down"));
        nanos.addAndGet(DiskSpace.READ_EVERY.toNanos());
        assertThat(disk.almostFull()).as("la misura di prima").isTrue();
    }

    @Test
    @DisplayName("un volume non detto non blocca niente")
    void noVolumeNoBlock() {
        when(sizes.bytes()).thenReturn(VOLUME);
        assertThat(new DiskSpace(sizes, 0, nanos::get).almostFull()).isFalse();
    }
}
