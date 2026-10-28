package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The coach knows what day it is, and what time it is.
 *
 * <p>Two complaints from production, on the same evening and from the same gap. On a Wednesday, with
 * one of three runs and two of two gym sessions done and another run planned for the next day, the
 * headline read <i>"Non sei sulla buona strada... hai completato solo 1 delle 3 sessioni di corsa"</i>.
 * And at 03:53 it said the athlete had <i>already skipped today's run</i> — on a day whose plan was the
 * gym, at an hour when they had been asleep.
 *
 * <p>Neither is a reasoning failure. The prompt carried a weekly target, a count of what was done, and
 * no sense of where in the week or where in the day it was standing — so every incomplete target read
 * as a failure, on Monday as much as on Sunday, at four in the morning as much as at ten at night.
 *
 * <p>Three facts fix it, and all three are arithmetic this application should do rather than hand over:
 * which day of the week it is, what the local time is, and what is actually written down for today. The
 * first two live in {@link TrainingWeekPosition}, in one place, because more than one coach surface has
 * to say the same thing about the same week.
 */
class WeekPositionTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    private static String positionAt(LocalDate day, LocalTime time) {
        StringBuilder text = new StringBuilder();
        TrainingWeekPosition.appendTo(text,
                new app.hybrx.dto.AthleteNow(java.time.ZoneId.of("Europe/Rome"), day, time));
        return text.toString();
    }

    @Test
    @DisplayName("the day of the week is stated, numbered, with the days still to come")
    void theWeekHasAPosition() {
        // Wednesday 12 August 2026 — the day of the report.
        String wednesday = positionAt(LocalDate.of(2026, 8, 12), LocalTime.of(18, 0));

        assertThat(wednesday).contains("Wednesday").contains("day 3 of 7").contains("5 day(s)");
        assertThat(wednesday)
                .as("and the rule that makes the figure mean something")
                .contains("JUDGE PROGRESS AGAINST THE DAYS GONE");
    }

    /**
     * La regola dei giorni (05/10, rifatta il 28/10): un giorno si scrive con la sua data, copiata da qui, e le parole
     * («giovedì prossimo») le scrive il server. Fino alla domenica della settimana dopo, dove arrivano le proposte del
     * coach; la data intera, che il server riconosce sempre.
     */
    @Test
    @DisplayName("i giorni da oggi alla domenica dopo, ognuno con la sua data da copiare")
    void theDaysCarryTheirDates() {
        // Lunedì 5 ottobre 2026: quattordici giorni, fino a domenica 18.
        String monday = positionAt(LocalDate.of(2026, 10, 5), LocalTime.of(9, 0));
        assertThat(monday).contains("THE DAYS: Mon 2026-10-05 (today), Tue 2026-10-06,")
                .contains("Thu 2026-10-15").contains("Sun 2026-10-18.\n");
        assertThat(monday).doesNotContain("Mon 2026-10-19");

        // Di domenica la settimana dopo è tutta lì: otto giorni, e il cambio di mese.
        String sunday = positionAt(LocalDate.of(2026, 10, 25), LocalTime.of(20, 0));
        assertThat(sunday).contains("Sun 2026-10-25 (today), Mon 2026-10-26,").contains("Sun 2026-11-01.\n");
    }

    @Test
    @DisplayName("Monday is not a failing week, and Sunday is the last of it")
    void thePositionMovesWithTheWeek() {
        assertThat(positionAt(LocalDate.of(2026, 8, 10), LocalTime.NOON))
                .contains("Monday").contains("day 1 of 7").contains("7 day(s)");
        assertThat(positionAt(LocalDate.of(2026, 8, 16), LocalTime.NOON))
                .contains("Sunday").contains("day 7 of 7").contains("1 day(s)");
    }

    /**
     * The hour, and the sentence it changes.
     *
     * <p>At ten to four in the morning, "you have not done today's session" is true of everybody who
     * sleeps. The three bands are the three readings that differ: the day has barely started, the day
     * is open, the day is nearly over.
     */
    @Test
    @DisplayName("the time of day decides whether today's session is late or simply not yet done")
    void theHourIsReadToo() {
        LocalDate wednesday = LocalDate.of(2026, 8, 12);

        assertThat(positionAt(wednesday, LocalTime.of(3, 53)))
                .contains("03:53")
                .contains("may well have been asleep");
        assertThat(positionAt(wednesday, LocalTime.of(14, 0)))
                .contains("The day is still open");
        assertThat(positionAt(wednesday, LocalTime.of(22, 30)))
                .contains("late in the day")
                .as("and even then it is a fact, not a telling-off")
                .contains("not as a reproach");

        assertThat(positionAt(wednesday, LocalTime.of(3, 53)))
                .as("at every hour: what has not happened yet has not been missed")
                .contains("never call it missed, skipped or a failure");
    }

    /**
     * Only what is written down for today may be called today's session.
     *
     * <p>The second half of the report: "hai saltato la corsa di oggi" on a day planned for the gym,
     * and in the next paragraph "la corsa leggera programmata per oggi" — wrong in both directions,
     * because nothing in the prompt said which of the week's sessions belonged to today.
     */
    @Test
    @DisplayName("today's plan is named, and nothing else may be called today's")
    void todaysPlanIsTheOnlyTodaysPlan() throws IOException {
        String source = Files.readString(SERVICE, StandardCharsets.UTF_8);

        assertThat(source)
                .contains("List<PlannedSessionView> todays = planned.plannedFor(userId, today);")
                .contains("WHAT IS PLANNED FOR TODAY, and it is the only thing you may call today's")
                .contains("Nothing is planned for today. So there is nothing to have skipped today");
    }

    /** And a session booked for tomorrow is not a session in arrears. */
    @Test
    @DisplayName("sessions still ahead cannot be read as lateness")
    void futureSessionsAreNotArrears() throws IOException {
        assertThat(Files.readString(SERVICE, StandardCharsets.UTF_8))
                .contains("THESE ARE FUTURE SESSIONS, NOT ARREARS");
    }
}
