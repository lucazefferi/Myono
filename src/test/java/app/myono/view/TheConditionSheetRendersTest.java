package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ConditionToday;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DashboardSummary;
import app.myono.dto.RecoveryPace;
import app.myono.dto.WorkoutCost;

/**
 * The condition sheet renders with a workout in it (21/12). It named today's condition {@code today}, the name the page
 * already gives to today's date, and the day of each workout ({@code last-session :: dayWord}) asked whether the workout
 * was «on» the condition: the home of anyone with a workout in the last four days stopped rendering.
 */
class TheConditionSheetRendersTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    @Test
    @DisplayName("con un allenamento di ieri il foglio si rende e dice «Ieri»")
    void aWorkoutOfYesterdayRenders() {
        WorkoutCost yesterday = new WorkoutCost(UUID.randomUUID(),
                LocalDate.now(ROME).minusDays(1).atTime(23, 59).atZone(ROME).toInstant(), 60, WorkoutCost.Basis.EFFORT)
                .named("Ripetute", "running");
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none(), List.of(yesterday), RecoveryPace.usual()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("when", new AvailableInTheAppTest.Clock(ROME));
        model.put("today", LocalDate.now(ROME));

        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
        String sheet = page.substring(page.indexOf("id=\"condizione\""), page.indexOf("</dialog>", page.indexOf("id=\"condizione\"")));

        assertThat(sheet).contains("Ripetute").contains("Ieri");
    }

    /**
     * The body in the middle (30/12): in Bento too, where the page has no silhouette of its own and so no stripes to borrow. Its
     * mask has a name of its own: with the one of the card, whose image waits for a tap, the muscles would not be drawn.
     */
    @Test
    @DisplayName("il corpo sta nel foglio nei due stili, con la sua maschera e le linee verso la testa, il petto e il dolore")
    void theBodyIsInTheSheet() {
        for (String style : List.of("galassia", "bento")) {
            Map<String, Object> model = new HashMap<>();
            model.put("style", style);
            model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                    DashboardSummary.PlannedWeek.none(), ConditionToday.none(), List.of(), RecoveryPace.usual()));
            model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
            model.put("checkInForm", new DailyCheckInForm());
            model.put("when", new AvailableInTheAppTest.Clock(ROME));
            model.put("today", LocalDate.now(ROME));
            model.put("recovery", new app.myono.dto.RecoveryFigure(false,
                    List.of(new app.myono.dto.RecoveryFigure.Load(app.myono.dto.CatalogExercise.Muscle.CHEST, .8, java.time.Instant.now(), false)),
                    List.of(new app.myono.dto.RecoveryFigure.Sore(app.myono.model.BodyPlace.CALF, app.myono.model.BodyArea.Side.LEFT, 3,
                            false))));
            String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
            String sheet = page.substring(page.indexOf("id=\"condizione\""), page.indexOf("</dialog>", page.indexOf("id=\"condizione\"")));

            assertThat(sheet).as(style).contains("mask=\"url(#condition-fibres-front)\"").contains("recovery-load is-load-5")
                    .contains("recovery-pain").doesNotContain(" href=\"/img/corpo");
            assertThat(sheet.split("data-aims=\"\\d+,\\d+\"", -1)).as(style + ": una linea per strumento").hasSize(4);
            assertThat(page.split("id=\"recoveryHatch\"", -1)).as(style + ": le righe del dolore una volta sola").hasSize(2);
            assertThat(page.split("id=\"condition-fibres-front\"", -1)).hasSize(2);
        }
    }

    /** 30/12, Davide: «così utente capisce che c'è quell'opzione e tocca». A tap on the ring alone had to be discovered. */
    @Test
    @DisplayName("sotto la parola della condizione «Cosa ho considerato» dice cosa apre l'anello, nei due stili; senza una condizione non c'è")
    void theRingSaysWhatItOpens() {
        for (String style : List.of("galassia", "bento")) {
            for (Double ratio : java.util.Arrays.asList(1.0, null)) {
                Map<String, Object> model = new HashMap<>();
                model.put("style", style);
                model.put("summary", new DashboardSummary(ratio == null ? 0 : 100, ratio, List.of(), List.of(), List.of(),
                        DashboardSummary.PlannedWeek.none(), ConditionToday.none(), List.of(), RecoveryPace.usual()));
                model.put("checkInForm", new DailyCheckInForm());
                model.put("when", new AvailableInTheAppTest.Clock(ROME));
                model.put("today", LocalDate.now(ROME));
                String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
                if (ratio == null) {
                    assertThat(page).as(style).doesNotContain("condition-more").doesNotContain("has-more");
                } else {
                    assertThat(page).as(style).contains(" has-more\"").containsPattern("(?s)class=\"gauge-state [^\"]*\">.{0,300}?</p>\\s*"
                            + "<button type=\"button\" class=\"condition-more\" data-sheet-open=\"condizione\"><span>Cosa ho considerato</span>\\s*<svg");
                }
            }
        }
    }

    /** With the chip the column is taller: the check-up to do, alone on the right in Bento, stopped halfway down it (30/12). */
    @Test
    @DisplayName("in Bento il check-up da fare è alto quanto la colonna dell'anello e del suo bottone")
    void theCheckUpToDoFillsTheColumn() throws java.io.IOException {
        assertThat(Cascade.app().winner(Cascade.chain("html[data-style=bento]", "body", "div.readiness", "div.readiness-left.bento-tile.has-more",
                "div.readiness-today.only-bento.is-checkup"), "grid-row", Cascade.Context.PHONE).value()).isEqualTo("1 / span 3");
    }

    /** The X was cut inside its own ring of focus: four red dots at the corners, on every sheet (30/12). */
    @Test
    @DisplayName("il cerchio del fuoco sulla X di un foglio sta dentro al ritaglio, e all'apertura il fuoco va al titolo")
    void theFocusOfTheXIsInsideItsCut() throws java.io.IOException {
        // Read from the sheet: the cascade of the tests has no focus.
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "")).contains(".orb-x[data-sheet-close] { clip-path: inset(3px); }")
                .containsPattern("\\.orb-x\\[data-sheet-close]:focus-visible \\{ outline-offset: -5px; }");
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/templates/fragments/condition-sheet.html")))
                .contains("<h2 tabindex=\"-1\" autofocus");
    }
}
