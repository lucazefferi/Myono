package app.myono.service;

import app.myono.dto.TextLimits;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;

import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * Reads a list of exercises out of a model's reply, and refuses everything else.
 *
 * <p>Two features send a gym schedule through this: {@link ScheduleVisionService}, which transcribes
 * photographs of a sheet the athlete already trains from, and until 28/11 the chat's card writer, which asked
 * the coach to write one (since then {@link GymDesigner} designs every card from the catalogue). They ask different questions and the shape of the answer is the same — a list of
 * exercises, each with a list of sets — so the reading lives here once. Two copies of it would be two
 * sets of caps to keep in step, and the caps are the safety.
 *
 * <p><b>Everything here is untrusted.</b> Generated text in one case, and generated from a photograph
 * somebody else may have written in the other. So it is written to survive anything rather than to
 * validate: a missing field, a weight of "heavy", forty-one exercises and a rest of a week are all
 * ordinary outcomes, and none of them should cost the athlete the rest of a schedule that was read
 * correctly. An exercise with no usable name is dropped; a set with an unusable weight keeps the set
 * and drops the weight.
 */
final class GymExercisesJson {

    /** Caps on what a reply may claim, applied before anything is offered to the database. */
    private static final int MAX_EXERCISES = 40;
    private static final int MAX_SETS_PER_EXERCISE = 15;
    private static final int MAX_NAME_LENGTH = TextLimits.EXERCISE_NAME;
    private static final int MAX_REPS_LENGTH = TextLimits.SET_REPS;
    private static final BigDecimal MAX_WEIGHT_KG = new BigDecimal("1000");
    private static final short MAX_REST_SECONDS = 3600;

    /** Quanto sta nella colonna {@code training_plan_exercises.notes}. */
    private static final int MAX_NOTES_LENGTH = TextLimits.EXERCISE_NOTES;

    private GymExercisesJson() {
    }

    /**
     * The exercises in an {@code "exercises"} array, capped and sanitised.
     *
     * @param exercises the array node; anything that is not one reads as empty
     */
    static List<ScannedExercise> read(JsonNode exercises) {
        List<ScannedExercise> read = new ArrayList<>();
        for (JsonNode node : exercises) {
            if (read.size() >= MAX_EXERCISES) {
                break;
            }
            String name = text(node.path("name"), MAX_NAME_LENGTH);
            if (name != null) {
                read.add(new ScannedExercise(name, sets(node.path("sets")),
                        text(node.path("notes"), MAX_NOTES_LENGTH)));
            }
        }
        return read;
    }

    private static List<ScannedSet> sets(JsonNode node) {
        List<ScannedSet> sets = new ArrayList<>();
        for (JsonNode set : node) {
            if (sets.size() >= MAX_SETS_PER_EXERCISE) {
                break;
            }
            // Un recupero scritto come intervallo, «90/120» (01/11): il più lungo vale solo sopra al più corto, come
            // nella colonna; altrimenti il recupero è uno.
            Short rest = rest(set.path("restSeconds"));
            Short upTo = rest(set.path("restUpToSeconds"));
            sets.add(new ScannedSet(
                    text(set.path("reps"), MAX_REPS_LENGTH),
                    weight(set.path("weightKg")),
                    rest, rest == null || upTo == null || upTo <= rest ? null : upTo));
        }
        return sets;
    }

    /** Sanitised and cut to the column's length; null for anything that is not usable text. */
    private static String text(JsonNode node, int maxLength) {
        if (!node.isTextual() && !node.isNumber()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asString(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private static BigDecimal weight(JsonNode node) {
        if (!node.isNumber()) {
            return null;
        }
        BigDecimal value = node.decimalValue();
        boolean inRange = value.signum() >= 0 && value.compareTo(MAX_WEIGHT_KG) <= 0;
        return inRange ? value : null;
    }

    private static Short rest(JsonNode node) {
        if (!node.isNumber()) {
            return null;
        }
        long value = node.asLong(0L);
        return value >= 0 && value <= MAX_REST_SECONDS ? (short) value : null;
    }
}
