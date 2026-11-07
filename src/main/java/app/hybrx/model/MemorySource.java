package app.hybrx.model;

/**
 * Where a stored memory came from (spec §6.4).
 *
 * <p>Kept alongside every memory so the coach can weigh them differently and, more importantly, so
 * the athlete can see on the memory page why the system believes something about them.
 */
public enum MemorySource {

    /**
     * A habit derived from the athlete's own record by the nightly job, written by Java, one row per
     * {@code habit_key}: «cosa il coach ha capito di te». Replaced when the fact changes, dropped
     * when the record stops supporting it; never a copy of a row another table holds (03/10).
     */
    INSIGHT,

    /**
     * Something the athlete said in chat and asked the coach to remember, or typed on the notes page.
     *
     * <p><b>Not written any more since 03/10</b> (Luca: <i>«le abitudini derivate da AI non devono poter
     * essere aggiunte dallo user, ma può solo toglierle»</i>): «Ricorda questo», the coach's
     * {@code saveAthleteNote} and the setup's lines are gone, and what the athlete says reaches the
     * coach by being read ({@link #SELF_REPORT}). The rows already written stay theirs: readable,
     * correctable, closable, deletable, and still the only ones searched by similarity. And since
     * 07/11 replaceable: a later note on the same subject closes one (Luca: <i>«note vecchissime e
     * superate da altre note o da messaggi miei»</i>), and the note that takes its place is a
     * {@code CHAT_NOTE} too, outside the pruning like the words it replaces
     * ({@code MemoryService.mergeWithNeighbours}).
     */
    CHAT_NOTE,

    /**
     * Written by the nightly compaction to replace a stretch of old conversation before deleting
     * it.
     *
     * <p>Separate from {@link #CHAT_NOTE} because the two have different lifetimes: a summary was
     * produced by the machine and may be dropped when memory needs bounding, while a note the
     * athlete deliberately asked for must not be.
     */
    CHAT_SUMMARY,

    /**
     * Derived from what the athlete told the application elsewhere: the sentence they wrote about
     * their goals during the setup ({@code GoalTextReader}): one note, the latest, which
     * {@code MemoryService.rememberGoals} writes over the one before.
     *
     * <p>Not a {@link #CHAT_NOTE}, and it matters beyond bookkeeping: the setup asks "is there
     * anything else I should know" and decides whether to ask by looking for a note the athlete
     * deliberately wrote, so a note created on their behalf must not answer that for them.
     */
    PROFILE,

    /**
     * Something the athlete wrote in their own words, which the application recognised as durable
     * without being asked to keep it.
     *
     * <p>The gap this fills was reported as <i>"il check-up deve generare note ma anche qualsiasi
     * cosa scritta ovunque alla chat deve generarle"</i>. An athlete typing "da due settimane il
     * ginocchio destro fa male sotto carico" into the check-up's free-text box had said the single
     * most important thing anyone had said to the coach all month, and it reached that day's prompt
     * and then nothing: the next morning the coach did not know it. In chat the same sentence
     * depended on the model choosing to call {@code saveAthleteNote} while it was busy answering,
     * which is a hope, not a mechanism.
     *
     * <p>Separate from {@link #CHAT_NOTE} for the reason {@link #CHAT_SUMMARY} is: that one means
     * "the athlete asked me to keep this" and is never touched, while this one was picked by the
     * machine and is inside the ceiling that bounds the table. Separate from {@link #INSIGHT}
     * because on the memory page the athlete has to be able to tell "you told me this" from "I
     * worked this out about you" — two very different reasons for the system to believe something.
     */
    SELF_REPORT;

    /**
     * Whether the application produced this by itself, rather than the athlete asking for it.
     *
     * <p>This is what pruning is allowed to touch. Deleting an observation the system wrote is
     * housekeeping; deleting something a person told the coach to remember is losing their data,
     * and no storage limit justifies it — those go only when the athlete presses Forget.
     *
     * <p>{@link #SELF_REPORT} sits on the housekeeping side of that line, and it is the one
     * uncomfortable call here: the words were the athlete's, but keeping them was the machine's
     * idea, and something has to bound a table that grows by itself. It only bites past three
     * hundred machine-written notes for one athlete, oldest first — and the alternative, a category
     * that can never be pruned and fills on its own, is how a table stops being bounded at all.
     */
    public boolean isGenerated() {
        return this == INSIGHT || this == CHAT_SUMMARY || this == SELF_REPORT;
    }
}
