package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import app.myono.model.AthleteGoal;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.UserGoalRepository.SelectedGoal;

/**
 * Ogni coach legge gli obiettivi dallo stesso blocco, e un obiettivo di gara dice la gara che lo serve.
 *
 * <p>Luca, 02/11, sul commento della home del giorno dopo la sua 10 km: <i>«Questo non ha senso, si riferisce a un
 * obiettivo che io avevo per una gara che ho fatto ieri e non oggi. Quindi non ha senso che ne parli oggi come se fosse
 * un obiettivo futuro.»</i> Il blocco degli obiettivi diceva «RUN_10K» senza data né stato, in tre copie: la chat, i
 * riquadri, chi scrive una scheda. Ora è {@link GoalsAndRaces}, e qui si prova sul testo che esce, e che le tre
 * superfici lo chiamano.
 */
class EveryCoachReadsTheGoalsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 2);

    private static SelectedGoal goal(AthleteGoal goal) {
        return new SelectedGoal(goal, null, null, null);
    }

    private static MarkedDates.Race tenK(LocalDate on, boolean run) {
        return new MarkedDates.Race(EventKind.RACE, SportType.RUNNING, "10k Manesseno", on, run);
    }

    private static String block(List<SelectedGoal> goals, List<MarkedDates.Race> races) {
        StringBuilder text = new StringBuilder();
        GoalsAndRaces.appendTo(text, goals, null, new MarkedDates.Window(List.of(), races, TODAY));
        return text.toString();
    }

    @Test
    @DisplayName("una 10 km con la sola gara di ieri: nessuna gara davanti, l'ultima è chiusa")
    void aTenKWithOnlyYesterdaysRaceIsDone() {
        String block = block(List.of(goal(AthleteGoal.RUN_10K)), List.of(tenK(TODAY.minusDays(1), true)));

        assertThat(block)
                .contains("- RUN_10K — no RUNNING race marked ahead; the last one, \"10k Manesseno\", was run on"
                        + " 2026-11-01, 1 day(s) ago" + GoalsAndRaces.SETTLED)
                .as("e l'istruzione che dice cosa farne, perché c'è un obiettivo di gara")
                .contains(GoalsAndRaces.INSTRUCTIONS)
                .as("la frase che chiedeva di servire ogni obiettivo era il problema")
                .doesNotContain("every recommendation must serve these");
    }

    @Test
    @DisplayName("una 10 km con una gara davanti: la prossima, con i giorni contati")
    void aTenKWithARaceAheadNamesIt() {
        MarkedDates.Race next = new MarkedDates.Race(EventKind.RACE, SportType.TRAIL, "Trail del Penice",
                TODAY.plusDays(19), false);
        String block = block(List.of(goal(AthleteGoal.RUN_10K)), List.of(tenK(TODAY.minusDays(1), true), next));

        assertThat(block).contains("- RUN_10K — next RUNNING race: \"Trail del Penice\" on 2026-11-21, in 19 day(s)")
                .doesNotContain(GoalsAndRaces.SETTLED);
    }

    @Test
    @DisplayName("una gara di un'altra disciplina non serve l'obiettivo; un obiettivo che non è una gara non ne parla")
    void onlyTheRightKindOfRace() {
        MarkedDates.Race hyrox = new MarkedDates.Race(EventKind.RACE, SportType.HYROX, "Hyrox Milano", TODAY.plusDays(5),
                false);
        String block = block(List.of(goal(AthleteGoal.MARATHON), goal(AthleteGoal.BODYBUILDING)), List.of(hyrox));

        assertThat(block).contains("- MARATHON — no RUNNING race marked\n")
                .contains("- BODYBUILDING\n");
    }

    @Test
    @DisplayName("senza obiettivi lo dice, senza istruzione; il dettaglio e il peso restano")
    void theDetailAndTheWeightStay() {
        StringBuilder text = new StringBuilder();
        GoalsAndRaces.appendTo(text, List.of(), null, null);
        assertThat(text.toString()).contains("- None set yet.").doesNotContain(GoalsAndRaces.INSTRUCTIONS);

        StringBuilder full = new StringBuilder();
        GoalsAndRaces.appendTo(full, List.of(new SelectedGoal(AthleteGoal.OCR, "Spartan Sprint", 20, 5),
                goal(AthleteGoal.WEIGHT_LOSS)), new BigDecimal("72.50"), null);
        assertThat(full.toString()).contains("- OCR: Spartan Sprint (5 km) (20 obstacles) — no OCR race marked")
                .contains("- WEIGHT_LOSS\n").contains("- Target weight: 72.5 kg");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CoachPrompt", "DashboardCommentService", "AthletePortrait"})
    @DisplayName("la chat, i riquadri e il ritratto chiamano lo stesso blocco, e nessuno ne tiene una copia")
    void everyCoachCallsTheOneBlock(String surface) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/myono/service/" + surface + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        assertThat(source).as(surface).contains("GoalsAndRaces.appendTo(")
                .as(surface + ": le tre copie di prima")
                .doesNotContain("GOALS (chosen by the athlete; every recommendation must serve these)")
                .doesNotContain("\"\\nGOALS: \"")
                .doesNotContain("THE ATHLETE'S GOALS\\n");
    }
}
