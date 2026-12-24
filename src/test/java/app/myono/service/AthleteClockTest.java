package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.repository.UserAccountRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Which midnight the daily counters reset on.
 *
 * <p>They used to reset on UTC's. For a Roman athlete that is one or two in the morning, so between
 * midnight and then the nutrition monitor still counted yesterday's meals against today's targets
 * and the expenditure had not gone back to zero. It was reported as counters being stuck, and the
 * fix is not a calculation but a boundary.
 *
 * <p>Two things are worth pinning. A zone arriving from a browser is request input and must be
 * validated before it is stored — including the case that looks harmless, a raw UTC offset, which
 * would be silently an hour wrong for half the year. And local midnight has to be computed through
 * the zone rather than by subtracting a fixed offset, or the calculation is wrong on the two nights
 * a year when the clocks change.
 */
class AthleteClockTest {

    private final UUID athlete = UUID.randomUUID();
    private UserAccountRepository users;
    private AthleteClock clock;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        when(users.findById(athlete)).thenReturn(java.util.Optional.empty());
        clock = new AthleteClock(users, "Europe/Rome");
    }

    private static AthleteProfile profileIn(String zone) {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1), null, null,
                null, SupportedLanguage.ENGLISH, Theme.DARK, Accent.ATOMIC,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, zone, false, app.myono.model.LookStyle.BENTO, false);
    }

    @Test
    @DisplayName("the athlete's own zone wins")
    void usesTheAthletesZone() {
        assertThat(clock.zoneOf(profileIn("America/New_York")))
                .isEqualTo(ZoneId.of("America/New_York"));
        assertThat(clock.zoneOf(profileIn("Australia/Sydney")))
                .isEqualTo(ZoneId.of("Australia/Sydney"));
    }

    @Test
    @DisplayName("an unknown zone falls back to the configured default rather than to UTC")
    void fallsBackToTheConfiguredDefault() {
        assertThat(clock.zoneOf(profileIn(null))).isEqualTo(ZoneId.of("Europe/Rome"));
        assertThat(clock.zoneOf(profileIn(""))).isEqualTo(ZoneId.of("Europe/Rome"));
        assertThat(clock.zoneOf(profileIn("Mars/Olympus"))).isEqualTo(ZoneId.of("Europe/Rome"));
        assertThat(clock.zoneOf((AthleteProfile) null)).isEqualTo(ZoneId.of("Europe/Rome"));
    }

    /**
     * The subtle one. {@code ZoneId.of("+02:00")} parses, and storing it would mean the athlete's
     * day was two hours off UTC in January as well as in July — right for half the year, and wrong
     * in a way nobody would connect back to this decision.
     */
    @Test
    @DisplayName("a raw offset is not a zone and is not accepted")
    void rejectsARawOffset() {
        assertThat(clock.zoneOf(profileIn("+02:00"))).isEqualTo(ZoneId.of("Europe/Rome"));
        assertThat(clock.zoneOf(profileIn("GMT+2"))).isEqualTo(ZoneId.of("Europe/Rome"));
    }

    @Test
    @DisplayName("a zone that arrived from a request cannot be stored unless the JVM knows it")
    void refusesToStoreNonsense() {
        assertThat(clock.rememberZone(athlete, "'; DROP TABLE users;--")).isFalse();
        assertThat(clock.rememberZone(athlete, "Europe/Atlantis")).isFalse();
        assertThat(clock.rememberZone(athlete, null)).isFalse();
        assertThat(clock.rememberZone(athlete, "")).isFalse();
    }

    /**
     * Local midnight as a point on the timeline, which is what the expenditure query compares
     * against. Rome is two hours ahead of UTC in July, so the day begins at 22:00 UTC the evening
     * before — the two hours in which the old UTC boundary still showed yesterday's numbers. (On the
     * overload that takes the athlete's id since 03/10: the one that took a profile had no caller.)
     */
    @Test
    @DisplayName("the day begins at local midnight, not at UTC's")
    void startsTheDayAtLocalMidnight() {
        Instant startsAt = clock.startOfToday(athlete);

        ZonedDateTime inRome = startsAt.atZone(ZoneId.of("Europe/Rome"));
        assertThat(inRome.getHour()).isZero();
        assertThat(inRome.getMinute()).isZero();
        assertThat(inRome.toLocalDate()).isEqualTo(LocalDate.now(ZoneId.of("Europe/Rome")));

        // And it is genuinely a different instant from the UTC boundary, which is the whole point.
        Instant utcMidnight = LocalDate.now(ZoneId.of("UTC")).atStartOfDay(ZoneId.of("UTC")).toInstant();
        assertThat(startsAt).isNotEqualTo(utcMidnight);
    }

    /**
     * Computed through the zone, so it survives a daylight-saving change. Sydney is 10 or 11 hours
     * ahead depending on the month, and a hand-rolled "midnight minus a fixed offset" is silently an
     * hour out for part of the year.
     */
    @Test
    @DisplayName("local midnight is right on both sides of a daylight-saving change")
    void handlesDaylightSaving() {
        for (String zoneId : new String[] {"Europe/Rome", "Australia/Sydney", "America/Santiago"}) {
            ZoneId zone = ZoneId.of(zoneId);
            ZonedDateTime start = new AthleteClock(users, zoneId).startOfToday(athlete).atZone(zone);

            // The first moment of the athlete's day, stated as what that means rather than as
            // "the hour is zero". On the day a zone springs forward there is no midnight at all -
            // Santiago jumps 00:00 to 01:00 on the first Sunday of September - and the old
            // assertion failed once a year, in production code that was behaving correctly. Caught
            // by the suite on 2026-09-06, which was that Sunday.
            assertThat(start.toLocalDate())
                    .as("the athlete's own today in %s", zoneId)
                    .isEqualTo(LocalDate.now(zone));
            assertThat(start.minusSeconds(1).toLocalDate())
                    .as("and nothing on that day comes before it, in %s", zoneId)
                    .isEqualTo(LocalDate.now(zone).minusDays(1));
        }
    }

    @Test
    @DisplayName("today is the athlete's today")
    void todayFollowsTheZone() {
        assertThat(clock.today(profileIn("Pacific/Kiritimati")))
                .isEqualTo(LocalDate.now(ZoneId.of("Pacific/Kiritimati")));
        assertThat(clock.today(profileIn("Pacific/Niue")))
                .isEqualTo(LocalDate.now(ZoneId.of("Pacific/Niue")));
    }

    /** A misconfigured deployment must still start, on a sane zone rather than on none. */
    @Test
    @DisplayName("a nonsense default in the configuration does not break the application")
    void survivesABadDefault() {
        AthleteClock misconfigured = new AthleteClock(users, "not-a-zone");

        assertThat(misconfigured.zoneOf(profileIn(null))).isEqualTo(ZoneId.of("Europe/Rome"));
    }

    /**
     * S-080, Davide 25/09: la giornata alimentare vale «per i pasti e per l'allenamento». Il monitor
     * contava l'allenamento da mezzanotte e i pasti dalle 03:00 (dalle 04:00 dal 25/09), quindi fra le 00:00 e quell'ora
     * metteva i pasti di un giorno contro l'allenamento di un altro.
     */
    @Test
    @DisplayName("the day of eating begins at its boundary, the evening before until the boundary")
    void theDayOfEatingBeginsAtItsBoundary() {
        ZoneId rome = ZoneId.of("Europe/Rome");

        assertThat(AthleteClock.startOfDayOfEatingAt(ZonedDateTime.of(2026, 9, 26, 1, 30, 0, 0, rome)))
                .isEqualTo(ZonedDateTime.of(2026, 9, 25, 4, 0, 0, 0, rome).toInstant());
        assertThat(AthleteClock.startOfDayOfEatingAt(ZonedDateTime.of(2026, 9, 26, 3, 30, 0, 0, rome)))
                .isEqualTo(ZonedDateTime.of(2026, 9, 25, 4, 0, 0, 0, rome).toInstant());
        assertThat(AthleteClock.startOfDayOfEatingAt(ZonedDateTime.of(2026, 9, 26, 10, 0, 0, 0, rome)))
                .isEqualTo(ZonedDateTime.of(2026, 9, 26, 4, 0, 0, 0, rome).toInstant());
    }

    /*
      LA GIORNATA GIRA ALLE 05:00, NEL FUSO DELL'ATLETA. Le due prove stavano in WeekWrapUpTest, la prova
      dell'invito della domenica e del lunedi' a programmare la settimana: l'invito e' andato il 09/10 con la
      settimana proposta (L7), l'orologio che sorvegliavano resta (il check-up, i consigli) e le prove con lui.
    */
    private static final ZoneId ROME_WAKING = ZoneId.of("Europe/Rome");
    private static final LocalDate A_SUNDAY = LocalDate.of(2026, 8, 16);
    private static final LocalDate A_MONDAY = LocalDate.of(2026, 8, 17);

    private static LocalDate wakingDayAt(LocalDate day, int hour, int minute) {
        return AthleteClock.wakingDayAt(ZonedDateTime.of(day, LocalTime.of(hour, minute), ROME_WAKING));
    }

    /**
     * Half past midnight on a Sunday night is still Sunday: Davide's «aggiornamento alle 05:00», the day
     * changes when the athlete wakes up, not when the date does.
     */
    @Test
    @DisplayName("the waking day turns at 05:00, not at midnight")
    void theDayTurnsAtFive() {
        assertThat(wakingDayAt(A_MONDAY, 0, 30)).as("00:30 Monday").isEqualTo(A_SUNDAY);
        assertThat(wakingDayAt(A_MONDAY, 4, 59)).as("04:59 Monday").isEqualTo(A_SUNDAY);
        assertThat(wakingDayAt(A_MONDAY, 5, 0)).as("05:00 Monday").isEqualTo(A_MONDAY);
        assertThat(wakingDayAt(A_SUNDAY, 23, 59)).as("late Sunday").isEqualTo(A_SUNDAY);
    }

    /**
     * And it is the athlete's own zone: 23:30 UTC on the Sunday is 01:30 Monday in Rome, still their
     * Sunday. The zone is applied before the hour, so neither the date nor the boundary is ever taken from
     * the server's clock.
     */
    @Test
    @DisplayName("the waking hour is read in the athlete's zone, never the server's")
    void theZoneComesFirst() {
        ZonedDateTime lateSundayUtc = ZonedDateTime.of(A_SUNDAY, LocalTime.of(23, 30), ZoneId.of("UTC"));

        assertThat(AthleteClock.wakingDayAt(lateSundayUtc.withZoneSameInstant(ROME_WAKING)))
                .as("01:30 Monday in Rome is still their Sunday")
                .isEqualTo(A_SUNDAY);
    }
}
