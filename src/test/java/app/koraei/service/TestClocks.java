package app.koraei.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import app.koraei.dto.AthleteProfile;

/**
 * An {@link AthleteClock} for tests that are not about time zones.
 *
 * <p>The daily allowance resets at the athlete's own midnight, so the guard needs a clock. Most of
 * the tests around it are about counting rather than about when the count starts, and they should
 * not have to build a profile with a zone on it to say so.
 */
final class TestClocks {

    private TestClocks() {
    }

    /** Everyone lives in UTC, and today started at midnight UTC. */
    static AthleteClock utc() {
        AthleteClock clock = mock(AthleteClock.class);
        Instant midnight = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        when(clock.startOfToday(any(UUID.class))).thenReturn(midnight);
        when(clock.startOfToday(any(AthleteProfile.class))).thenReturn(midnight);
        when(clock.today(any(UUID.class))).thenReturn(LocalDate.now(ZoneOffset.UTC));
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneOffset.UTC);
        return clock;
    }
}
