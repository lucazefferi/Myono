package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The guided setup, one screen at a time: four since 28/12, in the order in which the answers become useful.
 *
 * <p>Registration asks for what an account cannot be opened without, and nothing about the body: nobody should fill in a
 * form about their body before seeing what the product does. The setup asks the rest: what every estimate reads
 * ({@link #BODY}), what they train and for how long ({@link #SPORTS}), a weight goal if they have one ({@link #GOALS}), and
 * whatever no field can hold ({@link #NOTES}).
 *
 * <p>Until 28/12 there were eight: a welcome, the phone's consents, the training plan and a last page too. Davide, after the
 * testers' screenshots: «L'onboarding di adesso togli il piano di allenamento. Il piano di allenamento lo lasciamo solo in
 * app». The plan is made on {@code /piani/nuovo}, where the first Home takes them ({@link PlanGuide}), and the consents are
 * asked on that Home ({@code UserAccount.homeAsk}).
 *
 * <p>The id is the URL segment and the message-key suffix, which are the same string by design.
 */
public enum OnboardingStep {

    /** Weight, height, sex and, if they like, how much they move; the name and the birth date only when they are missing. */
    BODY("body", true),

    /** The disciplines, and for how long: the paces, the kilometres and the maximals are asked by «Nuovo piano». */
    SPORTS("sports", true),

    /** A weight goal: the other goals are a plan's purpose (31/10). */
    GOALS("goals", false),

    /** Anything about them the coach should know: injuries, allergies, a shift pattern. The last screen: it closes the setup. */
    NOTES("notes", false);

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
     * Whether the setup refuses to walk past this question: the body figures, to compute anything at all, and the
     * disciplines, to know what to plan. The others carry «Salta».
     */
    public boolean required() {
        return required;
    }

    /** The screen after this one, or empty on the last. Every screen, answered or not: a step never disappears on the way. */
    public Optional<OnboardingStep> next() {
        return at(ordinal() + 1);
    }

    /** The screen before this one, with its answers, or empty on the first. */
    public Optional<OnboardingStep> previous() {
        return at(ordinal() - 1);
    }

    private static Optional<OnboardingStep> at(int place) {
        return place < 0 || place >= values().length ? Optional.empty() : Optional.of(values()[place]);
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
