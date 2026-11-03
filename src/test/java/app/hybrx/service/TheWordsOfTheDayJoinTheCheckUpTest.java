package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.DailyCheckIn;
import app.hybrx.repository.DailyCheckInRepository;

/**
 * Le parole di «Come stai oggi?» vanno dove andavano «Tue considerazioni» (03/11): nel check-up di oggi, che il coach
 * legge, e lette per le note solo quando sono nuove. Senza il check-up di oggi non si scrive niente: le tiene il foglio
 * fino al salvataggio.
 */
class TheWordsOfTheDayJoinTheCheckUpTest {

    private final UUID athlete = UUID.randomUUID();
    private final LocalDate day = LocalDate.of(2026, 11, 3);
    private final DailyCheckInRepository repository = mock(DailyCheckInRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final SelfReportNotes notes = mock(SelfReportNotes.class);
    private final DailyCheckInService service = new DailyCheckInService(repository, clock, notes);

    @Test
    @DisplayName("con il check-up di oggi: aggiunte sotto quelle di prima, e lette le nuove soltanto")
    void addedUnderTheOldOnes() {
        when(clock.wakingDay(athlete)).thenReturn(day);
        DailyCheckIn row = mock(DailyCheckIn.class);
        when(row.getFeedback()).thenReturn("Dormito poco");
        when(repository.findByKeyUserIdAndKeyCheckInDate(athlete, day)).thenReturn(Optional.of(row));
        when(repository.writeFeedback(athlete, day, "Dormito poco\nSettimana pesante al lavoro")).thenReturn(1);

        assertThat(service.addWords(athlete, "Settimana pesante al lavoro")).isTrue();

        verify(notes, times(1)).readAndRemember(athlete, "Settimana pesante al lavoro", "check-up");
    }

    @Test
    @DisplayName("senza il check-up di oggi: niente scritto, e la risposta lo dice")
    void withoutTheCheckUpNothingIsWritten() {
        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.findByKeyUserIdAndKeyCheckInDate(athlete, day)).thenReturn(Optional.empty());

        assertThat(service.addWords(athlete, "Settimana pesante al lavoro")).isFalse();

        verify(repository, never()).writeFeedback(any(), any(), any());
        verify(notes, never()).readAndRemember(any(), any(), any());
    }

    @Test
    @DisplayName("nel tetto della colonna: se ne vanno le righe più vecchie")
    void theOldestLinesLeaveFirst() {
        String old = "a".repeat(300);
        String joined = DailyCheckInService.joined(old, "b".repeat(300));
        assertThat(joined).hasSizeLessThanOrEqualTo(DailyCheckIn.MAX_FEEDBACK_LENGTH).isEqualTo("b".repeat(300));
        assertThat(DailyCheckInService.joined(null, "ciao")).isEqualTo("ciao");
        assertThat(DailyCheckInService.joined("uno", "due")).isEqualTo("uno\ndue");
    }
}
