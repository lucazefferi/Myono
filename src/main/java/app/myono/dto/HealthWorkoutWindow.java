package app.myono.dto;

import java.time.Instant;

/** Bounded foreground range issued by the server for one native workout read. */
public record HealthWorkoutWindow(Instant start, Instant end) implements java.io.Serializable {}
