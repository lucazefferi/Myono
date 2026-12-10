package app.myono.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import app.myono.dto.CatalogExercise;
import app.myono.event.PlanExercisesWritten;
import app.myono.event.UnreadExercisesSeen;
import app.myono.model.BodyArea;
import app.myono.model.ExerciseLoad;

/**
 * Legge il nome di ogni esercizio delle schede e ne salva che cosa carica, una volta sola.
 *
 * <p><b>Chiesto così:</b> <i>«ogni nuovo inserimento di un esercizio in una scheda viene letto, interpretato e salvato
 * per il futuro. Se cambia un esercizio si deve rileggere e salvare solo quell'esercizio, non tutta la scheda»</i>. Serve a
 * due domande: la scheda di domani carica le gambe il giorno prima delle ripetute? ({@link HeavyLegs}), e quali zone carica
 * un nome libero, per un dolore ({@link GymPain}, V200).
 *
 * <p><b>Solo Java, dal 10/12.</b> Fino al 10/12 i nomi che Java non sapeva leggere andavano al modello. Davide: <i>«quando
 * un utente inserisce un esercizio a mano, togliamo del tutto il richiamo al modello di AI. Se riesci a interpretarlo già va
 * bene»</i>, e Luca: <i>«basta Java per farlo»</i>. Adesso: un esercizio collegato copia il catalogo; un nome libero prende il
 * carico dalla tabella ({@link ExerciseTable}) o dall'esercizio del catalogo che il nome è
 * ({@link ExerciseCatalog#recognised}), e le zone dal gruppo muscolare che l'atleta ha scelto dalla tendina (V281), o dal
 * catalogo. Quello che nessuno dei tre sa resta {@link ExerciseLoad#OTHER} senza zone, letto: scegliere il gruppo lo fa
 * rileggere ({@code TrainingPlanExercise.muscle}).
 *
 * <p><b>Solo quello che è cambiato.</b> Chi è da leggere lo dice la colonna {@code read_name}: un esercizio con il nome
 * che aveva quando è stato letto si salta.
 *
 * <p><b>Dopo, non durante.</b> Si ascolta a transazione chiusa e su un altro thread: una lettura che fallisce non annulla
 * il salvataggio.
 */
@Service
public class ExerciseReader {

    private static final Logger log = LoggerFactory.getLogger(ExerciseReader.class);

    private final ExerciseReadingStore store;
    private final ExerciseCatalog catalog;

