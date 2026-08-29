package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Decides, from the load an exercise has carried across past runs of a schedule, whether the next
 * run should suggest going heavier — and by how much.
 *
 * <p>Deliberately arithmetic, not a model call. The athlete asked for exactly a cadence: "nelle
 * ultime 9 volte sono salito di carico in media ogni 5 volte, perciò questa che è la decima deve
 * consigliarmi di salire". That is a rule, not a judgement — a rule the same numbers always answer
 * the same way, that costs nothing, and that runs when a workout is finished rather than when the
 * next one is started, so the suggestion is ready and the athlete never waits for it.
 *
 * <p>A pure function of the load history: it takes, per past session oldest-first, the working load
 * of each exercise, and returns the increment to suggest for the exercises that are due. Keeping it
 * free of the workout entities is what lets {@link LoadProgressionTest} state a history as a table of
 * numbers and read the verdict straight back.
 */
@Service
public class LoadProgression {

    /** Below this many sessions with a load, there is not enough of a pattern to read. */
    static final int MIN_HISTORY = 3;

    /** Sessions at the same load, never once increased, past which a stall is worth nudging. */
    static final int STALL_SESSIONS = 4;

    /** The fallback jump when the athlete's own habitual increment cannot be read. */
    static final BigDecimal DEFAULT_STEP = new BigDecimal("2.5");

    /** The smallest suggestion worth making; anything rounded below this becomes this. */
    private static final BigDecimal MIN_STEP = new BigDecimal("0.5");

    /** Suggestions are rounded to this, the smallest change most plate sets allow. */
    private static final BigDecimal ROUND_TO = new BigDecimal("0.5");

    /**
     * The increment to suggest for each exercise that is due an increase.
     *
     * @param loadsPerSession one map per past session, oldest first, of exercise id to the working
     *                        load carried that session; an exercise absent from a session (not
     *                        trained, or bodyweight) is simply not a key
     * @return exercise id to the kilograms to add; only exercises that are due appear
     */
    public Map<UUID, BigDecimal> suggestions(List<Map<UUID, BigDecimal>> loadsPerSession) {
        // Gather each exercise's ordered load history across the sessions it appears in.
        Map<UUID, List<BigDecimal>> byExercise = new LinkedHashMap<>();
        for (Map<UUID, BigDecimal> session : loadsPerSession) {
            session.forEach((exerciseId, load) -> {
                if (load != null && load.signum() > 0) {
                    byExercise.computeIfAbsent(exerciseId, id -> new ArrayList<>()).add(load);
                }
            });
        }

        Map<UUID, BigDecimal> due = new LinkedHashMap<>();
        byExercise.forEach((exerciseId, loads) -> {
            BigDecimal step = suggestFor(loads);
            if (step != null) {
                due.put(exerciseId, step);
            }
        });
        return due;
    }

    /** The increment for one exercise's load history, or null when it is not due an increase. */
    private BigDecimal suggestFor(List<BigDecimal> loads) {
        if (loads.size() < MIN_HISTORY) {
            return null;
        }

        // Where the load went up from one session to the next, and by how much.
        List<Integer> increaseAt = new ArrayList<>();
        List<BigDecimal> jumps = new ArrayList<>();
        for (int i = 1; i < loads.size(); i++) {
            if (loads.get(i).compareTo(loads.get(i - 1)) > 0) {
                increaseAt.add(i);
                jumps.add(loads.get(i).subtract(loads.get(i - 1)));
            }
        }

        int lastIndex = loads.size() - 1;

        if (increaseAt.isEmpty()) {
            // Never once heavier. A genuine stall — the same load several sessions running — is worth
            // a nudge; a history that only ever went down or wobbled is not, and is left alone.
            boolean flat = loads.stream().allMatch(load -> load.compareTo(loads.get(0)) == 0);
            return flat && loads.size() >= STALL_SESSIONS ? DEFAULT_STEP : null;
        }

        // The athlete's own cadence: the average number of sessions between increases, measured from
        // the start through the last increase. Due when at least that many sessions have passed since
        // the last time the load moved.
        double averageGap = (double) increaseAt.get(increaseAt.size() - 1) / increaseAt.size();
        int sinceLastIncrease = lastIndex - increaseAt.get(increaseAt.size() - 1);
        if (sinceLastIncrease < Math.round(averageGap)) {
            return null;
        }
        return habitualJump(jumps);
    }

    /** The athlete's usual increment — the median of the jumps they have actually made — rounded. */
    private BigDecimal habitualJump(List<BigDecimal> jumps) {
        List<BigDecimal> sorted = jumps.stream().sorted().toList();
        BigDecimal median = sorted.get(sorted.size() / 2);
        BigDecimal rounded = median.divide(ROUND_TO, 0, RoundingMode.HALF_UP).multiply(ROUND_TO);
        return rounded.compareTo(MIN_STEP) < 0 ? MIN_STEP : rounded;
    }
}
