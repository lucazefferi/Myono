package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DashboardSummary;
import app.myono.model.SportType;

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
     * <b>Il programma e le sue sedute</b> (Luca, 02/11, mock approvato): la percentuale del programma e sotto una colonnina per
     * seduta; il carico totale, che dall'08/10 stava sotto con la sua barra, non c'è più. Resa con il modello, non letta.
     */
    @Test
    @DisplayName("the tile says the plan and draws a pill per day: the days gone, today and the days to come")
    void thePlanAndItsSessions() {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("today", java.time.LocalDate.of(2026, 11, 4));
        model.put("summary", new app.myono.dto.DashboardSummary(0, 1.0, java.util.List.of(),
                java.util.List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)), java.util.List.of(),
                new app.myono.dto.DashboardSummary.PlannedWeek(java.util.List.of(new app.myono.dto.DashboardSummary.DisciplineProgress(
                        app.myono.model.SportType.RUNNING, app.myono.dto.DashboardSummary.DisciplineProgress.Unit.SESSIONS, 2, 4))),
                app.myono.dto.ConditionToday.none()));
        model.put("weekColumns", new app.myono.dto.WeekColumns(java.util.List.of("past", "past", "today", "future", "future",
                "future", "future")));
        model.put("checkInForm", new app.myono.dto.DailyCheckInForm());
        model.put("energy", new app.myono.dto.DailyEnergy(0, false, 0));
        model.put("healthEnabled", false);
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
        String tile = TemplatePages.element(page, "tile-week");

        assertThat(tile).contains(">50%<").contains("programma").doesNotContain("carico totale").doesNotContain("macro-track");
        assertThat(java.util.regex.Pattern.compile("class=\"week-col is-(\\w+)\"").matcher(tile).results()
                .map(m -> m.group(1)).toList()).containsExactly("past", "past", "today", "future", "future", "future", "future");

        // L'archetto (07/11) sui giorni con un allenamento fatto o in programma, e sugli altri no.
        model.put("weekColumns", new app.myono.dto.WeekColumns(java.util.List.of("past", "past", "today", "future", "future",
                "future", "future"), java.util.List.of(true, false, true, false, false, true, false)));
        String arcs = TemplatePages.element(TemplatePages.view("fragments/readiness-hero :: hero", model), "tile-week");
        assertThat(java.util.regex.Pattern.compile("class=\"week-col is-\\w+( has-training)?\"").matcher(arcs).results()
                .map(m -> m.group(1) != null).toList()).containsExactly(true, false, true, false, false, true, false);

        // La sagoma dentro (03/12): il giorno con una disciplina la porta al posto dell'archetto, il saltato è segnato.
        model.put("weekColumns", new app.myono.dto.WeekColumns(java.util.List.of("past", "past", "today", "future", "future",
                "future", "future"), java.util.List.of(true, false, false, false, false, false, false),
                java.util.List.of("sport-running", "sport-strength", "", "", "", "", ""),
                java.util.List.of(false, true, false, false, false, false, false)));
        String icons = TemplatePages.element(TemplatePages.view("fragments/readiness-hero :: hero", model), "tile-week");
        assertThat(icons).contains("class=\"week-col is-past has-sport\"").contains("class=\"week-col is-past has-sport is-missed\"")
                .doesNotContain("has-training");
        assertThat(java.util.regex.Pattern.compile("class=\"week-col[^\"]*\"[^>]*>\\s*<svg").matcher(icons).results().count())
                .as("una sagoma per ognuno dei due giorni").isEqualTo(2);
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

    /**
     * <b>Con passi e sonno le informazioni restano dentro le due tessere alte</b> (Luca, 08/10, sul telefono: «con anche passi e sonno
     * le info nei box escono, risolvi, piuttosto abbassa i margini verticali o diminuisci font»). Le tessere sono alte 96 punti e la
     * testata di una ne prendeva 44 (il dito, `.explain > summary`): nessuno spazio per le due righe del programma e per la «V», che
     * usciva dal bordo. Si chiede alla cascata: la testata della tessera con passi e sonno e' alta quanto la sua scritta, e senza passi e
     * sonno (la tessera grande) resta da 44. Il resto - che niente esce dal bordo - si e' misurato nel browser, a 360 e 390.
     */
    @Test
    @DisplayName("with steps and sleep the tile header is as tall as its label; without them it keeps the 44-point finger")
    void theTileHeaderGivesBackItsHeightWhenTheRowIsTight() throws IOException {
        Cascade css = Cascade.app();
        var tight = Cascade.chain("html", "body", "main.app-shell", "section.card.readiness-hero", "div.condition-numbers", "div.tiles.tiles-with-pair",
                "div.tile.tile-wide.tile-week", "details.explain.tile-explain", "summary");
        var roomy = Cascade.chain("html", "body", "main.app-shell", "section.card.readiness-hero", "div.condition-numbers", "div.tiles",
                "div.tile.tile-wide.tile-week", "details.explain.tile-explain", "summary");

        assertThat(Cascade.px(css.winner(tight, "min-height", Cascade.Context.PHONE)))
                .as("con passi e sonno la testata non tiene i 44 punti del dito").isZero();
        assertThat(Cascade.px(css.winner(roomy, "min-height", Cascade.Context.PHONE)))
                .as("senza passi e sonno la regola di sempre").isEqualTo(44);
        assertThat(css.winner(tight, "min-height", Cascade.Context.PHONE, "::after")).isNull();
        assertThat(css.winner(tight, "position", Cascade.Context.PHONE).value())
                .as("il bersaglio del dito e' uno pseudo-elemento: la testata e' il suo riferimento").isEqualTo("relative");
    }

    /**
     * <b>Il comando di chiusura sta sempre sul bordo basso della tessera</b> (Luca, 08/10, con i contatori aperti: la freccia saliva
     * sotto la barra, in mezzo alla tessera: «comando chiusura sempre ancorato al bordo inferiore del box»). La «V» e' assoluta,
     * nell'angolo in basso a destra: aperta o chiusa e' nello stesso punto, e i contatori scendono nel flusso. Si chiede alla cascata,
     * con e senza passi e sonno (il bordo basso e' 12 e 7: il margine interno della tessera).
     */
    @Test
    @DisplayName("the «V» is absolutely placed at the tile's bottom-right, open or closed, with and without steps and sleep")
    void theCloseControlStaysOnTheBottomEdge() throws IOException {
        Cascade css = Cascade.app();
        for (String tiles : new String[] {"div.tiles", "div.tiles.tiles-with-pair"}) {
            var v = Cascade.chain("html", "body", "main.app-shell", "section.card.readiness-hero", "div.condition-numbers", tiles,
                    "div.tile.tile-wide.tile-week", "span.tile-foot", "span.week-counters", "details.week-more", "summary");
            assertThat(css.winner(v, "position", Cascade.Context.PHONE).value()).as(tiles + ": ancorata, non nel flusso")
                    .isEqualTo("absolute");
            assertThat(Cascade.px(css.winner(v, "bottom", Cascade.Context.PHONE))).as(tiles + ": sul margine interno in basso")
                    .isEqualTo(tiles.contains("pair") ? 7 : 12);
            assertThat(Cascade.px(css.winner(v, "right", Cascade.Context.PHONE))).as(tiles + ": e a destra").isEqualTo(9);
        }
    }
}
