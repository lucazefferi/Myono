package app.myono.service;

import java.util.Locale;

/**
 * What makes a sentence still true when it is read a month later.
 *
 * <p>Two places write notes meant to last: {@link NightlyJobs}, which turns counted facts into an
 * observation, and {@link SelfReportNotes}, which turns something the athlete wrote into a note.
 * They have different jobs and one shared failure — a sentence that is about a day rather than
 * about a person. "Completed 34% of planned sessions this week" is how a card ended up reading 17%
 * under a paragraph saying 34%, and "oggi ha il ginocchio dolorante" is the same mistake in the
 * other half of the application: nothing takes it down, so it is quoted as current for as long as
 * the note exists.
 *
 * <p>The rule lives here rather than twice, because two copies of a word list diverge — one of them
 * gains "domani" and the other does not, and nothing fails. {@code SelfReportNotesTest} keeps the
 * two callers honest about using it.
 *
 * <p>What is deliberately <b>not</b> here is the digit rule. An insight may never carry a figure: a
 * percentage or a count written into a memory is a snapshot quoted as current for months. A
 * self-report often must — <i>"voglio perdere 4 kg"</i>, <i>"ha una gara il 12 ottobre"</i> — and
 * stripping the number would leave a note that has lost the point of itself. Same failure, two
 * different right answers, so only the shared half is shared.
 */
final class DurableNote {

    /**
     * The words that pin a sentence to the day it was written, in both languages the app speaks.
     *
     * <p>Matched as substrings and on purpose loose: a note that says "today" in any construction
     * is a note that will be false tomorrow, and the reader has no way to know when it was written.
     */
    private static final String[] TIED_TO_THE_DAY = {
        "questa settimana", "this week", "oggi", "today", "ieri", "yesterday",
        "settimana scorsa", "last week", "stamattina", "stasera", "this morning", "tonight",
    };

    /**
     * The words that say a sentence is about a pain: here before a score, and in {@link NotesAPainCloses} to tell a note
     * about a pain from one about a knee (07/11). One list, so the two cannot drift. E dal 27/11 la tensione, la contrattura
     * e la rigidità: «tensione al polpaccio destro» era una nota su un polpaccio e non su un dolore, e il polpaccio detto
     * passato non la chiudeva.
     */
    static final String PAIN_WORDS = "(?:dolor|fastidi|\\bmale\\b|dolent|indolenz|fitt|tension|contrattur|rigidit|pain|ache"
            + "|sore|discomfort|tight|stiff)";

    /**
     * A pain word before a score, in the same sentence and at most 160 characters back: only then is «4/10» a pain and not a date (il 5/10) or a
     * count (3 su 10 sedute). Revisione del 22/10, prima del rilascio: senza, il filtro cancellava «il 19/10/2026» e
     * «3 su 10 sedute», e la prima notte la riunione l'avrebbe passato su tutte le note scritte dall'applicazione.
     */
    private static final String AFTER_A_PAIN = "(?<=" + PAIN_WORDS + "[^.;!?\\n]{0,160})";

    /**
     * The score itself: a number from 0 to 10, never the inside of a date («19/10», «5/10/2026»).
     */
    private static final String A_SCORE =
            "(?<![\\d/])(?:10|\\d)(?:[.,]\\d)?\\s*(?:/|su|out of)\\s*10\\b(?!/\\d)";

    /**
     * A pain score in brackets: «(4/10)», «(6 su 10)».
     */
    private static final java.util.regex.Pattern SCORE_IN_BRACKETS = java.util.regex.Pattern.compile(
            AFTER_A_PAIN + "\\s*\\(\\s*" + A_SCORE + "\\s*\\)",
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    /**
     * A pain score in the sentence, with the little word that leads to it: «fino a 4/10», «a 3/10», «6 su 10», «at 3/10».
     * The little word is a whole word (\\b): without it «caviglia 5/10» lost its last letter, read as «a».
     */
    private static final java.util.regex.Pattern SCORE_IN_THE_SENTENCE = java.util.regex.Pattern.compile(
            AFTER_A_PAIN + ",?\\s*(?:\\b(?:fino|ancora|up)\\s+(?:a|to)\\s+|\\b(?:a|di|at|of)\\s+)?" + A_SCORE,
            java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);

    private DurableNote() {
    }

    /**
     * The sentence without its pain scores (22/10, Luca, with three notes about the same knee, each with its «4/10»).
     *
     * <p>A pain score is a snapshot of one day, and pain has a table of its own that the athlete updates every time the
     * home asks «come va?»: copied into a note, the number is quoted for months after it has dropped to 2. Where the
     * pain is and what makes it worse stay; the number goes. The prompts ask for this, and this is the guarantee - a
     * rule that must hold is the server's. Only scores out of ten: «4 kg» and «3/4 delle sedute» are not a pain.
     */
    static String withoutPainScores(String text) {
        if (text == null) {
            return null;
        }
        String without = SCORE_IN_BRACKETS.matcher(text).replaceAll("");
        without = SCORE_IN_THE_SENTENCE.matcher(without).replaceAll("");
        return without.replaceAll("\\s+([,.;:])", "$1").replaceAll(" {2,}", " ").strip();
    }

    /** Whether this sentence is about a particular day, and therefore not worth remembering. */
    static boolean tiedToTheDay(String text) {
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : TIED_TO_THE_DAY) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
