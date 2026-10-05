package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.repository.CatalogBackfillRepository;

/**
 * <b>Il riempimento con i sinonimi ha un tempo per tabella, non per esercizio</b> (05/10, scan del ramo del catalogo).
 * Con un tempo per esercizio, centosessanta esercizi con molte righe erano ore di aggiornamenti all'avvio, mentre
 * {@code OPERAZIONI.md} §6.1bis dice due minuti per tabella. Qui una fetta lenta finisce il tempo, e l'esercizio dopo
 * aspetta il prossimo avvio. Le query le prova {@code OldCardsAreLinkedBySynonymsIT}.
 */
class TheBackfillKeepsItsTimeTest {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    @Test
    @DisplayName("una fetta che finisce il tempo della tabella: l'esercizio dopo aspetta il prossimo avvio")
    void oneBudgetForTheWholeTable() {
        CatalogBackfillRepository rows = mock(CatalogBackfillRepository.class);
        when(rows.unlinkedCardNames()).thenReturn(List.of("Bench press", "Back squat"));
        when(rows.unlinkedSessionNames()).thenReturn(List.of());
        when(rows.linkCards(eq(BENCH), anyCollection(), anyInt())).thenAnswer(call -> {
            Thread.sleep(60);
            return call.getArgument(2);
        });
        CatalogBackfill backfill = new CatalogBackfill(rows, new ExerciseCatalog(new ObjectMapper()));

        CatalogBackfill.Linked linked = backfill.link(5, Duration.ofMillis(50));

        assertThat(linked.cards()).isEqualTo(5);
        verify(rows, never()).linkCards(eq(SQUAT), anyCollection(), anyInt());
    }
}
