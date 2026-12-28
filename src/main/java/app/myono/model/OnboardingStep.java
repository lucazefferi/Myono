package app.myono.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The guided setup, one screen at a time: two since 28/12, both required, then the Home.
 *
 * <p>The sign-up asks nothing about the body: nobody should fill in a form about it before seeing what the product does. The
 * setup asks the two things everything else is computed from. The rest is asked where it is needed or told to the coach: a
 * weight goal is a reason of the plan, an injury is said in the check-up or in the chat, and the phone's consents and the
 * first plan belong to the first Home ({@code UserAccount.homeAsk}).
 *
 * <p>The id is the URL segment and the message-key suffix, which are the same string by design.
 */
public enum OnboardingStep {

    /** «Chi sei?»: sex, weight and height; the name and the birth date only when they are missing. */
    BODY("body"),

    /** «Cosa ti piace fare?»: the disciplines, and one answer for how long. The last screen: it closes the setup. */
    SPORTS("sports");

    private final String id;

    OnboardingStep(String id) {
        this.id = id;
    }

    /** The URL segment, and the suffix of every message key belonging to this step. */
    public String id() {
        return id;
    }

    /** The screen after this one, or empty on the last. */
    public Optional<OnboardingStep> next() {
        return at(ordinal() + 1);
    }

    /** The screen before this one, or empty on the first. */
    public Optional<OnboardingStep> previous() {
        return at(ordinal() - 1);
    }

    private static Optional<OnboardingStep> at(int place) {
        return place < 0 || place >= values().length ? Optional.empty() : Optional.of(values()[place]);
    }

    /** Parses a URL segment coming from the browser; empty when it is not one of ours. */
    public static Optional<OnboardingStep> fromId(String id) {
        return Arrays.stream(values()).filter(step -> step.id.equals(id)).findFirst();
    }
}
