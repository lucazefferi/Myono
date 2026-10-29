package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.DashboardSummary.DisciplineProgress;
import app.hybrx.dto.WeekAtAGlance;
import app.hybrx.model.SportType;

/**
 * Il contatore della settimana dice anche quali sedute di quella disciplina sono ancora in agenda.
 *
 * <p><b>Il report, giovedì 24/09 alle 22:13.</b> In chat: <i>«la settimana attuale ha visto un
 * notevole calo, con solo 1 sessione di corsa e nessuna corsa programmata fino a domenica»</i>. Le
 * corse erano in agenda, venerdì e domenica, e il coach le aveva nel prompt: due minuti dopo, detto
 * che sbagliava, le ha trovate. Stavano nella striscia della settimana, giorno per giorno; trenta righe
 * sotto c'era il contatore contro l'obiettivo, «running: 1.0 of 3.0 sessions (33%)», che non diceva
 * che le altre due erano già scritte. Il modello ha preso il contatore e ha dedotto il resto. Adesso
 * la stessa riga dice quali giorni restano in agenda: il conto lo fa Java, come ogni altro qui.
 */
class TheCounterSaysWhatIsStillPlannedTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    /** Giovedì 24 settembre 2026, le 22:13: l'ora del report. */
    private static final AthleteNow NOW = new AthleteNow(ROME, LocalDate.of(2026, 9, 24), LocalTime.of(22, 13));

    private final CoachPrompt prompt = new CoachPrompt();

    /**
     * La settimana di Davide: una corsa lunedì, la forza martedì, la palestra sabato e - se
     * {@code runsAhead} - le due corse di venerdì e domenica ancora in agenda.
     */
    private static WeekAtAGlance theWeek(boolean runsAhead) {
        LocalDate monday = LocalDate.of(2026, 9, 21);
        List<WeekAtAGlance.Day> days = new ArrayList<>();
        days.add(new WeekAtAGlance.Day(monday,
                List.of(new WeekAtAGlance.Sport("running", false, true)), WeekAtAGlance.State.DONE));
        days.add(new WeekAtAGlance.Day(monday.plusDays(1),
                List.of(new WeekAtAGlance.Sport("strength", false, true)), WeekAtAGlance.State.DONE));
        days.add(new WeekAtAGlance.Day(monday.plusDays(2), List.of(), WeekAtAGlance.State.REST));
        days.add(new WeekAtAGlance.Day(monday.plusDays(3), List.of(), WeekAtAGlance.State.REST));
        days.add(runsAhead
                ? new WeekAtAGlance.Day(monday.plusDays(4),
                        List.of(new WeekAtAGlance.Sport("running", false, false)), WeekAtAGlance.State.AHEAD)
                : new WeekAtAGlance.Day(monday.plusDays(4), List.of(), WeekAtAGlance.State.REST));
        // Il sabato la palestra, ancora da fare: l'agenda questa settimana è in uso anche senza le corse.
        days.add(new WeekAtAGlance.Day(monday.plusDays(5),
                List.of(new WeekAtAGlance.Sport("strength", false, false)), WeekAtAGlance.State.AHEAD));
        days.add(runsAhead
                ? new WeekAtAGlance.Day(monday.plusDays(6),
                        List.of(new WeekAtAGlance.Sport("running", false, false)), WeekAtAGlance.State.AHEAD)
                : new WeekAtAGlance.Day(monday.plusDays(6), List.of(), WeekAtAGlance.State.REST));
        return new WeekAtAGlance(days);
    }

    /** Una corsa fatta e un obiettivo di tre, come il contatore che il coach ha letto. */
    private static DashboardSummary oneRunOfThree() {
        ActivitySummary monday = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-09-21T17:00:00Z"),
                SportType.RUNNING.name(), null, 3_000, 10_000.0, 300.0, 150, null, null, null, null, null,
                "FIT_UPLOAD", null, null, null, null);
        return new DashboardSummary(300, 1.07, List.of(),
                List.of(monday), List.of(), new DashboardSummary.PlannedWeek(List.of(
                        new DisciplineProgress(SportType.RUNNING, DisciplineProgress.Unit.SESSIONS, 1, 3))), app.hybrx.dto.ConditionToday.none());
    }

    private static String counterLine(String block) {
        return block.lines().filter(line -> line.startsWith("  - running: ")).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("una corsa di tre, e la riga dice che venerdì e domenica sono ancora in agenda")
    void theCounterNamesTheRunsStillPlanned() {
        String line = counterLine(prompt.recentTraining(oneRunOfThree(), NOW, List.of(), theWeek(true)));

        assertThat(line).contains("1.0 of 3.0 sessions")
                .contains("FRIDAY 2026-09-25").contains("SUNDAY 2026-09-27");
    }

    @Test
    @DisplayName("e quando in agenda non c'è più niente di quella disciplina, lo dice")
    void theCounterSaysWhenNothingIsLeft() {
        String line = counterLine(prompt.recentTraining(oneRunOfThree(), NOW, List.of(), theWeek(false)));

        assertThat(line).contains("nothing more of it on the plan this week");
    }

    @Test
    @DisplayName("senza agenda il contatore resta com'era: non c'è niente da dire su cosa resta")
    void withoutAPlanTheCounterStaysAsItWas() {
        String line = counterLine(prompt.recentTraining(oneRunOfThree(), NOW, List.of(), null));

        assertThat(line).isEqualTo("  - running: 1.0 of 3.0 sessions (33%)");
    }
}
