package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WatchCard;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.SportType;

/**
 * La pagina di una corsa salvata dal vivo (10/10): la carta con distanza, passo medio e pause, il tempo in movimento in
 * testa, e niente di quello che una seduta a blocchi ha e una corsa no - il contatore delle parti, la frase dei giri che
 * riempiono le ripetute (revisioni del lotto 1: «0 / 0 parti» e «i giri non hanno riempito niente» su una corsa).
 */
class ALiveRunHasItsCardOnTheSessionTest {

    /** 10,02 km in 50:12 di movimento, con le pause la seduta e' durata un'ora. */
    private static WorkoutSessionView run(SportType sport, Integer meters) {
        return run(sport, meters, false);
    }

    private static WorkoutSessionView run(SportType sport, Integer meters, boolean typed) {
        Instant start = Instant.now().minusSeconds(7200);
        return new WorkoutSessionView(UUID.randomUUID(), sport == SportType.CYCLING ? "Bici" : "Corsa", start,
                start.plusSeconds(3600), null, null, List.of(), null, sport, List.of(),
                new WorkoutSessionView.LiveTotals(meters, 3012, 2, typed));
    }

    /**
     * I km del tapis roulant scritti a mano (lotto 1b, 10/10): la carta ha i km e il passo, e dice che sono scritti a mano.
     * Prima «Misurato con il GPS» si deduceva dall'esserci una distanza, e con i km a mano avrebbe detto il falso.
     */
    @Test
    @DisplayName("i km scritti a mano: la distanza e il passo, e la carta dice che sono scritti a mano, non del GPS")
    void typedKilometresSayWhatTheyAre() {
        WorkoutSessionView treadmill = run(SportType.RUNNING, 8_000, true);
        String card = app.myono.view.TemplatePages.element(
                new TrackerPages().with(treadmill).open(treadmill.id()).page(), "class=\"card live-recap\"");
        assertThat(card).contains("8,00").contains("6:17").contains("Km scritti a mano, senza GPS.")
                .doesNotContain("Misurato con il GPS");
    }

    @Test
    @DisplayName("la corsa: distanza, passo medio e pause; in testa il tempo in movimento, e niente parti")
    void theRunCard() {
        WorkoutSessionView workout = run(SportType.RUNNING, 10_020);
        String page = new TrackerPages().with(workout).open(workout.id()).page();

        String card = app.myono.view.TemplatePages.element(page, "class=\"card live-recap\"");
        assertThat(card).contains("Cosa hai fatto").contains("10,02").contains("5:01").contains(">2<")
                .contains("Misurato con il GPS del telefono.");
        assertThat(page).as("il tempo in movimento, non l'ora con le pause").contains(">50:12<").doesNotContain("1:00:00");
        assertThat(page).contains(">Tempo<").doesNotContain(">parti<").doesNotContain("session-sets-done");
        assertThat(page).contains("</main>");
    }

    @Test
    @DisplayName("senza GPS lo dice, e in bici la velocita' al posto del passo")
    void withoutGpsAndOnTheBike() {
        WorkoutSessionView clock = run(SportType.RUNNING, null);
        String card = app.myono.view.TemplatePages.element(new TrackerPages().with(clock).open(clock.id()).page(),
                "class=\"card live-recap\"");
        assertThat(card).contains("Senza GPS: solo il tempo.").contains("Senza GPS");

        WorkoutSessionView ride = run(SportType.CYCLING, 30_000);
        String bike = app.myono.view.TemplatePages.element(new TrackerPages().with(ride).open(ride.id()).page(),
                "class=\"card live-recap\"");
        assertThat(bike).contains(">Velocità<").contains("35,9").contains("km/h");
    }

    @Test
    @DisplayName("con l'orologio, la carta dice che i numeri sono suoi, e non parla di ripetute")
    void withTheWatch() {
        WorkoutSessionView workout = run(SportType.RUNNING, 10_020);
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.watchLaps.card(any(), any())).thenReturn(Optional.of(
                WatchCard.of("Corsa del mattino", "watch", new BigDecimal("10100"), List.of(), 5)));

        String watch = app.myono.view.TemplatePages.element(pages.open(workout.id()).page(), "id=\"dall-orologio\"");
        assertThat(watch).as("due distanze sulla pagina, e la carta dice quale vale dove (scan del lotto 1)")
                .contains("valgono i numeri dell&#39;orologio").contains("quelli del telefono").doesNotContain("giri");
    }

    /**
     * <b>Le calorie nella carta «Cosa hai fatto»</b> (15/11, Luca: <i>«La pagina cosa hai fatto, la registrazione dal vivo
     * [...] fagli mostrare le calorie»</i>): quelle dell'allenamento che la seduta ha scritto, con «stima» quando le ha
     * contate l'app; senza, nessuna casella.
     */
    @Test
    @DisplayName("«Cosa hai fatto» dice le calorie dell'allenamento scritto, stimate; senza, nessuna casella")
    void theRecapSaysTheCalories() {
        WorkoutSessionView workout = run(SportType.RUNNING, 10_020);
        TrackerPages pages = new TrackerPages().with(workout);
        UUID written = UUID.randomUUID();
        when(pages.activities.activityOfSession(any(), org.mockito.ArgumentMatchers.eq(workout.id())))
                .thenReturn(Optional.of(written));
        when(pages.activities.caloriesOf(any(), org.mockito.ArgumentMatchers.eq(written)))
                .thenReturn(Optional.of(new app.myono.service.ActivityService.Spent(612, false)));

        String card = app.myono.view.TemplatePages.element(pages.open(workout.id()).page(), "class=\"card live-recap\"");
        assertThat(card).contains("Calorie (stima)").contains(">612<").contains("kcal");

        when(pages.activities.caloriesOf(any(), org.mockito.ArgumentMatchers.eq(written))).thenReturn(Optional.empty());
        assertThat(app.myono.view.TemplatePages.element(pages.open(workout.id()).page(), "class=\"card live-recap\""))
                .doesNotContain("kcal").doesNotContain("Calorie");
    }

    @Test
    @DisplayName("il passo medio della carta e' un passo: oltre l'ora al chilometro non c'e', come nello storico")
    void thePaceIsAPace() {
        assertThat(new WorkoutSessionView.LiveTotals(10_020, 3012, 2, false).paceLabel()).isEqualTo("5:01");
        assertThat(new WorkoutSessionView.LiveTotals(10, 3000, 0, false).paceLabel()).isNull();
        assertThat(new WorkoutSessionView.LiveTotals(null, 3000, 0, false).paceLabel()).isNull();
    }
}
