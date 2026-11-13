package app.myono.dto;

import java.time.Instant;
import java.time.LocalDate;

/** Absolute boundaries preserve the athlete's calendar day across daylight-saving changes. */
public record HealthReadWindow(LocalDate date, Instant start, Instant end) implements java.io.Serializable {}
