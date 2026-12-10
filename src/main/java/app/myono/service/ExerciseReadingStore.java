package app.myono.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import app.myono.repository.TrainingPlanExerciseRepository;

/**
 * Le due transazioni della lettura del carico, separate dalla chiamata al modello che sta in mezzo.
 *
 * <p>Una transazione aperta attraverso una chiamata al modello tiene una connessione del pool per
 * i secondi della risposta, e il pool è piccolo. Quindi: si legge cosa c'è da leggere e si chiude,
 * si chiede, si riapre per scrivere. In mezzo l'atleta può aver rinominato l'esercizio, ed è per
 * questo che la scrittura porta il nome letto ({@code TrainingPlanExercise.read}).
 */
@Component
class ExerciseReadingStore {

    /** Quanti esercizi per giro: una scheda intera e qualcosa, mai una libreria intera in un prompt. */
    static final int MOST_PER_ROUND = 40;

    /**
     * Un esercizio da leggere, per id e con il nome di adesso, e l'esercizio del catalogo a cui il nome è collegato
     * (null se non lo è): quello non si legge, si copia dal catalogo. E il gruppo muscolare scelto dall'atleta per un
     * nome libero (V281), o null.
     */
    record Pending(UUID id, String name, String catalogId, String muscle) {

        /** Senza gruppo scelto. */
        Pending(UUID id, String name, String catalogId) {
            this(id, name, catalogId, null);
        }

        /** Un nome libero, senza catalogo. */
        Pending(UUID id, String name) {
            this(id, name, null, null);
        }
    }

    /**
     * Una lettura da scrivere, per il nome che è stato letto.
     *
     * @param zones le zone che carica (04/11, V200): null quando non sono state lette, e si chiederanno di nuovo; vuoto
     *              quando la lettura non le ha sapute dire
     */
    record Written(UUID id, String forName, ExerciseTable.Reading reading, java.util.Set<app.myono.model.BodyArea> zones) {

        /** Una lettura senza le zone: si chiederanno di nuovo. */
        Written(UUID id, String forName, ExerciseTable.Reading reading) {
            this(id, forName, reading, null);
        }
    }

    private final TrainingPlanExerciseRepository exercises;

    ExerciseReadingStore(TrainingPlanExerciseRepository exercises) {
        this.exercises = exercises;
    }

    // Pubblici, anche se la classe non lo è: un metodo @Transactional che il proxy non intercetta
    // scrive su entità staccate, e write() non salverebbe niente senza dire niente.
    @Transactional(readOnly = true)
    public List<Pending> pending(UUID userId) {
        return exercises.toRead(userId, TrainingPlanService.NEW_EXERCISE_NAME,
                        PageRequest.of(0, MOST_PER_ROUND)).stream()
                .map(exercise -> new Pending(exercise.getId(), exercise.getName(), exercise.getCatalogId(),
                        exercise.getMuscle()))
                .toList();
    }

    /** @return quante letture sono state scritte; le altre descrivevano un nome che non c'è più */
    @Transactional
    public int write(UUID userId, List<Written> readings) {
        if (readings.isEmpty()) {
            return 0;
        }
        Map<UUID, Written> byId = readings.stream()
                .collect(Collectors.toMap(Written::id, Function.identity(), (a, b) -> a));
        int written = 0;
        for (var exercise : exercises.findOwned(userId, byId.keySet())) {
            Written reading = byId.get(exercise.getId());
            if (exercise.read(reading.forName(), reading.reading().load(),
                    reading.reading().lighterAlternative(), reading.zones())) {
                written++;
            }
        }
        return written;
    }
}
