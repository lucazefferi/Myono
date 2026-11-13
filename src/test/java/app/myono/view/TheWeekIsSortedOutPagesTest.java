package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.AdaptedWeekService;

/**
 * «Sistema la settimana» (31/10, F4 di DA-FARE §49), la carta della Home resa con il template e i messaggi veri. Luca: <i>«L'idea
 * è che il piano crei lo scheletro a lungo termine e ogni settimana l'utente in base ai suoi impegni e disponibilità [...]
 * faccia smistare gli allenamenti nel modo più efficace possibile»</i>.
 *
 * <p>Dal 13/11 la carta porta a «Riorganizza la settimana», e solo con le sedute di un piano (Luca: <i>«la riorganizzazione
 * settimanale passa solo dalla pagina riorganizza»</i>): fino ad allora portava agli orari di quella settimana, il passo 1 di
 * due, e senza un piano c'era una carta degli orari con le ore dei sette giorni.
 */
class TheWeekIsSortedOutPagesTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    private static Map<String, Object> card(boolean next, int sessions) {
        Map<String, Object> model = new HashMap<>();
        model.put("weekToSet", MONDAY);
        model.put("weekToSetIsNext", next);
        model.put("weekToSetPlan", new AdaptedWeekService.PlannedWeek(sessions, sessions > 0 ? 2 : 0));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return model;
    }

    @Test
    @DisplayName("la carta della domenica: quante sedute e quante chiave, e «Sistema la settimana» verso «Riorganizza» della prossima")
    void theSundayCardGoesToTheSheet() {
        String card = TemplatePages.view("fragments/week-availability :: homeCard", card(true, 5));
        assertThat(card).contains("setup-home").contains("5 sedute in programma, 2 chiave.").contains(">Sistema la settimana<")
                .contains("href=\"/planned?ripianifica=&amp;settimana=1#settimana\"").doesNotContain("/orari");
    }

    @Test
    @DisplayName("il lunedì la carta porta a «Riorganizza» di questa settimana")
    void theMondayCardGoesToThisWeek() {
        assertThat(TemplatePages.view("fragments/week-availability :: homeCard", card(false, 3)))
                .contains("href=\"/planned?ripianifica=#settimana\"").doesNotContain("settimana=1");
    }

    @Test
    @DisplayName("senza le sedute di un piano la carta non c'è: non c'è niente da smistare, e le ore non si chiedono più")
    void noPlanNoCard() {
        assertThat(TemplatePages.view("fragments/week-availability :: homeCard", card(true, 0)))
                .doesNotContain("<section").doesNotContain("Come sarà la tua settimana?");
    }
}
