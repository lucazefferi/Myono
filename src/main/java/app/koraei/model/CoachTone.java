package app.koraei.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * How direct the coach is allowed to be.
 *
 * <p>Three settings, and they change the wording rather than the content. That distinction is the
 * whole design: the numbers, the refusals and the safety rules are identical on all three, and what
 * moves is how much encouragement wraps them. A tone that changed what the coach was willing to
 * recommend would be a way to talk the application out of its own limits — "strict" must not mean
 * "will now prescribe a diet", and "easy" must not mean "will not mention that the load ratio is
 * 1.8".
 *
 * <p>Two independent settings use this: the coach and the nutrition side. Somebody who wants to be
 * pushed in the gym does not necessarily want to be pushed about what they ate, and that is exactly
 * the pair where getting it wrong does harm.
 *
 * <p>A closed set, like every vocabulary stored in a column here. {@link #fromIdOrDefault} answers
 * {@link #BALANCED} for anything unrecognised — the middle setting, which is the one nobody is
 * harmed by receiving unexpectedly.
 */
public enum CoachTone {

    /**
     * For someone starting out. Warm, patient, explains the reasoning, celebrates showing up at
     * all — and still says plainly when something is a bad idea.
     */
    EASY("easy", """
            Tone: encouraging and patient, for someone new to training. Explain your reasoning in
            plain language and define any term of art the first time you use it. Acknowledge the
            effort of turning up before you critique the session. Never sarcastic, never blunt for
            its own sake. You still state problems clearly - a risk left unmentioned to be kind is
            not kindness."""),

    /**
     * The default. An experienced coach talking to a regular: direct, unsentimental, not harsh.
     */
    BALANCED("balanced", """
            Tone: direct and practical, the way an experienced coach talks to someone who trains
            regularly. Lead with what matters, keep the encouragement short and earned, and do not
            pad. Assume the common vocabulary of training."""),

    /**
     * For an experienced athlete who wants the criticism first. Demanding, never contemptuous.
     */
    STRICT("strict", """
            Tone: demanding, for an experienced athlete who wants the criticism first and the
            praise only when it is deserved. Lead with what went wrong and what it costs them. No
            softening, no filler. Never contemptuous, never personal, and never about their body or
            their worth - you are hard on the training, not on the athlete.""");

    private final String id;
    private final String instruction;

    CoachTone(String id, String instruction) {
        this.id = id;
        this.instruction = instruction;
    }

    /** The value stored in the column, and the suffix of its message key. */
    public String id() {
        return id;
    }

    public String messageSuffix() {
        return id;
    }

    /** The lines appended to the system prompt for this setting. */
    public String instruction() {
        return instruction;
    }

    public static Optional<CoachTone> fromId(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(tone -> tone.id.equals(value)).findFirst();
    }

    /** The tone for a stored or submitted value, falling back to {@link #BALANCED}. */
    public static CoachTone fromIdOrDefault(String value) {
        return fromId(value).orElse(BALANCED);
    }

    public static final CoachTone DEFAULT = BALANCED;
}
