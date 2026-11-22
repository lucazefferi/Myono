package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.BlockTrendView;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * «Trend tempi» sotto un blocco, sulla pagina resa dal controller vero (09/10, Luca: <i>«Tutti e due subito»</i>, con
 * «Chiedi al coach», che dal 02/11 non c'e' piu': {@link TheCoachSpeaksAtTheEndTest}).
 *
 * <p>La carta ha l'ingresso del trend dove il blocco ha un numero che cambia; il foglio del trend arriva per
 * {@code #trend-slot} con il numero gia' scritto come si legge; e senza script la carta su cui si e' appena lavorato torna
 * aperta, anche se non e' la prima da fare.
 */
class ABlockShowsItsTrendTest {

    private static WorkoutBlockRepView rep(int n, Integer timeS, boolean done) {
        return new WorkoutBlockRepView(UUID.randomUUID(), n, timeS, null, done ? 90 : null, done, false);
    }

    private static WorkoutBlockLogView repeats() {
        return new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30/km", 90, null, null, false,
                SportType.RUNNING, List.of(rep(1, 267, true), rep(2, 271, true), rep(3, null, false)));
    }

    /** Un blocco a tempo di CrossFit: tempo e recupero, nessun numero che cambi da una seduta all'altra. */
    private static WorkoutBlockLogView metcon() {
        return new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, null, 360, "AMRAP", 120, null, null, false,
                SportType.CROSSFIT, List.of(rep(1, null, false)));
    }

    private static WorkoutSessionView open(SportType sport, WorkoutBlockLogView... blocks) {
        return new WorkoutSessionView(UUID.randomUUID(), "Ripetute 6×1000", Instant.now().minusSeconds(1200), null,
                null, null, List.of(), null, sport, List.of(blocks));
    }

    @Test
    @DisplayName("la carta: l'ingresso del trend dove c'e' un numero che cambia")
    void theCardHasTheTrend() {
        WorkoutBlockLogView block = repeats();
        WorkoutSessionView workout = open(SportType.RUNNING, block);
        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(page).contains("hx-get=\"/sessions/" + workout.id() + "/blocks/" + block.id() + "/trend\"")
                .contains("Trend tempi");

        WorkoutBlockLogView crossfit = metcon();
        WorkoutSessionView wod = open(SportType.CROSSFIT, crossfit);
        assertThat(new TrackerPages().with(wod).open(wod.id()).page()).as("un blocco solo a tempo non ha un trend")
                .doesNotContain("/trend\"");
    }

    @Test
    @DisplayName("il foglio del trend: il numero come si legge, la differenza con il segno, la migliore e le ripetute")
    void theTrendSheet() {
        WorkoutBlockLogView block = repeats();
        WorkoutSessionView workout = open(SportType.RUNNING, block);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.blockTrend(TrackerPages.ATHLETE, workout.id(), block.id())).thenReturn(Optional.of(
                BlockTrendView.of(BlockTrendView.Metric.TIME, List.of(
                        new BlockTrendView.Row(Instant.parse("2026-10-08T17:00:00Z"), 269, 266, 6),
                        new BlockTrendView.Row(Instant.parse("2026-10-01T17:00:00Z"), 278, 272, 6)),
                        ZoneId.of("Europe/Rome"), 12)));

        TrackerPages.Answer sheet = pages.blockTrend(workout.id(), block.id());

        assertThat(sheet.view()).isEqualTo("fragments/block-trend :: sheet");
        assertThat(sheet.html()).contains("data-trend-sheet").contains("Ripetute · 3 × 1000 m")
                .contains(">Trend tempi<").contains(">4:29<").contains("−0:09").contains("la più veloce 4:26 · 6 ripetute")
                .contains("<path class=\"trend-line\"");
        assertThat(sheet.html()).as("il dito (22/11): il contenitore, il fumetto, il grafico che prende il fuoco, la riga e il punto acceso, i punti")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("class=\"chart-guide\"").contains("class=\"chart-hit\"").contains("<ol class=\"chart-points\" hidden>")
                .contains("<span data-value>4:29</span>").contains("<span data-sub>la più veloce 4:26 · 6 ripetute</span>");

        when(pages.sessions.blockTrend(TrackerPages.ATHLETE, workout.id(), block.id()))
                .thenReturn(Optional.of(BlockTrendView.none(BlockTrendView.Metric.TIME)));
        assertThat(pages.blockTrend(workout.id(), block.id()).html()).as("con meno di due sedute lo dice")
                .contains("trend-empty").doesNotContain("trend-chart");

        UUID gone = UUID.randomUUID();
        when(pages.sessions.blockTrend(TrackerPages.ATHLETE, workout.id(), gone)).thenReturn(Optional.empty());
        assertThat(pages.blockTrend(workout.id(), gone).view()).isEqualTo("fragments/load-trend :: nothing");
    }

    @Test
    @DisplayName("senza script la carta salvata torna aperta, anche se non e' la prima da fare")
    void withoutAScriptTheCardComesBackOpen() {
        WorkoutBlockLogView first = repeats();
        WorkoutBlockLogView block = repeats();
        WorkoutSessionView workout = open(SportType.RUNNING, first, block);
        TrackerPages pages = new TrackerPages().with(workout);

        TrackerPages.Answer withoutScript = pages.saveBlock(workout.id(), block.id(), null, false, Map.of(), false);
        assertThat(withoutScript.view()).isEqualTo("redirect:/sessions/" + workout.id() + "#session-block-" + block.id());
        assertThat(withoutScript.pageAfterRedirect(workout))
                .containsPattern("<details[^>]*open=\"open\"[^>]*id=\"session-block-" + block.id() + "\""
                        + "|<details[^>]*id=\"session-block-" + block.id() + "\"[^>]*open=\"open\"");
    }
}
