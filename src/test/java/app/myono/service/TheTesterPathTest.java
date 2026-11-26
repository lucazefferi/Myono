package app.myono.service;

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

import app.myono.repository.AgreementRepository;
import app.myono.repository.AgreementRepository.Accepted;
import app.myono.service.TesterAgreements.Card;
import app.myono.service.TesterAgreements.Outcome;

/**
 * Le regole del percorso del test (07/11, DA-FARE §67b): l'NDA per prima e con due spunte, una card alla volta e in ordine,
 * l'ultima con «Accetto le condizioni» che chiude il percorso con la versione accanto alla data, e un testo cambiato che
 * diventa una nota invece di un percorso da rifare.
 */
class TheTesterPathTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-07T09:42:00Z");
    private static final java.time.LocalDate TODAY = java.time.LocalDate.of(2026, 11, 7);
    private static final TesterAgreements.Identity DAVIDE = new TesterAgreements.Identity(" Davide ", "Rossi",
            java.time.LocalDate.of(1991, 2, 3));

    private final AgreementRepository repository = mock(AgreementRepository.class);
    private final TesterAgreements path = new TesterAgreements(repository);

    private void accepted(Card... cards) {
        Map<String, Accepted> rows = new HashMap<>();
        for (Card card : cards) {
            rows.put(card.name(), new Accepted(card.version(), NOW));
        }
        when(repository.accepted(ATHLETE)).thenReturn(rows);
    }

    @Test
    @DisplayName("l'NDA è la prima, e senza tutte e due le spunte non si scrive niente")
    void theNdaFirstWithTwoTicks() {
        accepted();
        assertThat(path.firstMissing(ATHLETE)).contains(Card.NDA);
        assertThat(path.accept(ATHLETE, Card.NDA, true, false, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.NEEDS_TICK);
        assertThat(path.accept(ATHLETE, Card.DAILY, true, true, DAVIDE, TODAY, NOW)).as("fuori ordine").isEqualTo(Outcome.OUT_OF_ORDER);
        verify(repository, never()).accept(any(), anyString(), anyInt(), any(), any());

        assertThat(path.accept(ATHLETE, Card.NDA, true, true, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.NEXT);
        verify(repository).accept(ATHLETE, "NDA", Card.NDA.version(), NOW,
                new AgreementRepository.Identity("Davide", "Rossi", java.time.LocalDate.of(1991, 2, 3)));
    }

    @Test
    @DisplayName("l'NDA chiede nome, cognome e una data di nascita che regge, o non si scrive niente")
    void theNdaSaysWho() {
        accepted();
        java.time.LocalDate born = java.time.LocalDate.of(1991, 2, 3);
        assertThat(path.accept(ATHLETE, Card.NDA, true, true, new TesterAgreements.Identity(" ", "Rossi", born), TODAY, NOW))
                .isEqualTo(Outcome.NEEDS_IDENTITY);
        assertThat(path.accept(ATHLETE, Card.NDA, true, true, new TesterAgreements.Identity("Davide", "Rossi", null), TODAY,
                NOW)).isEqualTo(Outcome.NEEDS_IDENTITY);
        assertThat(path.accept(ATHLETE, Card.NDA, true, true,
                new TesterAgreements.Identity("Davide", "Rossi", TODAY.plusDays(1)), TODAY, NOW))
                .as("nato domani non è una data che regge").isEqualTo(Outcome.NEEDS_IDENTITY);
        assertThat(path.accept(ATHLETE, Card.NDA, true, true,
                new TesterAgreements.Identity("D".repeat(61), "Rossi", born), TODAY, NOW))
                .as("più lungo della colonna").isEqualTo(Outcome.NEEDS_IDENTITY);
        verify(repository, never()).accept(any(), anyString(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("sotto i sedici anni non si accetta l'NDA, e non si scrive niente; dai sedici sì")
    void tooYoungCannotSign() {
        // Luca, 26/11: «Abbassa il limite di iscrizione all'applicazione a 16 anni compiuti», e «NDA anche a 16». Fino ad
        // allora 18 (07/11): chi aveva 16 o 17 anni si iscriveva e in beta non entrava.
        accepted();
        assertThat(path.accept(ATHLETE, Card.NDA, true, true,
                new TesterAgreements.Identity("Davide", "Rossi", TODAY.minusYears(16).plusDays(1)), TODAY, NOW))
                .as("sedici anni domani").isEqualTo(Outcome.TOO_YOUNG);
        assertThat(path.accept(ATHLETE, Card.NDA, true, true,
                new TesterAgreements.Identity("Davide", "Rossi", TODAY.minusYears(15)), TODAY, NOW))
                .isEqualTo(Outcome.TOO_YOUNG);
        verify(repository, never()).accept(any(), anyString(), anyInt(), any(), any());
        assertThat(path.accept(ATHLETE, Card.NDA, true, true,
                new TesterAgreements.Identity("Davide", "Rossi", TODAY.minusYears(16)), TODAY, NOW))
                .as("sedici anni oggi").isEqualTo(Outcome.NEXT);
    }

    @Test
    @DisplayName("l'ultima chiede «Accetto le condizioni», e chiude il percorso con la versione")
    void theLastClosesThePath() {
        accepted(Card.NDA, Card.DAILY, Card.REPORT);
        assertThat(path.accept(ATHLETE, Card.SHARE, false, false, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.NEEDS_TICK);
        verify(repository, never()).finish(any(), anyString(), any());

        assertThat(path.accept(ATHLETE, Card.SHARE, true, false, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.DONE);
        verify(repository).finish(ATHLETE, TesterAgreements.VERSION, NOW);
    }

    @Test
    @DisplayName("tutte accettate: niente che manchi, e una card già accettata non si riaccetta")
    void allDone() {
        accepted(Card.values());
        assertThat(path.firstMissing(ATHLETE)).isEmpty();
        assertThat(path.accept(ATHLETE, Card.REPORT, true, true, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.OUT_OF_ORDER);
    }

    @Test
    @DisplayName("un testo con una versione nuova è una nota, solo per chi l'aveva accettato in una di prima")
    void aChangedTextIsANote() {
        Map<String, Accepted> rows = Map.of("NDA", new Accepted(Card.NDA.version(), NOW), "DAILY", new Accepted(1, NOW));
        Map<Card, Integer> current = new EnumMap<>(Card.class);
        for (Card card : Card.values()) {
            current.put(card, card.version());
        }
        assertThat(TesterAgreements.changedOf(rows, current)).isEmpty();
        current.put(Card.DAILY, 2);
        current.put(Card.SHARE, 2);
        assertThat(TesterAgreements.changedOf(rows, current)).as("la SHARE non l'aveva ancora accettata")
                .containsExactly(Card.DAILY);
    }

    /**
     * L'NDA della versione 1 non vale più: si rifirma (Luca, 09/11: <i>«Accordi fai versione 2 da rifirmare per tutti e
     * spiega all'inizio che è per il rebranding»</i>). Chi aveva accettato tutto torna all'NDA, non a una nota in Home, e
     * firmata la 2 il percorso è finito di nuovo, nella versione di adesso.
     */
    @Test
    @DisplayName("un'NDA firmata nella versione 1 si rifirma, e firmata quella di adesso il percorso è chiuso di nuovo")
    void theOldNdaIsSignedAgain() {
        Map<String, Accepted> before = new HashMap<>();
        before.put("NDA", new Accepted(1, NOW));
        before.put("DAILY", new Accepted(1, NOW));
        before.put("REPORT", new Accepted(1, NOW));
        before.put("SHARE", new Accepted(1, NOW));
        Map<String, Accepted> after = new HashMap<>(before);
        after.put("NDA", new Accepted(Card.NDA.version(), NOW));
        when(repository.accepted(ATHLETE)).thenReturn(before, before, after);

        assertThat(path.firstMissing(ATHLETE)).as("la versione 1 non basta più").contains(Card.NDA);
        assertThat(TesterAgreements.changedOf(before, java.util.Arrays.stream(Card.values())
                .collect(java.util.stream.Collectors.toMap(card -> card, Card::version, (a, b) -> a,
                        () -> new EnumMap<>(Card.class)))))
                .as("e non è una nota in Home: la chiede il cancello").isEmpty();
        assertThat(path.accept(ATHLETE, Card.NDA, true, true, DAVIDE, TODAY, NOW)).isEqualTo(Outcome.DONE);
        verify(repository).accept(ATHLETE, "NDA", Card.NDA.version(), NOW,
                new AgreementRepository.Identity("Davide", "Rossi", java.time.LocalDate.of(1991, 2, 3)));
        verify(repository).finish(ATHLETE, TesterAgreements.VERSION, NOW);
    }

    @Test
    @DisplayName("un'NDA firmata nella versione 2 vale ancora: la 3 è una nota in Home, non una firma da rifare (14/11)")
    void theSecondNdaIsReadNotSigned() {
        Map<String, Accepted> before = new HashMap<>();
        before.put("NDA", new Accepted(2, NOW));
        before.put("DAILY", new Accepted(1, NOW));
        before.put("REPORT", new Accepted(1, NOW));
        before.put("SHARE", new Accepted(1, NOW));
        when(repository.accepted(ATHLETE)).thenReturn(before);

        assertThat(path.firstMissing(ATHLETE)).as("il percorso resta chiuso").isEmpty();
        assertThat(path.changed(ATHLETE)).as("la nota in Home").containsExactly(Card.NDA);
        assertThat(Card.NDA.version()).isEqualTo(3);
    }

    @Test
    @DisplayName("la nota letta su un testo che non è cambiato non scrive niente")
    void readingANoteThatIsNotThere() {
        accepted(Card.values());
        path.readTheChange(ATHLETE, Card.NDA, NOW);
        verify(repository, never()).accept(eq(ATHLETE), anyString(), anyInt(), any(), any());
    }
}
