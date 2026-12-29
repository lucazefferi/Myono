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
import app.myono.dto.PlanWeekView;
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
 * «Ecco la tua settimana» (28/12, Davide: <i>«dobbiamo snellire al massimo»</i>; the testers: which weekday does what): the plan
 * before the yes is one row a day, a tap opens what the session is, and everything else is behind one fold. Until then it was the
 * plan's cards, the months, a legend and the weeks in two carousels.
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

    private static PlanWeekView.Row row(int day, String sport, String title, String amount) {
        return new PlanWeekView.Row(UUID.randomUUID(), "mer 6", sport, sport, title, null, false, false, null, null, null,
                MONDAY.plusDays(day), amount);
    }

    /** What the controller puts on the page. */
    private static Map<String, Object> model(PlanProposals.Proposal proposal) {
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal);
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

    private static PlanProposals.Proposal proposal(int written, int dropped, PlanProposals.Beside beside, List<PlanWeekView> weeks) {
        return new PlanProposals.Proposal(new PlanBookService.Outcome(UUID.randomUUID(), null, null, written, dropped, 0), card(12),
                WEEK, weeks, beside, RunMethod.POLARIZED);
    }

    private static String page(Map<String, Object> model) {
        String page = TemplatePages.main("training/plan-proposal", model);
        assertThat(page).doesNotContain("??").endsWith("</main>");
        return page;
    }

    private static String page() {
        return page(model(proposal(36, 0, PlanProposals.Beside.NONE, List.of())));
    }

    @Test
    @DisplayName("sette righe da lunedì a domenica: cosa si fa, quanto, e «Riposo»; un tocco apre gli esercizi o i blocchi")
    void aRowADay() {
        String page = page();
        String week = TemplatePages.element(page, "<ul class=\"card typical-week\"");
        List<String> days = java.util.regex.Pattern.compile("<abbr title=\"([^\"]+)\">([^<]+)</abbr>").matcher(week).results()
                .map(found -> found.group(1) + "/" + found.group(2)).toList();
        assertThat(days).containsExactly("Lunedì/Lun", "Martedì/Mar", "Mercoledì/Mer", "Giovedì/Gio", "Venerdì/Ven", "Sabato/Sab",
                "Domenica/Dom");
        assertThat(week.split(">Riposo<", -1)).as("i giorni senza una seduta lo dicono").hasSize(5);
        assertThat(week).as("la palestra si chiama palestra, con la sua scheda e quanto dura")
                .containsPattern("(?s)<summary class=\"typical-row\">(?:(?!</summary>).)*Palestra\\s*<small>Parte alta</small>"
                        + "(?:(?!</summary>).)*typical-much\">60 min<(?:(?!</summary>).)*</summary>.*?Squat con bilanciere")
                .as("una corsa il suo nome e i suoi chilometri, con i blocchi dentro")
                .containsPattern("(?s)Soglia 3 × 8′(?:(?!</summary>).)*typical-much\">9 km<(?:(?!</summary>).)*</summary>"
                        + "(?:(?!</details>).)*data-block-kind=\"WARMUP\"")
                .contains("4:38/km");
        assertThat(week).as("uno sport scritto a mano, con le sue parole")
                .containsPattern("(?s)Calcio(?:(?!</summary>).)*</summary>\\s*(?:<!--.*?-->\\s*)*<p class=\"typical-how\">90′ · la tua seduta</p>");
    }

    /** A fold with nothing in it is a tap that does nothing. */
    @Test
    @DisplayName("una seduta senza niente da aprire non si apre")
    void nothingToOpenNothingToTap() {
        var bare = new ProposedWeek.Session(SportType.STRENGTH, "sport-strength", null, null, null, null, null, List.of(), null, false);
        Map<String, Object> model = model(new PlanProposals.Proposal(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 3, 0, 0),
                card(12), week(Map.of(1, List.of(bare))), List.of(), null, null));
        String week = TemplatePages.element(page(model), "<ul class=\"card typical-week\"");
        assertThat(week).contains("Palestra").doesNotContain("<details").doesNotContain("<summary");
    }

    @Test
    @DisplayName("due sedute nello stesso giorno: il giorno si dice una volta, e le righe sono due")
    void twoSessionsOnADay() {
        Map<String, Object> model = model(new PlanProposals.Proposal(new PlanBookService.Outcome(UUID.randomUUID(), null, null, 3, 0, 0),
                card(12), week(Map.of(1, List.of(run(), gym("Gambe", 45)))), List.of(), null, null));
        String week = TemplatePages.element(page(model), "<ul class=\"card typical-week\"");
        assertThat(week.split("<abbr title=\"Martedì\">", -1)).hasSize(2);
        assertThat(week.split("<details class=\"typical-session\">", -1)).hasSize(3);
    }

    @Test
    @DisplayName("sotto, quanto dura il piano, o fino a quale gara e che giorno è; e quanti dei suoi giorni usa")
    void howLongItIs() {
        assertThat(TemplatePages.element(page(), "<p class=\"typical-said\"")).contains("12 settimane, un po&#39; di più ogni volta.")
                .doesNotContain("''").as("usa tutti i giorni dati: niente da dire").doesNotContain("Uso");
        Map<String, Object> race = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        race.put("planRace", new AthleteEventView(UUID.randomUUID(), LocalDate.of(2027, 3, 28), EventKind.RACE, "Mezza maratona", null,
                SportType.RUNNING, 90, null, false));
        race.put("daysGiven", 5);
        assertThat(TemplatePages.element(page(race), "<p class=\"typical-said\""))
                .as("per «fra 3 mesi» la domenica la sceglie Myono: la proposta la dice")
                .contains("Fino alla gara: Mezza maratona, domenica 28 marzo.")
                .contains("Uso 3 dei tuoi 5 giorni: gli altri sono per recuperare.").doesNotContain("settimane");
        race.put("daysGiven", 4);
        assertThat(TemplatePages.element(page(race), "<p class=\"typical-said\"")).as("one day left is one")
                .contains("Uso 3 dei tuoi 4 giorni: l&#39;altro è per recuperare.");
    }

    /** Davide, 28/12: <i>«Tutte le settimane sono identiche»</i>; Luca, 21/12: «Metodo nel piano». */
    @Test
    @DisplayName("le altre settimane stanno in una piega chiusa: il numero di ogni corsa, la settimana più leggera, il metodo")
    void theOtherWeeksAreBehindOneFold() {
        var week = new PlanWeekView(3, 8, 1, "4 gen", "10 gen", List.of(row(2, "running", "Lungo", "9 km"),
                row(5, "strength", "Gambe", null)));
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of(week, week.lighter(true),
                new PlanWeekView(5, 8, 1, "18 gen", "24 gen", List.of()))));
        model.put("gymMethod", GymMethod.CONCURRENT);
        String page = page(model);
        String fold = TemplatePages.element(page, "<details class=\"card all-weeks\"");
        assertThat(fold).startsWith("<details class=\"card all-weeks\">").contains("Tutte le settimane")
                .contains("Corsa: polarizzato 80/20").contains("Palestra: allenamento concorrente")
                .contains(">Settimana 3<").contains(">Settimana 3 · più leggera<")
                .as("una settimana senza sedute non si elenca").doesNotContain("Settimana 5")
                .containsPattern("(?s)>Lungo</span>\\s*<span class=\"typical-much\">9 km</span>");
        assertThat(fold.split("typical-much", -1)).as("il numero solo sulle corse").hasSize(3);
        assertThat(page.indexOf("all-weeks")).as("dopo la settimana e il riquadro").isGreaterThan(page.indexOf("plan-change-words"));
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
    @DisplayName("cosa ha capito delle parole, una riga per cosa, sopra la settimana che hanno cambiato")
    void whatItUnderstoodIsAboveTheWeek() {
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        model.put("understood", List.of(new PlanNoteSaid("trainingPlan.note.rule.never", "Domenica", "sport.strength", List.of(), null),
                new PlanNoteSaid("trainingPlan.note.rule.runs", null, null, List.of("run.write.kind.THRESHOLD", "run.write.kind.INTERVALS"), null),
                new PlanNoteSaid("trainingPlan.note.rule.times", null, "sport.running", List.of(), 1),
                new PlanNoteSaid("trainingPlan.note.rule.total", null, null, List.of(), 3),
                new PlanNoteSaid("trainingPlan.note.rule.on", "Sabato", null, List.of(), null, false)));
        String page = page(model);
        String list = TemplatePages.element(page, "<ul class=\"plan-understood-list\"");
        assertThat(list).contains(">Domenica: mai Palestra<").contains(">Corsa, le sedute dure a turno: Soglia, Ripetute<")
                .contains(">Corsa: una volta a settimana<").contains(">3 allenamenti a settimana<").doesNotContain("null");
        assertThat(list.split("non ci sta in questo piano", -1)).as("solo quello che la settimana non tiene").hasSize(2);
        assertThat(list).containsPattern("(?s)<li class=\"is-out\">(?:(?!</li>).)*Sabato: ti alleni</span>\\s*<small>non ci sta in questo piano</small>");
        assertThat(page.indexOf("plan-understood-list")).isLessThan(page.indexOf("typical-week"));
        assertThat(page()).as("senza parole niente").doesNotContain("plan-understood-list");
    }

    /** The review of 28/12: three runs asked in three days took the gym out of the week, and the page did not say it. */
    @Test
    @DisplayName("sotto la settimana, quello che non ci sta e da dove si parte; un piano unito a quello aperto non ha «Cambia qualcosa»")
    void whatHasNoRoomIsSaid() {
        Map<String, Object> model = model(proposal(36, 0, PlanProposals.Beside.NONE, List.of()));
        model.put("leftOut", List.of("sport.strength", "sport.crossfit"));
        model.put("startKm", new java.math.BigDecimal("20"));
        assertThat(TemplatePages.element(page(model), "class=\"typical-said\""))
                .contains("Con 3 allenamenti a settimana resta fuori: Palestra, CrossFit.")
                .contains("Parto da 20 km di corsa a settimana.").doesNotContain("Ne hai chiesti di più")
                .doesNotContain("corse dure").doesNotContain("nota della gara");
        model.put("raceRuns", List.of("run.write.kind.HILLS", "run.write.kind.THRESHOLD"));
        assertThat(TemplatePages.element(page(model), "class=\"typical-said\"")).contains("Nelle settimane centrali le corse dure per questa gara sono: salite, soglia.");
        model.put("raceRuns", List.of());
        model.put("raceNote", true);
        assertThat(TemplatePages.element(page(model), "class=\"typical-said\"")).contains("I dettagli che hai scritto vanno nella nota della gara.");
        model.put("sessionsAWeek", (short) 1);
        model.put("leftOut", List.of("sport.running"));
        model.put("fewerThanAsked", true);
        model.put("canChange", false);
        String page = page(model);
        assertThat(page).contains("Con un allenamento a settimana resta fuori: Corsa.").contains("Ne hai chiesti di più: con i giorni che hai")
                .doesNotContain("class=\"plan-change\"");
        assertThat(TemplatePages.element(page(), "class=\"typical-said\"")).doesNotContain("resta fuori").doesNotContain("Parto da");
    }

    /** What was asked and could not be read stays in its box, with why (16/12: «alterna soglia e ripetute» dropped in silence). */
    @Test
    @DisplayName("«Cambia qualcosa»: una casella con il microfono, e se non ha capito le parole sono ancora lì, con il perché")
    void theWordsCanBeSaid() {
        String form = TemplatePages.element(page(), "<form class=\"plan-change\"");
        assertThat(form).contains("action=\"/piani/proposta/cambia\"").contains("maxlength=\"1000\"").contains("data-dictate")
                .contains("placeholder=\"Cambia qualcosa: scrivilo o dillo\"").contains("data-waiting=\"plan-change-wait\"")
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
        assertThat(messages.getMessage("plan.week.length", new Object[] {1}, it)).isEqualTo("Una settimana.");
        assertThat(messages.getMessage("plan.week.length", new Object[] {12}, it)).isEqualTo("12 settimane, un po' di più ogni volta.");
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
