package app.myono.model;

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
 * <p>So: six questions, in the order in which the answers become useful - who they are and what they train, then
 * what they want, then what the week does not need, and last the plan itself.
 *
 * <ul>
 *   <li>{@link #BODY} — the figures every estimate needs. Without a weight there are no calories, and
 *       without a birth date or a measured maximum there is no heart-rate zone and therefore no
 *       training load. This one first because everything else reads it. Its four essentials, the
 *       disciplines and (since 29/11) the phone's consents are the answers the setup will not walk past;
 *   <li>{@link #SPORTS} — what they train, and for the gym the maximals. This is the denominator of every
 *       percentage the application prints, so it is required too;
 *   <li>{@link #GOALS} — a weight goal, which is what the food figures read. Written in their own words if they
 *       prefer, and read back as ticks to confirm;
 *   <li>{@link #NOTES} — anything else the coach should know: an injury, an allergy, a shift pattern;
 *   <li>{@link #SYNC} — the consents of the phone's readings, chosen - all, some or none - and required since 29/11;
 *   <li>{@link #PLAN} — the training itself, last, once everything a plan reads is known: a plan, and for a gym
 *       athlete the schedules, photographed day by day or written by Myono.
 * </ul>
 *
 * <p>Until 09/10 a step {@code PLAN} sat after the schedule - the week the coach proposed, which read
 * every answer above it. It left with the proposed week (L7, decision 13: «si fa tutto tramite piani»). Since
 * 31/10 {@link #PLAN} is the section where the plan is made, on {@code /piani/nuovo}, and the gym schedules with
 * it (Luca: «alla fine metti sezione per creare un piano di allenamento, upload foto o creazione schede palestra
 * mettila in questa sezione»).
 *
 * <p>{@link #WELCOME} is the door and {@link #DONE} is the way out. Neither asks for anything.
 *
 * <p><b>31/10, the analysis of the whole setup</b> (Luca: «Fai tutte le selezioni che hai proposto»): the measures and the
 * photo left the setup for the profile - one is the body-fat estimate, the other changes nothing Myono computes -,
 * the weekly sessions and kilometres left the disciplines (a plan asks how many times), the goals kept the weight only
 * (a plan asks what it is for), and a step for the hours came in, before the goals. It left on 13/11 with the hours
 * themselves (Luca: «Togliamo la gestione degli orari»): the days a plan does not use are asked when the plan is made.
 *
 * <p>The id is the URL segment and the message-key suffix, which are the same string by design.
 */
public enum OnboardingStep {

    /** Hello, and what the next few minutes are for. */
    WELCOME("welcome", false),

    /** Name, birth date, sex, weight, height and lifestyle (the maximum heart rate is in the profile since 31/10). */
    BODY("body", true),

    /** The disciplines, and for the gym the maximals if they know them. */
    SPORTS("sports", true),

    /** A weight goal, in ticks or in their own words (31/10: the other areas are a plan's purpose). */
    GOALS("goals", false),

    /** Anything about them the coach should know: injuries, allergies, a shift pattern. */
    NOTES("notes", false),

    /**
     * The phone's health data (Apple Health, Health Connect), or a file from a watch. Since 29/11 the third question the
     * walk will not go past: the consents of the phone's readings are chosen here - all, some or none - and the walk
     * records the choice (Luca: «deve esserci una schermata obbligatoria [...] può anche non accettarli nessuno, però
     * dobbiamo farglieli inserire»).
     */
    SYNC("sync", true),

    /**
     * A training plan, and the schedules of each discipline: last, when what a plan reads is known (31/10). Required since 17/12
     * (Luca, 12/12: the plan at the end of the setup, «100% guidato»): the setup does not close without a plan.
     */
    PLAN("plan", true),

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
     * <p>Four of them do: the body figures and the disciplines - one to compute anything at all, the other
     * to know what to plan -, since 29/11 the phone's consents, which must be chosen even when the answer is
     * no, and since 17/12 the plan. Everything else can be left for later, and says so on its own screen.
     *
     * <p>"Required" is about the order and about closing: the setup does not go past them, and it cannot
     * be closed while one of them is open (DECISIONI 30/08, «Dalla configurazione non si esce più a metà»).
     */
    public boolean required() {
        return required;
    }

    /**
     * Which of the three rows of the welcome screen this step belongs to (taglio 10, mock 40): who they are
     * and what they train - two of the three required questions are here -, what they want to get to, and the rest (the
     * third, the phone's consents, among them).
     * Zero for the door and the way out. The rows' titles are fixed; the names under them are the steps.
     */
    public int welcomeRow() {
        return switch (this) {
            case BODY, SPORTS -> 1;
            case GOALS -> 2;
            case NOTES, SYNC, PLAN -> 3;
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
