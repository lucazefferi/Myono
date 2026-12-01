package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import app.myono.controller.AiSpendController;
import app.myono.dto.AiSpend;

/**
 * <b>I token e il loro costo si vedono in un posto solo: il menu laterale</b> (04/10, Luca: «togli l'avviso e
 * togli token sotto la card, l'unico punto dove poter vedere i token utilizzati e il costo deve essere il
 * menù laterale»), per gli admin ({@code ADMIN_ACCOUNTS}), e si rilegge aprendo il menu.
 */
class TheSpendIsInTheMenuTest {

    private static AiSpend spend(List<String> unpriced) {
        return new AiSpend("gpt-4.1-mini",
                new AiSpend.Spent(new AiSpend.Figure(1_100_000, new BigDecimal("0.364769")),
                        new AiSpend.Figure(3_200_000, new BigDecimal("1.085409"))),
                new AiSpend.Spent(new AiSpend.Figure(0, BigDecimal.ZERO),
                        new AiSpend.Figure(12_500_000, new BigDecimal("4.5"))),
                LocalDate.of(2026, 10, 4), unpriced);
    }

    private static String meter(AiSpend spend, Locale locale) {
        Map<String, Object> model = new HashMap<>();
        model.put("aiSpend", spend);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.view("fragments/ai-spend :: meter", model, locale);
    }

    @Test
    @DisplayName("il modello, tu e tutti gli utenti, oggi e il mese: i token e i dollari, anche sotto il dollaro, come la fattura")
    void theMenuSaysTokensAndDollars() {
        String meter = meter(spend(List.of()), Locale.ITALIAN);

        assertThat(meter).contains("Consumo AI").contains("gpt-4.1-mini")
                .contains(">Tu<").contains(">Tutti gli utenti<")
                .contains(">Oggi<").contains(">Mese<")
                .contains(">1.100.000<").contains("0,36 $")
                .contains(">3.200.000<").contains("1,09 $")
                .contains(">0<").contains("0,00 $").doesNotContain("cent")
                .contains("Token in entrata e in uscita. Il costo è una stima in dollari con i prezzi OpenAI del"
                        + " 04/10/2026, come la fattura.")
                .doesNotContain("€")
                .doesNotContain("Senza prezzo");
        assertThat(meter).as("si rilegge aprendo il menu")
                .contains("hx-get=\"/ai/spend\"").contains("hx-trigger=\"drawer-opened\"")
                .contains("id=\"ai-spend\"");
        // 01/12, Davide: il riquadro porta alla pagina «Costi», con la storia dei mesi.
        assertThat(meter).as("e porta allo storico dei costi").containsPattern(
                "<a class=\"ai-spend-more\" href=\"/admin/costi\"><span>Storico dei costi</span>");
    }

    @Test
    @DisplayName("un modello senza prezzo si dice; in inglese le cifre all'inglese")
    void anUnpricedModelIsSaid() {
        assertThat(meter(spend(List.of("gpt-5-mini")), Locale.ITALIAN))
                .contains("Senza prezzo, contati solo i token: gpt-5-mini");
        assertThat(meter(spend(List.of()), Locale.ENGLISH)).contains(">1,100,000<").contains("$0.36")
                .contains("$1.09").doesNotContain("€");
    }

    @Test
    @DisplayName("per chi non è nell'elenco niente, nemmeno rileggendo")
    void nobodyElse() {
        assertThat(meter(null, Locale.ITALIAN)).doesNotContain("ai-spend");

        AiSpendController controller = new AiSpendController();
        assertThatThrownBy(() -> controller.spend(new ExtendedModelMap()))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        ExtendedModelMap listed = new ExtendedModelMap();
        listed.addAttribute("aiSpend", spend(List.of()));
        assertThat(controller.spend(listed)).isEqualTo("fragments/ai-spend :: meter");
    }

    /**
     * Il menu lo disegna sotto le due riserve, e lo script lo rilegge quando il menu si apre: senza la
     * seconda metà una risposta della chat lascerebbe nel menu le cifre di prima.
     */
    @Test
    @DisplayName("il layout lo mette nel menu, e app.js lo rilegge quando il menu si apre")
    void theDrawerCarriesItAndRefreshesIt() throws Exception {
        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"));
        int allowance = layout.indexOf("~{fragments/ai-allowance :: counters}");
        int spend = layout.indexOf("~{fragments/ai-spend :: meter}");
        assertThat(allowance).isPositive();
        assertThat(spend).isGreaterThan(allowance).isLessThan(layout.indexOf("</aside>", allowance));

        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(js).contains("window.htmx.trigger(spend, 'drawer-opened')");
    }
}
