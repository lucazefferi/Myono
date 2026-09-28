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
     * One row on show, the rest counted.
     *
     * <p>The first in the athlete's own order, not the one furthest behind: a line that changes
     * which discipline it names from one day to the next is a line nobody can read at a glance.
     */
    @Test
    @DisplayName("the tile leads with one counter and hands the others to the fold")
    void oneCounterLeadsAndTheRestAreCounted() {
        var week = new DashboardSummary.PlannedWeek(List.of(
                row(SportType.RUNNING), row(SportType.WALKING), row(SportType.STRENGTH)));

        assertThat(week.counters()).hasSize(3);
        assertThat(week.leadCounter().sport()).isEqualTo(SportType.RUNNING);
        assertThat(week.otherCounters()).hasSize(2);
        assertThat(week.otherCounters().get(0).sport()).isEqualTo(SportType.WALKING);
    }

    /** A single discipline has nothing to hide, so it gets no control at all. */
    @Test
    @DisplayName("one discipline leaves the fold empty")
    void aSingleDisciplineNeedsNoFold() {
        var week = new DashboardSummary.PlannedWeek(List.of(row(SportType.RUNNING)));

        assertThat(week.leadCounter()).isNotNull();
        assertThat(week.otherCounters()).isEmpty();
        assertThat(DashboardSummary.PlannedWeek.none().leadCounter()).isNull();
    }

    /** And the markup asks for exactly that: the lead, then a counted fold. */
    @Test
    @DisplayName("the hidden rows are behind \"e altre N\"")
    void theRestAreBehindACount() throws IOException {
        String hero = read(HERO);

        assertThat(hero).contains("plannedWeek().leadCounter()");
        assertThat(hero).contains("dashboard.load.counter.more(${#lists.size(rest)})");
        assertThat(hero)
                .as("two labels, so an open fold stops offering to open itself")
                .contains("dashboard.load.counter.less");
        assertThat(hero)
                .as("one counter row, written once and used for both the lead and the hidden ones")
                .contains("th:fragment=\"counterRow(row)\"");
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
