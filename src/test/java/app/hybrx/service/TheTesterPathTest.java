package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.AgreementRepository;
import app.hybrx.repository.AgreementRepository.Accepted;
import app.hybrx.service.TesterAgreements.Card;
import app.hybrx.service.TesterAgreements.Outcome;

/**
 * Le regole del percorso del test (07/11, DA-FARE §67b): l'NDA per prima e con due spunte, una card alla volta e in ordine,
 * l'ultima con «Accetto le condizioni» che chiude il percorso con la versione accanto alla data, e un testo cambiato che
 * diventa una nota invece di un percorso da rifare.
 */
class TheTesterPathTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-07T09:42:00Z");

    private final AgreementRepository repository = mock(AgreementRepository.class);
    private final TesterAgreements path = new TesterAgreements(repository);

    private void accepted(Card... cards) {
        Map<String, Accepted> rows = new HashMap<>();
        for (Card card : cards) {
            rows.put(card.name(), new Accepted(1, NOW));
        }
        when(repository.accepted(ATHLETE)).thenReturn(rows);
    }

    @Test
    @DisplayName("l'NDA è la prima, e senza tutte e due le spunte non si scrive niente")
    void theNdaFirstWithTwoTicks() {
        accepted();
        assertThat(path.firstMissing(ATHLETE)).contains(Card.NDA);
        assertThat(path.accept(ATHLETE, Card.NDA, true, false, NOW)).isEqualTo(Outcome.NEEDS_TICK);
        assertThat(path.accept(ATHLETE, Card.DAILY, true, true, NOW)).as("fuori ordine").isEqualTo(Outcome.OUT_OF_ORDER);
        verify(repository, never()).accept(any(), anyString(), anyInt(), any());

        assertThat(path.accept(ATHLETE, Card.NDA, true, true, NOW)).isEqualTo(Outcome.NEXT);
        verify(repository).accept(ATHLETE, "NDA", 1, NOW);
    }

    @Test
    @DisplayName("l'ultima chiede «Accetto le condizioni», e chiude il percorso con la versione")
    void theLastClosesThePath() {
        accepted(Card.NDA, Card.DAILY, Card.REPORT);
        assertThat(path.accept(ATHLETE, Card.SHARE, false, false, NOW)).isEqualTo(Outcome.NEEDS_TICK);
        verify(repository, never()).finish(any(), anyString(), any());

        assertThat(path.accept(ATHLETE, Card.SHARE, true, false, NOW)).isEqualTo(Outcome.DONE);
        verify(repository).finish(ATHLETE, TesterAgreements.VERSION, NOW);
    }

    @Test
    @DisplayName("tutte accettate: niente che manchi, e una card già accettata non si riaccetta")
    void allDone() {
        accepted(Card.values());
        assertThat(path.firstMissing(ATHLETE)).isEmpty();
        assertThat(path.accept(ATHLETE, Card.REPORT, true, true, NOW)).isEqualTo(Outcome.OUT_OF_ORDER);
    }

    @Test
    @DisplayName("un testo con una versione nuova è una nota, solo per chi l'aveva accettato in una di prima")
    void aChangedTextIsANote() {
        Map<String, Accepted> rows = Map.of("NDA", new Accepted(1, NOW), "DAILY", new Accepted(1, NOW));
        Map<Card, Integer> current = new EnumMap<>(Card.class);
        for (Card card : Card.values()) {
            current.put(card, 1);
        }
        assertThat(TesterAgreements.changedOf(rows, current)).isEmpty();
        current.put(Card.NDA, 2);
        current.put(Card.SHARE, 2);
        assertThat(TesterAgreements.changedOf(rows, current)).as("la SHARE non l'aveva ancora accettata")
                .containsExactly(Card.NDA);
    }

    @Test
    @DisplayName("la nota letta su un testo che non è cambiato non scrive niente")
    void readingANoteThatIsNotThere() {
        accepted(Card.values());
        path.readTheChange(ATHLETE, Card.NDA, NOW);
        verify(repository, never()).accept(eq(ATHLETE), anyString(), anyInt(), any());
    }
}
