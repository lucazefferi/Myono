package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanAnswers;
import app.myono.dto.RaceAnswer;
import app.myono.dto.RaceCourse;
import app.myono.dto.PlanCard;
import app.myono.service.PlanFromAnswers;
import app.myono.dto.PlanGymCard;
import app.myono.dto.WeekdayChoice;
import app.myono.model.EventKind;
import app.myono.model.RaceDistance;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.view.Cascade.Context;

/**
 * The pages of «Nuovo piano», rendered whole: «Perché ti alleni?», the ones of a race, «Cosa vuoi allenare?» (29/12) and «Che giorni puoi?» (28/12). They took the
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
    @DisplayName("«Quale gara?»: quelle in calendario sono un tocco, e l'ultima riga è un'altra gara")
    void whichRace() {
        var marked = new AthleteEventView(RACE, LocalDate.of(2027, 3, 28), EventKind.RACE, "Mezza di Firenze", null, SportType.RUNNING, 90, null, false);
        Map<String, Object> model = shell(PlanAnswers.none(ATHLETE).forTheDate(PlanReason.RACE, RACE, null), "/piani/nuovo");
        model.put("races", List.of(marked));
        String page = page("training/plan-race", model);
        assertThat(all("<button class=\"race-pick\" type=\"submit\" name=\"segnata\" value=\"([^\"]+)\"", page))
                .containsExactly(RACE.toString(), "nuova");
        assertThat(page).contains("Mezza di Firenze").contains(">28 MAR 2027<").contains("Un&#39;altra gara").doesNotContain("onboarding-go");
        assertThat(all("(aria-current=\"true\")", page)).as("quella di prima è segnata").hasSize(1);
    }

    private static Map<String, Object> kind(RaceAnswer race, SportType otherSport) {
        Map<String, Object> model = shell(PlanAnswers.none(ATHLETE).towards(race), "/piani/nuovo");
        model.put("race", race);
        model.put("raceSports", List.of(SportType.RUNNING, SportType.TRAIL, SportType.HYROX, SportType.OCR, SportType.CROSSFIT));
        model.put("otherSport", otherSport);
        model.put("distances", RaceDistance.values());
        model.put("version", "b2");
        return model;
    }

    /** Davide, 29/12: <i>«una sola schermata per disciplina ed eventuali distanze + box per scrivere dettagli sulla gara»</i>. */
    @Test
    @DisplayName("«Che gara è?»: lo sport a tessere, le distanze della strada, i chilometri e il dislivello, e i dettagli scritti o dettati")
    void whatRaceItIs() {
        String page = page("training/plan-race-kind", kind(RaceAnswer.NONE.is(SportType.RUNNING, null, RaceDistance.HALF, null, null,
                "Tanti ponti"), null));
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"", page)).containsExactly("RUNNING", "TRAIL", "HYROX", "OCR", "CROSSFIT", "OTHER");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", page)).containsExactly("RUNNING");
        assertThat(all("(?s)name=\"distanza\" value=\"[A-Z0-9]+\"[^>]*>\\s*<span>([^<]+)</span>", page))
                .containsExactly("5 km", "10 km", "Mezza", "Maratona", "Altra");
        assertThat(all("name=\"distanza\" value=\"([A-Z0-9]+)\"[^>]*checked", page)).containsExactly("HALF");
        assertThat(page).containsPattern("name=\"km\" inputmode=\"decimal\"").contains("name=\"salita\"").contains("name=\"altro\"")
                .containsPattern("(?s)<textarea[^>]*name=\"dettagli\"[^>]*maxlength=\"300\"[^>]*>Tanti ponti</textarea>")
                .contains("data-dictate").contains(">Avanti<")
                .as("quello che uno sport non chiede è nascosto: un vincolo del browser fermerebbe l'invio in silenzio").doesNotContain("required")
                .as("quello che il browser aveva tenuto vale solo su questa versione, e non lo rimette da sé")
                .containsPattern("<form[^>]*autocomplete=\"off\"[^>]*data-steps-keep[^>]*data-steps-version=\"b2\"");

        String theirs = page("training/plan-race-kind", kind(RaceAnswer.NONE.is(SportType.OTHER, "Duathlon", null, new BigDecimal("30.5"),
                null, null), null));
        assertThat(theirs).containsPattern("name=\"altro\" value=\"Duathlon\"[^>]*maxlength=\"60\"").containsPattern("name=\"km\"[^>]*value=\"30,5\"");
        String lake = page("training/plan-race-kind", kind(RaceAnswer.NONE.is(SportType.SWIMMING, null, null, null, null, null),
                SportType.SWIMMING));
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", lake)).as("lo sport di una data del calendario c'è, anche se qui non si offre")
                .containsExactly("SWIMMING");
    }

    /** Davide, 29/12: <i>«una schermata per nome data e luogo»</i>. */
    @Test
    @DisplayName("«Quando e dove?»: il giorno, o fra quanti mesi per chi non lo sa; il nome e il luogo sono facoltativi")
    void whenAndWhereItIs() {
        Map<String, Object> model = whenAndWhere(null, "Gara trail");
        model.put("firstDay", LocalDate.of(2026, 12, 29));
        model.put("lastDay", LocalDate.of(2028, 12, 28));
        model.put("version", "d4");
        model.put("race", RaceAnswer.NONE);
        String page = page("training/plan-race-date", model);
        assertThat(all("(?s)name=\"fra\" value=\"[a-z0-9]+\"[^>]*>\\s*<span>([^<]+)</span>", page))
                .containsExactly("So il giorno", "Fra 2 mesi", "Fra 3 mesi", "Fra 6 mesi");
        assertThat(all("name=\"fra\" value=\"\\d\"[^>]*data-day=\"([^\"]+)\"", page)).as("il giorno che la carta dice")
                .containsExactly("2027-02-28", "2027-04-04", "2027-07-04");
        assertThat(all("name=\"fra\" value=\"([a-z0-9]+)\"[^>]*checked", page)).as("si parte dal giorno").containsExactly("giorno");
        assertThat(page).containsPattern("<input type=\"date\" name=\"giorno\"[^>]*min=\"2026-12-29\"[^>]*max=\"2028-12-28\"")
                .containsPattern("name=\"nome\"[^>]*maxlength=\"120\"").containsPattern("name=\"luogo\"[^>]*maxlength=\"120\"").contains(">Avanti<")
                .doesNotContain("required")
                .containsPattern("<form[^>]*autocomplete=\"off\"[^>]*data-steps-keep[^>]*data-steps-version=\"d4\"");

        model.put("race", RaceAnswer.NONE.at("Corsa dei tre laghi", "Mantova", null, LocalDate.of(2027, 4, 11)));
        model.put("planError", "plan.race.error.day");
        assertThat(page("training/plan-race-date", model)).contains("value=\"Corsa dei tre laghi\"").contains("value=\"Mantova\"")
                .contains("value=\"2027-04-11\"").containsPattern("name=\"fra\" value=\"giorno\"[^>]*checked")
                .contains("Scegli il giorno della gara: da domani, entro due anni.");
        model.put("race", RaceAnswer.NONE.at(null, null, 3, null));
        assertThat(all("name=\"fra\" value=\"([a-z0-9]+)\"[^>]*checked", page("training/plan-race-date", model))).containsExactly("3");
    }

    /**
     * Davide, 29/12, of the first version of the page: <i>«più bella, con dei box, non così tutto testo»</i>. The box at the top is
     * the race's card, the one of the Home and not a copy: <i>«la card gara di adesso va già bene, perché devi modificarla?»</i>.
     */
    @Test
    @DisplayName("«Quando e dove?»: in cima la carta della gara, la stessa della Home, senza niente da aprire; e un riquadro per ogni cosa chiesta")
    void theRaceIsShownWhileItIsWritten() {
        String page = page("training/plan-race-date", whenAndWhere(null, "Gara trail"));
        assertThat(page).containsPattern("class=\"plan-next race-preview\" aria-hidden=\"true\"[^>]*data-race-preview[^>]*data-today=\"2026-12-29\"")
                .containsPattern("data-ahead=\"fra %N% giorni\"").contains("class=\"card next-planned week-plan race-card\"")
                .as("niente giorno, niente nome: i posti ci sono, chiusi").contains("<b>?</b><span></span>")
                .containsPattern("class=\"next-planned-when\" hidden").containsPattern("class=\"race-card-name\" hidden[^>]*>Gara trail<")
                .containsPattern("class=\"race-card-place\" hidden").contains("21,5 km").contains("900 m di salita")
                .as("non si apre e non si modifica: è quella che si sta scrivendo").doesNotContain("<details").doesNotContain("/events?edit=")
                .contains("/js/race-date.js");
        assertThat(all("class=\"race-box-name\">([^<]+)<", page)).containsExactly("Giorno", "Nome, facoltativo", "Luogo, facoltativo");

        String written = page("training/plan-race-date", whenAndWhere(LocalDate.of(2027, 4, 11), "Trail dei tre rifugi"));
        assertThat(written).contains("<b>11</b><span>APR</span>").contains("<span class=\"race-card-name\">Trail dei tre rifugi</span>")
                .contains("<span class=\"race-card-place\">Bobbio</span>");
    }

    private static Map<String, Object> whenAndWhere(LocalDate on, String title) {
        LocalDate today = LocalDate.of(2026, 12, 29);
        Map<String, Object> model = shell(PlanAnswers.none(ATHLETE).because(PlanReason.RACE), "/piani/nuovo/gara/tipo");
        model.put("race", RaceAnswer.NONE);
        model.put("version", "d4");
        model.put("today", today);
        model.put("firstDay", today.plusDays(1));
        model.put("lastDay", LocalDate.of(2028, 12, 28));
        model.put("months", new TreeMap<>(Map.of(2, LocalDate.of(2027, 2, 28), 3, LocalDate.of(2027, 4, 4), 6, LocalDate.of(2027, 7, 4))));
        model.put("monthNames", "GEN FEB MAR APR MAG GIU LUG AGO SET OTT NOV DIC");
        model.put("unnamed", "Gara trail");
        model.put("raceCard", new AthleteEventView(null, on, EventKind.RACE, title, null, SportType.TRAIL,
                on == null ? 0 : ChronoUnit.DAYS.between(today, on), null, false,
                new RaceCourse(new BigDecimal("21.5"), 900, on == null ? null : "Bobbio")));
        return model;
    }

    /** What a sport does not need is not on its screen: only the sheet hides it, and each case is one line there. */
    @Test
    @DisplayName("ogni sport mostra solo le sue domande: le distanze per la corsa, i chilometri dove servono, il dislivello per il trail")
    void whatIsAskedOnlyWhenItApplies() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).containsPattern("\\.race-asked[^{}]*\\{[^}]*display:\\s*none")
                .containsPattern("name=\"sport\"\\]\\[value=\"RUNNING\"\\]:checked\\) \\.is-distance \\{[^}]*display: grid")
                .containsPattern("name=\"sport\"\\]\\[value=\"OTHER\"\\]:checked\\) \\.is-name,")
                .containsPattern("name=\"distanza\"\\]\\[value=\"OTHER\"\\]:checked\\) \\.is-km,")
                .containsPattern("name=\"sport\"\\]\\[value=\"TRAIL\"\\]:checked\\) \\.is-climb \\{[^}]*display: block");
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
        assertThat(page).as("gli sport si scelgono sulla pagina prima").contains("<p class=\"day-with\">Corsa · Palestra</p>")
                .doesNotContain("name=\"sport\"").contains(">Scrivi il mio piano<")
                .as("senza schede sue niente da scegliere: le scrive Myono").doesNotContain("mie-schede").doesNotContain("data-cards-line");
        assertThat(page).as("l'attesa compare al tocco, con le parole del piano").containsPattern("data-waiting=\"plan-days-wait\"")
                .containsPattern("(?s)<div id=\"plan-days-wait\" hidden>.*?Myono sta preparando il tuo piano");

        String chosen = page("training/plan-days", days(fit().on(List.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY), null, null, null), BOTH,
                List.of()));
        assertThat(all("name=\"giorni\" value=\"([A-Z]+)\"[^>]*checked", chosen)).containsExactly("MONDAY", "THURSDAY");
        assertThat(all("<span data-days=\"\\d\">([^<]+)</span>", chosen)).containsExactly("Due giorni a settimana");
    }

    private static Map<String, Object> sports(List<SportType> ticked, String written, List<SportType> choices, SportType ofTheRace) {
        Map<String, Object> model = shell(fit(), "/piani/nuovo");
        model.put("sportChoices", choices);
        model.put("ticked", ticked);
        model.put("written", written);
        model.put("ofTheRace", ofTheRace);
        model.put("canWriteSport", choices.equals(SportType.declarable()));
        model.put("version", "c3");
        return model;
    }

    /** Davide, 29/12: <i>«negli obiettivi dici che sport fai, nel piano dici per quali sport è quel piano»</i>. */
    @Test
    @DisplayName("«Cosa vuoi allenare?»: le nostre discipline a tessere, spuntate quelle del profilo, e «Altro» con il suo nome")
    void theSportsOfThisPlan() {
        String page = page("training/plan-sports", sports(List.of(SportType.RUNNING, SportType.TRAIL), null, SportType.declarable(), null));
        assertThat(page).contains("Cosa vuoi allenare?").contains("Vale per questo piano.").contains(">Avanti<");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"", page)).hasSize(SportType.declarable().size() + 1).endsWith("OTHER");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", page)).containsExactly("RUNNING", "TRAIL");
        assertThat(page).doesNotContain("disabled").doesNotContain("required")
                .as("le risposte tenute dal browser valgono solo su queste, e non le rimette da sé")
                .containsPattern("<form[^>]*autocomplete=\"off\"[^>]*data-steps-keep[^>]*data-steps-version=\"c3\"");

        String theirs = page("training/plan-sports", sports(List.of(SportType.OTHER), "Calcio", SportType.declarable(), null));
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", theirs)).containsExactly("OTHER");
        assertThat(theirs).containsPattern("name=\"altro\" value=\"Calcio\"[^>]*maxlength=\"60\"");
    }

    @Test
    @DisplayName("verso una gara che si corre: le corse e la palestra, e quella della gara è spuntata e ferma")
    void theSportOfTheRaceStays() {
        String page = page("training/plan-sports", sports(List.of(SportType.TRAIL, SportType.STRENGTH), null,
                List.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH), SportType.TRAIL));
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"", page)).containsExactly("RUNNING", "TRAIL", "STRENGTH");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*disabled", page)).containsExactly("TRAIL");
        assertThat(all("name=\"sport\" value=\"([A-Z]+)\"[^>]*checked", page)).containsExactly("TRAIL", "STRENGTH");
        assertThat(page).contains("Lo sport della gara c&#39;è già.").doesNotContain("name=\"altro\"");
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
                .containsPattern("(?s)data-cards-line>.*?Usa le mie schede.*?data-cards-said[^>]*>1 scelta<");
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
        Map<String, Object> cards = sports(List.of(SportType.STRENGTH), null, SportType.declarable(), null);
        cards.put("successKey", "saved.plan.toAPlan");
        assertThat(TemplatePages.element(page("training/plan-sports", cards), "class=\"alert alert-notice\"")).contains("role=\"status\"")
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
            assertThat(tall(style, "form", "p.day-with", "button.day-change")).as("«Usa le mie schede»").isGreaterThanOrEqualTo(44);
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
