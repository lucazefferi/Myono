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
 * seduta». Ora una corsa ha distanza, durata, passo e qualità, e la qualità che non c'è lo dice
 * (dal 02/12, con il voto che non si calcola più, «Non valutato»).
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

    /**
     * <b>Il nome è quello scritto dall'atleta</b> (15/11, Luca: <i>«Il titolo della carta deve sempre dire lo sport
     * inserito dall'utente o il nome inserito dall'utente. Poi, se il coach riesce a capire che sport è, bene, se non
     * riesce a capire deve comunque rimanere il nome inserito dall'utente»</i>). La carta diceva «Altro» per un
     * «Motocross». A mano o dal vivo il nome scritto; uno sport noto il suo nome; un'attività importata lo sport, perché il
     * suo titolo l'ha scritto il fornitore.
     */
    @Test
    @DisplayName("la carta dice il nome scritto di un «Altro» a mano o dal vivo, letto o no; lo sport per il resto")
    void theCardSaysTheNameTheAthleteWrote() {
        assertThat(nameOn(other(612))).isEqualTo("Motocross");
        assertThat(nameOn(new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"),
                SportType.OTHER.id(), "Zxq", 2700, null, null, null, null, null, null, null, 300, "IN_APP", null, null,
                null, null, "Zxq"))).as("dal vivo, e non capito").isEqualTo("Zxq");
        assertThat(nameOn(new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"),
                SportType.OTHER.id(), "Motocross", 2700, null, null, 150, null, null, null, null, 700, "GARMIN", null,
                null, null, null, "Motocross"))).as("l'orologio arrivato prima: resta il nome scritto").isEqualTo("Motocross");
        assertThat(nameOn(new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"),
                SportType.OTHER.id(), "Yoga mattutino", 2700, null, null, null, null, null, null, null, 300, "GARMIN",
                null, null, null, null))).as("importata: lo sport").isEqualTo("Altro");
        assertThat(nameOn(trail())).as("uno sport noto: il suo nome").isEqualTo("Trail running");
    }

    private static String nameOn(ActivitySummary workout) {
        String html = TheGymCardAlwaysHasFourTilesTest.render(new LastSessionCard(workout, null, WorkoutRating.none(), null));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<span class=\"record-what\">([^<]*)</span>").matcher(html);
        assertThat(m.find()).isTrue();
        return m.group(1).strip();
    }

    /** Un'ora e mezza di motocross scritta a mano, con le calorie che ha o senza. */
    private static ActivitySummary other(Integer kcal) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-11-15T09:00:00Z"), SportType.OTHER.id(),
                "Motocross", 5400, null, null, null, null, null, null, null, kcal, "MANUAL", null, null, null, null,
                "Motocross");
    }

    @Test
    @DisplayName("senza un voto, la casella della qualità resta e dice «Non valutato» (dal 02/12 il voto non si calcola più)")
    void noGradeYetSaysSo() {
        String html = TheGymCardAlwaysHasFourTilesTest.render(new LastSessionCard(trail(), null, WorkoutRating.none(), null));

        assertThat(TheGymCardAlwaysHasFourTilesTest.labelsOf(html)).endsWith("Qualità allenamento");
        assertThat(html).contains("Non valutato");
    }

    /**
     * The heart-rate line in a tile of its own, with «Valuta questo allenamento» after it, on the right (13/12, Luca: «il
     * bottone valutazione si sposti a dx e il grafico del battito venga mostrato nella casella in cui era»): the tile comes
     * right before the button, holds the curve and opens the workout's charts. Without readings there is no tile.
     */
    @Test
    @DisplayName("con il battito, la sua linea in una casella prima di «Valuta questo allenamento», e apre i grafici")
    void theHeartLineSitsBeforeTheAssessButton() {
        ActivitySummary run = trail();
        app.myono.dto.HeartPreview line = app.myono.dto.HeartPreview.of(app.myono.HeartSlices.of(
                java.util.List.of(0, 60, 120, 180, 240), java.util.List.of(80.0, 120.0, 131.0, 128.0, 142.0)));
        String html = TheGymCardAlwaysHasFourTilesTest.renderNewest(new LastSessionCard(run, null, WorkoutRating.none(),
                null, 236).withHeart(line));
        String grid = html.substring(html.indexOf("<ul class=\"metric-grid\""),
                html.indexOf("</ul>", html.indexOf("<ul class=\"metric-grid\"")));

        int heart = grid.indexOf("class=\"metric metric-heart\"");
        int assess = grid.indexOf("metric-ask-slot");
        assertThat(heart).as("la casella del battito").isPositive();
        assertThat(assess).as("«Valuta» viene dopo, a destra").isGreaterThan(heart);
        assertThat(grid).contains("href=\"/activities/" + run.id() + "#charts\"").contains("d=\"M");

        String without = TheGymCardAlwaysHasFourTilesTest.renderNewest(
                new LastSessionCard(run, null, WorkoutRating.none(), null, 236));
        assertThat(without).doesNotContain("metric-heart");
    }

    /** Two readings are not a line, and readings all at the same second are not either. */
    @Test
    @DisplayName("due letture, o tutte nello stesso secondo, non fanno una linea")
    void tooFewReadingsDrawNothing() {
        assertThat(app.myono.dto.HeartPreview.of(app.myono.HeartSlices.of(java.util.List.of(0, 60), java.util.List.of(90.0, 120.0)))).isNull();
        assertThat(app.myono.dto.HeartPreview.of(app.myono.HeartSlices.of(java.util.List.of(5, 5, 5), java.util.List.of(90.0, 120.0, 110.0)))).isNull();
    }

    /** 6 km in 33:49, scritto a mano: il trail della cattura. */
    private static ActivitySummary trail() {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-10-13T16:33:00Z"), SportType.TRAIL.id(),
                "Trail running", 2029, 6000.0, 338.0, null, null, null, null, null, 378, "MANUAL", null, null, null, null);
    }
}
