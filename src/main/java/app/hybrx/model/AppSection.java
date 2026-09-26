package app.hybrx.model;

import java.util.Optional;

/** Closed allow-list of application destinations the coach may offer. */
public enum AppSection {
    GOALS("/goals", "chat.link.goals"),
    SCHEDULED("/planned", "chat.link.week"),
    // "Piano di allenamento AI": la proposta del coach sta su /programmazione dal 14/09, e #propose e'
    // lì (il bottone o la settimana proposta). Portava a /planned#propose, un'ancora che non c'era più.
    AI_PLAN("/programmazione#propose", "chat.link.aiPlan"),
    GYM_PLANS("/plans", "chat.link.gym"),
    HISTORY("/sessions", "chat.link.history"),
    DIET("/diet", "chat.link.diet"),
    WEIGHT("/weight", "chat.link.weight"),
    CHECK_IN("/check-up", "chat.link.checkIn"),
    NOTES("/memory", "chat.link.notes"),
    CONNECTIONS("/connections", "chat.link.connections");

    private final String path;
    private final String labelKey;
    AppSection(String path, String labelKey) { this.path = path; this.labelKey = labelKey; }
    public String path() { return path; }
    public String labelKey() { return labelKey; }
    public static Optional<AppSection> named(String name) {
        if (name == null) return Optional.empty();
        String cleaned = name.strip().toUpperCase();
        for (AppSection section : values()) if (section.name().equals(cleaned)) return Optional.of(section);
        return Optional.empty();
    }
}
