package app.myono.service;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import app.myono.dto.ExerciseKey;
import app.myono.dto.ExerciseLoadPoint;
import app.myono.dto.LoadSet;
import app.myono.repository.WorkoutSessionRepository;

/**
 * Lo storico di un esercizio, ritrovato per esercizio e non per voce di scheda: il trend dei carichi della seduta, della
 * scheda e del foglio, i chili che la scheda propone e la storia del consiglio di salire di carico, tutti dalla stessa
 * regola ({@link ExerciseKey}, la chiave dei record).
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

    private static final ExerciseKey PLACEHOLDER = ExerciseKey.ofLine(null, TrainingPlanService.NEW_EXERCISE_NAME, null);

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

    /**
     * Le sedute finite che hanno almeno uno di questi esercizi, dalla più recente, da ogni scheda, al più {@code sessions}:
     * la storia del consiglio di salire di carico (02/11). Intere, perché le ripetizioni previste e quelle fatte servono
     * serie per serie; quali righe contano lo decide chi legge. Niente, e nessuna query, quando nessuno ha uno storico.
     */
    public List<app.myono.model.WorkoutSession> finishedWith(UUID userId, Collection<ExerciseKey> keys, int sessions) {
        List<ExerciseKey> asked = keys.stream().filter(ExerciseHistory::hasHistory).distinct().toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        return this.sessions.finishedWithExercises(userId, catalogIds(asked), names(asked),
                PageRequest.of(0, sessions));
    }

    /**
     * I carichi dell'ultima volta di un esercizio, serie per serie nell'ordine in cui sono state fatte: le serie
     * spuntate della sua riga più recente, senza gli zeri. Vuoto quando non è mai stato fatto con un carico.
     *
     * <p>Serie per serie e non «il più alto su tutte»: una piramide 60, 65, 70 resta una piramide, e non tre serie da
     * 70 con le ripetizioni della prima (critica dell'architetto, 05/10). Che carico proporre è una regola di
     * allenamento: da rivedere con Davide (DA-FARE §33).
     */
    public List<java.math.BigDecimal> lastLoads(UUID userId, ExerciseKey key) {
        if (!hasHistory(key)) {
            return List.of();
        }
        List<app.myono.dto.LoggedLoad> rows = sessions.lastLoadsOfExercises(userId, catalogIds(List.of(key)),
                names(List.of(key)), PageRequest.of(0, 2 * WorkoutSessionService.MAX_SETS_PER_EXERCISE));
        if (rows.isEmpty()) {
            return List.of();
        }
        app.myono.dto.LoggedLoad first = rows.get(0);
        return rows.stream()
                .takeWhile(row -> row.sessionId().equals(first.sessionId())
                        && row.exerciseLogId().equals(first.exerciseLogId()))
                .map(app.myono.dto.LoggedLoad::kg)
                .toList();
    }

    /** The catalogue ids to look for: of the exercises asked without a variant. */
    static List<String> catalogIds(Collection<ExerciseKey> keys) {
        List<String> ids = keys.stream().filter(key -> !key.hasVariant()).map(ExerciseKey::catalogId)
                .filter(Objects::nonNull).toList();
        return ids.isEmpty() ? NOTHING : ids;
    }

    /**
     * The names to look for: of the hand-written exercises asked without a variant, and the whole key of every variant,
     * which the queries rebuild on the rows that have one ({@code WorkoutSessionRepository.ASKED_EXERCISE}).
     */
    static List<String> names(Collection<ExerciseKey> keys) {
        List<String> names = keys.stream().map(key -> key.hasVariant() ? key.value() : key.name())
                .filter(Objects::nonNull).toList();
        return names.isEmpty() ? NOTHING : names;
    }
}
