package app.koraei.model;

/**
 * Where a planned session ended up.
 *
 * <p>{@link #SKIPPED} exists instead of deleting the row, and that is the interesting one: a skipped
 * session is information. A coach reading "three strength sessions planned, three skipped" knows
 * something a coach reading an empty week cannot know — the athlete meant to go and did not, which
 * is a different conversation from never having planned it.
 */
public enum PlannedStatus {

    /** Written down and still ahead of them, or behind them and unaccounted for. */
    PLANNED,

    /** A workout landed that matches the day and the discipline. Set by the application, not by hand. */
    DONE,

    /** Deliberately dropped by the athlete. Kept, because deciding not to train is a decision. */
    SKIPPED
}
