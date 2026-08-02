package app.koraei.controller;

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
