package app.myono.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A plan's running test recorded live, the test alone (16/12): its time and distance become the result of the day's «Test»,
 * after the commit ({@code RunTestResults}).
 */
public record RunTestRecorded(UUID userId, Instant startedAt, int seconds, int metres) {
}
