package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ExerciseKey;
import app.myono.dto.TrendSet;
import app.myono.repository.WorkoutSessionRepository;

/**
 * L'andamento di un esercizio e le note scritte sotto, per il coach (31/10, Luca: «deve leggere anche le note e gli appunti
 * che utente scrive sotto gli esercizi durante esecuzione, deve anche valutare andamento e trend dei carichi, rep rest»).
 *
 * <p><b>I conti li fa Java</b> (il coach non ricava numeri, {@code src/main/java/app/myono/service/CLAUDE.md}): per ogni
 * seduta il carico più alto con le sue ripetizioni, il volume (chili per ripetizioni delle serie fatte), le serie fatte su
 * quelle previste, i recuperi fatti su quelli previsti; poi un verdetto sulle ultime {@value #SESSIONS} sedute, detto in una
 * riga. Lo stesso esercizio dei record ({@link ExerciseKey}): dopo «Sostituisci» la panca inclinata non porta lo storico
 * della piana, e un esercizio alleggerito per un dolore non abbassa l'andamento.
 *
 * <p><b>Le regole del verdetto</b>, quelle di un allenatore e da rivedere con Davide: in salita con il carico più alto del
 * {@value #RISE_PERCENT}% o più, o le stesse chili con più ripetizioni; in calo sotto del {@value #FALL_PERCENT}% o con due
 * ripetizioni in meno; ferma quando le ultime {@value #STALL_SESSIONS} sedute hanno lo stesso carico e le stesse
 * ripetizioni (lo stallo della progressione lineare); i recuperi lunghi o corti quando sono un quarto più o meno del
 * previsto.
 */
@Service
public class ExerciseTrends {

    /** Quante sedute guarda per esercizio. */
    static final int SESSIONS = 6;
    /** Quante righe al più per tutta la scheda: dodici esercizi, sei sedute, una decina di serie. */
    static final int MOST_ROWS = 800;
    static final int STALL_SESSIONS = 3;
    static final int RISE_PERCENT = 2;
    static final int FALL_PERCENT = 5;
    /** Quante note per esercizio, dalla più recente. */
    static final int NOTES = 3;

    /** Una seduta di un esercizio, già contata. */
    record Session(LocalDate day, BigDecimal topKg, Integer topReps, double volume, int setsDone, int setsTotal,
            Integer restDone, Integer restPlanned, String note) {
    }

    /**
     * Il verdetto «in calo». Una costante e non una parola ripetuta, perché dal 02/11 lo legge anche il consiglio di salire
     * ({@link LoadProgression.Exercise#falling}): una parola cambiata qui e non là spegnerebbe il freno senza un rosso.
     */
    static final String FALLING = "falling";

