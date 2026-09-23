package app.hybrx.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.repository.TrainingPlanExerciseRepository;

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

    /** Un esercizio da leggere, per id e con il nome di adesso. */
    record Pending(UUID id, String name) {
    }

    /** Una lettura da scrivere, per il nome che è stato letto. */
    record Written(UUID id, String forName, ExerciseTable.Reading reading) {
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
                .map(exercise -> new Pending(exercise.getId(), exercise.getName()))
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
                    reading.reading().lighterAlternative())) {
                written++;
            }
        }
        return written;
    }
}
