package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.util.HtmlUtils;

import app.myono.controller.PlansController;
import app.myono.model.PlanInForce;
import app.myono.service.AthletePlans;
import app.myono.service.PlanCaps;

/**
 * «I piani», dove porta «Vedi i piani» al limite (lotto 5; DECISIONI 2026-11-22 (6), punto 5; la cattura approvata
 * 0-piani): tre carte, «Il tuo piano» su quella in vigore, i numeri dai tetti veri e niente che sembri un pagamento.
 *
 * <p>I tetti qui sono diversi da quelli di produzione di proposito - 7 domande a settimana, 4 foto al mese, 12 e 2 al giorno
 * del Pro, 40 e 9 del Premium, 21 giorni di prova -: una pagina che scrivesse a mano 5, 3, 15, 50 sarebbe verde con i numeri
 * di oggi e direbbe il falso il giorno in cui una proprietà cambia.
 */
class ThePlansPageTest {

    private static final Instant TRIAL_ENDS = Instant.parse("2026-12-06T11:00:00Z");

    private static PlanCaps caps() {
        return new PlanCaps(7, 16, 4, 200_000, new BigDecimal("0.20"),
                12, 16, 2, 1_000_000, new BigDecimal("1.00"),
                40, 16, 9, 3_000_000, new BigDecimal("3.00"),
                new BigDecimal("1.50"), 500_000);
    }

    private static String page(PlanInForce plan) {
        AthletePlans plans = mock(AthletePlans.class);
        when(plans.inForce(BodyPages.ATHLETE)).thenReturn(new AthletePlans.InForce(plan,
                plan == PlanInForce.TRIAL ? TRIAL_ENDS : null, null));
        when(plans.trialDays()).thenReturn(21);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PlansController(plans, caps(), BodyPages.signedIn())).build();
        BodyPages.Answer answer = BodyPages.perform(mvc, MockMvcRequestBuilders.get("/abbonamento"));
        assertThat(answer.view()).isEqualTo("user/plans");
        return BodyPages.render(answer.view(), answer.model());
    }

    private static String read(String markup) {
        return HtmlUtils.htmlUnescape(markup.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " "))
                .replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("tre carte, con quello che fa ogni piano e i numeri dalle proprietà")
    void threeCardsWithTheRealNumbers() {
        String read = read(page(PlanInForce.FREE));

        assertThat(read).contains("I piani").contains("Gratuito").contains("Pro").contains("Premium");
        assertThat(read).contains("Schede, piani e calendario per ogni sport")
                .contains("«Riorganizza la settimana» quando vuoi")
                .contains("7 domande al coach a settimana, 4 foto al mese")
                .contains("Il coach in chat, 12 domande al giorno")
                .contains("2 foto al giorno: schede, piatti, piani, referti")
                .contains("Piani gara con avvicinamento e scarico")
                .contains("40 domande e 9 foto al giorno")
                .contains("chi si iscrive comincia con 21 giorni di Premium");
        assertThat(read).as("nessun numero scritto a mano").doesNotContain("5 domande", "15 domande", "50 domande");
    }

    @Test
    @DisplayName("nessun prezzo e niente da comprare: l'abbonamento arriva presto")
    void noPriceAndNothingToBuy() {
        String main = page(PlanInForce.FREE);
        String read = read(main);

        assertThat(read).contains("L'abbonamento arriva presto. Per ora non si paga niente e il piano non si cambia da qui");
        assertThat(read).doesNotContain("€", "/mese", "/month", "EUR").doesNotContainIgnoringCase("acquista")
                .doesNotContainIgnoringCase("abbonati").doesNotContainIgnoringCase("prezzo");
        assertThat(main).doesNotContain("<form", "<button", "<input");
        assertThat(main.replaceAll("(?s)<a class=\"back-link\"[^>]*>.*?</a>", ""))
                .as("l'unico collegamento è «Indietro»").doesNotContain("<a ");
    }

    @Test
    @DisplayName("«Il tuo piano» sulla carta in vigore; la prova sul Premium, con il giorno in cui finisce; «Senza limiti» nessuna")
    void yourPlanIsMarked() {
        for (Map.Entry<PlanInForce, String> one : Map.of(PlanInForce.FREE, "Gratuito", PlanInForce.PRO, "Pro",
                PlanInForce.PREMIUM, "Premium").entrySet()) {
            String read = read(page(one.getKey()));
            assertThat(read).as(one.getKey().name()).contains("Il tuo piano " + one.getValue() + " ");
            assertThat(read.split("Il tuo piano", -1)).as("una carta sola").hasSize(2);
        }
        String trial = read(page(PlanInForce.TRIAL));
        // Il mese lo scrive l'orologio della pagina nella lingua dell'atleta; quello delle prove è in inglese.
        assertThat(trial).containsPattern("In prova fino al 6 \\S+ Premium").doesNotContain("Il tuo piano");
        assertThat(read(page(PlanInForce.UNLIMITED))).doesNotContain("Il tuo piano").doesNotContain("In prova");
    }
}
