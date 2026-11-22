package app.myono.service;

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

import app.myono.event.NoteToRemember;
import app.myono.model.AiCall;
import app.myono.model.MemorySource;
import app.myono.repository.AiCallRepository;
import app.myono.repository.AiMemoryRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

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
        // I secchi leggono le righe con il loro istante (04/11): quelle salvate qui, adesso.
        when(calls.momentsFor(any(UUID.class), any(Instant.class))).thenAnswer(call -> ledger.stream()
                .map(row -> new app.myono.repository.AiCallMoment(Instant.now().minusSeconds(1), row.getFeature(), 0L, null, null, null))
                .toList());
        return calls;
    }

    @Test
    @DisplayName("quaranta correzioni di una data di fila: fino al secchio, e il registro ha una riga per embedding")
    void aDateEditedInALoopStopsAtTheCeiling() {
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(new float[1536]);
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        // 10 al minuto, 25 domande, 16 consigli, 5 foto (tutti e due i piani), 2000 in tutto, 20
        // insieme, nessun tetto di token, 30 letture di note.
        AiBudgetGuard budget = new AiBudgetGuard(ledger(), new RateLimiter(), new IdGenerator(),
                TestClocks.utc(),
                TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(25, 16, 5, 0), TestCaps.monthly(ledger()),
                10, 2000, 20, 0, 30);
        MemoryService memory = new MemoryService(mock(AiMemoryRepository.class), provider, budget,
                new IdGenerator(), 0.70, mock(ApplicationEventPublisher.class));

        for (int edit = 1; edit <= 40; edit++) {
            memory.onNoteToRemember(new NoteToRemember(athlete, "HYROX Milano, correzione " + edit,
                    MemorySource.SELF_REPORT));
        }

        // Il secchio delle note dai moduli ne tiene i tre ottavi di fila (04/11): quaranta di fila si fermano lì.
        int ceiling = (int) AllowanceBucket.daily(AiBudgetGuard.FORM_NOTES_PER_DAY).capacity();
        verify(model, times(ceiling)).embed(anyString());
        assertThat(ledger).as("una riga per embedding, non una di più").hasSize(ceiling)
                .allMatch(row -> row.getFeature().equals(AiBudgetGuard.FORM_NOTE));
    }
}
