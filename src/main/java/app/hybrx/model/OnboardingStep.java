package app.hybrx.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The guided setup, one screen at a time.
 *
 * <p>Registration asks for what an account cannot be opened without - a name, an email, a password, the
 * birth date (the sixteen years), the colour and the two consents - and nothing about the body, on
 * purpose: nobody should have to fill in a form about their body before seeing what the product does. The
 * cost of that landed on the first screen after login — a dashboard with no readiness, no load, no
 * activities and no explanation — and the banners that patched it are a list of chores, not a welcome.
 *
 * <p>So: nine questions, in the order in which the answers become useful - the ones the week is built
 * from, then the week, right after the goals, and then what the week does not need.
 *
 * <ul>
 *   <li>{@link #BODY} — the figures every estimate needs. Without a weight there are no calories, and
 *       without a birth date or a measured maximum there is no heart-rate zone and therefore no
 *       training load. This one first because everything else reads it. Its four essentials and the
 *       disciplines are the only answers the setup will not walk past;
 *   <li>{@link #SHAPE} — neck and waist, and the hip as well for a woman. Optional, and the one screen
 *       that has to say what it is for: these three are the body-fat estimate, which is a different
 *       figure from the BMI the height and weight already give;
 *   <li>{@link #SPORTS} — what they train and how much of it they mean to do each week. This is the
 *       denominator of every percentage the application prints, so it is required too;
 *   <li>{@link #GOALS} — what they are training for, which is what the coach reads before it says
 *       anything. Written in their own words if they prefer, and read back as ticks to confirm;
 *   <li>{@link #GYM} — a gym schedule, photographed or typed. Only asked of an athlete who declared a
 *       strength discipline: to everybody else it is a question about equipment they do not use;
 *   <li>{@link #PLAN} — the week the coach proposes, right after the goals and the schedule: it reads
 *       every answer above, and it is the reason the setup asks for any of them;
 *   <li>{@link #NOTES} — anything else the coach should know: an injury, an allergy, a shift pattern;
 *   <li>{@link #PHOTO} — the profile picture. Late on purpose. It changes nothing the application can
 *       compute, and asking a stranger for their face on the second screen is how a setup starts
 *       feeling like a social network;
 *   <li>{@link #SYNC} — where the workouts will come from: a connected account, or a file.
 * </ul>
 *
 * <p>The last three come after the week because the week is not built from them.
 *
 * <p>{@link #WELCOME} is the door and {@link #DONE} is the way out. Neither asks for anything.
 *
 * <p>The id is the URL segment and the message-key suffix, which are the same string by design.
 */
public enum OnboardingStep {

    /** Hello, and what the next few minutes are for. */
    WELCOME("welcome", false),

    /** Birth date, sex, weight, height, and the maximum heart rate if they know it. */
    BODY("body", true),

    /** Neck, waist and — for a woman, because the formula needs it — the hip. All optional. */
    SHAPE("shape", false),

    /** Disciplines and the weekly target for each. */
    SPORTS("sports", true),

    /** What they are training for, in ticks or in their own words. */
    GOALS("goals", false),

    /** A gym schedule to train from. Asked only of athletes who train in a gym. */
    GYM("gym", false),

    /**
     * The coach's proposal for the coming week.
     *
     * <p>Directly after the goals, and after the gym schedule only because the schedule is an input to
     * it — a proposed gym session with no schedule behind it is a word, which is why that step exists
     * at all. Everything below this one used to come first and does not belong there: asked for by
     * Davide, <i>"completata la fase di onboarding dopo aver salvato il profilo deve automaticamente
     * portare alla sezione obiettivi e poi alla pianificazione settimanale"</i>.
     *
     * <p>He is right about the shape of it. The profile, the disciplines and the goals are the three
     * answers the week is built from; a photograph, a note and a connected watch are not, and putting
     * three optional screens between "this is what I am training for" and "here is your week" is three
     * chances to close the setup one screen before the thing it was for.
     */
    PLAN("plan", false),

    /** Anything about them the coach should know: injuries, allergies, a shift pattern. */
    NOTES("notes", false),

    /** The profile picture. */
    PHOTO("photo", false),

    /** A connected account, or a file from a watch. */
    SYNC("sync", false),

    /** Finished: what the application can do now, and the way to the dashboard. */
    DONE("done", false);

    private final String id;
    private final boolean required;

    OnboardingStep(String id, boolean required) {
        this.id = id;
        this.required = required;
    }

    /** The URL segment, and the suffix of every message key belonging to this step. */
    public String id() {
        return id;
    }

    /**
     * Whether the setup refuses to walk past this question.
     *
     * <p>Two of them do: the body figures and the disciplines. Both are read by the week the setup proposes
     * right after the goals — one to compute anything at all, the other to know what to plan — so skipping
     * them and then asking for a plan would produce a week built on nothing. Everything else can be left for later,
     * and says so on its own screen.
     *
     * <p>"Required" is about the order and about closing: the setup does not go past them, and it cannot
     * be closed while one of them is open (DECISIONI 30/08, «Dalla configurazione non si esce più a metà»).
     */
    public boolean required() {
        return required;
    }

    /**
     * Which of the three rows of the welcome screen this step belongs to (taglio 10, mock 40): who they are
     * and what they train - the two required questions are here -, what they want to get to, and the rest.
     * Zero for the door and the way out. The rows' titles are fixed; the names under them are the steps this
     * athlete will really be asked, so somebody who does not lift is not promised a schedule.
     */
    public int welcomeRow() {
        return switch (this) {
            case BODY, SHAPE, SPORTS -> 1;
            case GOALS, GYM, PLAN -> 2;
            case NOTES, PHOTO, SYNC -> 3;
            case WELCOME, DONE -> 0;
        };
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
