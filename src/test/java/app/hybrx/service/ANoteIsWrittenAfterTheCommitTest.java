package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import app.hybrx.event.NoteToRemember;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AthleteEventRepository;

/**
 * La nota di una gara segnata si scrive dopo il commit, su un altro thread.
 *
 * <p><b>Scan S-038.</b> Segnare una gara chiamava il fornitore di embedding dentro la propria
 * transazione: con il fornitore lento ogni richiesta così teneva una connessione del pool per tutta la
 * chiamata, e un errore dell'inserimento della nota faceva saltare anche la gara.
 */
class ANoteIsWrittenAfterTheCommitTest {

    @Test
    @DisplayName("segnare una gara chiede la nota per dopo il commit, e non chiama l'embedding")
    void markingARaceDefersTheNote() {
        UUID athlete = UUID.randomUUID();
        AthleteEventRepository events = mock(AthleteEventRepository.class);
        when(events.save(any(AthleteEvent.class))).thenAnswer(call -> call.getArgument(0));
        MemoryService memory = mock(MemoryService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(LocalDate.of(2026, 9, 23));
        AthleteEventService service = new AthleteEventService(events, clock,
                mock(DashboardService.class), memory);

        service.add(athlete, LocalDate.of(2026, 10, 18), EventKind.RACE, "HYROX Milano", null, null);

        verify(memory).rememberAfterCommit(eq(athlete), anyString(), eq(MemorySource.SELF_REPORT));
        verify(memory, never()).rememberIfNew(any(), anyString(), any());
        verify(memory, never()).remember(any(), anyString(), any());
    }

    @Test
    @DisplayName("chi ascolta la nota lo fa dopo il commit e fuori dal thread della richiesta")
    void theListenerRunsAfterTheCommitOnAnotherThread() throws NoSuchMethodException {
        var listener = MemoryService.class.getMethod("onNoteToRemember", NoteToRemember.class);

        TransactionalEventListener afterCommit = listener.getAnnotation(TransactionalEventListener.class);
        assertThat(afterCommit).isNotNull();
        assertThat(afterCommit.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(listener.getAnnotation(Async.class)).isNotNull();
    }
}
