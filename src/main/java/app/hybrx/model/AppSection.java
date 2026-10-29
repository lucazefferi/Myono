package app.hybrx.model;

import java.util.Optional;

/** Closed allow-list of application destinations the coach may offer. */
public enum AppSection {
    GOALS("/goals", "chat.link.goals"),
    SCHEDULED("/planned", "chat.link.week"),
    // «Stile di vita e orari»: dal 29/10 è lì che si segna un giorno in cui non ci si allena (prima su /planned).
    HOURS("/orari", "chat.link.hours"),
    // "Piano di allenamento AI": dal 09/10 (L7) un piano si chiede da «Nuovo piano», e la settimana proposta
    // dal coach non c'e' piu'. Portava a /programmazione#propose; il nome resta, perche' i collegamenti gia'
    // salvati nei messaggi della chat (chat_messages.links) lo nominano e devono continuare a portare da qualche parte.
    AI_PLAN("/piani/nuovo", "chat.link.aiPlan"),
    GYM_PLANS("/allenamento", "chat.link.gym"),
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
