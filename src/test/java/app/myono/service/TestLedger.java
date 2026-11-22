package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import app.myono.repository.AiCallMoment;
import app.myono.repository.AiCallRepository;

/**
 * Il registro delle chiamate come lo leggono i secchi (04/11, {@link AllowanceBucket}): le prove dicono quali chiamate ha
 * fatto un atleta e quando, e {@code momentsFor} risponde da qui, in ordine di tempo e solo dall'istante chiesto.
 */
public final class TestLedger {

    private final Map<UUID, List<AiCallMoment>> rows = new ConcurrentHashMap<>();

    private TestLedger() {
    }

    /** Un registro vuoto dietro al finto {@link AiCallRepository}. */
    public static TestLedger on(AiCallRepository calls) {
        TestLedger ledger = new TestLedger();
        when(calls.momentsFor(any(), any())).thenAnswer(asked -> {
            UUID userId = asked.getArgument(0);
            Instant since = asked.getArgument(1);
            if (userId == null || since == null) {
                // Una prova che ristubba il metodo lo chiama con i suoi segnaposto: niente da leggere.
                return List.of();
            }
            return ledger.rows.getOrDefault(userId, List.of()).stream()
                    .filter(one -> one.at().isAfter(since))
                    .sorted(Comparator.comparing(AiCallMoment::at))
                    .toList();
        });
        return ledger;
    }

    /** Una riga della somma dei token della piattaforma ({@code tokensByFeatureSince}): una funzione, i suoi token, le righe senza. */
    public static AiCallRepository.FeatureTokens tokensOf(String feature, long spent, long unanswered) {
        return new PlatformRow(feature, spent, unanswered);
    }

    private record PlatformRow(String getFeature, Long getSpent, Long getUnanswered)
            implements AiCallRepository.FeatureTokens {
    }

    /** {@code times} chiamate di una funzione ancora senza token, adesso: in volo, o fallite (14/11). */
    public TestLedger inFlight(UUID userId, String feature, int times) {
        Instant at = Instant.now();
        List<AiCallMoment> mine = rows.computeIfAbsent(userId, id -> new ArrayList<>());
        for (int i = 0; i < times; i++) {
            mine.add(new AiCallMoment(at, feature, null, null, null, null));
        }
        return this;
    }

    /** {@code times} chiamate di una funzione, un minuto fa. */
    public TestLedger called(UUID userId, String feature, int times) {
        return called(userId, feature, times, Duration.ofMinutes(1), 0);
    }

    /** {@code times} chiamate di una funzione, {@code ago} fa, ognuna con i suoi token. */
    public TestLedger called(UUID userId, String feature, int times, Duration ago, long tokensEach) {
        Instant at = Instant.now().minus(ago);
        List<AiCallMoment> mine = rows.computeIfAbsent(userId, id -> new ArrayList<>());
        for (int i = 0; i < times; i++) {
            mine.add(new AiCallMoment(at, feature, tokensEach, null, null, null));
        }
        return this;
    }
}
