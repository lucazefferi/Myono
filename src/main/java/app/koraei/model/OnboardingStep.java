package app.koraei.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The guided setup, one screen at a time.
 *
 * <p>Registration asks for an email and a password and nothing else, on purpose: nobody should have to
 * fill in a form about their body before seeing what the product does. The cost of that landed on the
 * first screen after login — a dashboard with no readiness, no load, no activities and no explanation —
 * and the banners that patched it are a list of chores, not a welcome.
 *
 * <p>So: four questions, in the order in which the answers become useful.
 *
 * <ul>
 *   <li>{@link #BODY} — the figures every estimate needs. Without a weight there are no calories, and
 *       without a birth date or a measured maximum there is no heart-rate zone and therefore no
 *       training load. This one first because everything else reads it;
 *   <li>{@link #SPORTS} — what they train and how much of it they mean to do each week. This is the
 *       denominator of every percentage the application prints;
 *   <li>{@link #GOALS} — what they are training for, which is what the coach reads before it says
 *       anything;
 *   <li>{@link #DATA} — where the workouts will come from: a connected account, a file, or the app
 *       itself. Last because it is the only one that can be answered later without the rest going
 *       wrong.
 * </ul>
 *
 * <p>{@link #WELCOME} is the door and {@link #DONE} is the way out. Neither asks for anything.
 *
 * <p>The id is the URL segment and the message-key suffix, which are the same string by design.
 */
public enum OnboardingStep {

    /** Hello, and what the next two minutes are for. */
    WELCOME("welcome"),

    /** Birth date, sex, weight, height, and the maximum heart rate if they know it. */
    BODY("body"),

    /** Disciplines and the weekly target for each. */
    SPORTS("sports"),

    /** What they are training for, and a target weight if they have one. */
    GOALS("goals"),

    /** Where the training data will come from. */
    DATA("data"),

    /** Finished: what the application can do now, and the way to the dashboard. */
    DONE("done");

    private final String id;

    OnboardingStep(String id) {
        this.id = id;
    }

    /** The URL segment, and the suffix of every message key belonging to this step. */
    public String id() {
        return id;
    }

    /**
     * How far along this step is, 1-based, counting only the steps that ask something.
     *
     * <p>WELCOME and DONE are not numbered: "1 of 6" on a screen with no question in it makes the
     * setup look longer than it is, and the last screen is a receipt rather than a step.
     */
    public int number() {
        return ordinal();
    }

    /** How many steps the progress indicator counts: the four that ask something. */
    public static int asking() {
        return DATA.ordinal();
    }

    /** Whether this step has a question on it, and therefore a place in the progress indicator. */
    public boolean asksSomething() {
        return this != WELCOME && this != DONE;
    }

    /** Parses a URL segment coming from the browser; empty when it is not one of ours. */
    public static Optional<OnboardingStep> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(java.util.Locale.ROOT);
        return Arrays.stream(values()).filter(step -> step.id.equals(trimmed)).findFirst();
    }
}
