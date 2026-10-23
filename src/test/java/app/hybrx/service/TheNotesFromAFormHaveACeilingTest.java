package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.event.NoteToRemember;
import app.hybrx.model.AiCall;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Una nota che nasce da un modulo ha un tetto al giorno, messo dove nasce l'embedding.
 *
 * <p>Scan S-097, riaperta al giro 3. Segnare una data, correggerla, spiegare perché una seduta è
 * saltata, aprire una scheda che segna la sua gara: ognuno trasforma quello che l'atleta ha scritto
 * in una nota, e una nota è un embedding e sei kilobyte che nessuno pota. Sopra non c'è un
 * completamento, quindi il tetto delle interazioni non la vede. Il limitatore su {@code POST /events}
 * chiudeva una strada su tre: una data corretta in un ciclo, o la stessa seduta spiegata di nuovo a
 * ogni richiesta, pagavano un embedding e scrivevano una riga ogni volta.
 *
 * <p>Qui il servizio vero e il tetto vero, con il registro delle chiamate tenuto in una lista; la
 * stessa cosa su PostgreSQL è {@code TheNotesFromAFormHaveACeilingIT}.
 */
class TheNotesFromAFormHaveACeilingTest {

    private final UUID athlete = UUID.randomUUID();
    private final List<AiCall> ledger = new ArrayList<>();

    /** Il registro: salva la riga e la conta come la query, per etichetta o per prefisso. */
    private AiCallRepository ledger() {
        AiCallRepository calls = mock(AiCallRepository.class);
        when(calls.save(any(AiCall.class))).thenAnswer(call -> {
            ledger.add(call.getArgument(0));
            return call.getArgument(0);
        });
        when(calls.countWithPrefixFor(any(UUID.class), any(Instant.class), anyString()))
                .thenAnswer(call -> {
                    String like = call.getArgument(2);
                    return ledger.stream()
                            .filter(row -> like.endsWith("%")
                                    ? row.getFeature().startsWith(like.substring(0, like.length() - 1))
                                    : row.getFeature().equals(like))
                            .count();
                });
        return calls;
    }

    @Test
    @DisplayName("quaranta correzioni di una data: fino al tetto, e il registro ha una riga per embedding")
    void aDateEditedInALoopStopsAtTheCeiling() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(new float[1536]);
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        // 10 al minuto, 25 domande, 16 consigli, 5 foto (tutti e due i piani), 2000 in tutto, 20
        // insieme, nessun tetto di token, 30 letture di note.
        AiBudgetGuard budget = new AiBudgetGuard(ledger(), new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(),
                mock(UserAccountRepository.class), "", 10, 25, 16, 5, 25, 16, 5, 2000, 20, 0, 30, 0);
        MemoryService memory = new MemoryService(mock(AiMemoryRepository.class), provider, budget,
                new IdGenerator(), 0.70, mock(ApplicationEventPublisher.class));

        for (int edit = 1; edit <= 40; edit++) {
            memory.onNoteToRemember(new NoteToRemember(athlete, "HYROX Milano, correzione " + edit,
                    MemorySource.SELF_REPORT));
        }

        int ceiling = (int) AiBudgetGuard.FORM_NOTES_PER_DAY;
        verify(model, times(ceiling)).embed(anyString());
        assertThat(ledger).as("una riga per embedding, non una di più").hasSize(ceiling)
                .allMatch(row -> row.getFeature().equals(AiBudgetGuard.FORM_NOTE));
    }
}
