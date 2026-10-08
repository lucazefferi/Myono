package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DashboardSummary;
import app.hybrx.model.SportType;

/**
 * The two load tiles: one shape, one baseline, one line of detail.
 *
 * <p>Reported with both circled: <i>"le cifre e calorie bruciate devono essere allineate
 * verticalmente, non sfalsarle. Le informazioni sotto la percentuale devono mostrare solo
 * un'informazione e 'e altre x' con comando espandi, in modo da non creare disomogeneità con
 * l'altro box."</i>
 *
 * <p>Two faults with one cause. "QUESTA SETTIMANA" is one line and "BRUCIATE IN ALLENAMENTO" is two,
 * so the figure under the second started a line lower; and five discipline rows under the first made
 * it three times taller than its neighbour. Shared grid rows fix the first, and a fold fixes the
 * second.
 */
class LoadTilesTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static DashboardSummary.DisciplineProgress row(SportType sport) {
        return new DashboardSummary.DisciplineProgress(sport,
                DashboardSummary.DisciplineProgress.Unit.SESSIONS, 1, 2);
    }

    /**
     * <b>Le attività stanno dietro una «V»</b> (Luca, 08/10: «togli queste scritte, lascia solo una V in basso che espande e mostra
     * le attività del programma»). Prima la tessera ne mostrava una riga e contava le altre («e altre 2»); ora non mostra
     * nessuna parola, e la piega le porta tutte - quelle del programma e, dopo, quelle in più.
     */
    @Test
    @DisplayName("the tile shows no activity line: one «V» opens all of them")
    void allTheCountersAreBehindTheV() throws IOException {
        var week = new DashboardSummary.PlannedWeek(List.of(
                row(SportType.RUNNING), row(SportType.WALKING), row(SportType.STRENGTH)));
        assertThat(week.counters()).hasSize(3);

        String hero = read(HERO).replaceAll("(?s)<!--.*?-->", "");
        String tile = hero.substring(hero.indexOf("tile tile-wide tile-photo tile-week"), hero.indexOf("tile tile-wide tile-photo tile-burn"));
        assertThat(tile).contains("plannedWeek().counters()").contains("class=\"week-more\"")
                .contains("dashboard.load.week.open")
                .as("the old lead line and the «e altre N» are gone")
                .doesNotContain("leadCounter").doesNotContain("otherCounters").doesNotContain("dashboard.load.counter.more");
        int fold = tile.indexOf("class=\"week-more\"");
        assertThat(tile.substring(tile.indexOf("<summary", fold), tile.indexOf("</summary>", fold)))
                .as("the summary is the arrow and nothing else: no words to read")
                .doesNotContain("th:text");
        assertThat(hero).as("one counter row, written once").contains("th:fragment=\"counterRow(row)\"");
    }

    /**
     * <b>Due cifre, una sotto l'altra</b> (Luca, 08/10): il programma e il carico totale, ognuno con la sua barra, e il colore di
     * dettaglio per il secondo.
     */
    @Test
    @DisplayName("the tile says the plan and the total load, each with its bar")
    void thePlanAndTheTotalLoad() throws IOException {
        String hero = read(HERO).replaceAll("(?s)<!--.*?-->", "");
        String tile = hero.substring(hero.indexOf("tile tile-wide tile-photo tile-week"), hero.indexOf("tile tile-wide tile-photo tile-burn"));
        assertThat(tile).contains("summary.weekProgrammePercent()").contains("summary.weekTotalPercent()")
                .contains("dashboard.load.week.programme").contains("dashboard.load.week.total")
                .contains("summary.weekProgrammeBar().fill()").contains("summary.weekTotalBar().fill()");
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".week-row.is-total .tile-bar .macro-fill { background: var(--accent-2); }");
    }

    /**
     * <b>Aperta, la tessera del cibo non si allunga</b> (Luca, 08/10): le righe della griglia seguono il contenuto e la tessera delle
     * calorie tiene l'altezza di prima, che app.js scrive quando si tocca la «V».
     */
    @Test
    @DisplayName("an open week does not stretch the burned tile")
    void anOpenWeekDoesNotStretchTheBurnedTile() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");
        String js = read(Path.of("src/main/resources/static/js/app.js"));
        assertThat(css).contains(".tiles-twin.is-week-open { grid-template-rows: auto auto; }")
                .contains(".tiles-twin.is-week-open > .tile-burn { align-self: start; height: var(--burn-h); }");
        assertThat(js).contains("'.tile-week .week-more > summary'").contains("--burn-h").contains("is-week-open");
    }

    /**
     * The figures share a baseline because the tiles share their rows.
     *
     * <p>Subgrid, not a hand-picked minimum height on the label: the label's height is however many
     * lines the athlete's language needs, and a fixed number would be wrong in the next translation.
     */
    @Test
    @DisplayName("both tiles take their rows from the grid above them")
    void theTilesShareTheirRows() throws IOException {
        String css = read(CSS);
        String hero = read(HERO);

        assertThat(css).contains("@supports (grid-template-rows: subgrid)");
        assertThat(css).contains("grid-template-rows: subgrid;");
        assertThat(css).contains("grid-row: span 3;");
        // Una per casella, non "due in tutto": il numero delle caselle e' cambiato il giorno che i
        // passi dal telefono ne hanno aggiunta una, e un test che fissa un conteggio fallisce
        // sull'aggiunta invece che sulla regola. La regola e' che la terza riga sia un elemento
        // solo in OGNI casella, altrimenti le basi non si allineano.
        // «class="tile"» oppure «class="tile altre-classi"»: dal 28/09 le caselle della carta della
        // condizione portano anche la loro forma (tile-wide, tile-small) e la loro foto.
        int tiles = hero.split("class=\"tile[\" ]", -1).length - 1;
        assertThat(hero.split("class=\"tile-foot\"", -1).length - 1)
                .as("three rows each, so every tile carries exactly one foot")
                .isEqualTo(tiles);
        assertThat(tiles).as("and there are tiles to share the rows").isGreaterThanOrEqualTo(2);
    }
}
