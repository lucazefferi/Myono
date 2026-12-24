package app.myono.model;

import java.util.Locale;

import app.myono.dto.TextLimits;

/**
 * The variant of an exercise (23/12, Luca: «ogni esercizio ha uno storico diverso per le varianti»): a free text the athlete
 * writes in the workout - «braccio singolo», «con sbarra». One place for how it is stored and how it is compared, read by
 * the two columns' check (V302) and by the key of the history ({@code ExerciseKey}).
 */
public final class ExerciseVariant {

    /** The longest variant kept: it is read beside the name of the exercise. */
    public static final int MAX = TextLimits.EXERCISE_VARIANT;

    /** What splits the variant from the exercise in the key of the history: never inside a stored variant. */
    public static final char SEPARATOR = '|';

    private ExerciseVariant() {
    }

    /** The text as it is stored: one space between words, no «|», at most {@link #MAX} characters; null when empty. */
    public static String clean(String typed) {
        if (typed == null) {
            return null;
        }
        String text = typed.replace(SEPARATOR, '/').replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (text.codePointCount(0, text.length()) > MAX) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX)).strip();
        }
        return text.isEmpty() ? null : text;
    }

    /** The exercise with its variant in one line, where there is no room for two: «Push down · braccio singolo». */
    public static String named(String exercise, String variant) {
        String stored = clean(variant);
        return stored == null ? exercise : exercise + " · " + stored;
    }

    /** The variant as the history compares it, like {@code lower(...)} on the column; null for no variant. */
    public static String key(String variant) {
        String stored = clean(variant);
        return stored == null ? null : stored.toLowerCase(Locale.ROOT);
    }
}
