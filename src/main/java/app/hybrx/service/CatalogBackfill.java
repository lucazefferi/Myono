package app.hybrx.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import app.hybrx.repository.CatalogBackfillRepository;
import app.hybrx.util.SlicedPurge;

/**
 * Le schede e le sedute di prima del catalogo, collegate con i soli sinonimi: una volta per avvio, in sottofondo (05/10,
 * lotto 5, §7.4 punto 3).
 *
 * <p><b>Perché.</b> I record e lo storico raggruppano per esercizio del catalogo ({@code bestLifts}, il trend): le
 * sedute nuove arrivano collegate, quelle di prima no, e «Panca piana» diventava due righe nei record - una per
 * l'esercizio, una per il nome. I sinonimi cambiano solo con un rilascio, cioè con un riavvio: per questo all'avvio, e
 * non ogni notte.
 *
 * <p><b>Come.</b> I nomi distinti senza collegamento, letti in memoria con {@link ExerciseCatalog#named} - un nome o un
 * sinonimo, mai una parola di ricerca - e per ogni esercizio trovato un {@code UPDATE} a fette
 * ({@link SlicedPurge#run}). Non si blocca mai: nella condizione entrano solo i nomi che hanno un sinonimo, e ogni fetta
 * toglie le sue righe dalla condizione. Un secondo avvio, o un secondo container, scrive zero. Nel registro i conteggi
 * e mai i nomi: un nome può essere personale («panca, spalla dx operata»).
 *
 * <p>Il modello per i nomi che non hanno un sinonimo (§7.4 punto 1) non c'è, di proposito: {@code DA-FARE.md} §33.
 */
@Component
public class CatalogBackfill {

    private static final Logger log = LoggerFactory.getLogger(CatalogBackfill.class);

    /** Righe per istruzione: corte, come le pulizie della notte. */
    static final int SLICE = 1_000;

    private final CatalogBackfillRepository rows;
    private final ExerciseCatalog catalog;

    public CatalogBackfill(CatalogBackfillRepository rows, ExerciseCatalog catalog) {
        this.rows = rows;
        this.catalog = catalog;
    }

    /** All'avvio, dopo che il catalogo è nella sua tabella; un fallimento si scrive e non ferma niente. */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void linkOnStartup() {
        try {
            Linked linked = link();
            log.info("Catalogue backfill: {} card exercises and {} session exercises linked by synonym",
                    linked.cards(), linked.sessions());
        } catch (RuntimeException e) {
            log.warn("Catalogue backfill failed, the rows stay as they were: {}", e.getClass().getSimpleName());
        }
    }

    /**
     * Quante righe ha collegato.
     *
     * @param cards    esercizi delle schede
     * @param sessions esercizi delle sedute già fatte
     */
    record Linked(int cards, int sessions) {
    }

    /** Un giro: le schede, poi le sedute. */
    Linked link() {
        return link(SLICE, SlicedPurge.BUDGET);
    }

    /** Lo stesso con la fetta data: le prove la fanno piccola, per vedere più fette su poche righe. */
    Linked link(int slice) {
        return link(slice, SlicedPurge.BUDGET);
    }

    /**
     * Con il tempo dato per tabella, uno per tutti gli esercizi: un tempo per esercizio, con centosessanta esercizi,
     * erano ore di aggiornamenti all'avvio, non i due minuti che {@code OPERAZIONI.md} promette (scan del ramo, 05/10).
     */
    Linked link(int slice, Duration budget) {
        int cards = linkAll(bySynonym(rows.unlinkedCardNames()), rows::linkCards, slice, budget);
        int sessions = linkAll(bySynonym(rows.unlinkedSessionNames()), rows::linkSessions, slice, budget);
        return new Linked(cards, sessions);
    }

    /** Un'istruzione a fette per esercizio, finché resta tempo; quello che non ci sta va al prossimo avvio. */
    private static int linkAll(Map<String, List<String>> byExercise, Linker linker, int slice, Duration budget) {
        long stopAt = System.nanoTime() + budget.toNanos();
        int linked = 0;
        for (Map.Entry<String, List<String>> exercise : byExercise.entrySet()) {
            long left = stopAt - System.nanoTime();
            if (left <= 0) {
                break;
            }
            linked += SlicedPurge.run(most -> linker.link(exercise.getKey(), exercise.getValue(), most), slice,
                    Duration.ofNanos(left), SlicedPurge.MAX_PASSES).removed();
        }
        return linked;
    }

    /** Una tabella: collega al più {@code most} righe con quei nomi, e dice quante. */
    @FunctionalInterface
    private interface Linker {
        int link(String catalogId, Collection<String> names, int most);
    }

    /** I nomi come sono scritti, raggruppati per l'esercizio che nominano; quelli che non ne nominano uno, fuori. */
    private Map<String, List<String>> bySynonym(List<String> names) {
        Map<String, List<String>> byExercise = new LinkedHashMap<>();
        for (String name : names) {
            catalog.named(name).ifPresent(exercise ->
                    byExercise.computeIfAbsent(exercise.id(), id -> new ArrayList<>()).add(name));
        }
        return byExercise;
    }
}
