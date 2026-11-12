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
        var outcome = new PlanBookService.Outcome(UUID.randomUUID(), null, null, 16, 0, 0);
        var proposal = new PlanProposals.Proposal(outcome, null, List.of(), List.of(), List.of(november()), 1);
        Map<String, Object> model = new HashMap<>();
        model.put("proposal", proposal);
        model.put("hybrxCards", 0);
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
                .contains("nella pagina del piano, dopo il sì")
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
}
