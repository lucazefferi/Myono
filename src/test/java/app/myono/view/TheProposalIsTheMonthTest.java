package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.PlanBookService;
import app.myono.service.PlanProposals;
import app.myono.service.PlannedSessionService;

/**
 * <b>La proposta del piano è il calendario del mese</b> (07/11, Luca: <i>«la prima schermata del piano, dove c'è scritto prove,
 * metti a calendario, deve mostrarmi il calendario mensile, non la lista delle sedute col numero scritto a parole. Non si capisce
 * un cazzo. Deve mostrarmi subito il piano mensile, mi dice: io per ora l'ho fatto così, ti va bene? Sì, l'utente lo approva, no,
 * scrivi delle modifiche»</i>). La pagina resa: la domanda in cima, i mesi con le sagome delle sedute, niente lista di
 * settimane, e in fondo il sì e il riquadro delle parole verso {@code /piani/proposta/cambia}.
 */
class TheProposalIsTheMonthTest {

    private static PlannedSessionService.MonthGrid november() {
        YearMonth month = YearMonth.of(2026, 11);
        LocalDate first = LocalDate.of(2026, 10, 26);
        List<PlannedSessionService.MonthCell> cells = new ArrayList<>();
        for (int i = 0; i < 42; i++) {
            LocalDate day = first.plusDays(i);
            List<String> sports = day.equals(LocalDate.of(2026, 11, 10)) ? List.of("running")
                    : day.equals(LocalDate.of(2026, 11, 12)) ? List.of("strength") : List.of();
            cells.add(new PlannedSessionService.MonthCell(day, YearMonth.from(day).equals(month), false, false, sports));
        }
        return new PlannedSessionService.MonthGrid(month, cells);
    }

