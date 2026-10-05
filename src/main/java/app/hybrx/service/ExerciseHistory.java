package app.hybrx.service;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import app.hybrx.dto.ExerciseKey;
import app.hybrx.dto.ExerciseLoadPoint;
import app.hybrx.dto.LoadSet;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * Lo storico di un esercizio, ritrovato per esercizio e non per voce di scheda: il trend dei carichi della seduta, della
 * scheda e del foglio, tutti dalla stessa regola ({@link ExerciseKey}, la chiave dei record).
 *
 * <p>Esiste perché la regola era scritta in quattro posti, e ognuno leggeva per voce: dopo «Sostituisci» la panca
 * inclinata mostrava il trend della piana (Luca, 05/10). Le query filtrano nel database (l'id del catalogo, o il nome
 * senza maiuscole: {@code lower(trim(...))}); a chi va ogni punto lo decide {@link ExerciseLoadPoint#key()}, in Java.
 *
 * <p>Il nome con cui nasce un esercizio aggiunto ({@link TrainingPlanService#NEW_EXERCISE_NAME}) non è un esercizio, e
 * non ha storico: tutti quelli mai rinominati sarebbero uno solo, un curl e uno squat insieme (come nei record).
 */
@Service
public class ExerciseHistory {

    private static final ExerciseKey PLACEHOLDER = ExerciseKey.ofLine(null, TrainingPlanService.NEW_EXERCISE_NAME);

    /** Un {@code IN} vuoto non si scrive: una stringa vuota non è l'id né il nome di nessun esercizio. */
    private static final List<String> NOTHING = List.of("");

    private final WorkoutSessionRepository sessions;

    public ExerciseHistory(WorkoutSessionRepository sessions) {
        this.sessions = sessions;
    }

    /** Se c'è uno storico da cercare: il nome segnaposto non ne ha. */
    public static boolean hasHistory(ExerciseKey key) {
        return key != null && !key.equals(PLACEHOLDER);
    }

    /**
     * Il carico più alto per esercizio e per seduta, di questi esercizi, dal più recente: una lettura sola per tutta la
     * pagina. Niente, e nessuna query, quando nessuno ha uno storico.
     */
    public List<ExerciseLoadPoint> points(UUID userId, Collection<ExerciseKey> keys, int rows) {
        List<ExerciseKey> asked = keys.stream().filter(ExerciseHistory::hasHistory).distinct().toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        return sessions.loadTrendOfExercises(userId, catalogIds(asked), names(asked), PageRequest.of(0, rows));
    }

    /** Le serie spuntate di un esercizio, dalla più recente: il foglio del trend, che vuole le ripetizioni. */
    public List<LoadSet> sets(UUID userId, ExerciseKey key, int rows) {
        if (!hasHistory(key)) {
            return List.of();
        }
        return sessions.loadHistoryOfExercises(userId, catalogIds(List.of(key)), names(List.of(key)),
                PageRequest.of(0, rows));
    }

    private static List<String> catalogIds(Collection<ExerciseKey> keys) {
        List<String> ids = keys.stream().map(ExerciseKey::catalogId).filter(Objects::nonNull).toList();
        return ids.isEmpty() ? NOTHING : ids;
    }

    private static List<String> names(Collection<ExerciseKey> keys) {
        List<String> names = keys.stream().map(ExerciseKey::name).filter(Objects::nonNull).toList();
        return names.isEmpty() ? NOTHING : names;
    }
}
