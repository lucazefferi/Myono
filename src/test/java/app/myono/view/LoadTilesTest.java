package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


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
 *
 * <p>Dal 06/12 «Questa settimana» non c'è più (è il carosello di «Oggi», {@link TodayCarouselTest}): delle due resta «Bruciate».
 */
class LoadTilesTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * <b>L'avviso «più del previsto» non c'è più, per ora</b> (07/11, Luca: «avviso più del previsto toglilo per ora»): con dieci
     * sedute su sei la casella dice il 167%, e niente riquadro rosso né bordo di avviso sulla tessera.
     */
    @Test
    @DisplayName("oltre il piano: la percentuale sì, l'avviso rosso no")
    void noWarningPastThePlan() {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("today", java.time.LocalDate.of(2026, 11, 7));
        model.put("summary", new app.myono.dto.DashboardSummary(0, 1.0, java.util.List.of(),
                java.util.List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)), java.util.List.of(),
                new app.myono.dto.DashboardSummary.PlannedWeek(java.util.List.of(new app.myono.dto.DashboardSummary.DisciplineProgress(
                        app.myono.model.SportType.STRENGTH, app.myono.dto.DashboardSummary.DisciplineProgress.Unit.SESSIONS, 10, 6))),
                app.myono.dto.ConditionToday.none()));
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("energy", new app.myono.dto.DailyEnergy(0, false, 0));
        model.put("healthEnabled", false);
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(page).doesNotContain("load-spike").doesNotContain("tile-warn")
                .doesNotContain("Hai già superato le sedute che ti eri dato");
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