    /** L'andamento di un esercizio: la riga per il coach, e le note scritte sotto, con la data. */
    public record Trend(String exercise, String line, List<String> notes, String verdict) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Trend {
            notes = notes == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(notes));
        }

        /**
         * Se l'andamento è in calo: il carico più alto sceso del {@value ExerciseTrends#FALL_PERCENT}% o più, o due
         * ripetizioni in meno allo stesso carico. Il consiglio di salire lo legge come un no (Luca, 02/11: <i>«l'abbiamo
         * fatto apposta il trend, usiamolo anche noi»</i>).
         */
        public boolean isFalling() {
            return FALLING.equals(verdict);
        }
    }

    private final WorkoutSessionRepository sessions;

    public ExerciseTrends(WorkoutSessionRepository sessions) {
        this.sessions = sessions;
    }

    /** L'andamento di questi esercizi, per chiave, in una lettura sola. Un esercizio mai fatto non c'è. */
    @Transactional(readOnly = true)
    public Map<ExerciseKey, Trend> of(UUID userId, Collection<ExerciseKey> keys, ZoneId zone) {
        List<ExerciseKey> asked = keys.stream().filter(ExerciseHistory::hasHistory).distinct().toList();
        if (asked.isEmpty()) {
            return Map.of();
        }
        List<String> ids = asked.stream().map(ExerciseKey::catalogId).filter(Objects::nonNull).toList();
        List<String> names = asked.stream().map(ExerciseKey::name).filter(Objects::nonNull).toList();
        List<TrendSet> rows = sessions.trendOfExercises(userId, ids.isEmpty() ? List.of("") : ids,
                names.isEmpty() ? List.of("") : names, PageRequest.of(0, MOST_ROWS));
        Map<ExerciseKey, List<TrendSet>> byKey = new LinkedHashMap<>();
        rows.forEach(row -> byKey.computeIfAbsent(row.key(), key -> new ArrayList<>()).add(row));
        Map<ExerciseKey, Trend> trends = new LinkedHashMap<>();
        byKey.forEach((key, sets) -> trends.put(key, trendOf(sets.get(0).exerciseName(), sessionsOf(sets, zone))));
        return trends;
    }

    /** Le righe di un esercizio, dalla più recente, in sedute contate: al più {@value #SESSIONS}. */
    static List<Session> sessionsOf(List<TrendSet> rows, ZoneId zone) {
        Map<UUID, List<TrendSet>> bySession = new LinkedHashMap<>();
        rows.forEach(row -> bySession.computeIfAbsent(row.exerciseLogId(), id -> new ArrayList<>()).add(row));
        List<Session> out = new ArrayList<>();
        for (List<TrendSet> one : bySession.values()) {
            if (out.size() == SESSIONS) {
                break;
            }
            out.add(count(one, zone));
        }
        return out;
    }

    private static Session count(List<TrendSet> sets, ZoneId zone) {
        Instant when = sets.get(0).when();
        BigDecimal topKg = null;
        Integer topReps = null;
        double volume = 0;
        int done = 0;
        int restDone = 0;
        int restPlanned = 0;
        int rests = 0;
        for (TrendSet set : sets) {
            if (!set.completed()) {
                continue;
            }
            done++;
            Integer reps = SessionLoads.repsOf(set.reps());
            BigDecimal kg = set.kg() == null || set.kg().signum() <= 0 ? null : set.kg();
            if (kg != null && (topKg == null || kg.compareTo(topKg) > 0)) {
                topKg = kg;
                topReps = reps;
            } else if (kg == null && topKg == null && reps != null && (topReps == null || reps > topReps)) {
                topReps = reps;
            }
            if (kg != null && reps != null) {
                volume += kg.doubleValue() * reps;
            }
            if (set.restSeconds() != null && set.plannedRestSeconds() != null && set.plannedRestSeconds() > 0) {
                restDone += set.restSeconds();
                restPlanned += set.plannedRestSeconds();
                rests++;
            }
        }
        String note = sets.get(0).note() == null || sets.get(0).note().isBlank() ? null : sets.get(0).note().strip();
        return new Session(when.atZone(zone).toLocalDate(), topKg, topReps, volume, done, sets.size(),
                rests == 0 ? null : restDone / rests, rests == 0 ? null : restPlanned / rests, note);
    }

    /** Il verdetto e la riga, sulle sedute dalla più recente. */
    static Trend trendOf(String name, List<Session> recent) {
        List<String> notes = recent.stream().filter(one -> one.note() != null).limit(NOTES)
                .map(one -> one.day() + ": " + oneLine(one.note())).toList();
        if (recent.isEmpty()) {
            return new Trend(name, name + ": never done", notes, "none");
        }
        Session last = recent.get(0);
        Session first = recent.get(recent.size() - 1);
        String verdict = verdict(recent);
        List<String> said = new ArrayList<>();
        said.add(recent.size() + (recent.size() == 1 ? " session" : " sessions") + " from " + first.day() + " to "
                + last.day());
        said.add("top set " + top(first) + (recent.size() > 1 ? " -> " + top(last) : ""));
        if (recent.size() > 1 && first.volume() > 0 && last.volume() > 0) {
            said.add("volume " + Math.round(first.volume()) + " -> " + Math.round(last.volume()) + " kg");
        }
        said.add("trend " + verdict);
        long undone = recent.stream().limit(STALL_SESSIONS).filter(one -> one.setsDone() < one.setsTotal()).count();
        if (undone > 0) {
            said.add("sets left undone in " + undone + " of the last " + Math.min(STALL_SESSIONS, recent.size()));
        }
        Session withRest = recent.stream().filter(one -> one.restDone() != null).findFirst().orElse(null);
        if (withRest != null) {
            double ratio = (double) withRest.restDone() / withRest.restPlanned();
            if (ratio >= 1.25 || ratio <= 0.75) {
                said.add("rests " + (ratio >= 1.25 ? "longer" : "shorter") + " than planned (" + withRest.restDone()
                        + "s on " + withRest.restPlanned() + "s)");
            }
        }
        return new Trend(name, name + ": " + String.join(", ", said), notes, verdict);
    }

    /** In salita, in calo, ferma o stabile: le regole della classe, sul primo e sull'ultimo carico della finestra. */
    static String verdict(List<Session> recent) {
        if (recent.size() < 2) {
            return "too early to say";
        }
        if (recent.size() >= STALL_SESSIONS && recent.stream().limit(STALL_SESSIONS)
                .allMatch(one -> same(one, recent.get(0)))) {
            return "stalled";
        }
        Session last = recent.get(0);
        Session first = recent.get(recent.size() - 1);
        if (last.topKg() != null && first.topKg() != null) {
            double change = last.topKg().subtract(first.topKg()).doubleValue() / first.topKg().doubleValue() * 100;
            if (change >= RISE_PERCENT) {
                return "rising";
            }
            if (change <= -FALL_PERCENT) {
                return FALLING;
            }
        }
        if (last.topReps() != null && first.topReps() != null && Objects.equals(last.topKg(), first.topKg())) {
            if (last.topReps() > first.topReps()) {
                return "rising";
            }
            if (last.topReps() <= first.topReps() - 2) {
                return FALLING;
            }
        }
        return "steady";
    }

    private static boolean same(Session one, Session other) {
        return Objects.equals(norm(one.topKg()), norm(other.topKg())) && Objects.equals(one.topReps(), other.topReps());
    }

    private static BigDecimal norm(BigDecimal kg) {
        return kg == null ? null : kg.setScale(1, RoundingMode.HALF_UP);
    }

    private static String top(Session one) {
        String kg = one.topKg() == null ? "bodyweight" : one.topKg().stripTrailingZeros().toPlainString() + " kg";
        return one.topReps() == null ? kg : kg + " x " + one.topReps();
    }

    /** Una nota per una riga del contesto: niente a capo, al più trecento caratteri. */
    static String oneLine(String note) {
        String flat = note.replaceAll("\\s+", " ").strip();
        return flat.length() > 300 ? flat.substring(0, 300) + "…" : flat;
    }
}
