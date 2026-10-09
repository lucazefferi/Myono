package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.BlockTrendView;
import app.hybrx.dto.GymCoachReply;
import app.hybrx.dto.WorkoutBlockLogView;
import app.hybrx.dto.WorkoutBlockRepView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * «Trend tempi» e «Chiedi al coach» sotto un blocco, sulla pagina resa dal controller vero (09/10, Luca: <i>«Tutti e due
 * subito»</i>).
 *
 * <p>La carta ha l'ingresso del trend dove il blocco ha un numero che cambia, e il bottone del coach finche' la seduta e'
 * aperta; il foglio del trend arriva per {@code #trend-slot} con il numero gia' scritto come si legge; il rifiuto del
 * coach si dice nella carta, accanto al bottone, e senza script la carta torna aperta sulla frase.
 */
class ABlockShowsItsTrendAndItsCoachTest {

    private static WorkoutBlockRepView rep(int n, Integer timeS, boolean done) {
        return new WorkoutBlockRepView(UUID.randomUUID(), n, timeS, null, done ? 90 : null, done, false);
    }

    private static WorkoutBlockLogView repeats(String feedback) {
        return new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30/km", 90, null, null, false,
                SportType.RUNNING, List.of(rep(1, 267, true), rep(2, 271, true), rep(3, null, false)), feedback);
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
    @DisplayName("la carta: l'ingresso del trend dove c'e' un numero che cambia, e «Chiedi al coach» a seduta aperta")
    void theCardHasBoth() {
        WorkoutBlockLogView block = repeats(null);
        WorkoutSessionView workout = open(SportType.RUNNING, block);
        String page = new TrackerPages().with(workout).open(workout.id()).page();

        assertThat(page).contains("hx-get=\"/sessions/" + workout.id() + "/blocks/" + block.id() + "/trend\"")
                .contains("Trend tempi");
        assertThat(page).contains("action=\"/sessions/" + workout.id() + "/blocks/" + block.id() + "/feedback\"")
                .contains("hx-target=\"#session-block-" + block.id() + "\"").contains("Chiedi al coach");

        WorkoutBlockLogView crossfit = metcon();
        WorkoutSessionView wod = open(SportType.CROSSFIT, crossfit);
        assertThat(new TrackerPages().with(wod).open(wod.id()).page()).as("un blocco solo a tempo non ha un trend")
                .doesNotContain("/trend\"").contains("Chiedi al coach");
    }

    @Test
    @DisplayName("chiesto una volta, il commento resta da leggere, anche a seduta finita, e il bottone non c'e' piu'")
    void theAnswerStays() {
        WorkoutBlockLogView block = repeats("<p>Ripetute regolari, la terza manca.</p>");
        WorkoutSessionView finished = new WorkoutSessionView(UUID.randomUUID(), "Ripetute", Instant.now().minusSeconds(3600),
                Instant.now(), null, null, List.of(), null, SportType.RUNNING, List.of(block));
        String page = new TrackerPages().with(finished).open(finished.id()).page();
        assertThat(page).contains("<p>Ripetute regolari, la terza manca.</p>").doesNotContain("/feedback\"");

        WorkoutBlockLogView unasked = repeats(null);
        WorkoutSessionView closed = new WorkoutSessionView(UUID.randomUUID(), "Ripetute", Instant.now().minusSeconds(3600),
                Instant.now(), null, null, List.of(), null, SportType.RUNNING, List.of(unasked));
        assertThat(new TrackerPages().with(closed).open(closed.id()).page())
                .as("a seduta chiusa non si chiede niente").doesNotContain("/feedback\"");
    }

    @Test
    @DisplayName("il foglio del trend: il numero come si legge, la differenza con il segno, la migliore e le ripetute")
    void theTrendSheet() {
        WorkoutBlockLogView block = repeats(null);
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

        when(pages.sessions.blockTrend(TrackerPages.ATHLETE, workout.id(), block.id()))
                .thenReturn(Optional.of(BlockTrendView.none(BlockTrendView.Metric.TIME)));
        assertThat(pages.blockTrend(workout.id(), block.id()).html()).as("con meno di due sedute lo dice")
                .contains("trend-empty").doesNotContain("trend-chart");

        UUID gone = UUID.randomUUID();
        when(pages.sessions.blockTrend(TrackerPages.ATHLETE, workout.id(), gone)).thenReturn(Optional.empty());
        assertThat(pages.blockTrend(workout.id(), gone).view()).isEqualTo("fragments/load-trend :: nothing");
    }

    @Test
    @DisplayName("il rifiuto del coach si legge nella carta accanto al bottone, e senza script la carta torna aperta")
    void aRefusalIsSaidInTheCard() {
        WorkoutBlockLogView first = repeats(null);
        WorkoutBlockLogView block = repeats(null);
        WorkoutSessionView workout = open(SportType.RUNNING, first, block);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.requestBlockFeedback(TrackerPages.ATHLETE, workout.id(), block.id()))
                .thenReturn(Optional.of(GymCoachReply.unavailable("gym.error.unavailable")));

        TrackerPages.Answer card = pages.blockFeedback(workout.id(), block.id(), true);
        assertThat(card.view()).isEqualTo("fragments/workout-blocks :: blockCard");
        assertThat(card.html()).contains("id=\"session-block-coach-refusal-" + block.id() + "\"")
                .doesNotContain("id=\"session-block-refusal-" + block.id() + "\"");

        TrackerPages.Answer withoutScript = pages.blockFeedback(workout.id(), block.id(), false);
        assertThat(withoutScript.view())
                .isEqualTo("redirect:/sessions/" + workout.id() + "#session-block-coach-refusal-" + block.id());
        String after = withoutScript.pageAfterRedirect(workout);
        assertThat(after).contains("id=\"session-block-coach-refusal-" + block.id() + "\"")
                .as("la carta del rifiuto e' aperta, anche se non e' la prima da fare")
                .containsPattern("<details[^>]*open=\"open\"[^>]*id=\"session-block-" + block.id() + "\""
                        + "|<details[^>]*id=\"session-block-" + block.id() + "\"[^>]*open=\"open\"");
    }
}
