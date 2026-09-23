package app.hybrx.service;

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

    private DurableNote() {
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
