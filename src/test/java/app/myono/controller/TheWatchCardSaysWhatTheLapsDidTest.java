package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WatchCard;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * La carta «Dall'orologio» e il «G4» accanto alle ripetute (09/10, il mock «corsa finita con i giri»; Luca: «Giri
 * dell'orologio»): da dove viene l'allenamento, quante ripetute i giri hanno riempito, quante nel passo, sulla pagina
 * resa dal controller vero.
 */
class TheWatchCardSaysWhatTheLapsDidTest {

    private static WorkoutBlockRepView rep(int n, Integer time, Integer lap) {
        return new WorkoutBlockRepView(UUID.randomUUID(), n, time, null, 90, time != null, false, lap);
    }

    /** Sei mille a 4:30: due scritti, quattro dai giri, la quarta nove secondi sopra. */
    private static WorkoutBlockLogView repeats() {
        return new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, "4:30/km", 90, null, null, false,
                SportType.RUNNING, List.of(rep(1, 267, null), rep(2, 271, null), rep(3, 269, 4), rep(4, 279, 6),
                        rep(5, 268, 8), rep(6, 266, 10)));
    }

    @Test
    @DisplayName("nel passo: fino a cinque secondi al km sopra il bersaglio; la quarta, nove sopra, no")
    void onPaceCounts() {
        WatchCard card = WatchCard.of("Corsa del venerdi", "FIT_UPLOAD", new BigDecimal("10100"), List.of(repeats()), 5);
        assertThat(card.filled()).isEqualTo(4);
        assertThat(card.measured()).isEqualTo(6);
        assertThat(card.onPace()).isEqualTo(5);
        assertThat(card.over()).containsExactly(new WatchCard.Over(4, 9));
        assertThat(card.km()).isEqualByComparingTo("10.1");
        assertThat(card.sourceKey()).isEqualTo("source.fit_upload");
        assertThat(card.overList()).isEqualTo("4 (+9″)");

        WorkoutBlockLogView warmup = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WARMUP, 2000, null, "6:00/km",
                null, null, null, false, SportType.RUNNING, List.of(rep(1, 721, 1)));
        WatchCard both = WatchCard.of(null, "STRAVA", null, List.of(warmup, repeats()), 5);
        assertThat(both.filled()).as("il riscaldamento e' un tempo riempito").isEqualTo(5);
        assertThat(both.measured()).as("ma non una ripetuta nel passo").isEqualTo(6);
    }

    @Test
    @DisplayName("la pagina: la carta sopra i blocchi, le frasi, e «G4» accanto alla ripetuta riempita dal giro 4")
    void thePageSaysIt() {
        WorkoutBlockLogView block = repeats();
        WorkoutSessionView finished = new WorkoutSessionView(UUID.randomUUID(), "Ripetute 6×1000",
                Instant.now().minusSeconds(3600), Instant.now(), null, null, List.of(), null, SportType.RUNNING,
                List.of(block));
        TrackerPages pages = new TrackerPages().with(finished);
        when(pages.watchLaps.card(eq(TrackerPages.ATHLETE), any())).thenReturn(Optional.of(
                WatchCard.of("Corsa del venerdi", "FIT_UPLOAD", new BigDecimal("10100"), List.of(block), 5)));

        String page = pages.open(finished.id()).page();
        assertThat(page).contains("Dall&#39;orologio")
                .contains("Abbinata all&#39;attività «Corsa del venerdi» (File .FIT, 10,1 km).")
                .contains("I giri hanno riempito 4 tempi che non avevi scritto.")
                .contains("5 ripetute su 6 nel passo").contains("; sopra il passo: 4 (+9″).")
                .contains("fino a 5 secondi al km");
        assertThat(page.indexOf("id=\"dall-orologio\"")).as("sopra le carte dei blocchi")
                .isLessThan(page.indexOf("id=\"session-block-" + block.id() + "\""));
        assertThat(page).contains(">G4<").contains(">G10<").contains("dal giro 4 dell&#39;orologio");

        TrackerPages without = new TrackerPages().with(finished);
        assertThat(without.open(finished.id()).page()).as("senza un orologio unito, niente carta")
                .doesNotContain("dall-orologio");
    }
}
