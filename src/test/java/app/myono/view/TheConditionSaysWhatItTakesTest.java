package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ConditionToday;
import app.myono.dto.ConditionToday.Reason;
import app.myono.dto.ConditionToday.Source;
import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DashboardSummary;

/**
 * La «?» della condizione dice da cosa è fatta oggi e cosa manca (Luca, 29/10, la condizione completa:
 * {@code docs/lavoro/SETTIMANA-ADATTIVA.md} §3.0, «La «?» della condizione dice da cosa è fatta oggi e cosa manca, invece di
 * nasconderlo»), e la frase sotto l'anello nomina il corpo quando è lui a tenerlo giù.
 */
class TheConditionSaysWhatItTakesTest {

    private static String hero(ConditionToday condition) {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), condition));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        return TemplatePages.view("fragments/readiness-hero :: hero", model);
    }

    private static String explanation(ConditionToday condition) {
        return textOf(hero(condition), "(?s)<details class=\"explain readiness-state\">.*?<p class=\"explain-body\">(.*?)</p>");
    }

    /** Il testo del primo pezzo che il modello trova, come lo legge il fumetto: senza tag, spazi uniti. */
    private static String textOf(String page, String pattern) {
        java.util.regex.Matcher found = java.util.regex.Pattern.compile(pattern).matcher(page);
        assertThat(found.find()).as(pattern).isTrue();
        return org.springframework.web.util.HtmlUtils.htmlUnescape(found.group(1).replaceAll("<[^>]+>", ""))
                .replaceAll("\\s+", " ").strip();
    }

    private static final java.time.ZoneId ROME = java.time.ZoneId.of("Europe/Rome");

    /** The condition sheet alone, with the workouts the ring counts and today's condition. */
    private static String sheet(ConditionToday condition, List<app.myono.dto.WorkoutCost> costs) {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), condition, costs, app.myono.dto.RecoveryPace.usual()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("when", new AvailableInTheAppTest.Clock(ROME));
        model.put("today", java.time.LocalDate.now(ROME));
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);
        return page.substring(page.indexOf("<dialog class=\"checkin-dialog\" id=\"condizione\""),
                page.indexOf("</dialog>", page.indexOf("id=\"condizione\"")));
    }

    @Test
    @DisplayName("il foglio della condizione è il mock: uno strumento per ogni cosa, le tacche del recupero, nessun numero (30/12)")
    void theSheetIsTheMock() {
        // The last minute of yesterday: at noon it was recovered, and gone from the sheet, every afternoon the suite ran (30/12).
        app.myono.dto.WorkoutCost yesterday = new app.myono.dto.WorkoutCost(java.util.UUID.randomUUID(),
                java.time.LocalDate.now(ROME).minusDays(1).atTime(23, 59).atZone(ROME).toInstant(), 49,
                app.myono.dto.WorkoutCost.Basis.EFFORT)
                .named("Ripetute", "running");

        String sheet = sheet(new ConditionToday(List.of(Reason.SLEEP_UNDER_6), Set.of(Source.CHECK_UP)), List.of(yesterday));

        assertThat(sheet.split("<i class=\"is-on\"", -1)).as("molto: quattro barrette accese su cinque").hasSize(5);
        assertThat(sheet).as("il recupero sono le tacche accese attorno alla corsa").containsPattern(
                "(?s)<li class=\"condition-workout\">\\s*<span class=\"condition-dial\".*?stroke-dasharray=\"1.8 3 [^\"]*0 200\"");
        assertThat(sheet).as("il giorno è quello di oggi, non la condizione che si chiamava come lui").contains("Ieri");
        assertThat(sheet).contains("Molto");
        assertThat(sheet).containsPattern("condition-tile is-weighs\"[^<]*>(?s).*?Sonno.*?Poco stanotte");
        assertThat(sheet).containsPattern("condition-tile is-missing\"[^<]*>(?s).*?Check-up.*?Manca");
        assertThat(sheet).containsPattern("condition-tile is-fine\"[^<]*>(?s).*?Dolori.*?Nessuno");
        String words = org.springframework.web.util.HtmlUtils.htmlUnescape(sheet.replaceAll("(?s)<svg.*?</svg>", "")
                .replaceAll("<[^>]+>", " "));
        assertThat(words).contains("Allenamenti che pesano ancora");
        assertThat(words.replaceAll("\\d{1,2}:\\d{2}", ""))
                .as("nessuna cifra fuori dall'ora: né punti né percentuali").doesNotContainPattern("[0-9]");
    }

    /** 30/12, Davide: «Allenamenti recuperati spariscono. La pastiglia [...] deve rimanere grande uguale». */
    @Test
    @DisplayName("il foglio è alto uguale con e senza allenamenti, e dice che si è recuperato tutto")
    void theSheetKeepsItsSize() throws java.io.IOException {
        assertThat(sheet(new ConditionToday(List.of(), Set.of(), null, true, 0, app.myono.dto.InstantEnergy.State.EMPTY),
                List.of())).contains("Nessuno: hai recuperato tutto.").contains("Energia").contains("Scarico")
                .containsPattern("(?s)Check-up.*?Fatto").doesNotContain(">Passi<").doesNotContain("??");
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> form = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell",
                    "dialog#condizione.checkin-dialog[modal]", "div.checkin-form.condition-sheet");
            assertThat(css.winner(form, "height", Cascade.Context.PHONE).value()).isEqualTo("min(92dvh, 752px)");
            assertThat(css.winner(form.subList(0, 4), "height", Cascade.Context.PHONE).value()).isEqualTo("min(92dvh, 752px)");
        }
    }

    @Test
    @DisplayName("la «?» dice cosa pesa oggi, a parole, e cosa non sa")
    void theQuestionMarkSaysWhy() {
        String text = explanation(new ConditionToday(List.of(Reason.SLEEP_UNDER_6, Reason.FATIGUE_4),
                Set.of(Source.STEPS)));

        assertThat(text).as("oggi per primo: il resto e' la spiegazione di sempre")
                .startsWith("Cosa pesa oggi: molto poco sonno stanotte, stanco secondo il check-up."
                        + " Non ho: i passi dei giorni scorsi. Quanto sei pronto");
        // Luca, 02/11: le fasce, i punti tolti e le soglie sono segreti industriali. Era «da 80 pronto a spingere [...] toglie
        // fino a 30 punti», e ogni motivo con la sua soglia e i suoi punti: «sonno sotto le 6 ore (−10)».
        assertThat(text).as("nessuna cifra: ne' fasce, ne' punti, ne' soglie").doesNotContainPattern("[0-9]")
                .doesNotContain("punti").doesNotContain("−").doesNotContain("%");
    }

    @Test
    @DisplayName("il recupero è il suo: l'età e lo stile di vita detti, e come recupera rispetto alla media (07/11)")
    void theRecoveryIsTheirs() {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none(), null,
                app.myono.dto.RecoveryPace.of(java.time.LocalDate.of(1996, 3, 1), app.myono.model.Lifestyle.ATHLETE,
                        java.time.LocalDate.of(2026, 11, 7))));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        String text = textOf(TemplatePages.view("fragments/readiness-hero :: hero", model),
                "(?s)<details class=\"explain readiness-state\">.*?<p class=\"explain-body\">(.*?)</p>");

        assertThat(text).endsWith("Il recupero lo calcolo su di te (30 anni, più di cinque allenamenti a settimana):"
                + " recuperi un po' più in fretta della media.");
        assertThat(explanation(ConditionToday.none())).as("senza profilo, chiede di completarlo")
                .endsWith("aggiungi età e stile di vita nel profilo, e lo calcolo su di te.");
    }

    @Test
    @DisplayName("con tutto in ordine dice che non pesa niente, e niente «Non ho»")
    void nothingTaken() {
        assertThat(explanation(ConditionToday.none())).startsWith("Oggi non pesa niente in più. Quanto sei pronto");
    }

    @Test
    @DisplayName("quando il corpo toglie più dell'allenamento, la frase sotto l'anello lo dice")
    void theNoteNamesTheBody() {
        String page = hero(new ConditionToday(List.of(Reason.SLEEP_UNDER_5, Reason.FATIGUE_5, Reason.STEPS_SPIKE),
                Set.of()));

        assertThat(textOf(page, "(?s)<p class=\"muted readiness-note[^\"]*\">(.*?)</p>"))
                .startsWith("Oggi il corpo è un po' sotto");
    }

    /**
     * Luca, 17/11: «Carta deve SEMPRE avere riga chiedi» e il messaggio alternativo «abbastanza elaborato». Quando il
     * commento del coach non c'e' (la lettura trattenuta), la carta Oggi non e' una frase sola: nota, consiglio tecnico,
     * la riga per chiedere; e con un dolore aperto, la salute.
     */
    @Test
    @DisplayName("senza il commento del coach la carta ha la nota, il consiglio tecnico e la riga per chiedere")
    void theFallbackIsElaborateAndKeepsTheAskRow() {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("fallbackPains", "polpaccio sinistro");
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(page).as("la riga per chiedere c'e' sempre").contains("box-chat-ask").contains("name=\"ask\"");
        String note = textOf(page, "(?s)<p class=\"muted readiness-note[^\"]*\">(.*?)</p>");
        assertThat(note).contains("Consiglio").contains("polpaccio sinistro").contains("dolore aperto");
    }

    /**
     * Davide, 17/11, v1.13.50: «Il commento è sparito». La lettura era da riscrivere ma non c'era niente di salvato:
     * la carta mostrava solo «Myono sta guardando» e, a richiesta trattenuta, un riquadro vuoto. La frase di riserva sta
     * anche mentre si aspetta, e la riga per chiedere una volta sola.
     */
    @Test
    @DisplayName("con il commento in attesa e niente di salvato la frase di riserva c'è, e la riga per chiedere una sola")
    void theFallbackStaysWhileTheCommentIsPending() {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("boxPending", Set.of(app.myono.model.DashboardBox.LOAD));
        String page = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(page).contains("readiness-fallback");
        assertThat(textOf(page, "(?s)<p class=\"muted readiness-note readiness-fallback\">(.*?)</p>"))
                .contains("Consiglio");
        assertThat(page.split("class=\"box-chat-ask\"", -1).length - 1).as("una sola riga per chiedere").isEqualTo(1);
    }

    /**
     * Il Gratuito (22/11, lotto 6): la nota di Java è il suo commento, sempre, senza «Myono dice», e sotto una riga dice dove
     * sta quello scritto dal coach, con il collegamento a «I piani». Da Pro in su la riga non c'è.
     */
    @Test
    @DisplayName("Gratuito: sotto la nota di Java la frase del Pro e il collegamento, senza «Myono dice»; da Pro in su niente frase")
    void theFreeCardSaysWhereTheCoachIs() {
        Map<String, Object> model = new HashMap<>();
        model.put("summary", new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none()));
        model.put("energy", new app.myono.dto.DailyEnergy(232, false, 353));
        model.put("checkInForm", new DailyCheckInForm());
        model.put("planFeatures", app.myono.service.TestPlans.on(app.myono.model.PlanInForce.FREE).of(java.util.UUID.randomUUID()));
        String free = TemplatePages.view("fragments/readiness-hero :: hero", model);

        assertThat(free).contains("readiness-fallback").contains("class=\"muted plan-needed\"")
                .contains("I commenti del coach scritti su misura per te sono nel piano Pro.")
                .contains("href=\"/abbonamento\"").doesNotContain("Myono dice");

        model.put("planFeatures", app.myono.service.TestPlans.on(app.myono.model.PlanInForce.PRO).of(java.util.UUID.randomUUID()));
        assertThat(TemplatePages.view("fragments/readiness-hero :: hero", model)).doesNotContain("plan-needed");
    }
}