    private static String page() {
        return page(0, java.util.Set.of(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12)));
    }

    /** La pagina con {@code dropped} sedute che non ci stavano, e i giorni in cui scrive il piano. */
    private static String page(int dropped, java.util.Set<LocalDate> ownDays) {
        return page(dropped, ownDays, 0);
    }

    private static String page(int dropped, java.util.Set<LocalDate> ownDays, int myonoCards) {
        return page(dropped, ownDays, myonoCards, List.of(november()));
    }

    private static String page(int dropped, java.util.Set<LocalDate> ownDays, int myonoCards,
            List<PlannedSessionService.MonthGrid> months) {
        return page(dropped, ownDays, myonoCards, months, 0);
    }

    private static String page(int dropped, java.util.Set<LocalDate> ownDays, int myonoCards,
            List<PlannedSessionService.MonthGrid> months, int later) {
        var outcome = new PlanBookService.Outcome(UUID.randomUUID(), null, null, 16, dropped, 0);
        var proposal = new PlanProposals.Proposal(outcome, null, List.of(), List.of(), months, later, ownDays);
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal);
        model.put("myonoCards", myonoCards);
        model.put("generatorOn", true);
        return TemplatePages.main("training/plan-proposal", model);
    }

    @Test
    @DisplayName("in cima «ti va bene?», poi il mese con le sagome, e niente lista di settimane")
    void theMonthIsTheProposal() {
        String page = page();
        assertThat(page).contains("ho fatto così: ti va bene?")
                .contains("plan-proposal-month").contains("agenda-month-grid")
                .containsPattern("data-sport=\"running\"").containsPattern("data-sport=\"strength\"")
                .doesNotContain("plan-session-row").doesNotContain("Settimana 1 di");
        assertThat(page).as("le caselle si guardano: non portano a programmare").doesNotContain("nuova=");
    }

    @Test
    @DisplayName("in fondo il sì, e «No, cambio qualcosa» con il riquadro verso la proposta rifatta")
    void theAnswerIsYesOrWords() {
        String page = page();
        assertThat(page).containsPattern("action=\"/piani/conferma\"[^>]*>\\s*<button[^>]*>Sì, metti a calendario")
                .contains("No, cambio qualcosa")
                .containsPattern("action=\"/piani/proposta/cambia\"")
                .containsPattern("<textarea[^>]*name=\"parole\"[^>]*maxlength=\"400\"");
        // Luca, 09/11: «anche icona microfono per dettare». Accanto alla casella, nello stesso contenitore: il microfono
        // cerca il campo nel suo genitore (app.js, «Dettare in una casella»).
        assertThat(page).containsPattern("(?s)<span class=\"replan-field plan-note-field\">\\s*<textarea id=\"plan-proposal-words\""
                + ".*?</textarea>\\s*<button type=\"button\" class=\"replan-mic\" data-dictate hidden");
    }

    /** La pagina con le sedute nei giorni con altri allenamenti: messe accanto o saltate. */
    private static String beside(int written, int dropped, PlanProposals.Beside beside) {
        var outcome = new PlanBookService.Outcome(UUID.randomUUID(), null, null, written, dropped, 0);
        var proposal = new PlanProposals.Proposal(outcome, null, List.of(), List.of(), List.of(november()), 0,
                java.util.Set.of(LocalDate.of(2026, 11, 10)), beside);
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal);
        model.put("myonoCards", 0);
        model.put("generatorOn", true);
        return TemplatePages.main("training/plan-proposal", model);
    }

    /**
     * Luca, 30/11, sulla proposta che diceva «Non posso mettere nessuna delle 24 sedute: in quei giorni hai già altri
     * allenamenti»: *«più che un vietare metterei un alert [...] magari l'utente voleva creare due piani»*. Saltate, come fino
     * ad allora, la riga lo dice e c'è «Mettile lo stesso»; messe accanto, l'avviso lo dice e c'è «Saltale»; quelle che restano
     * fuori per un test o una gara si dicono con le loro parole. Un piano che non è del generatore non offre la scelta.
     */
    @Test
    @DisplayName("i giorni con altri allenamenti: «Mettile lo stesso» se le salta, l'avviso e «Saltale» se le mette accanto")
    void theDaysWithOtherWorkoutsAreAChoice() {
        String skipped = beside(0, 24, new PlanProposals.Beside(false, true, 0));
        assertThat(skipped).contains("Non posso mettere nessuna delle 24 sedute")
                .containsPattern("(?s)action=\"/piani/proposta/accanto\".*?name=\"si\" value=\"true\".*?>Mettile lo stesso<")
                .contains("due sedute dure nello stesso giorno solo se non c&#39;è un altro modo").doesNotContain(">Saltale<");

        String beside = beside(20, 0, new PlanProposals.Beside(true, true, 20));
        assertThat(beside).contains("20 sedute cadono in giorni in cui hai già altri allenamenti: le metto accanto")
                .containsPattern("(?s)action=\"/piani/proposta/accanto\".*?name=\"si\" value=\"false\".*?>Saltale<")
                .doesNotContain(">Mettile lo stesso<").doesNotContain("Non posso mettere");

        assertThat(beside(16, 2, new PlanProposals.Beside(true, true, 16)))
                .as("accanto, quelle che restano fuori cadono nei giorni di un test o di una gara, e la riga lo dice")
                .contains("2 sedute non le metto: cadono in giorni di test o di gara.").doesNotContain("Metto 16 sedute su");
        assertThat(beside(0, 24, new PlanProposals.Beside(false, false, 0))).as("senza la scelta, niente bottone")
                .doesNotContain("Mettile lo stesso");
    }

    /**
     * Luca, 30/11, su «mai due dure nello stesso giorno», provvisoria: *«le chiede all'atleta»*. Dove il piano non ha un altro
     * modo, la proposta elenca i giorni con due dure insieme, confermando le approvi, e «Non metterle» rifà la proposta
     * senza; quelle saltate per «Non metterle» si dicono, con i loro giorni, e «Mettile lo stesso» le rimette.
     */
    @Test
    @DisplayName("due dure insieme: la proposta elenca i giorni, con «Non metterle»; saltate, li elenca con «Mettile lo stesso»")
    void theHardOnesTogetherAreAsked() {
        String together = beside(18, 0, new PlanProposals.Beside(true, true, 18, List.of("lun 30 nov", "mer 2 dic"),
                List.of()));
        assertThat(together).contains("In 2 giorni metto una seduta dura accanto a un&#39;altra dura:")
                .containsPattern("<li>lun 30 nov</li>\\s*<li>mer 2 dic</li>")
                .contains("Confermando le approvi.")
                .containsPattern("(?s)name=\"si\" value=\"senza-dure\".*?>Non metterle<");

        // Una gara che confluisce nel blocco aperto non sceglie per lui (revisione del 30/11): le righe sì, i bottoni no.
        String merged = beside(18, 0, new PlanProposals.Beside(true, false, 18, List.of("lun 30 nov"), List.of()));
        assertThat(merged).contains("In un giorno metto una seduta dura accanto a un&#39;altra dura:")
                .doesNotContain(">Non metterle<").doesNotContain(">Saltale<");

        String skipped = beside(16, 2, new PlanProposals.Beside(true, true, 16, List.of(), List.of("lun 30 nov",
                "mer 2 dic")));
        assertThat(skipped).contains("2 sedute dure non le metto: in quei giorni hai già un allenamento duro.")
                .containsPattern("<li>lun 30 nov</li>")
                .containsPattern("(?s)dure non le metto.*?name=\"si\" value=\"true\".*?>Mettile lo stesso<")
                .as("le due saltate sono quelle dure: nessuna per un test o una gara")
                .doesNotContain("giorni di test o di gara").doesNotContain(">Non metterle<");
    }

    /** Un mese qualunque, vuoto: la griglia di sei settimane dal lunedì. */
    private static PlannedSessionService.MonthGrid month(YearMonth month) {
        LocalDate first = month.atDay(1).minusDays(month.atDay(1).getDayOfWeek().getValue() - 1);
        List<PlannedSessionService.MonthCell> cells = new ArrayList<>();
        for (int i = 0; i < 42; i++) {
            LocalDate day = first.plusDays(i);
            cells.add(new PlannedSessionService.MonthCell(day, YearMonth.from(day).equals(month), false, false, List.of()));
        }
        return new PlannedSessionService.MonthGrid(month, cells);
    }

    /**
     * Luca, 29/11, con un piano di otto mesi: *«non mi fa vedere tutto il calendario ma solo i primi tre mesi, perché?»*, e
     * fra le due strade la seconda: i primi tre aperti, gli altri ripiegati sotto, che si aprono lì senza cambiare pagina.
     * Fino ad allora gli altri mesi si vedevano solo dopo il sì.
     */
    @Test
    @DisplayName("i primi tre mesi aperti, gli altri ripiegati sotto «Mostra gli altri N mesi», fino all'ultimo")
    void theOtherMonthsAreFolded() {
        List<PlannedSessionService.MonthGrid> eight = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            eight.add(month(YearMonth.of(2026, 11).plusMonths(i)));
        }
        String page = page(0, java.util.Set.of(), 0, eight);
        int fold = page.indexOf("plan-proposal-more-months");
        assertThat(fold).as("la piega c'è").isPositive();
        String before = page.substring(0, fold);
        String folded = page.substring(fold, page.indexOf("</details>", fold));
        assertThat(before.split("plan-proposal-month\"", -1)).as("tre mesi aperti").hasSize(4);
        assertThat(folded.split("plan-proposal-month\"", -1)).as("cinque ripiegati").hasSize(6);
        assertThat(folded).contains("Mostra gli altri 5 mesi, fino a giugno 2027")
                .containsPattern("<summary class=\"btn btn-secondary\">")
                .as("chiusa finché non la si tocca").doesNotContain(" open");
        assertThat(page).as("niente più rimando alla pagina del piano").doesNotContain("li vedi nella pagina del piano");
        assertThat(folded).as("aperta dice «Nascondi», chiusa «Mostra»: le scambia il foglio di stile")
                .contains("<span class=\"plan-months-show\">").contains("<span class=\"plan-months-hide\">Nascondi gli altri 5 mesi</span>");
        assertThat(page(0, java.util.Set.of(), 0, eight, 11)).as("una gara lontana: oltre i mesi disegnati, quanti e dove")
                .contains("Gli altri 11 mesi li vedi nella pagina del piano, dopo il sì.");

        String one = page(0, java.util.Set.of(), 0, eight.subList(0, 4));
        assertThat(one).contains("Mostra l’altro mese, fino a febbraio 2027");
        assertThat(page(0, java.util.Set.of(), 0, eight.subList(0, 3))).as("tre mesi: niente piega")
                .doesNotContain("plan-proposal-more-months");
    }

    /**
     * Luca, 29/11: «avevo cliccato inserisci nel calendario, ma non funziona, rimane in quella pagina». Il sì scriveva le
     * schede con il coach dentro la richiesta, 50 secondi in produzione, e il modulo non aveva un'attesa: la pagina restava
     * ferma senza un segno. Il modulo nomina l'attesa ({@code data-waiting}), che è nascosta finché non parte e dice quante
     * schede e quanto ci vuole; senza schede da scrivere dice solo che sta mettendo il piano in calendario.
     */
    @Test
    @DisplayName("il sì ha la sua attesa: con le schede da scrivere dice quante e che ci vuole circa un minuto")
    void theYesWaitsInSight() {
        String cards = page(0, java.util.Set.of(LocalDate.of(2026, 11, 10)), 3);
        assertThat(cards).containsPattern("action=\"/piani/conferma\"[^>]*data-waiting=\"plan-confirm-wait\"")
                .containsPattern("(?s)<div id=\"plan-confirm-wait\" role=\"status\" hidden>\\s*<p class=\"waiting-wrap\">.*?"
                        + "Myono sta scrivendo le tue 3 schede: ci vuole circa un minuto.")
                .as("se la richiesta si interrompe il piano nasce lo stesso: la pagina dice dove trovarlo, non di restare")
                .doesNotContain("Resta su questa pagina").contains("Se la pagina non va avanti, il piano lo trovi comunque in")
                .as("dentro l'attesa, nascosta prima del tocco")
                .containsPattern("(?s)<div id=\"plan-confirm-wait\" role=\"status\" hidden>(?:(?!</div>).)*plan-confirm-elsewhere"
                        + "(?:(?!</div>).)*href=\"/piani\"");
        assertThat(page()).containsPattern("(?s)<div id=\"plan-confirm-wait\" role=\"status\" hidden>\\s*<p class=\"waiting-wrap\">.*?"
                + "Metto il piano in calendario…").doesNotContain("sta scrivendo le tue").doesNotContain("plan-confirm-elsewhere");
        assertThat(page(0, java.util.Set.of(LocalDate.of(2026, 11, 10)), 1)).contains("Myono sta scrivendo la tua scheda: ci vuole circa un minuto.");
    }

    /**
     * Luca, 29/11: otto settimane e la proposta mostrava solo novembre con tre palestre, due delle quali di un altro piano -
     * *«non c'è il rischio che confondi quelle sedute che già ci sono con le sedute che avrebbe dovuto inserire il piano?»*.
     * Le sedute d'altro sono spente, c'è la legenda, e prima del sì la frase su quelle che non ci stavano.
     */
    @Test
    @DisplayName("le sedute che c'erano già sono spente, con la legenda; e quelle che non ci stavano si dicono prima del sì")
    void theOthersAreDimmedAndTheDroppedAreSaid() {
        String page = page(5, java.util.Set.of(LocalDate.of(2026, 11, 10)));

        assertThat(page).containsPattern("class=\"agenda-month-cell agenda-month-busy plan-proposal-theirs\"[^>]*>\\s*<span aria-label=\"2026-11-12")
                .doesNotContainPattern("plan-proposal-theirs\"[^>]*>\\s*<span aria-label=\"2026-11-10");
        assertThat(page).contains("Accese: le sedute di questo piano. Spente: quelle che hai già in calendario.");
        assertThat(page).as("al presente: niente è ancora nel calendario").contains("Metto 16 sedute su 21: negli altri giorni hai già altri allenamenti.");
        assertThat(page.indexOf("plan-proposal-dropped")).as("prima del sì").isLessThan(page.indexOf("/piani/conferma"));

        String alone = page(0, java.util.Set.of(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 12)));
        assertThat(alone).as("senza sedute d'altro niente legenda, e niente frase").doesNotContain("plan-proposal-theirs")
                .doesNotContain("plan-proposal-legend").doesNotContain("plan-proposal-dropped");
    }

    /** La frase conta giusto ai bordi (29/11): una seduta sola fuori, e nessuna dentro. */
    @Test
    @DisplayName("una sola seduta fuori, e nessuna dentro: la frase si accorda")
    void theSentenceCountsAtTheEdges() {
        var messages = new org.springframework.context.support.ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        java.util.Locale it = java.util.Locale.ITALIAN;
        assertThat(messages.getMessage("trainingPlan.created.dropped", new Object[] {7, 8, 1}, it))
                .isEqualTo("Ho inserito 7 sedute su 8: nell'altro giorno hai già un altro allenamento.");
        assertThat(messages.getMessage("trainingPlan.created.dropped", new Object[] {1, 8, 7}, it))
                .isEqualTo("Ho inserito 1 seduta su 8: negli altri giorni hai già altri allenamenti.");
        assertThat(messages.getMessage("trainingPlan.created.droppedAll", new Object[] {8}, it))
                .isEqualTo("Non ho inserito nessuna delle 8 sedute: in quei giorni hai già altri allenamenti.");
        assertThat(messages.getMessage("trainingPlan.created.droppedAll", new Object[] {1}, it))
                .isEqualTo("Non ho inserito la seduta: quel giorno hai già un altro allenamento.");
    }
}
