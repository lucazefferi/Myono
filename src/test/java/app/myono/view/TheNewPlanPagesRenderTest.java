package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanCard;
import app.myono.service.PlanFromAnswers;
import app.myono.dto.PlanGymCard;
import app.myono.dto.WeekdayChoice;
import app.myono.model.EventKind;
import app.myono.model.PlanRace;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.view.Cascade.Context;

/**
 * The pages of «Nuovo piano», rendered whole: «Perché ti alleni?», «Quale gara?» and «Che giorni puoi?» (28/12). They took the
 * place of a form of up to sixteen steps, where testers got lost (<i>«troppo macchinoso»</i>).
 */
class TheNewPlanPagesRenderTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID RACE = UUID.randomUUID();

    private static Map<String, Object> shell(PlanAnswers answers, String back) {
        Map<String, Object> model = new HashMap<>();
        model.put("answers", answers);
        model.put("backTo", back);
        model.put("backExact", true);
        model.put("stepNumber", 1);
        model.put("stepCount", 2);
        return model;
    }

    private static String page(String view, Map<String, Object> model) {
        String page = TemplatePages.main(view, model);
        assertThat(page).as(view).doesNotContain("??").endsWith("</main>");
        return page;
    }

    private static PlanAnswers fit() {
        return PlanAnswers.none(ATHLETE).because(PlanReason.FIT);
    }

    private static List<String> all(String pattern, String page) {
        return Pattern.compile(pattern).matcher(page).results().map((MatchResult found) -> found.group(1)).toList();
    }

    @Test
    @DisplayName("«Perché ti alleni?»: quattro risposte, un tocco è la risposta, e quella di prima è segnata")
    void theReason() {
        Map<String, Object> model = shell(PlanAnswers.none(ATHLETE).because(PlanReason.STRONGER), "/piani");
        model.put("reasons", PlanReason.ASKED);
        String page = page("training/plan-why", model);
        assertThat(all("name=\"perche\" value=\"([A-Z]+)\"", page)).containsExactly("FIT", "LEANER", "STRONGER", "RACE");
        assertThat(all("(?s)<button class=\"why-tile\"[^>]*>([^<]+)</button>", page))
                .containsExactly("Stare in forma", "Dimagrire", "Diventare più forte", "Preparare una gara");
        assertThat(page).containsPattern("<button class=\"why-tile\"[^>]*data-why=\"stronger\"[^>]*aria-current=\"true\"");
        assertThat(all("(aria-current=\"true\")", page)).as("una sola").hasSize(1);
        assertThat(page).as("un tocco va avanti: niente «Avanti» in fondo").doesNotContain("onboarding-go")
                .containsPattern("<a class=\"onboarding-top-back\"[^>]*href=\"/piani\"");
        assertThat(all("<li( class=\"[^\"]*\")?></li>", page)).as("a che punto è").hasSize(2);

        model.put("planError", "plan.feature.racePlans");
        assertThat(page("training/plan-why", model)).as("un piano verso una gara chiede il Pro, con la sua riga")
                .contains("plan-needed").doesNotContain("alert-error");
    }

    @Test
    @DisplayName("«Quale gara?»: quelle in calendario sono un tocco; una nuova è la distanza e fra quanto, o il suo giorno")
    void theRace() {
        var marked = new AthleteEventView(RACE, LocalDate.of(2027, 3, 28), EventKind.RACE, "Mezza di Firenze", null, SportType.RUNNING, 90,
                null, null, null, false);
        Map<String, Object> model = shell(PlanAnswers.none(ATHLETE).towards(PlanRace.HALF, null, 3, null), "/piani/nuovo");
        model.put("races", List.of(marked));
        model.put("raceChoices", PlanRace.values());
        model.put("months", PlanAnswers.MONTHS);
        model.put("firstDay", LocalDate.of(2026, 12, 29));
        model.put("lastDay", LocalDate.of(2028, 12, 28));
        model.put("version", "b2");
        String page = page("training/plan-race", model);

        String known = TemplatePages.element(page, "<form class=\"race-marked\"");
        assertThat(known).containsPattern("<button class=\"race-pick\" type=\"submit\" name=\"segnata\" value=\"" + RACE + "\"")
                .contains("Mezza di Firenze").contains(">28 MAR 2027<");
        String fresh = page.substring(page.indexOf(known) + known.length());
        assertThat(all("(?s)name=\"gara\" value=\"[A-Z0-9]+\"[^>]*>\\s*<span>([^<]+)</span>", fresh))
                .containsExactly("5 km", "10 km", "Mezza", "Maratona", "Hyrox", "Un&#39;altra");
        assertThat(fresh).containsPattern("name=\"gara\" value=\"HALF\"[^>]*checked").containsPattern("name=\"fra\" value=\"3\"[^>]*checked")
                .containsPattern("<input type=\"date\" name=\"giorno\"[^>]*min=\"2026-12-29\"[^>]*max=\"2028-12-28\"")
                .contains("maxlength=\"120\"").contains(">Avanti<")
                .as("il nome e il giorno si vedono solo quando servono: un vincolo del browser fermerebbe l'invio in silenzio")
                .doesNotContain("required");
        assertThat(fresh).as("quello che il browser aveva tenuto vale solo su questa versione, e non lo rimette da sé")
                .containsPattern("<form[^>]*data-steps-keep[^>]*data-steps-version=\"b2\"")
                .containsPattern("<form[^>]*autocomplete=\"off\"[^>]*data-steps-keep");

        model.put("races", List.of());
        model.put("answers", PlanAnswers.none(ATHLETE).towards(PlanRace.OTHER, "Corsa dei tre laghi", null, LocalDate.of(2027, 4, 11)));
        model.put("planError", "plan.race.error.day");
        String again = page("training/plan-race", model);
        assertThat(again).doesNotContain("race-marked").contains("value=\"Corsa dei tre laghi\"").contains("value=\"2027-04-11\"")
                .containsPattern("name=\"fra\" value=\"giorno\"[^>]*checked")
                .contains("Scegli il giorno della gara: da domani, entro due anni.");

        model.put("answers", PlanAnswers.none(ATHLETE).towards(PlanRace.OTHER, "Corsa dei tre laghi", 3, null));
        assertThat(page("training/plan-race", model)).as("il giorno rifiutato non è nelle risposte, ma la sua casella resta aperta")
                .containsPattern("name=\"fra\" value=\"giorno\"[^>]*checked").doesNotContainPattern("name=\"fra\" value=\"3\"[^>]*checked");
    }

    /** The name of a race of theirs and its day are drawn only when they are asked for, by the sheet alone. */
    @Test
    @DisplayName("il nome si chiede solo con «Un'altra», il giorno solo con «So già il giorno»")
    void whatIsAskedOnlyWhenItApplies() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).containsPattern("\\.race-asked[^{}]*\\{[^}]*display:\\s*none")
                .containsPattern(":has\\([^)]*value=\"OTHER\"\\]:checked\\)[^{}]*\\.is-name[^{}]*\\{")
                .containsPattern(":has\\([^)]*value=\"giorno\"\\]:checked\\)[^{}]*\\.is-day[^{}]*\\{");
    }

    private static List<String> keysOf(PlanFromAnswers.Trained trained) {
        return trained.sports().stream().map(sport -> "sport." + sport.name().toLowerCase(Locale.ROOT)).toList();
    }

    private static Map<String, Object> days(PlanAnswers answers, PlanFromAnswers.Trained trained, List<PlanGymCard> cards) {
        Map<String, Object> model = shell(answers, "/piani/nuovo");
        model.put("chosenDays", answers.trainable().stream().map(DayOfWeek::name).toList());
        model.put("weekdays", WeekdayChoice.week(Locale.ITALIAN));
        model.put("trained", trained);
        model.put("trainedKeys", keysOf(trained));
        model.put("profile", trained);
        model.put("profileKeys", keysOf(trained));
        model.put("ownBlock", false);
        model.put("sportChoices", SportType.declarable());
        model.put("canWriteSport", true);
        model.put("version", "a1");
        model.put("gymCards", cards);
        return model;
    }

    private static final PlanFromAnswers.Trained BOTH = new PlanFromAnswers.Trained(List.of(SportType.RUNNING, SportType.STRENGTH), null);

    @Test
    @DisplayName("«Che giorni puoi?»: sette tasti, nessuno acceso al posto suo, la frase del conto, e gli sport in una riga")
    void theDays() {
        String page = page("training/plan-days", days(fit(), BOTH, List.of()));
        assertThat(all("name=\"giorni\" value=\"([A-Z]+)\"", page))
                .containsExactlyElementsOf(Arrays.stream(DayOfWeek.values()).map(DayOfWeek::name).toList());
        assertThat(all("(?s)<label class=\"day-key\">.*?<span aria-hidden=\"true\">(.)</span>", page))
                .containsExactly("L", "M", "M", "G", "V", "S", "D");
        assertThat(all("<span class=\"sr-only\">([^<]+)</span>", page)).as("chi non vede la lettera sente il giorno")
                .contains("lunedì", "domenica");
        assertThat(page).as("Luca, 25/11: nessun giorno spuntato da un altro")
                .doesNotContainPattern("name=\"giorni\" value=\"[A-Z]+\"[^>]*checked");
        String said = TemplatePages.element(page, "<p class=\"day-said\"");
        assertThat(all("<span data-days=\"\\d\">([^<]+)</span>", said)).as("una frase sola in vista").containsExactly("Tocca i giorni");
        assertThat(all("data-days=\"\\d\" hidden=\"hidden\">([^<]+)<", said)).contains("Un giorno a settimana", "Quattro giorni a settimana");
        assertThat(page).containsPattern("(?s)data-sports-said[^>]*>Corsa · Palestra</span>\\s*<button class=\"day-change\"[^>]*"
                + "data-sheet-open=\"cosa-alleni\"[^>]*>Cambia</button>").contains(">Scrivi il mio piano<")
                .as("senza schede sue niente da scegliere: le scrive Myono").doesNotContain("mie-schede").doesNotContain("data-cards-line");
        assertThat(page).as("l'attesa compare al tocco, con le parole del piano").containsPattern("data-waiting=\"plan-days-wait\"")
                .containsPattern("(?s)<div id=\"plan-days-wait\" hidden>.*?Myono sta preparando il tuo piano");

        String chosen = page("training/plan-days", days(fit().on(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), null, null, null), BOTH,
                List.of()));
        assertThat(all("name=\"giorni\" value=\"([A-Z]+)\"[^>]*checked", chosen)).containsExactly("MONDAY", "THURSDAY");
        assertThat(all("<span data-days=\"\\d\">([^<]+)</span>", chosen)).containsExactly("Due giorni a settimana");
    }

    @Test
    @DisplayName("il foglio «Cosa alleni?» sta dentro al modulo: le nostre discipline a tessere, e «Altro» con il suo nome")
    void theSportsOfThisPlan() {
        String page = page("training/plan-days", days(fit(), new PlanFromAnswers.Trained(List.of(), "Calcio"), List.of()));
        String sheet = TemplatePages.element(page, "id=\"cosa-alleni\"");
        assertThat(page.indexOf("id=\"cosa-alleni\"")).isGreaterThan(page.indexOf("id=\"plan-days\"")).isLessThan(page.indexOf("</form>"));
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"", sheet)).hasSize(SportType.declarable().size() + 1).endsWith("OTHER");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", sheet)).containsExactly("OTHER");
        assertThat(sheet).containsPattern("name=\"altro\" value=\"Calcio\"[^>]*maxlength=\"60\"").doesNotContain("required");
        assertThat(page).containsPattern("data-sports-said[^>]*>Calcio<");

        Map<String, Object> marathon = days(fit(), new PlanFromAnswers.Trained(List.of(SportType.RUNNING), null), List.of());
        marathon.put("ownBlock", true);
        assertThat(page("training/plan-days", marathon)).as("il blocco di una maratona ha i suoi sport: niente da cambiare")
                .doesNotContain("cosa-alleni").contains(">Corsa<");

        Map<String, Object> tenKm = days(fit(), BOTH, List.of());
        tenKm.put("sportChoices", List.of(SportType.RUNNING, SportType.STRENGTH));
        tenKm.put("canWriteSport", false);
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"", page("training/plan-days", tenKm)))
                .as("verso 10 km la settimana ha la corsa e la palestra: gli altri si spuntavano per niente").containsExactly("RUNNING", "STRENGTH");
    }

    /** With nothing ticked in «Cosa alleni?» the plan has the sports of the profile: the page says those, not the ones just taken off. */
    @Test
    @DisplayName("tolte tutte le spunte valgono gli sport del profilo, e le sue schede solo se fra quelli c'è la palestra")
    void theSportsOfTheProfile() {
        PlanFromAnswers.Trained runs = new PlanFromAnswers.Trained(List.of(SportType.RUNNING), null);
        List<PlanGymCard> cards = List.of(card("Gambe", PlanGymCard.Origin.IMPORTED, 0));
        Map<String, Object> chosen = days(fit(), runs, cards);
        chosen.put("profile", BOTH);
        chosen.put("profileKeys", keysOf(BOTH));
        assertThat(page("training/plan-days", chosen)).containsPattern("data-mine=\"Corsa · Palestra\"[^>]*>Corsa<")
                .containsPattern("<p class=\"day-with\" data-cards-line[^>]*data-lifts");
        assertThat(page("training/plan-days", days(fit(), runs, cards))).containsPattern("data-cards-line[^>]*hidden")
                .doesNotContain("data-lifts");
    }

    private static PlanGymCard card(String name, PlanGymCard.Origin origin, int unread) {
        return new PlanGymCard(UUID.randomUUID(), name, "Gambe · Forza", "2 esercizi", unread, origin,
                origin == PlanGymCard.Origin.IMPORTED ? null : "12 dic 2026", List.of(new PlanGymCard.Line("Squat con bilanciere", 4, "6-8"),
                        new PlanGymCard.Line("Plank", 3, null)), null);
    }

    /**
     * Davide, 28/12: <i>«Quando ho tante schede già caricate è un casino capire cosa c'è dentro, e non capisco le mie, quelle di
     * Myono o altro. Devo poterle aprire e vedere cosa c'è dentro, devo vedere data di creazione e chi le ha create»</i>.
     */
    @Test
    @DisplayName("«Usa le mie schede»: per chi le ha create, con la data, e ognuna si apre sui suoi esercizi")
    void theCardsSayWhoMadeThemAndOpen() {
        PlanGymCard legs = card("Gambe", PlanGymCard.Origin.MINE, 3);
        List<PlanGymCard> cards = List.of(legs, card("Spinta", PlanGymCard.Origin.APP, 0), card("Tirata", PlanGymCard.Origin.APP, 0),
                card("Vecchia", PlanGymCard.Origin.IMPORTED, 0));
        PlanAnswers answers = fit().on(List.of(DayOfWeek.MONDAY), null, null, List.of(legs.id()));
        String page = page("training/plan-days", days(answers, BOTH, cards));
        String list = TemplatePages.element(page, "<ul class=\"record-list plan-gym-list\"");
        assertThat(list).as("un gruppo per chi l'ha scritta, una volta sola")
                .containsPattern("(?s)plan-gym-group\">Create da te<.*>Gambe<.*plan-gym-group\">Create da Myono<.*>Spinta<.*>Tirata<"
                        + ".*plan-gym-group\">Importate da una foto<.*>Vecchia<")
                .containsOnlyOnce(">Create da Myono<")
                .contains(">Creata da te · 12 dic 2026<").contains(">Creata da Myono · 12 dic 2026<").contains(">Importata<")
                .as("e si apre sui suoi esercizi")
                .containsPattern("(?s)<details class=\"plan-gym-look\">.*?<summary>.*?2 esercizi.*?</summary>.*?"
                        + "Squat con bilanciere</span>\\s*<span class=\"plan-gym-sets\">4 × 6-8<.*?Plank</span>\\s*"
                        + "<span class=\"plan-gym-sets\">3 serie<");
        assertThat(all("name=\"scheda\" value=\"([^\"]+)\"", list)).as("una spunta per scheda, fuori dalla parte che si apre").hasSize(4);
        assertThat(all("name=\"scheda\" value=\"([^\"]+)\"[^>]*checked", list)).containsExactly(legs.id().toString());
        assertThat(list).doesNotContainPattern("(?s)<details class=\"plan-gym-look\">(?:(?!</details>).)*<input");
        assertThat(page).contains("Gambe · 3 esercizi non ancora letti: per ora li considero pesanti.")
                .containsPattern("(?s)data-cards-line data-lifts=\"true\">.*?Usa le mie schede.*?data-cards-said[^>]*>1 scelta<");

        String runs = page("training/plan-days", days(fit(), new PlanFromAnswers.Trained(List.of(SportType.RUNNING), null), cards));
        assertThat(runs).as("un piano senza palestra non le chiede").containsPattern("class=\"day-with\" data-cards-line hidden=\"hidden\"");
    }

    @Test
    @DisplayName("un secondo piano verso una gara: la domanda sta nel modulo dei giorni, e i suoi due bottoni lo rimandano intero")
    void theConflictAsks() {
        Map<String, Object> model = days(fit().on(List.of(DayOfWeek.MONDAY), null, null, null), BOTH, List.of());
        model.put("conflict", new PlanCard(UUID.randomUUID(), "Maratona di Roma", List.of("race"), null, null, "28 set 2026",
                "21 mar 2027", true, true, false, false, 1, 25, List.of()));
        String page = page("training/plan-days", model);
        assertThat(page.indexOf("id=\"conflitto\"")).isPositive().isLessThan(page.indexOf("</form>"));
        assertThat(page).contains("«Maratona di Roma» ha già le sue settimane fino al 21 mar 2027")
                .contains("name=\"conflitto\" value=\"unisci\"").contains("name=\"conflitto\" value=\"sostituisci\"");
        assertThat(page("training/plan-days", days(fit(), BOTH, List.of()))).doesNotContain("id=\"conflitto\"");
    }

    @Test
    @DisplayName("il rifiuto del tetto dei piani aperti dice il numero, non «{0}»; dalla creazione guidata la frase dice perché è qui")
    void whatThePageHasToSay() {
        Map<String, Object> model = days(fit(), BOTH, List.of());
        model.put("planError", "trainingPlan.error.tooMany");
        model.put("planErrorArg", 6);
        assertThat(page("training/plan-days", model)).contains("Hai già 6 piani aperti").doesNotContain("{0}")
                .as("le risposte tenute dal browser valgono solo su queste (steps.js)")
                .containsPattern("<form id=\"plan-days\"[^>]*data-steps-version=\"a1\"")
                .as("e il browser non rimette le spunte di prima").containsPattern("<form id=\"plan-days\"[^>]*autocomplete=\"off\"");
        Map<String, Object> cards = days(fit(), BOTH, List.of());
        cards.put("successKey", "saved.plan.toAPlan");
        assertThat(TemplatePages.element(page("training/plan-days", cards), "class=\"alert alert-notice\"")).contains("role=\"status\"")
                .contains("Scheda creata. Per metterla in calendario serve un piano");
    }

    /** Asked in a gym, with a thumb: every answer is at least as tall as a finger, on the smallest phone. */
    @Test
    @DisplayName("ogni risposta si prende con un dito, nei due stili")
    void everyAnswerTakesAFinger() throws IOException {
        for (String style : List.of("html[data-style=bento]", "html[data-style=galassia]")) {
            assertThat(tall(style, "form.why-tiles", "button.why-tile")).as("un motivo").isGreaterThanOrEqualTo(104);
            assertThat(tall(style, "form.race-marked", "button.race-pick")).as("una gara segnata").isGreaterThanOrEqualTo(48);
            assertThat(tall(style, "form", "fieldset.day-keys", "label.day-key")).as("un giorno").isGreaterThanOrEqualTo(56);
            assertThat(tall(style, "form", "p.day-with", "button.day-change")).as("«Cambia»").isGreaterThanOrEqualTo(44);
        }
    }

    /** Seven keys in a row on the 360 wide phone: 43.4 points each, until the row took the 4 of its gap on both sides. */
    @Test
    @DisplayName("sette giorni in fila a 360: ogni tasto è largo almeno 44")
    void sevenKeysInARowTakeAFinger() throws IOException {
        var keys = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "div.onboarding", "div.step-body", "form", "fieldset.day-keys");
        int gap = Cascade.px(Cascade.app().winner(keys, "gap", Context.PHONE));
        String margin = Cascade.app().winner(keys, "margin", Context.PHONE).value();
        int out = -Integer.parseInt(margin.replaceAll("^0 (-?\\d+)px$", "$1"));
        assertThat((360 - 2 * 16 + 2 * out - 6 * gap) / 7.0).isGreaterThanOrEqualTo(44);
    }

    private static int tall(String style, String... inside) throws IOException {
        List<String> chain = new java.util.ArrayList<>(List.of(style, "body", "main.app-shell", "div.onboarding", "div.step-body"));
        chain.addAll(List.of(inside));
        return Cascade.px(Cascade.app().winner(Cascade.chain(chain.toArray(String[]::new)), "min-height", Context.PHONE));
    }
}
