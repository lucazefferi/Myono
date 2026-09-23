package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import app.hybrx.dto.AthleteProfile;

/**
 * An {@link AthleteClock} for tests that are not about time zones.
 *
 * <p>The daily allowance resets at the athlete's own midnight, so the guard needs a clock. Most of
 * the tests around it are about counting rather than about when the count starts, and they should
 * not have to build a profile with a zone on it to say so.
 *
 * <p><b>{@code allowanceWindowStart} è il metodo che il tetto chiama davvero</b>, e va stubbato con
 * lo stesso istante di {@code startOfToday}: qui vale la stessa cosa, perché in un mondo a UTC senza
 * finestre già aperte la finestra parte da mezzanotte. Sono due metodi diversi in produzione per un
 * motivo che sta altrove — la finestra si decide all'apertura e si scrive, così cambiare fuso non la
 * accorcia (vedi {@code AllowanceWindowTest}) — e qui non c'entra.
 */
final class TestClocks {

    private TestClocks() {
    }

    /** Everyone lives in UTC, and today started at midnight UTC. */
    static AthleteClock utc() {
        AthleteClock clock = mock(AthleteClock.class);
        Instant midnight = LocalDate.now(ZoneOffset.UTC).atStartOfDay(ZoneOffset.UTC).toInstant();
        when(clock.startOfToday(any(UUID.class))).thenReturn(midnight);
        when(clock.allowanceWindowStart(any(UUID.class))).thenReturn(midnight);
        when(clock.activeWindowStart(any(UUID.class))).thenReturn(midnight);
        when(clock.startOfToday(any(AthleteProfile.class))).thenReturn(midnight);
        when(clock.today(any(UUID.class))).thenReturn(LocalDate.now(ZoneOffset.UTC));
        when(clock.zoneOf(any(UUID.class))).thenReturn(ZoneOffset.UTC);
        return clock;
    }
}
