package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.ChatMessage;

/**
 * Una proposta nata in un turno prende il posto del testo del modello: il «sì» dopo deve poter dire una cosa sola. Tranne
 * un allenamento letto da uno screen (10/10): lì il testo è la lettura dei numeri che l'atleta ha chiesto - <i>«questo è
 * il genere di analisi che voglio»</i> - e la domanda viene sotto, con il riepilogo esatto.
 */
class AScreenshotsReadingStaysAboveTheQuestionTest {

    private static final String READING = "Sei ripetute da 800 tra 3:41 e 3:44: costanti, e il battito sale di 6.";

    private static ChatMessage replyAfter(String type) {
        CoachActionTurns turns = mock(CoachActionTurns.class);
        CoachPendingActions.Pending proposal = new CoachPendingActions.Pending(type, "Dalla foto: corsa.", Instant.now());
        // Nessuna proposta prima del turno; quella che il turno ha creato dopo.
        when(turns.current(any(), any())).thenReturn(Optional.empty(), Optional.of(proposal));
        when(turns.confirmationPrompt(any(), any())).thenReturn("Riepilogo:\n\nDalla foto: corsa.\n\nConfermi?");
        return TheAnswerSaysWhatItLookedAtTest.replyTo(READING, ChatTurnContexts.off(), turns);
    }

    @Test
    @DisplayName("un allenamento da una foto: la lettura resta, e il riepilogo con la domanda viene sotto")
    void theReadingStays() {
        assertThat(replyAfter("WORKOUT_PHOTO").getContent())
                .isEqualTo(READING + "\n\nRiepilogo:\n\nDalla foto: corsa.\n\nConfermi?");
    }

    /**
     * Un dolore detto dentro a una domanda (16/10). Luca, in pista: «Sto provando a correre di mesopiede ma mi si strina
     * subito il polpaccio dx, mentre atterrando di tallone sovraccarico il ginocchio». Il coach ha chiamato reportPain, il
     * server ha messo al posto della risposta «Polpaccio, lato destro: quanto fa male adesso, da 1 a 10?», e dopo il
     * numero «Segnato»: la domanda sul mesopiede non ha mai avuto risposta. <i>«La vedi la differenza?»</i>, con accanto
     * la risposta di un altro assistente. La risposta resta, e la scala del dolore viene sotto.
     */
    @Test
    @DisplayName("un dolore dentro a una domanda: la risposta resta, e la domanda del numero viene sotto")
    void theAnswerStaysAboveThePainScale() {
        assertThat(replyAfter("PAIN_RATE").getContent())
                .isEqualTo(READING + "\n\nRiepilogo:\n\nDalla foto: corsa.\n\nConfermi?");
    }

    @Test
    @DisplayName("ogni altra proposta: il riepilogo del server al posto del testo, come prima")
    void everyOtherProposalReplacesTheText() {
        assertThat(replyAfter("GOALS_UPDATE").getContent()).isEqualTo("Riepilogo:\n\nDalla foto: corsa.\n\nConfermi?");
    }
}
