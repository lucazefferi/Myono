package app.hybrx.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** A bounded history response. Provider totals are separate and must never be added together. */
public record HealthStepsView(String provider, LocalDate date, String timeZone,
        int steps, Instant observedAt) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    /**
     * The day, written the way {@code PlannedSessionView} writes one.
     *
     * <p>Here and not in the template: {@code #temporals} resolves against the server's zone, which
     * is UTC in a container, and {@code TemplateTimeZoneTest} refuses it for that reason. This one
     * is a {@code LocalDate} and would have survived - but a rule that holds only where somebody
     * checked the type is a rule that breaks on the next copy of the line.
     */
    public String dayLabel() {
        return date.format(DAY);
    }
}
