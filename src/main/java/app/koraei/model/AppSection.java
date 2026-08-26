package app.koraei.model;

import java.util.Optional;

/**
 * The places in the application the coach is allowed to send an athlete.
 *
 * <p>Asked for by Davide: "se ad esempio gli dice 'ho in programma una gara a ottobre' deve scrivere
 * la nota e proporgli collegamenti rapidi alle sezioni correlate", and "'voglio perdere 4kg' deve
 * rispondere e mettere due link rapidi alla sezione obiettivi e scheda alimentare". A sentence like
 * that is not a question, it is a decision, and the two or three screens where it gets acted on are
 * buried in a menu the athlete has to remember exists.
 *
 * <h2>Why this is an enum and not a URL the model writes</h2>
 *
 * <p>The coach's output is untrusted text, and part of what it reads is text the athlete wrote —
 * text somebody else could have planted in it (spec §7.8, ADR-10). A model that could name its own
 * destination could name {@code https://…} and we would be rendering an attacker's link inside the
 * athlete's own conversation, with our styling around it. So the model does not name a destination:
 * it names one of these, by constant, and the path comes from this file. Anything it says that is
 * not on this list is dropped, and there is no syntax in which it can express anything else.
 *
 * <p>The label is a message key rather than a string, so a link says what the menu entry it leads to
 * says, in the athlete's language, and stays that way when either is renamed.
 */
public enum AppSection {

    /** What they are training for: races, targets, the weekly volume per sport. */
    GOALS("/goals", "chat.link.goals"),

    /** The seven-day agenda of what is planned. */
    SCHEDULED("/planned", "chat.link.week"),

    /** Where a training plan gets written for them. */
    AI_PLAN("/planned#propose", "chat.link.aiPlan"),

    /** Gym schedules: the exercises, the loads, the tracker. */
    GYM_PLANS("/plans", "chat.link.gym"),

    /** What they have actually done. */
    HISTORY("/sessions", "chat.link.history"),

    /** The eating plan, with its dishes and grammages. */
    DIET("/diet", "chat.link.diet"),

    /** Weight over time, and the target. */
    WEIGHT("/weight", "chat.link.weight"),

    /** Today's five subjective recovery signals. */
    CHECK_IN("/dashboard#daily-check-in", "chat.link.checkIn"),

    /** What the coach has written down about them. */
    NOTES("/memory", "chat.link.notes"),

    /** Strava and the other syncs. */
    CONNECTIONS("/connections", "chat.link.connections");

    private final String path;
    private final String labelKey;

    AppSection(String path, String labelKey) {
        this.path = path;
        this.labelKey = labelKey;
    }

    public String path() {
        return path;
    }

    public String labelKey() {
        return labelKey;
    }

    /**
     * Reads one name as the model wrote it, and refuses everything else.
     *
     * <p>Case and stray spaces are forgiven because they are the model being sloppy, not the model
     * asking for something different. A name that is not one of the constants is not corrected or
     * guessed at — it is simply not a section, and an empty result is how this says so.
     */
    public static Optional<AppSection> named(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String cleaned = name.strip().toUpperCase();
        for (AppSection section : values()) {
            if (section.name().equals(cleaned)) {
                return Optional.of(section);
            }
        }
        return Optional.empty();
    }
}
