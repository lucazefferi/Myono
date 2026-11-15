package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.LastSessionCard;
import app.myono.dto.WorkoutRating;
import app.myono.model.SportType;
import app.myono.model.WorkoutEffectiveness;

/**
 * Luca, 13/10, con il trail scritto a mano sulla carta «Ultima sessione» (6,0 km, 5:38/km, e nient'altro): <i>«perché non
 * mostra il tempo totale e non dice la qualità dell'allenamento?»</i>.
 *
 * <p>La durata la carta di una corsa la toglieva apposta, «distanza e passo dicono già il tempo»; e la qualità, senza due
 * allenamenti dello stesso sport con cui paragonarla, spariva senza una parola - la palestra invece dice «Dopo qualche
 * seduta». Ora una corsa ha distanza, durata, passo e qualità, e la qualità che non c'è ancora dice come arriva.
 */
class ARunCardHasItsTimeAndGradeTest {

    /**
     * E dal 15/11 le calorie (Luca: <i>«Le attività inserite a mano devono anche mostrare le calorie consumate»</i>): erano
     * salvate - 378 per questo trail - e la carta non le diceva. Stanno dove una corsa dell'orologio ha la zona del battito:
     * un allenamento scritto a mano un battito non ce l'ha.
     */
    @Test
    @DisplayName("un trail scritto a mano: distanza, durata a orologio, passo, calorie e qualità")
    void theTiles() {
        String html = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(trail(), null, WorkoutRating.of(WorkoutEffectiveness.GOOD), null, 236));

        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(html))
                .containsExactly("Distanza", "Durata", "Passo medio", "Calorie totali", "Qualità allenamento");
        assertThat(html).contains("33:49").contains("6,0 km").contains("5:38/km").contains("378 kcal")
                .contains("di cui 236 attive");
    }

    /**
     * Un «Motocross» scritto a mano: durata, calorie e qualità. Senza peso nel profilo le calorie non ci sono, e la carta
     * non scrive né «0 kcal» né una casella vuota. Una corsa dell'orologio, con il battito, resta
     * com'era: la zona, e niente calorie.
     */
    @Test
    @DisplayName("«Altro» a mano: le calorie se ci sono, nessuna casella se non ci sono; con il battito resta la zona")
    void anotherSportShowsItsCaloriesWhenItHasThem() {
        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(other(612), null, WorkoutRating.none(), null))))
                .containsExactly("Durata", "Calorie totali", "Qualità allenamento");

        String unknown = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(other(null), null, WorkoutRating.none(), null));
        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(unknown)).containsExactly("Durata", "Qualità allenamento");
        assertThat(unknown).doesNotContain("kcal").doesNotContain("Non stimate");
        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(other(0), null, WorkoutRating.none(), null))))
                .as("zero non si stampa").doesNotContain("Calorie totali");

        ActivitySummary watch = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-10-13T16:33:00Z"),
                SportType.RUNNING.id(), null, 2900, 10000.0, 290.0, 152, null, null, null, null, 712, "GARMIN", null, null,
                null, null);
        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(watch, null, WorkoutRating.none(), null))))
                .containsExactly("Distanza", "Durata", "Passo medio", "Zona FC", "Qualità allenamento");
    }

    /** Un'ora e mezza di motocross scritta a mano, con le calorie che ha o senza. */
    private static ActivitySummary other(Integer kcal) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"), SportType.OTHER.id(),
                "Motocross", 5400, null, null, null, null, null, null, null, kcal, "MANUAL", null, null, null, null);
    }

    @Test
    @DisplayName("senza un voto ancora, la casella della qualità resta e dice «Dopo qualche seduta»")
    void noGradeYetSaysSo() {
        String html = TheGymCardAlwaysHasFourTilesTest.render(new LastSessionCard(trail(), null, WorkoutRating.none(), null));

        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(html)).endsWith("Qualità allenamento");
        assertThat(html).contains("Dopo qualche seduta");
    }

    /** 6 km in 33:49, scritto a mano: il trail della cattura. */
    private static ActivitySummary trail() {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-10-13T16:33:00Z"), SportType.TRAIL.id(),
                "Trail running", 2029, 6000.0, 338.0, null, null, null, null, null, 378, "MANUAL", null, null, null, null);
    }
}
