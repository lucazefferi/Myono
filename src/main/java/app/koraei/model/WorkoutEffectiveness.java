package app.koraei.model;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * How effective one workout was, on the ladder the athlete asked for.
 *
 * <p>Five steps, in their order: <em>scarsa, discreta, media, buona, ottima</em>. The English names
 * are the storage and the prompt vocabulary; the words on the card come from the message bundle, so
 * the ladder reads in the athlete's language without the database holding a translation. The label
 * above it says "qualità allenamento" — the athlete's wording, and the reason this type is not named
 * after it: what is being judged is the effect the session had, and the label is what they want to
 * read.
 *
 * <p>It is a judgement rather than a formula, and that is the point of it. The athlete's own
 * example: their 5 km best is under 6:00/km, the run in question averaged 6:32/km, and it covered
 * 6 km — one kilometre more than they usually do. Slower in absolute terms, a good session for them.
 * No threshold can reach that conclusion; it needs their recent sessions and the direction those are
 * heading, which is why the coach grades it and why the grade is stored rather than recomputed.
 */
public enum WorkoutEffectiveness {

    POOR,
    FAIR,
    AVERAGE,
    GOOD,
    EXCELLENT;

    /**
     * The words a model might answer with, in the two languages this application speaks.
     *
     * <p>Both, because the prompt is in English and the instruction wrapped around it tells the
     * model to answer in the athlete's language — so "GOOD" and "BUONA" are both entirely likely
     * replies to the same question, and refusing one of them would drop a grade the coach did give.
     *
     * <p>Anything outside this map is not translated, guessed at or rounded to the middle: it means
     * the coach did not answer the question that was asked, and the card would rather show nothing
     * than a grade nobody wrote.
     */
    private static final Map<String, WorkoutEffectiveness> WORDS = Map.ofEntries(
            Map.entry("POOR", POOR), Map.entry("SCARSA", POOR),
            Map.entry("FAIR", FAIR), Map.entry("DISCRETA", FAIR),
            Map.entry("AVERAGE", AVERAGE), Map.entry("MEDIA", AVERAGE),
            Map.entry("GOOD", GOOD), Map.entry("BUONA", GOOD),
            Map.entry("EXCELLENT", EXCELLENT), Map.entry("OTTIMA", EXCELLENT));

    /** The message-key suffix for this step: {@code lastSession.effectiveness.good}. */
    public String suffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The grade in a model's answer, or empty when there is not exactly one.
     *
     * <p>Split into words rather than matched as a substring. A model asked for one word usually
     * gives one word, and sometimes gives a sentence containing it — but a substring search would
     * also find "media" inside "mediamente" and grade a session on a coincidence.
     *
     * <p>More than one grade in the answer is no grade at all. "Not poor, more like good" is a
     * sentence whose meaning depends on words this cannot read, and picking the first match would be
     * picking the negated one.
     */
    public static Optional<WorkoutEffectiveness> readFrom(String answer) {
        if (answer == null) {
            return Optional.empty();
        }
        WorkoutEffectiveness found = null;
        for (String word : answer.toUpperCase(Locale.ROOT).split("[^A-Z]+")) {
            WorkoutEffectiveness match = WORDS.get(word);
            if (match != null && match != found) {
                if (found != null) {
                    return Optional.empty();
                }
                found = match;
            }
        }
        return Optional.ofNullable(found);
    }

    /** The vocabulary the prompt offers, so the list cannot drift from the enum. */
    public static String ladder() {
        return String.join(", ", POOR.name(), FAIR.name(), AVERAGE.name(), GOOD.name(),
                EXCELLENT.name());
    }
}
