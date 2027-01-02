package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteEventView;
import app.myono.dto.GymCard;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.PlanCard;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWeek;
import app.myono.dto.ProposedWeek;
import app.myono.dto.ScannedSchedule;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;
import app.myono.service.GymMethod;
import app.myono.service.PlanBookService;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;
import app.myono.service.RunMethod;

/**
 * «Il tuo piano» (01/01): the plan before the yes, every week a row a day, the months, and why it is so. Until then it was the one
 * week it repeats (28/12), and the others were behind a fold (Davide: <i>«Non posso vedere le settimane successive»</i>, <i>«E non
 * vedo nemmeno le schede che ha fatto»</i>).
 */
class TheProposalIsTheWeekTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

    private static ScannedSchedule.ScannedExercise exercise(String name) {
        var set = new ScannedSchedule.ScannedSet("6", null, null, null);
        return new ScannedSchedule.ScannedExercise(name, List.of(set, set), null, null, null, false);
    }

    private static ProposedWeek.Session gym(String card, Integer minutes) {
        return new ProposedWeek.Session(SportType.STRENGTH, "sport-strength", null, card, null, minutes,
                card == null ? null : new GymCard(card, null, null, List.of(exercise("Squat con bilanciere"))), List.of(), null, false);
    }

    private static ProposedWeek.Session run() {
        var warm = PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WARMUP, 1, null, 900, null, null, null);
        var work = PlanBlocksForm.BlockRow.uniform(TrainingPlanBlock.Kind.WORK, 3, null, 480, "4:38/km", 60, null);
        return new ProposedWeek.Session(SportType.RUNNING, "running", "Soglia 3 × 8′", null, "9 km", null, null, List.of(warm, work),
                null, true);
    }

    private static ProposedWeek.Session football() {
        return new ProposedWeek.Session(SportType.OTHER, "letter-C", "Calcio", null, null, null, null, List.of(), "90′ · la tua seduta", false);
    }

    /** Monday to Sunday, with these sessions by the day's number; the others are of rest. */
    private static ProposedWeek week(Map<Integer, List<ProposedWeek.Session>> sessions) {
        List<ProposedWeek.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(new ProposedWeek.Day(MONDAY.plusDays(i), sessions.getOrDefault(i, List.of())));
        }
        return new ProposedWeek(days);
    }

    private static final ProposedWeek WEEK = week(Map.of(0, List.of(gym("Parte alta", 60)), 2, List.of(run()), 4, List.of(football())));

    private static PlanCard card(int weeks) {
        return new PlanCard(UUID.randomUUID(), "Corsa e palestra", List.of("improve_sport"), null, null, "28 dic 2026", "21 mar 2027",
                true, false, false, false, 1, weeks, List.of());
    }

    /** What the controller puts on the page. */
    private static Map<String, Object> model(PlanProposals.Proposal proposal) {
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal);
        model.put("planPage", app.myono.controller.PlanPagesForTests.of(proposal, null, null));
        model.put("planFor", "plan.page.for.STRONGER");
        model.put("understood", List.of());
        model.put("gymCardsToWrite", 0);
        model.put("changeLeft", false);
        model.put("daysUsed", 3);
        model.put("daysGiven", 3);
        model.put("canChange", true);
        model.put("sessionsAWeek", (short) 3);
        model.put("leftOut", List.of());
        model.put("fewerThanAsked", false);
        model.put("backTo", "/piani/nuovo/giorni");
        model.put("backExact", true);
        return model;
    }

    private static PlanProposals.Proposal proposal(int written, int dropped, PlanProposals.Beside beside, List<PlanWeek> weeks) {
        return new PlanProposals.Proposal(new PlanBookService.Outcome(UUID.randomUUID(), null, null, written, dropped, 0), card(12),
                WEEK, weeks, beside, RunMethod.POLARIZED);
    }

    private static List<PlanWeek> only(ProposedWeek week) {
        return List.of(new PlanWeek(1, 1, false, 200, week));
    }

    /** The proposal of a week alone, and its page. */
    private static String pageOf(ProposedWeek week) {
        return page(model(new PlanProposals.Proposal(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 3, 0, 0), card(1), week,
                only(week), null, null)));
    }

    /** What a row opens, from its template. */
    private static String opened(String page, int day) {
        return TemplatePages.element(page, "<template id=\"pp-" + MONDAY.plusDays(day) + "-0\"");
    }

    private static String page(Map<String, Object> model) {
        String page = TemplatePages.main("training/plan-proposal", model);
        assertThat(page).doesNotContain("??").endsWith("</main>");
        return page;
    }

    private static String page() {
        return page(model(proposal(36, 0, PlanProposals.Beside.NONE, only(WEEK))));
    }

    @Test
    @DisplayName("sette righe da lunedì a domenica: cosa si fa, quanto, e «Riposo»; un tocco apre la scheda o i blocchi")
    void aRowADay() {
        String page = page();
        String week = TemplatePages.element(page, "<ol class=\"pp-track\" data-pp-weeks");
        List<String> days = java.util.regex.Pattern.compile("<abbr title=\"([^\"]+)\">([^<]+)</abbr>").matcher(week).results()
                .map(found -> found.group(1) + "/" + found.group(2)).toList();
        assertThat(days).containsExactly("Lunedì/Lun", "Martedì/Mar", "Mercoledì/Mer", "Giovedì/Gio", "Venerdì/Ven", "Sabato/Sab",
                "Domenica/Dom");
        assertThat(week.split(">Riposo<", -1)).as("i giorni senza una seduta lo dicono").hasSize(5);
        assertThat(week).as("la palestra dice la sua scheda e quanto dura, e apre il carosello su di lei")
                .containsPattern("(?s)<button class=\"pp-row\"[^>]*data-pp-card=\"0\"(?:(?!</button>).)*tint-gym(?:(?!</button>).)*Parte alta"
                        + "(?:(?!</button>).)*pp-much\">60 min<")
                .as("una corsa il suo nome, i suoi chilometri e il suo colore")
                .containsPattern("(?s)data-pp-open=\"pp-2027-01-06-0\"(?:(?!</button>).)*Soglia 3 × 8′(?:(?!</button>).)*pp-much\">9 km<");
        assertThat(opened(page, 2)).contains("data-block-kind=\"WARMUP\"").contains("4:38/km");
        assertThat(opened(page, 4)).as("uno sport scritto a mano, con le sue parole").contains("<p class=\"typical-how\">90′ · la tua seduta</p>");
        assertThat(TemplatePages.element(page, "id=\"pp-schede\"")).as("«non vedo nemmeno le schede che ha fatto»")
                .contains("Squat con bilanciere").contains("data-gc-day>Lun</b>");
    }

    /** Davide, 01/01: <i>«è cruciale vedere le schede prima di approvarle [...] con l'anteprima della silhouette»</i>. */
    @Test
    @DisplayName("le schede stanno in vista fra la settimana e il sì: i muscoli, il nome, quanti esercizi, e si aprono")
    void theCardsAreInSight() {
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, only(WEEK)));
        model.put("cardMuscles", List.of(new app.myono.dto.MuscleMap(false, 0, List.of())));
        String page = page(model);
        String cards = TemplatePages.element(page, "<section class=\"pp-cards\"");
        assertThat(cards).contains(">Le tue schede</h2>")
                .containsPattern("(?s)<button class=\"pp-card\"[^>]*data-pp-card=\"0\"(?:(?!</button>).)*<image (?:(?!</button>).)*>Parte alta<"
                        + "(?:(?!</button>).)*1 esercizio<");
        assertThat(page.indexOf(cards)).isGreaterThan(page.indexOf("class=\"pp-weeks\"")).isLessThan(page.indexOf("class=\"plan-go\""));
        assertThat(TemplatePages.element(page(), "<section class=\"pp-cards\"")).as("senza una figura, l'icona").doesNotContain("<image ")
                .contains("<svg");
        assertThat(pageOf(week(Map.of(1, List.of(run()))))).as("senza palestra, nessuna tessera").doesNotContain("pp-cards");
    }

    /** A row with nothing in it is a tap that does nothing. */
    @Test
    @DisplayName("una seduta senza niente da aprire non si apre")
    void nothingToOpenNothingToTap() {
        var bare = new ProposedWeek.Session(SportType.STRENGTH, "sport-strength", null, null, null, null, null, List.of(), null, false);
        String page = pageOf(week(Map.of(1, List.of(bare))));
        assertThat(TemplatePages.element(page, "<ol class=\"pp-track\" data-pp-weeks")).contains("Palestra").doesNotContain("<button")
                .doesNotContain("<template");
        assertThat(page).as("senza schede, niente carosello").doesNotContain("id=\"pp-schede\"");
    }

    @Test
    @DisplayName("due sedute nello stesso giorno: il giorno si dice una volta, e le righe sono due")
    void twoSessionsOnADay() {
        String week = TemplatePages.element(pageOf(week(Map.of(1, List.of(run(), gym("Gambe", 45))))), "<ol class=\"pp-track\" data-pp-weeks");
        assertThat(week.split("<abbr title=\"Martedì\">", -1)).hasSize(2);
        assertThat(week.split("<button class=\"pp-row\"", -1)).hasSize(3);
    }

    @Test
    @DisplayName("«Perché questo piano»: fino a quale gara e che giorno è, e quanti dei suoi giorni usa")
    void whyItIsSo() {
        assertThat(why(page())).as("usa tutti i giorni dati: niente da dire").doesNotContain("Uso ").doesNotContain("Fino alla gara")
                .contains("Palestra una volta a settimana.");
        assertThat(TemplatePages.element(page(), "<button class=\"pp-why\"")).contains("Ti alleni per diventare più forte.")
                .contains("3 sedute a settimana.").contains("data-sheet-open=\"pp-perche\"");
        Map<String, Object> race = model(proposal(36, 0, PlanProposals.Beside.NONE, only(WEEK)));
        race.put("planRace", new AthleteEventView(UUID.randomUUID(), LocalDate.of(2027, 3, 28), EventKind.RACE, "Mezza maratona", null,
                SportType.RUNNING, 90, null, false));
        race.put("daysGiven", 5);
        assertThat(why(page(race))).as("per «fra 3 mesi» la domenica la sceglie Myono: la proposta la dice")
                .contains("Fino alla gara: Mezza maratona, domenica 28 marzo.")
                .contains("Uso 3 dei tuoi 5 giorni: gli altri sono per recuperare.");
        race.put("daysGiven", 4);
        assertThat(why(page(race))).as("one day left is one").contains("Uso 3 dei tuoi 4 giorni: l&#39;altro è per recuperare.");
        race.put("gymMethod", GymMethod.CONCURRENT);
        assertThat(why(page(race))).contains("Corsa: polarizzato 80/20").contains("Palestra: allenamento concorrente");
    }

    private static String why(String page) {
        return TemplatePages.element(page, "id=\"pp-perche\"");
    }

    /** Davide, 01/01: <i>«Le barre verdi sono le settimane di scarico»</i>, <i>«Deve esserci scritto così»</i>. */
    @Test
    @DisplayName("ogni settimana ha la sua barra e la sua pagina; quelle verdi sono le settimane di scarico, e c'è scritto")
    void everyWeekIsThere() {
        List<PlanWeek> weeks = List.of(new PlanWeek(1, 3, false, 200, WEEK), new PlanWeek(2, 3, false, 300, later(1)),
                new PlanWeek(3, 3, true, 150, later(2)));
        String page = page(model(proposal(36, 0, PlanProposals.Beside.NONE, weeks)));
        String section = TemplatePages.element(page, "<section class=\"pp-weeks\"");
        assertThat(section).contains("Settimana 1 di 3").contains("data-title=\"Settimana 3 di 3\" data-dates=\"18-24 gennaio\" data-lighter=\"true\"")
                .contains("aria-label=\"Settimana 3 di 3, scarico\"").contains(">Settimane di scarico</p>")
                .as("la politica di sicurezza rifiuta uno style: le altezze sono classi").contains("line-100").doesNotContain("style=");
        assertThat(section.split("class=\"pp-bar is-light\"", -1)).hasSize(2);
        // Davide, 01/01: «non è evidente che sia un carosello scorribile».
        assertThat(section).as("le frecce, e dalla prima non si torna indietro")
                .containsPattern("data-pp-week-step=\"-1\" disabled[^>]*aria-label=\"Settimana prima\"")
                .containsPattern("data-pp-week-step=\"1\"\\s+aria-label=\"Settimana dopo\"");
        assertThat(section).as("la freccia curva verso la settimana dopo").contains("class=\"pp-hop\"");
        assertThat(page()).as("una settimana sola non scorre").doesNotContain("data-pp-week-step").doesNotContain("class=\"pp-hop\"");
        assertThat(section.split("carichi più leggeri", -1)).as("solo la palestra della settimana di scarico").hasSize(2);
        assertThat(page()).as("senza una settimana di scarico non si nomina").doesNotContain("Settimane di scarico").doesNotContain("barre verdi");
    }

    /** Davide, 31/12: <i>«metti anche un collegamento a calendario mensile»</i>. */
    @Test
    @DisplayName("il mese: un giorno con una seduta si tocca e ha il suo colore, gli altri no")
    void theMonthsAreThere() {
        String months = TemplatePages.element(page(), "<section class=\"pp-months\"");
        assertThat(months).contains("data-title=\"Gennaio 2027\" data-weeks=\"Settimana 1\"")
                .containsPattern("class=\"pp-cell tint-gym\"\\s+data-pp-day=\"2027-01-04\"").contains("<span class=\"pp-cell\">5</span>");
        assertThat(months.split("data-pp-day=", -1)).hasSize(4);
    }

    /** The same sessions some weeks later. */
    private static ProposedWeek later(int weeks) {
        return new ProposedWeek(WEEK.days().stream().map(day -> new ProposedWeek.Day(day.on().plusWeeks(weeks), day.sessions())).toList());
    }

    /**
     * Luca, 30/11, on the proposal that said «Non posso mettere nessuna delle 24 sedute»: <i>«più che un vietare metterei un alert
     * [...] magari l'utente voleva creare due piani»</i>.
     */
    @Test
    @DisplayName("i giorni con altri allenamenti: «Mettile lo stesso» se le salta, l'avviso e «Saltale» se le mette accanto")
    void theDaysWithOtherWorkoutsAreAChoice() {
        String skipped = beside(0, 24, new PlanProposals.Beside(false, true, 0));
        assertThat(skipped).contains("Non posso mettere nessuna delle 24 sedute")
                .containsPattern("(?s)action=\"/piani/proposta/accanto\".*?name=\"si\" value=\"true\".*?>Mettile lo stesso<")
                .doesNotContain(">Saltale<");
        assertThat(TemplatePages.element(skipped, "<div class=\"alert alert-notice plan-proposal-dropped\""))
                .as("la frase e il suo comando nella stessa riga d'avviso, senza spiegazioni").contains(">Mettile lo stesso<")
                .doesNotContain("class=\"muted\"");
        assertThat(skipped.indexOf("plan-proposal-dropped")).as("prima del sì").isLessThan(skipped.indexOf("/piani/conferma"));

        String beside = beside(20, 0, new PlanProposals.Beside(true, true, 12));
        assertThat(beside).contains("12 sedute cadono in giorni in cui hai già altri allenamenti: le metto accanto")
                .containsPattern("(?s)action=\"/piani/proposta/accanto\".*?name=\"si\" value=\"false\".*?>Saltale<")
                .doesNotContain(">Mettile lo stesso<").doesNotContain("Non posso mettere");
        assertThat(beside(20, 0, new PlanProposals.Beside(true, true, 20))).as("saltandole tutte non resterebbe un piano (29/12)")
                .contains("20 sedute cadono in giorni").doesNotContain(">Saltale<");

        assertThat(beside(16, 2, new PlanProposals.Beside(true, true, 16)))
                .as("accanto, quelle che restano fuori cadono nei giorni di un test o di una gara, e la riga lo dice")
                .contains("2 sedute non le metto: cadono in giorni di test o di gara.").doesNotContain("Metto 16 sedute su");
        assertThat(beside(16, 5, new PlanProposals.Beside(false, true, 0))).as("al presente: niente è ancora nel calendario")
                .contains("Metto 16 sedute su 21: negli altri giorni hai già altri allenamenti.");
        assertThat(beside(0, 24, new PlanProposals.Beside(false, false, 0))).as("senza la scelta, niente bottone")
                .doesNotContain("Mettile lo stesso");
        assertThat(page()).as("se ci stanno tutte, niente da dire").doesNotContain("plan-proposal-dropped").doesNotContain("/accanto");
    }

    private static String beside(int written, int dropped, PlanProposals.Beside beside) {
        return page(model(proposal(written, dropped, beside, List.of())));
    }

    /** Luca, 30/11, on «mai due dure nello stesso giorno»: <i>«le chiede all'atleta»</i>. */
    @Test
    @DisplayName("due dure insieme: la proposta elenca i giorni, con «Non metterle»; saltate, li elenca con «Mettile lo stesso»")
    void theHardOnesTogetherAreAsked() {
        assertThat(beside(18, 0, new PlanProposals.Beside(true, true, 18, List.of("lun 30 nov", "mer 2 dic"), List.of())))
                .contains("In 2 giorni metto una seduta dura accanto a un&#39;altra dura:")
                .containsPattern("<li>lun 30 nov</li>\\s*<li>mer 2 dic</li>")
                .contains("Confermando le approvi.")
                .containsPattern("(?s)name=\"si\" value=\"senza-dure\".*?>Non metterle<");
        assertThat(beside(18, 0, new PlanProposals.Beside(true, false, 18, List.of("lun 30 nov"), List.of())))
                .as("una gara che confluisce nel blocco aperto non sceglie per lui: le righe sì, i bottoni no")
                .contains("In un giorno metto una seduta dura accanto a un&#39;altra dura:")
                .doesNotContain(">Non metterle<").doesNotContain(">Saltale<");
        assertThat(beside(16, 2, new PlanProposals.Beside(true, true, 16, List.of(), List.of("lun 30 nov", "mer 2 dic"))))
                .contains("2 sedute dure non le metto: in quei giorni hai già un allenamento duro.")
                .containsPattern("(?s)dure non le metto.*?name=\"si\" value=\"true\".*?>Mettile lo stesso<")
                .as("le due saltate sono quelle dure: nessuna per un test o una gara")
                .doesNotContain("giorni di test o di gara").doesNotContain(">Non metterle<");
    }

    @Test
    @DisplayName("cosa ha capito delle parole nel perché, e quello che non ci sta sopra la settimana")
    void whatItUnderstoodIsAboveTheWeek() {
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, only(WEEK)));
        model.put("understood", List.of(new PlanNoteSaid("trainingPlan.note.rule.never", "Domenica", "sport.strength", List.of(), null),
                new PlanNoteSaid("trainingPlan.note.rule.runs", null, null, List.of("run.write.kind.THRESHOLD", "run.write.kind.INTERVALS"), null),
                new PlanNoteSaid("trainingPlan.note.rule.times", null, "sport.running", List.of(), 1),
                new PlanNoteSaid("trainingPlan.note.rule.total", null, null, List.of(), 3),
                new PlanNoteSaid("trainingPlan.note.rule.on", "Sabato", null, List.of(), null, false)));
        String page = page(model);
        String list = why(page);
        assertThat(list).contains(">Domenica: mai Palestra<").contains(">Corsa, le sedute dure a turno: Soglia, Ripetute<")
                .contains(">Corsa: una volta a settimana<").contains(">3 allenamenti a settimana<").doesNotContain("null");
        assertThat(list).doesNotContain("non ci sta in questo piano");
        String out = TemplatePages.element(page, "<ul class=\"plan-understood-list\" role=\"status\"");
        assertThat(out.split("<li", -1)).as("sopra la settimana solo quello che non tiene").hasSize(2);
        assertThat(out).containsPattern("(?s)<li class=\"is-out\">(?:(?!</li>).)*Sabato: ti alleni</span>\\s*<small>non ci sta in questo piano</small>");
        assertThat(page.indexOf("plan-understood-list")).isLessThan(page.indexOf("pp-weeks"));
        assertThat(page()).as("senza parole niente").doesNotContain("plan-understood-list");
    }

    /** The review of 28/12: three runs asked in three days took the gym out of the week, and the page did not say it. */
    @Test
    @DisplayName("in cima, quello che non ci sta; un piano unito a quello aperto non ha «Cambia qualcosa»")
    void whatHasNoRoomIsSaid() {
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        model.put("leftOut", List.of("sport.strength", "sport.crossfit"));
        assertThat(said(page(model))).contains("Con 3 allenamenti a settimana resta fuori: Palestra, CrossFit.").doesNotContain("Ne hai chiesti di più");
        assertThat(why(page(model))).doesNotContain("corse dure").doesNotContain("nota della gara");
        model.put("raceRuns", List.of("run.write.kind.HILLS", "run.write.kind.THRESHOLD"));
        assertThat(why(page(model))).contains("Nelle settimane centrali le corse dure per questa gara sono: salite, soglia.");
        model.put("raceRuns", List.of());
        model.put("raceNote", true);
        assertThat(why(page(model))).contains("I dettagli che hai scritto vanno nella nota della gara.");
        model.put("sessionsAWeek", (short) 1);
        model.put("leftOut", List.of("sport.running"));
        model.put("fewerThanAsked", true);
        model.put("canChange", false);
        String page = page(model);
        assertThat(page).contains("Con un allenamento a settimana resta fuori: Corsa.")
                .doesNotContain("class=\"plan-change\"");
        model.put("leftOut", List.of());
        assertThat(said(page(model))).contains("Ne hai chiesti di più: con i giorni che hai");
        assertThat(said(page())).doesNotContain("resta fuori").doesNotContain("Ne hai chiesti");
    }

    /** The line on top. */
    private static String said(String page) {
        return TemplatePages.element(page, "<button class=\"pp-why\"");
    }

    /** What was asked and could not be read stays in its box, with why (16/12: «alterna soglia e ripetute» dropped in silence). */
    @Test
    @DisplayName("«Cambia qualcosa»: una casella con il microfono, e se non ha capito le parole sono ancora lì, con il perché")
    void theWordsCanBeSaid() {
        String form = TemplatePages.element(page(), "<form class=\"plan-change\"");
        assertThat(form).contains("action=\"/piani/proposta/cambia\"").contains("maxlength=\"1000\"").contains("data-dictate")
                .contains("placeholder=\"Scrivi cosa vuoi cambiare\"").contains("data-waiting=\"plan-change-wait\"")
                .contains("Leggo cosa vuoi cambiare…").doesNotContain("role=\"status\" data-arrive-here");
        Map<String, Object> refused = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        refused.put("changeError", "plan.change.notUnderstood");
        refused.put("changeWords", "corse più lunghe");
        refused.put("changeLeft", true);
        String again = TemplatePages.element(page(refused), "<form class=\"plan-change\"");
        assertThat(again).contains("Non ho capito cosa cambiare.").contains(">corse più lunghe</textarea>")
                .as("una ragione sola").doesNotContain("Una parte di quello che hai scritto");
        Map<String, Object> left = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        left.put("changeLeft", true);
        assertThat(page(left)).contains("Una parte di quello che hai scritto non si cambia da qui");
    }

    /**
     * Luca, 29/11: «avevo cliccato inserisci nel calendario, ma non funziona, rimane in quella pagina»: the yes wrote the cards with
     * the coach inside the request, fifty seconds in production, and the page stood still without a sign.
     */
    @Test
    @DisplayName("il sì ha la sua attesa: con le schede da scrivere dice quante, che ci vuole circa un minuto, e dove trovare il piano")
    void theYesWaitsInSight() {
        Map<String, Object> cards = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        cards.put("gymCardsToWrite", 3);
        String yes = TemplatePages.element(page(cards), "<form class=\"plan-go\"");
        assertThat(yes).contains("action=\"/piani/conferma\"").contains("data-waiting=\"plan-confirm-wait\"").contains("data-send-once")
                .containsPattern("(?s)<div id=\"plan-confirm-wait\" role=\"status\" hidden>\\s*<p class=\"waiting-wrap\">.*?"
                        + "Myono sta scrivendo le tue 3 schede: ci vuole circa un minuto.")
                .containsPattern("(?s)Se la pagina non va avanti, il piano lo trovi comunque in\\s*<a href=\"/piani\">")
                .contains(">Va bene, si parte<");
        String plain = TemplatePages.element(page(), "<form class=\"plan-go\"");
        assertThat(plain).contains("Metto il piano in calendario…").doesNotContain("sta scrivendo le tue").doesNotContain("href=\"/piani\"");
        cards.put("gymCardsToWrite", 1);
        assertThat(page(cards)).contains("Myono sta scrivendo la tua scheda: ci vuole circa un minuto.");
    }

    /**
     * Luca, 18/12: <i>«Ho aperto una foto di un esercizio e l'ha aperta a tutto schermo senza poter tornare indietro, ho dovuto
     * chiudere l'app e devo rifare tutto il piano da capo»</i>; 12/12: <i>«se torno indietro devo sempre essere mandato allo step
     * precedente»</i>.
     */
    @Test
    @DisplayName("le foto degli esercizi hanno il loro foglio, e «Indietro» è la pagina dei giorni qualunque sia la pagina di prima")
    void thePhotosAndTheWayBack() {
        String page = page();
        assertThat(page).contains("id=\"exercise-photo\"")
                .containsPattern("<a class=\"onboarding-top-back\"[^>]*href=\"/piani/nuovo/giorni\"[^>]*data-back-exact=\"true\"");
    }

    /** The sentence of what stayed out agrees with its numbers at the edges (29/11), before the yes and after it. */
    @Test
    @DisplayName("una sola seduta fuori, e nessuna dentro: la frase si accorda")
    void theSentenceCountsAtTheEdges() {
        var messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        Locale it = Locale.ITALIAN;
        assertThat(messages.getMessage("trainingPlan.created.dropped", new Object[] {7, 8, 1}, it))
                .isEqualTo("Ho inserito 7 sedute su 8: nell'altro giorno hai già un altro allenamento.");
        assertThat(messages.getMessage("trainingPlan.created.dropped", new Object[] {1, 8, 7}, it))
                .isEqualTo("Ho inserito 1 seduta su 8: negli altri giorni hai già altri allenamenti.");
        assertThat(messages.getMessage("trainingPlan.created.droppedAll", new Object[] {8}, it))
                .isEqualTo("Non ho inserito nessuna delle 8 sedute: in quei giorni hai già altri allenamenti.");
        assertThat(messages.getMessage("trainingPlan.created.droppedAll", new Object[] {1}, it))
                .isEqualTo("Non ho inserito la seduta: quel giorno hai già un altro allenamento.");
    }

    @Test
    @DisplayName("nel calendario uno sport scritto a mano è la sua iniziale, e le nostre discipline restano la loro sagoma")
    void aWrittenSportIsItsInitial() {
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.OTHER, "Calcio")).isEqualTo("letter-C");
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.OTHER, null)).isEqualTo("other");
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.RUNNING, "Calcio")).isEqualTo("running");
        assertThat(page()).contains("ico-letter");
    }
}
