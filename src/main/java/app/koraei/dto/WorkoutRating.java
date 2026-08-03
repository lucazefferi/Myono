package app.koraei.dto;

import app.koraei.model.WorkoutEffectiveness;

/**
 * What the last-session card knows about one workout's grade: the word, or whether to ask for it.
 *
 * <p>Three states rather than a nullable grade, and the third one is the reason. A card with no
 * grade yet has to fetch it after the page paints — the same pattern the advice under each box uses,
 * because a model call belongs after the figures are on screen and not in front of them. But a
 * session with too little history behind it will <em>never</em> have a grade, and a tile that asks
 * for one on every single page load would be a request every time the athlete opens the app, for
 * ever, to be told no again.
 *
 * <p>So the server decides, once, whether asking is worth it, and the tile only carries the
 * {@code hx-post} when it is.
 *
 * @param grade   the coach's word, or null when there is none yet
 * @param pending true when there is no grade but enough history for one to be worth asking for
 */
public record WorkoutRating(WorkoutEffectiveness grade, boolean pending) {

    private static final WorkoutRating NONE = new WorkoutRating(null, false);
    private static final WorkoutRating PENDING = new WorkoutRating(null, true);

    /** Nothing to show and nothing to ask: too little history, or not this athlete's workout. */
    public static WorkoutRating none() {
        return NONE;
    }

    /** No grade yet, and enough behind this session to be worth asking the coach for one. */
    public static WorkoutRating worthAsking() {
        return PENDING;
    }

    public static WorkoutRating of(WorkoutEffectiveness grade) {
        return grade == null ? NONE : new WorkoutRating(grade, false);
    }

    public boolean exists() {
        return grade != null;
    }

    /** The message-key suffix for the word to print, e.g. {@code good}. */
    public String suffix() {
        return grade.suffix();
    }
}