    /** Gli atleti con una lettura in corso, e se nel frattempo qualcuno ne ha chiesta un'altra ({@link #readPending}). */
    private final java.util.concurrent.ConcurrentHashMap<UUID, Boolean> reading =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Chi ha già avuto una lettura partita da una pagina, di recente: mezz'ora fra un tentativo e l'altro. */
    private final Cache<UUID, Boolean> askedFromAPage = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(30))
            .build();

    public ExerciseReader(ExerciseReadingStore store, ExerciseCatalog catalog) {
        this.store = store;
        this.catalog = catalog;
    }

    /** Dopo ogni scrittura che può aver aggiunto o rinominato un esercizio. */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onPlanExercisesWritten(PlanExercisesWritten event) {
        readPending(event.userId());
    }

    /**
     * Da una pagina che ha trovato esercizi non letti: in background, e non più di una volta ogni
     * mezz'ora per atleta.
     */
    @Async
    @org.springframework.context.event.EventListener
    public void onUnreadExercisesSeen(UnreadExercisesSeen event) {
        readSoon(event.userId());
    }

    /** Il tentativo vero, con il tetto di una volta ogni mezz'ora per atleta. */
    void readSoon(UUID userId) {
        if (askedFromAPage.asMap().putIfAbsent(userId, Boolean.TRUE) != null) {
            return;
        }
        readPending(userId);
    }

    /**
     * Legge gli esercizi dell'atleta che non sono ancora letti per il nome che hanno, <b>una lettura
     * alla volta per atleta</b>.
     *
     * <p><i>«Mettile in fila.»</i> Due salvataggi a pochi secondi l'uno dall'altro facevano partire
     * due letture insieme, e la seconda trovava non letti anche i nomi che la prima stava ancora
     * chiedendo al modello: gli stessi nomi chiesti due volte, due chiamate scalate dalle venticinque
     * dell'atleta invece di una. Adesso chi arriva mentre una lettura è in corso lascia un segno e
     * torna subito; chi sta leggendo, finito il giro, ne fa un altro solo se c'è il segno, e quel giro
     * trova solo quello che è rimasto. Dieci salvataggi di fila sono due letture, non dieci.
     *
     * <p>La mappa tiene solo gli atleti con una lettura in corso, e la riga se ne va quando la
     * lettura finisce: non cresce con gli atleti, cresce con quelli che stanno salvando adesso.
     *
     * <p>Mai un'eccezione verso chi chiama: gira dietro a un salvataggio già riuscito.
     */
    public void readPending(UUID userId) {
        boolean[] mine = {false};
        reading.compute(userId, (id, again) -> {
            if (again == null) {
                mine[0] = true;
                return Boolean.FALSE;
            }
            return Boolean.TRUE;
        });
        if (!mine[0]) {
            return;
        }
        boolean finished = false;
        try {
            do {
                readOnce(userId);
            } while (reading.compute(userId,
                    (id, again) -> Boolean.TRUE.equals(again) ? Boolean.FALSE : null) != null);
            finished = true;
        } finally {
            // Un errore che scappa a readOnce non deve lasciare l'atleta segnato come «in lettura»
            // per sempre: nessuna lettura partirebbe più.
            if (!finished) {
                reading.remove(userId);
            }
        }
    }

    /** Un giro: quello che è da leggere adesso, letto tutto da Java. */
    private void readOnce(UUID userId) {
        try {
            List<ExerciseReadingStore.Pending> pending = store.pending(userId);
            if (pending.isEmpty()) {
                return;
            }
            List<ExerciseReadingStore.Written> readings = new ArrayList<>();
            for (var exercise : pending) {
                readings.add(read(exercise));
            }
            int written = store.write(userId, readings);
            log.info("Exercise loads read for user {}: {} of {}", userId, written, pending.size());
        } catch (RuntimeException e) {
            log.warn("Could not read the exercise loads of user {}: {}", userId, e.toString());
        }
    }

    /** One exercise: the catalogue for a linked one; the table, the recognised name and the chosen group for a free one. */
    ExerciseReadingStore.Written read(ExerciseReadingStore.Pending exercise) {
        if (exercise.catalogId() != null) {
            Optional<ExerciseTable.Reading> linked = catalog.find(exercise.catalogId()).map(ExerciseTable::read);
            if (linked.isPresent()) {
                return new ExerciseReadingStore.Written(exercise.id(), exercise.name(), linked.get(), null);
            }
        }
        Optional<CatalogExercise.Muscle> chosen = MuscleWork.groupNamed(exercise.muscle());
        Optional<CatalogExercise> recognised = catalog.recognised(exercise.name());
        ExerciseTable.Reading load = ExerciseTable.read(exercise.name())
                .or(() -> recognised.map(ExerciseTable::read))
                .or(() -> chosen.map(muscle -> new ExerciseTable.Reading(loadOf(muscle), null)))
                .orElse(new ExerciseTable.Reading(ExerciseLoad.OTHER, null));
        Set<BodyArea> zones = chosen.map(CatalogExercise.Muscle::areas)
                .or(() -> GymPain.placedByTheCatalogue(catalog, exercise.name()))
                .orElseGet(() -> EnumSet.noneOf(BodyArea.class));
        return new ExerciseReadingStore.Written(exercise.id(), exercise.name(), load, zones);
    }

    /**
     * The load of a hand-written exercise from its chosen group, when nothing else reads it: legs are light legs, because
     * nothing says the exercise is a squat, and a heavy-legs reading would take it off before a run on a guess.
     */
    static ExerciseLoad loadOf(CatalogExercise.Muscle muscle) {
        return switch (muscle.zone()) {
            case LEGS, GLUTES -> ExerciseLoad.LIGHT_LEGS;
            case ABS -> ExerciseLoad.CORE;
            default -> muscle == CatalogExercise.Muscle.LOWER_BACK ? ExerciseLoad.CORE : ExerciseLoad.UPPER;
        };
    }
}
