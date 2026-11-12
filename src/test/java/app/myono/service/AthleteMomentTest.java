package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * When it was, worked out here so that no prompt has to work it out for itself.
 *
 * <p>Reported from production, with the screenshot: a card written at 09:05 on the 1st asking how
 * the calves felt <em>"dopo l'allenamento di oggi"</em> over a session that had ended at 17:14 the
 * previous evening. Nothing was broken in the retrieval — the session was there, correct — but it
 * was handed over as {@code 2026-08-31T15:14:00Z}, a UTC instant, and the answer to "was that
 * today?" was two derivations away: convert the zone, then subtract from a date printed elsewhere in
 * the prompt. This class does both, once, so every prompt says the same thing about the same moment.
 */
class AthleteMomentTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 1);

    @Test
    @DisplayName("the evening before is yesterday, not today")
    void theSessionThatCausedThis() {
        // 15:14 UTC on the 31st is 17:14 in Rome on the 31st: the session from the screenshot.
        Instant lastNight = Instant.parse("2026-08-31T15:14:00Z");

        assertThat(AthleteMoment.stamp(lastNight, ROME, TODAY))
                .as("local time, and the day already counted")
                .isEqualTo("2026-08-31 17:14 (YESTERDAY, 1 day ago)");
    }

    /**
     * The off-by-one that only shows up after dark.
     *
     * <p>Half past midnight in Rome is half past ten the previous evening in UTC, so a prompt that
     * dates sessions in UTC — which the chat's did — tells the coach about a run "yesterday" that
     * the athlete remembers finishing an hour ago.
     */
    @Test
    @DisplayName("a session after midnight belongs to the day the athlete had it")
    void theLateNightSession() {
        Instant justAfterMidnight = Instant.parse("2026-08-31T22:30:00Z");

        assertThat(AthleteMoment.marker(justAfterMidnight, ROME, LocalDate.of(2026, 9, 1)))
                .as("00:30 on the 1st in Rome, whatever UTC calls it")
                .isEqualTo("(TODAY)");
        assertThat(AthleteMoment.marker(justAfterMidnight, ZoneId.of("UTC"), LocalDate.of(2026, 9, 1)))
                .as("and the same instant really is the previous day in UTC - which is the bug")
                .isEqualTo("(YESTERDAY, 1 day ago)");
    }

    @Test
    @DisplayName("older days are counted, and the future is not called the past")
    void theRestOfTheScale() {
        assertThat(AthleteMoment.marker(LocalDate.of(2026, 8, 29), TODAY)).isEqualTo("(3 days ago)");
        assertThat(AthleteMoment.marker(TODAY, TODAY)).isEqualTo("(TODAY)");
        assertThat(AthleteMoment.marker(LocalDate.of(2026, 9, 2), TODAY))
                .as("a planned session is not something that already happened")
                .isEqualTo("(TOMORROW)");
        assertThat(AthleteMoment.marker(LocalDate.of(2026, 9, 5), TODAY)).isEqualTo("(in 4 days)");
    }

    @Test
    @DisplayName("the block opens with the day, the time and how to read what follows")
    void theOpeningBlock() {
        StringBuilder text = new StringBuilder();
        AthleteMoment.appendNow(text, new app.myono.dto.AthleteNow(ROME, TODAY, LocalTime.of(9, 5)));

        assertThat(text.toString())
                .as("the anchor every 'today' below is measured from")
                .contains("Tuesday 2026-09-01, local time (Europe/Rome)")
                .as("and the instruction not to re-derive it")
                .contains("never describe something marked YESTERDAY or older as having happened"
                        + " today")
                .as("at 09:05 the day is to be planned, not judged")
                .contains("It is the morning");
    }

    /**
     * L'apertura non cambia da un minuto all'altro (02/10). E' l'inizio di ogni richiesta delle carte della home, e il
     * fornitore riusa a meta' prezzo solo un inizio identico a quello di una richiesta di pochi minuti prima: con l'ora
     * al minuto in cima, nessuna delle cinque carte riusava niente dell'atleta, degli obiettivi e delle note.
     */
    @Test
    @DisplayName("the opening block is the same at 09:05 and at 09:47, and changes with the part of the day")
    void theOpeningDoesNotMoveEveryMinute() {
        StringBuilder early = new StringBuilder();
        StringBuilder later = new StringBuilder();
        StringBuilder afternoon = new StringBuilder();
        AthleteMoment.appendNow(early, new app.myono.dto.AthleteNow(ROME, TODAY, LocalTime.of(9, 5)));
        AthleteMoment.appendNow(later, new app.myono.dto.AthleteNow(ROME, TODAY, LocalTime.of(9, 47)));
        AthleteMoment.appendNow(afternoon, new app.myono.dto.AthleteNow(ROME, TODAY, LocalTime.of(14, 0)));

        assertThat(later.toString()).isEqualTo(early.toString());
        assertThat(afternoon.toString()).isNotEqualTo(early.toString()).contains("It is the afternoon");
    }

    /**
     * Three stretches, because the advice is stored and read later.
     *
     * <p>"You have eaten nothing yet" is a day to set up at eight in the morning and a day that went
     * wrong at nine in the evening, and until the fingerprint carried the hour the card wrote the
     * first one and left it there.
     */
    @Test
    @DisplayName("the day has three stretches, and they are the advice's own clock")
    void theStretchesOfTheDay() {
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(0, 0))).isEqualTo("am");
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(11, 59))).isEqualTo("am");
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(12, 0))).isEqualTo("pm");
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(17, 59))).isEqualTo("pm");
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(18, 0))).isEqualTo("eve");
        assertThat(AthleteMoment.stretchOfDay(LocalTime.of(23, 59))).isEqualTo("eve");
    }
}
