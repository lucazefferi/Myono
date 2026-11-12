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

    @Test
    @DisplayName("un trail scritto a mano: distanza, durata a orologio, passo e qualità")
    void theFourTiles() {
        String html = TheGymCardAlwaysHasFourTilesTest.render(
                new LastSessionCard(trail(), null, WorkoutRating.of(WorkoutEffectiveness.GOOD), null));

        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(html))
                .containsExactly("Distanza", "Durata", "Passo medio", "Qualità allenamento");
        assertThat(html).contains("33:49").contains("6,0 km").contains("5:38/km");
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
