package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.util.HtmlUtils;

import app.myono.controller.PlansController;
import app.myono.model.PlanInForce;
import app.myono.service.AthletePlans;
import app.myono.service.PlanFeatures;

/**
 * «I piani», dove porta «Vedi i piani» al limite (lotto 5; DECISIONI 2026-11-22 (10), punto 5; la cattura approvata
 * 0-piani): le carte, «Il tuo piano» su quella in vigore, e niente che sembri un pagamento.
 *
 * <p><b>Nessun numero di domande o di foto, dal 28/11</b> (DECISIONI 2026-11-28): il limite di un piano è la spesa, e i
 * contatori per azione sono spenti. Fino ad allora la pagina leggeva i numeri dai tetti, e con i contatori a zero avrebbe
 * scritto «0 domande al coach e 0 foto a settimana». I giorni della prova, 21 qui e non i 14 di produzione, vengono dalla
 * configurazione.
 */
class ThePlansPageTest {

    private static final Instant TRIAL_ENDS = Instant.parse("2026-12-06T11:00:00Z");

    private static String page(PlanInForce plan) {
        AthletePlans plans = mock(AthletePlans.class);
        when(plans.inForce(BodyPages.ATHLETE)).thenReturn(new AthletePlans.InForce(plan,
                plan == PlanInForce.TRIAL ? TRIAL_ENDS : null, null));
        when(plans.trialDays()).thenReturn(21);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new PlansController(plans, BodyPages.signedIn())).build();
        BodyPages.Answer answer = BodyPages.perform(mvc, MockMvcRequestBuilders.get("/abbonamento"));
        assertThat(answer.view()).isEqualTo("user/plans");
        return BodyPages.render(answer.view(), answer.model());
    }

    private static String read(String markup) {
        return HtmlUtils.htmlUnescape(markup.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " "))
                .replaceAll("\\s+", " ");
    }

    @Test
    @DisplayName("due carte, con quello che fa ogni piano e nessun numero di domande o di foto; il Premium non c'è più")
    void twoCardsWithTheRealNumbers() {
        String read = read(page(PlanInForce.FREE));

        assertThat(read).contains("I piani").contains("Due piani").contains("Gratuito").contains("Pro")
                .doesNotContain("Premium");
        assertThat(read.split("class=\"card pain-back plan-tier\"", -1)).as("due carte").hasSize(1);
        assertThat(read).contains("Schede, piani e calendario per ogni sport")
                .contains("«Riorganizza la settimana» quando vuoi")
                .contains("Qualche domanda al coach e qualche foto da fargli leggere")
                .contains("Il coach in chat, ogni giorno")
                .contains("Foto da far leggere al coach: schede, piatti, piani, referti")
                .as("i piani gara sono del Pro").contains("Piani gara con avvicinamento e scarico")
                .contains("chi si iscrive comincia con 21 giorni di Pro");
        assertThat(read).as("nessun numero di domande o di foto: il limite è la spesa")
                .doesNotContainPattern("[0-9]+ domand").doesNotContainPattern("[0-9]+ foto");
        assertThat(page(PlanInForce.FREE).split("plan-tier", -1)).as("due carte").hasSize(3);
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
    @DisplayName("«Il tuo piano» sulla carta in vigore; la prova sul Pro, con il giorno in cui finisce; «Senza limiti» nessuna")
    void yourPlanIsMarked() {
        for (Map.Entry<PlanInForce, String> one : Map.of(PlanInForce.FREE, "Gratuito", PlanInForce.PRO, "Pro")
                .entrySet()) {
            String read = read(page(one.getKey()));
            assertThat(read).as(one.getKey().name()).contains("Il tuo piano " + one.getValue() + " ");
            assertThat(read.split("Il tuo piano", -1)).as("una carta sola").hasSize(2);
        }
        String trial = read(page(PlanInForce.TRIAL));
        // Il mese lo scrive l'orologio della pagina nella lingua dell'atleta; quello delle prove è in inglese.
        assertThat(trial).containsPattern("In prova fino al 6 \\S+ Pro").doesNotContain("Il tuo piano");
        assertThat(read(page(PlanInForce.UNLIMITED))).doesNotContain("Il tuo piano").doesNotContain("In prova");
    }

    /**
     * Una rotta sola per «I piani» (22/11, unione dei lotti 5 e 6): il lotto 5 aveva scritto {@code /abbonamento} nel
     * controller e in tre template, il lotto 6 in {@link PlanFeatures#PLANS_PAGE}; cambiato in un posto, le altre frasi
     * portavano a «Non trovato». Il gestore risponde alla costante (per riflessione, com'è dichiarato), e nessun altro file
     * del codice scrive l'indirizzo: i commenti non contano, perché lì l'indirizzo si nomina per spiegare.
     */
    @Test
    @DisplayName("«I piani» ha un indirizzo solo: il gestore e ogni collegamento leggono PlanFeatures.PLANS_PAGE")
    void oneAddress() throws NoSuchMethodException {
        String[] mapped = PlansController.class.getMethod("plans", org.springframework.ui.Model.class)
                .getAnnotation(org.springframework.web.bind.annotation.GetMapping.class).value();
        assertThat(mapped).containsExactly(PlanFeatures.PLANS_PAGE);

        String address = PlanFeatures.PLANS_PAGE;
        List<String> writers;
        try (Stream<Path> java = Files.walk(Path.of("src/main/java"));
                Stream<Path> templates = Files.walk(Path.of("src/main/resources/templates"))) {
            writers = Stream.concat(
                    java.filter(f -> f.toString().endsWith(".java"))
                            .filter(f -> !f.endsWith(Path.of("app/myono/service/PlanFeatures.java")))
                            .filter(f -> withoutJavaComments(read(f)).contains("\"" + address)),
                    templates.filter(f -> f.toString().endsWith(".html"))
                            .filter(f -> read(f).replaceAll("(?s)<!--.*?-->", "").contains(address)))
                    .map(Path::toString).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        assertThat(writers).as("l'indirizzo di «I piani» scritto fuori da PlanFeatures").isEmpty();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String withoutJavaComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
