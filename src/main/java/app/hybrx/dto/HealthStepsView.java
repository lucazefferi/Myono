package app.hybrx.dto;

import java.time.Instant;
import java.time.LocalDate;

/** A bounded history response. Provider totals are separate and must never be added together. */
public record HealthStepsView(String provider, LocalDate date, String timeZone,
        int steps, Instant observedAt) {}
