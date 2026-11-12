package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import app.myono.event.NoteToRemember;

/**
 * Una nota pubblicata da dentro una transazione si scrive dopo il commit, su un altro thread.
 *
 * <p><b>Scan S-038.</b> Segnare una gara chiamava il fornitore di embedding dentro la propria
 * transazione: con il fornitore lento ogni richiesta così teneva una connessione del pool per tutta la
 * chiamata, e un errore dell'inserimento della nota faceva saltare anche la gara.
 */
class ANoteIsWrittenAfterTheCommitTest {

    // Fino al 03/10 qui c'era «segnare una gara chiede la nota per dopo il commit»: la gara non scrive
    // piu' nessuna nota (TheDatesTheyMarkedTest.markingARaceLeavesNoNote). Resta la regola sul
    // listener, che vale per ogni nota pubblicata da dentro una transazione.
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
