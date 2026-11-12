package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Printing a moment where the athlete is, rather than where the server is.
 *
 * <p>The bug this pins was reported as "the clock is two hours behind", and it was: every timestamp
 * in the application is an {@code Instant}, Thymeleaf resolves one against
 * {@code ZoneId.systemDefault()}, and a container's default is UTC. A run finished at 23:36 in Rome
 * printed as 21:36 — on the chat, the history, the meal log and the last session, all at once.
 *
 * <p>The tests below are deliberately about a summer instant and a winter one. An offset held as a
 * constant would pass the first and fail the second, and that is precisely the shortcut this class
 * exists to rule out.
 */
class AthleteTimeFormatTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("an instant is printed in the athlete's zone, not the JVM's")
    void printsWhereTheAthleteIs() {
        AthleteTimeFormat when = new AthleteTimeFormat(ROME);

        // 21:36 UTC on an August evening is 23:36 in Rome, which is what the athlete's phone said.
        assertThat(when.format(Instant.parse("2026-08-02T21:36:00Z"), "HH:mm")).isEqualTo("23:36");
        assertThat(when.format(Instant.parse("2026-08-02T21:36:00Z"), "dd/MM/yyyy HH:mm"))
                .isEqualTo("02/08/2026 23:36");
    }

    /**
     * Scan S-067: «23 Sep» on an Italian home. The formatter used {@code Locale.ROOT}, and two
     * templates asked for a month or a weekday by name; the words come out in the page's language
     * now, and a numeric pattern prints the same in every one.
     */
    @Test
    @DisplayName("a month and a weekday are named in the athlete's language")
    void namesAreInTheAthletesLanguage() {
        Instant tuesday = Instant.parse("2026-09-22T17:00:00Z");

        assertThat(new AthleteTimeFormat(ROME, java.util.Locale.ITALIAN).format(tuesday, "d MMM"))
                .isEqualTo("22 set");
        assertThat(new AthleteTimeFormat(ROME, java.util.Locale.ITALIAN).format(tuesday, "EEE dd/MM"))
                .isEqualTo("mar 22/09");
        assertThat(new AthleteTimeFormat(ROME, java.util.Locale.ENGLISH).format(tuesday, "d MMM"))
                .isEqualTo("22 Sep");
        assertThat(new AthleteTimeFormat(ROME, java.util.Locale.ENGLISH).format(tuesday, "dd/MM HH:mm"))
                .isEqualTo(new AthleteTimeFormat(ROME, java.util.Locale.ITALIAN).format(tuesday, "dd/MM HH:mm"));
    }

    /**
     * "Was this read today" is a question about the athlete's day, not the server's.
     *
     * <p>The health card's status dot is green when the last reading is from today and amber when
     * it is older. Between midnight and two in the morning in Rome the UTC day is still yesterday,
     * so a reading the athlete just made would have shown amber — and amber is a sentence: it says
     * <i>this is stale, press the button</i>, to somebody who has just pressed it.
     *
     * <p>The same shape as everything else in this class: a moment is nowhere until a zone places
     * it, and the zone a container would supply is the wrong one.
     */
    @Test
    @DisplayName("today is the athlete's today, including the hours when UTC still says yesterday")
    void placesADayWhereTheAthleteIs() {
        AthleteTimeFormat when = new AthleteTimeFormat(ROME);

        // 22:30 UTC on 20 September is 00:30 on the 21st in Rome: the athlete's today, not UTC's.
        assertThat(when.isOn(Instant.parse("2026-09-20T22:30:00Z"), java.time.LocalDate.of(2026, 9, 21)))
                .isTrue();
        assertThat(when.isOn(Instant.parse("2026-09-20T22:30:00Z"), java.time.LocalDate.of(2026, 9, 20)))
                .isFalse();
        // And the same instant in winter, when the offset is one hour instead of two: 23:30 on the
        // 20th, so still the 20th. An offset kept as a constant passes the case above and fails this.
        assertThat(when.isOn(Instant.parse("2026-12-20T22:30:00Z"), java.time.LocalDate.of(2026, 12, 20)))
                .isTrue();
        assertThat(when.isOn(null, java.time.LocalDate.of(2026, 9, 21)))
                .as("mai letto non e' ne' oggi ne' un altro giorno")
                .isFalse();
        assertThat(when.isOn(Instant.parse("2026-09-21T08:00:00Z"), null)).isFalse();
    }

    @Test
    @DisplayName("summer time is a zone, not a constant offset")
    void followsDaylightSaving() {
        AthleteTimeFormat when = new AthleteTimeFormat(ROME);

        assertThat(when.format(Instant.parse("2026-08-02T21:36:00Z"), "HH:mm")).isEqualTo("23:36");
        // The same clock time in January is one hour, not two, ahead of UTC.
        assertThat(when.format(Instant.parse("2026-01-02T21:36:00Z"), "HH:mm")).isEqualTo("22:36");
    }

    /**
     * Late in the evening the zone decides the date as well as the time. Printing the UTC date put
     * everything after 22:00 Rome on the previous day, which is how a workout done tonight appeared
     * in yesterday's history.
     */
    @Test
    @DisplayName("the date turns over with the athlete's midnight")
    void theDateFollowsTheZoneToo() {
        AthleteTimeFormat when = new AthleteTimeFormat(ROME);

        assertThat(when.format(Instant.parse("2026-08-02T23:10:00Z"), "dd/MM/yyyy"))
                .isEqualTo("03/08/2026");
    }

    @Test
    @DisplayName("a missing timestamp prints nothing rather than throwing on a rendered page")
    void nullIsEmpty() {
        assertThat(new AthleteTimeFormat(ROME).format(null, "HH:mm")).isEmpty();
    }

    @Test
    @DisplayName("an athlete in another zone gets their own time")
    void notHardCodedToRome() {
        assertThat(new AthleteTimeFormat(ZoneId.of("America/New_York"))
                .format(Instant.parse("2026-08-02T21:36:00Z"), "HH:mm"))
                .isEqualTo("17:36");
    }
}
