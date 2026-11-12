package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AdaptedWeek;
import app.myono.dto.WeekRequest;
import app.myono.service.AdaptedWeekService;

/**
 * «Sistema la settimana» (31/10, F4 di DA-FARE §49), resa con i template e i messaggi veri. Luca: <i>«L'idea è che il piano
 * crei lo scheletro a lungo termine e ogni settimana l'utente in base ai suoi impegni e disponibilità [...] faccia smistare gli
 * allenamenti nel modo più efficace possibile»</i>; ai mock: <i>«C'è già la schermata con le frecce [...] riutilizza quella»</i>,
 * <i>«Va bene»</i>. La carta della domenica, il passo 1 negli orari, il passo 2 con le due file con le frecce e un sì solo.
 */
class TheWeekIsSortedOutPagesTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    @Test
    @DisplayName("la carta della domenica: quante sedute e quante chiave, e «Sistema la settimana» verso gli orari")
    void theSundayCard() {
        Map<String, Object> model = new HashMap<>();
        model.put("weekToSet", TheLifestylePageRendersTest.copied());
        model.put("weekToSetIsNext", true);
        model.put("weekToSetPlan", new AdaptedWeekService.PlannedWeek(5, 2));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String card = TemplatePages.view("fragments/week-availability :: homeCard", model);
        assertThat(card).contains("setup-home").contains("5 sedute in programma, 2 chiave.")
                .contains("Dimmi quando puoi: le metto io nei giorni giusti.").contains(">Sistema la settimana<")
                .contains("href=\"/orari?settimana=2026-11-02\"").doesNotContain("Come sarà la tua settimana?");

        model.put("weekToSetPlan", new AdaptedWeekService.PlannedWeek(0, 0));
        assertThat(TemplatePages.view("fragments/week-availability :: homeCard", model))
                .as("senza un piano non c'è niente da smistare: la carta degli orari").contains("Come sarà la tua settimana?")
                .doesNotContain("setup-home");
    }

    @Test
    @DisplayName("il passo 1: negli orari di questa settimana o della prossima, «Qualcosa da dire?» e «Mostra la settimana»")
    void stepOneIsTheHours() throws Exception {
        String next = TheLifestylePageRendersTest.render(TheLifestylePageRendersTest.copied(), null, null,
                TheLifestylePageRendersTest.movedToMonday(), 1);
        String say = TemplatePages.element(next, "class=\"card setup-say\"");
        assertThat(say).contains("Passo 1 di 2 · Quando puoi").contains("action=\"/settimana/mostra\"")
                .contains("name=\"settimana\" value=\"1\"").contains("name=\"testo\"").contains(">Mostra la settimana<");
        assertThat(next).as("l'anteprima di prima non c'è: sta nel passo 2").doesNotContain("class=\"card adapt-card\"")
                .doesNotContain("/orari/adatta");

        String later = TheLifestylePageRendersTest.render(TheLifestylePageRendersTest.copied(), null, null,
                TheLifestylePageRendersTest.movedToMonday(), null);
        assertThat(later).as("le settimane più avanti tengono l'anteprima negli orari").contains("/orari/adatta")
                .doesNotContain("setup-say");
    }

    @Test
    @DisplayName("il passo 2: le due file con le frecce, il modulo con da=settimana, «Conferma la settimana» e «Indietro»")
    void stepTwoIsTheArrows() {
        Map<String, Object> model = new HashMap<>();
        model.put("setupMonday", MONDAY);
        model.put("setupNext", true);
        model.put("replanRequest", new WeekRequest(Set.of(), Map.of(), Map.of(), null));
        model.put("replanText", "");
        model.put("anteprima", new AdaptedWeekService.Preview(TheLifestylePageRendersTest.movedToMonday(), true));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String page = TemplatePages.main("training/week-setup", model);

        assertThat(page).contains(">Sistema la settimana<").contains("La prossima settimana · ")
                .contains("Passo 2 di 2 · Ecco la settimana").contains("adapt-week-plan")
                .contains("Da martedì a lunedì. Martedì non ti alleni.");
        String form = TemplatePages.element(page, "id=\"ripianifica-applica\"");
        assertThat(form).contains("name=\"da\" value=\"settimana\"").contains("name=\"settimana\" value=\"1\"")
                .contains("name=\"visto\" value=\"abc123\"");
        String foot = TemplatePages.element(page, "class=\"setup-foot\"");
        assertThat(foot).contains(">Conferma la settimana<").contains("form=\"ripianifica-applica\"")
                .contains("href=\"/orari?settimana=2026-11-02\"").contains(">Indietro<").doesNotContain("name=\"nulla\"");
    }
    @Test
    @DisplayName("il passo 2 senza niente da spostare dice degli orari, non di «quello che mi hai detto»")
    void stepTwoWithNothingToMove() {
        // 31/10: senza parole il passo 2 diceva «Con quello che mi hai detto la settimana va già bene», la frase di
        // «Riorganizza», a chi non aveva detto niente.
        AdaptedWeek moved = TheLifestylePageRendersTest.movedToMonday();
        AdaptedWeek still = new AdaptedWeek(moved.monday(), moved.plan(), moved.plan(), List.of(), "abc123");
        Map<String, Object> model = new HashMap<>();
        model.put("setupMonday", MONDAY);
        model.put("setupNext", true);
        model.put("replanRequest", new WeekRequest(Set.of(), Map.of(), Map.of(), null));
        model.put("anteprima", new AdaptedWeekService.Preview(still, true));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));

        model.put("replanText", "");
        assertThat(TemplatePages.main("training/week-setup", model))
                .contains("Con i tuoi orari la settimana va già bene: non cambia niente.")
                .doesNotContain("Con quello che mi hai detto");
        model.put("replanText", "cena giovedì");
        assertThat(TemplatePages.main("training/week-setup", model))
                .contains("Con i tuoi orari e quello che mi hai detto la settimana va già bene: non cambia niente.");
    }
}
