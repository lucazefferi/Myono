package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.PlanWeekView;
import app.myono.model.SportType;
import app.myono.service.PlanBookService;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The proposal of a plan says what each day is (12/12, Luca on the «Calcio» proposal: «non fa vedere in anteprima il contenuto
 * degli allenamenti fissati. Elenco sotto e Toccando icone appare fumetto che dice cosa è previsto quel giorno. Leggenda sopra
 * con le icone che appaiono e spiegazione»): a legend of the month's icons above, a bubble per day, the weeks listed below, and
 * the initial of a sport written by hand in the month.
 */
class TheProposalSaysWhatEachDayIsTest {

    private static final LocalDate TUE = LocalDate.of(2026, 12, 15);
    private static final LocalDate THU = LocalDate.of(2026, 12, 17);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 19);

    private static PlannedSessionService.MonthGrid december() {
        YearMonth month = YearMonth.of(2026, 12);
        LocalDate first = LocalDate.of(2026, 11, 30);
        List<PlannedSessionService.MonthCell> cells = new ArrayList<>();
        for (int i = 0; i < 42; i++) {
            LocalDate day = first.plusDays(i);
            List<String> sports = day.equals(TUE) ? List.of("letter-C") : day.equals(THU) ? List.of("running")
                    : day.equals(SAT) ? List.of("letter-C") : List.of();
            cells.add(new PlannedSessionService.MonthCell(day, YearMonth.from(day).equals(month), false, false, sports));
        }
        return new PlannedSessionService.MonthGrid(month, cells);
    }

    private static PlanWeekView.Row row(LocalDate on, String sport, String icon, String title, String how, String name) {
        return new PlanWeekView.Row(UUID.randomUUID(), "mar", sport, icon, title, how, false, false, null, null, name, on);
    }

    private static PlanProposals.Proposal proposal() {
        var week = new PlanWeekView(1, 8, 1, "14 dic", "20 dic", List.of(
                row(TUE, "other", "letter-C", "Calcio", "90′ · la tua seduta", "Calcio"),
                row(THU, "running", "running", "Cambi di ritmo", "35′ · 6 × 1′ veloce, 1′ facile", null),
                row(SAT, "other", "letter-C", "Calcio", "90′ · la tua seduta", "Calcio")));
        var outcome = new PlanBookService.Outcome(UUID.randomUUID(), null, null, 3, 0, 0);
        return new PlanProposals.Proposal(outcome, null, List.of(week), List.of(), List.of(december()), 0, Set.of(TUE, THU, SAT));
    }

    private static String page() {
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal());
        model.put("myonoCards", 0);
        model.put("generatorOn", true);
        return TemplatePages.main("training/plan-proposal", model);
    }

    @Test
    @DisplayName("la leggenda dice ogni icona del mese, una volta e con una parola: la C è «Calcio»")
    void theLegendSaysTheIcons() {
        List<PlanProposals.Key> legend = proposal().legend();
        assertThat(legend).extracting(PlanProposals.Key::glyph).containsExactly("letter-C", "running");
        assertThat(legend).extracting(PlanProposals.Key::name).containsExactly("Calcio", null);

        String page = page();
        assertThat(page).contains("ico-letter").containsPattern("plan-key-name\">Calcio<").containsPattern("plan-key-name\">Corsa<");
        assertThat(page.indexOf("plan-key-list")).as("nella carta dei mesi, sopra la griglia (23/12)")
                .isGreaterThan(page.indexOf("plan-months-carousel")).isLessThan(page.indexOf("agenda-month-grid"));
    }

    @Test
    @DisplayName("un giorno del piano si tocca e ha il suo fumetto con la seduta; un giorno vuoto no")
    void aDayHasItsBubble() {
        assertThat(proposal().rowsOn(THU)).extracting(PlanWeekView.Row::title).containsExactly("Cambi di ritmo");
        assertThat(proposal().rowsOn(LocalDate.of(2026, 12, 16))).isEmpty();

        String page = page();
        assertThat(page).containsPattern("data-proposal-day=\"2026-12-17\"[^>]*data-tappable")
                .doesNotContain("data-proposal-day=\"2026-12-16\"")
                .containsPattern("(?s)hidden data-tip-day=\"2026-12-17\">.*?plan-day-tip-name\">Cambi di ritmo<.*?"
                        + "plan-day-tip-how\">35′ · 6 × 1′ veloce, 1′ facile<")
                .contains("/js/plan-proposal.js");
    }

    /**
     * Luca, 12/12: «Il calendario mensile e settimana spiegata un solo blocco per ognuno, scorribile come carosello, reso ben
     * comprensibile». Each week is a slide of one card, a row per session that opens on its words; until 23/12 («Troppo
     * carica e disordinata questa schermata») every row had all its words, between the days of rest.
     */
    @Test
    @DisplayName("sotto il mese le settimane sono un carosello: una riga per seduta, che si apre su cosa si fa")
    void theWeeksAreACarousel() {
        String page = page();
        int weeks = page.indexOf("plan-weeks-carousel");
        assertThat(weeks).as("sotto il mese").isGreaterThan(page.indexOf("agenda-month-grid"));
        String card = page.substring(weeks, page.indexOf("plan-proposal-answer"));
        assertThat(card).contains("data-carousel").contains("data-carousel-track")
                .containsPattern("data-carousel-title>Settimana 1<").contains("14 dic – 20 dic · 1 di 1")
                .containsPattern("(?s)<summary class=\"coming-day-open\">(?:(?!</summary>).)*coming-day-name\">Cambi di ritmo<"
                        + "(?:(?!</summary>).)*</summary>\\s*<p class=\"plan-week-how\">35′ · 6 × 1′ veloce, 1′ facile</p>")
                .doesNotContain("Riposo");
        assertThat(card.split("<details class=\"plan-week-fold\">", -1)).as("una riga per seduta, chiusa").hasSize(4);
        assertThat(card).as("una settimana sola: niente frecce e niente pallini")
                .containsPattern("plan-carousel-arrow is-off\"[^>]*data-carousel-next|data-carousel-next[^>]*is-off")
                .doesNotContain("plan-carousel-dots");
    }

    @Test
    @DisplayName("i mesi sono un carosello anche loro, con il nome fra le frecce e «Mese 1 di N · scorri»")
    void theMonthsAreACarousel() {
        String page = page();
        int months = page.indexOf("plan-months-carousel");
        assertThat(months).as("il carosello dei mesi").isPositive();
        String card = page.substring(months, page.indexOf("plan-weeks-carousel"));
        assertThat(card).containsPattern("data-carousel-title>dicembre 2026<").contains("Mese 1 di 1 · scorri")
                .contains("plan-carousel-slide plan-proposal-month").contains("agenda-month-grid")
                .as("il fumetto del giorno sta nella pagina del suo mese").contains("data-tip-day=\"2026-12-17\"");
    }

    @Test
    @DisplayName("nel mese uno sport scritto a mano è la sua iniziale, e le nostre discipline restano la loro sagoma")
    void aWrittenSportIsItsInitial() {
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.OTHER, "Calcio")).isEqualTo("letter-C");
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.OTHER, null)).isEqualTo("other");
        assertThat(PlannedSessionService.MonthCell.glyphOf(SportType.RUNNING, "Calcio")).isEqualTo("running");
        assertThat(page()).containsPattern("(?s)aria-label=\"2026-12-15[^\"]*\".*?data-sport=\"other\".*?ico-letter");
    }

    /**
     * The cards of the plan come with the proposal (16/12, Luca: «Le schede devono essere mostrate così! Anche quelle di altri
     * sport come la corsa e Hyrox»): Myono's gyms with the rows of a saved card, a run as the saved blocks, and what the plan
     * understood from the box with a tick each.
     */
    static String pageWithTheCards() {
        var bench = new app.myono.dto.ScannedSchedule.ScannedExercise("Squat con bilanciere",
                List.of(new app.myono.dto.ScannedSchedule.ScannedSet("6", null, null, null),
                        new app.myono.dto.ScannedSchedule.ScannedSet("6", null, null, null)), null, null, null, false);
        var gym = new app.myono.dto.GymCard("Gambe A", java.time.DayOfWeek.MONDAY, null, List.of(bench));
        var warm = app.myono.dto.PlanBlocksForm.BlockRow.uniform(app.myono.model.TrainingPlanBlock.Kind.WARMUP, 1, null, 900,
                null, null, null);
        var work = app.myono.dto.PlanBlocksForm.BlockRow.uniform(app.myono.model.TrainingPlanBlock.Kind.WORK, 3, null, 480,
                "4:38/km", 60, null);
        var run = new PlanProposals.RunCard(SportType.RUNNING, THU, 1, "Soglia 3 × 8′", List.of(warm, work));
        var push = new app.myono.dto.GymCard("Spinta", java.time.DayOfWeek.FRIDAY, null, List.of(bench));
        var base = proposal();
        var withRuns = new PlanProposals.Proposal(base.outcome(), null, base.weeks(), List.of(), base.months(), 0,
                base.ownDays(), PlanProposals.Beside.NONE, List.of(run), app.myono.service.RunMethod.DANIELS,
                List.of(new PlanProposals.GymOnPlan(gym, LocalDate.of(2026, 12, 14), null, true),
                        new PlanProposals.GymOnPlan(push, null, null, true)));
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", withRuns);
        model.put("myonoCards", 1);
        model.put("generatorOn", true);
        model.put("planCards", app.myono.dto.GymDraft.of(List.of(gym)).withMethod(app.myono.service.GymMethod.UNDULATING));
        model.put("planNoteSaid", List.of(new app.myono.controller.PlanBookController.PlanNoteSaid(
                "trainingPlan.note.rule.never", "Domenica", "sport.strength"),
                new app.myono.controller.PlanBookController.PlanNoteSaid("trainingPlan.note.rule.runs", null, null,
                        List.of("run.write.kind.THRESHOLD", "run.write.kind.INTERVALS"))));
        return TemplatePages.main("training/plan-proposal", model);
    }

    @Test
    @DisplayName("la proposta mostra le schede del piano come la scheda salvata, e cosa ha capito dal riquadro")
    void theCardsAreInTheProposal() {
        String page = pageWithTheCards();
        assertThat(page).contains("Cosa ho capito").contains("Domenica: mai Palestra")
                .contains("Corsa, le sedute dure a turno: Soglia, Ripetute")
                .contains("Le schede del piano")
                .containsPattern("(?s)plan-card-preview-title\">Gambe A<.*?plan-card-preview-when\">Lunedì · 1 esercizio<"
                        + ".*?plan-read-list is-glance.*?Squat con bilanciere.*?2 × 6")
                .as("fuori dal calendario non dice un giorno")
                .containsPattern("(?s)plan-card-preview-title\">Spinta<.*?plan-card-preview-when\">1 esercizio<")
                .containsPattern("(?s)plan-card-preview-title\">Soglia 3 × 8′<.*?plan-card-preview-when\">Corsa · Giovedì, settimana 1<"
                        + ".*?data-block-kind=\"WORK\".*?3 × 8:00 · 4:38/km")
                .as("the sentence about cards written at the yes goes: they are here").doesNotContain("scritta da Myono quando confermi");
    }

    /**
     * Luca, 23/12: <i>«Troppo carica e disordinata questa schermata, le cose principali sono le schede che ora sono in basso,
     * all'inizio togli la spiegazione sotto "per ora ho fatto così"»</i>.
     */
    @Test
    @DisplayName("le schede sono in cima, la prima aperta, e sotto la domanda non c'è nessuna spiegazione")
    void theCardsComeFirst() {
        String page = pageWithTheCards();
        assertThat(page).as("dopo la domanda, le schede")
                .containsPattern("(?s)ho fatto così: ti va bene\\?</p>\\s*</header>\\s*(?:<!--.*?-->\\s*)*<section class=\"plan-cards-preview\">"
                        + "\\s*<h2[^>]*>Le schede del piano</h2>\\s*<div class=\"card plan-cards-list\">");
        assertThat(page.indexOf("Soglia 3 × 8′")).as("prima del calendario, delle settimane e di «Cosa ho capito»")
                .isLessThan(page.indexOf("plan-months-carousel"));
        assertThat(page.indexOf("plan-weeks-carousel")).isLessThan(page.indexOf("Cosa ho capito"));
        assertThat(page).containsPattern("(?s)<details class=\"plan-card-preview\" open=\"open\">(?:(?!</summary>).)*Gambe A<")
                .containsPattern("(?s)<details class=\"plan-card-preview\">(?:(?!</summary>).)*Spinta<")
                .containsPattern("(?s)<details class=\"plan-card-preview\">(?:(?!</summary>).)*Soglia 3 × 8′<");
    }

    /** Davide, 28/12: <i>«Tutte le settimane sono identiche»</i>: the number of a run and the deload week are on the rows. */
    @Test
    @DisplayName("la riga di una corsa dice il suo numero, e la settimana di scarico si chiama «più leggera»")
    void theWeeksSayWhatChanges() {
        var base = proposal();
        var run = new PlanWeekView.Row(UUID.randomUUID(), "gio", "running", "running", "Lungo", "9 km a 6:10/km", false, false,
                null, null, null, THU, "9 km");
        var gym = row(SAT, "strength", "sport-strength", "Gambe", "Squat e altri 5 esercizi.", null);
        var week = new PlanWeekView(3, 8, 1, "28 dic", "3 gen", List.of(run, gym));
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", new PlanProposals.Proposal(base.outcome(), null, List.of(week, week.lighter(true)), List.of(),
                base.months(), 0, base.ownDays()));
        model.put("myonoCards", 0);
        model.put("generatorOn", true);
        String page = TemplatePages.main("training/plan-proposal", model);

        assertThat(page).containsPattern("(?s)coming-day-name\">Lungo</span>\\s*</span>\\s*<span class=\"plan-week-amount\">9 km</span>")
                .containsPattern("data-title=\"Settimana 3\"").containsPattern("data-title=\"Settimana 3 · più leggera\"")
                .containsPattern("(?s)plan-carousel-slide-h\">\\s*Settimana 3 · più leggera");
        assertThat(page.split("plan-week-amount", -1)).as("solo le due corse, la palestra no").hasSize(3);
    }

    /** Davide, 28/12: <i>«Scelte io le schede palestra e non me le mostra»</i>. */
    @Test
    @DisplayName("le schede di palestra scelte dall'atleta sono fra quelle del piano, dette sue, senza «Rifai solo le schede palestra»")
    void theAthletesOwnCardsAreThereToo() {
        var row = new app.myono.dto.ScannedSchedule.ScannedExercise("Leg press",
                List.of(new app.myono.dto.ScannedSchedule.ScannedSet("8", null, null, null)), null, null, null, false);
        var legs = new app.myono.dto.GymCard("Gambe forza", null, List.of(row));
        var push = new app.myono.dto.GymCard("Spinta", null, List.of(row));
        var base = proposal();
        java.util.function.Function<List<PlanProposals.GymOnPlan>, String> page = cards -> {
            Map<String, Object> model = new HashMap<>();
            model.put("proposal", new PlanProposals.Proposal(base.outcome(), null, base.weeks(), List.of(), base.months(), 0,
                    base.ownDays(), PlanProposals.Beside.NONE, List.of(), null, cards));
            model.put("myonoCards", 0);
            model.put("generatorOn", true);
            return TemplatePages.main("training/plan-proposal", model);
        };
        var monday = new PlanProposals.GymOnPlan(legs, LocalDate.of(2026, 12, 14), null, false);

        assertThat(page.apply(List.of(monday, new PlanProposals.GymOnPlan(push, null, null, false))))
                .contains("Le schede del piano")
                .containsPattern("(?s)plan-card-preview-title\">Gambe forza<.*?plan-card-preview-when\">La tua scheda · Lunedì · 1 esercizio<"
                        + ".*?plan-read-list is-glance.*?Leg press")
                .containsPattern("(?s)plan-card-preview-title\">Spinta<.*?plan-card-preview-when\">La tua scheda · 1 esercizio<")
                .as("si rifanno solo le schede di Myono").doesNotContain("/piani/proposta/schede/rifai");
        assertThat(page.apply(List.of(monday, new PlanProposals.GymOnPlan(push, null, null, true))))
                .as("con una di Myono, quella si rifà").contains("/piani/proposta/schede/rifai");
    }

    /** Luca, 21/12: «Metodo nel piano», said in «Cosa ho capito» before the box's rules. */
    @Test
    @DisplayName("«Cosa ho capito» dice il metodo della corsa e quello della palestra, prima delle regole del riquadro")
    void theMethodsAreSaid() {
        var base = proposal();
        var withMethod = new PlanProposals.Proposal(base.outcome(), null, base.weeks(), List.of(), base.months(), 0,
                base.ownDays(), PlanProposals.Beside.NONE, List.of(), app.myono.service.RunMethod.POLARIZED, List.of());
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", withMethod);
        model.put("myonoCards", 0);
        model.put("generatorOn", true);
        model.put("planCards", app.myono.dto.GymDraft.of(List.of()).withMethod(app.myono.service.GymMethod.CONCURRENT));
        model.put("planNoteSaid", List.of(new app.myono.controller.PlanBookController.PlanNoteSaid(
                "trainingPlan.note.rule.never", "Domenica", "sport.strength")));
        String page = TemplatePages.main("training/plan-proposal", model);
        assertThat(page).contains("Cosa ho capito")
                .contains("Corsa: polarizzato 80/20, quasi tutto facile e come sedute dure solo ripetute e salite")
                .contains("Palestra: allenamento concorrente, pochi esercizi pesanti per le gambe e la parte alta completa");
        assertThat(page.indexOf("Corsa: polarizzato")).isLessThan(page.indexOf("Domenica: mai Palestra"));
        assertThat(page()).as("senza metodo e senza riquadro, niente «Cosa ho capito»").doesNotContain("Cosa ho capito");
    }

    /**
     * Luca, 18/12: <i>«Ho aperto una foto di un esercizio e l'ha aperta a tutto schermo senza poter tornare indietro, ho dovuto
     * chiudere l'app e devo rifare tutto il piano da capo»</i>; and <i>«volevo solo rifare le schede»</i>.
     */
    @Test
    @DisplayName("la proposta ha il foglio delle foto degli esercizi, e sotto le palestre «Rifai solo le schede palestra»")
    void thePhotosOpenInTheSheetAndTheCardsCanBeRedone() {
        String page = pageWithTheCards();
        assertThat(page).contains("id=\"exercise-photo\"");
        assertThat(page).as("un comando chiuso, che apre le parole")
                .containsPattern("(?s)<details class=\"plan-redo\">\\s*<summary(?:(?!</summary>).)*Rifai solo le schede palestra"
                        + ".*?<form method=\"post\" action=\"/piani/proposta/schede/rifai\".*?name=\"cambia\".*?</form>");
        int redo = page.indexOf("plan-redo");
        assertThat(redo).as("dopo la palestra, prima della corsa").isGreaterThan(page.indexOf("Gambe A"))
                .isLessThan(page.indexOf("Soglia 3 × 8′"));
        assertThat(page()).as("senza palestre il comando non c'è").doesNotContain("plan-redo");
    }
}
