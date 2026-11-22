package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.service.AthletePlans;

/**
 * L'abbonamento è un segnaposto, e la carta non lo presenta come una cosa che funziona (la regola della
 * radice: «Payments and subscriptions are placeholders. They must not be presented as working»); ma dice il
 * piano di chi guarda (T9-D10, Luca, 27/09: <i>«Carta abbonamento deve dire che abbonamento sei»</i>).
 *
 * <p><b>Prima</b> la carta non diceva il piano: il mock aveva «Il tuo piano · Gratuito», ed esistevano account
 * pagati scritti a mano, per cui «Gratuito» sarebbe stato falso. Ora il piano è quello in vigore
 * ({@code AthletePlans}: il piano salvato, la prova, «Senza limiti» per un admin), con il nome vero di ogni valore:
 * «Gratuito» solo per chi lo è. Il resto com'era: «In arrivo», nessun prezzo, niente da premere salvo «Vedi i piani»
 * (dal 22/11, lotto 5: porta a una pagina che descrive, {@code ThePlansPageTest}), nessun rinnovo -
 * guardato sulla pagina resa, non sul sorgente, per ogni valore del piano. <b>L'unica cifra è il giorno in cui finisce
 * la prova</b> (dal 22/11): la prova esiste davvero, e la sua fine è un fatto, non un prezzo.
 */
class TheSubscriptionDoesNotLookLikeItWorksTest {

    /** La fine di una prova, a mezzogiorno di Roma: il 6 dicembre in ogni fuso d'Europa. */
    private static final Instant TRIAL_ENDS = Instant.parse("2026-12-06T11:00:00Z");

    @Test
    @DisplayName("la carta dice il piano in vigore dell'atleta, per ogni valore; niente da premere, nessun prezzo")
    void theCardSaysThePlanAndNothingMore() throws IOException {
        Properties it = bundle("messages_it.properties");
        for (PlanInForce plan : PlanInForce.values()) {
            var privacy = new AccountPages.Privacy();
            Instant ends = plan == PlanInForce.TRIAL ? TRIAL_ENDS : null;
            org.mockito.Mockito.when(privacy.plans.inForce(AccountPages.ATHLETE))
                    .thenReturn(new AthletePlans.InForce(plan, ends, null));
            String card = TemplatePages.element(privacy.page(Map.of()), "class=\"card soon-card\"");

            assertThat(card).as("la carta c'è").contains("In arrivo").contains("Oggi Myono non si paga");
            String word = plan == PlanInForce.TRIAL ? "Prova Premium fino al" : it.getProperty("privacy.plan." + plan.id());
            assertThat(card).as("%s: il piano, con la sua parola", plan).contains("Il tuo piano").contains(word);
            assertThat(card).doesNotContain("<form", "<button", "<input");
            // Un collegamento solo, a «I piani» (lotto 5): una pagina che descrive i piani, senza prezzi né acquisti
            // (ThePlansPageTest). Un altro collegamento nella carta è un'altra cosa da premere.
            assertThat(card).as("«Vedi i piani», e nient'altro da premere").contains("href=\"/abbonamento\"");
            assertThat(card.replaceFirst("<a class=\"soon-card-link\" href=\"/abbonamento\">", "")).doesNotContain("<a ");
            // Il testo che si legge, senza i tag: il disegno della stella ha le sue cifre, e una cifra in un
            // tracciato non è un prezzo. Né lo è il giorno in cui la prova finisce, la sola cifra ammessa.
            String read = card.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " ");
            if (plan == PlanInForce.TRIAL) {
                assertThat(read).as("la prova dice quando finisce").contains("fino al 6 ");
                read = read.replace("fino al 6 ", "fino al ");
            }
            assertThat(read).doesNotContain("€", "/mese", "/month").doesNotContainIgnoringCase("rinnov")
                    .doesNotContainIgnoringCase("scade").doesNotContainPattern("[0-9]");
            if (plan != PlanInForce.FREE) {
                assertThat(read).as("«Gratuito» solo per chi lo è").doesNotContainIgnoringCase("gratuito");
            }
        }
    }

    @Test
    @DisplayName("ogni valore del piano ha la sua parola, nei due pacchetti: anche uno nuovo")
    void everyPlanHasAWord() throws IOException {
        Properties it = bundle("messages_it.properties");
        Properties en = bundle("messages.properties");
        for (PlanInForce plan : PlanInForce.values()) {
            assertThat(it.getProperty("privacy.plan." + plan.id())).as("%s in italiano", plan).isNotBlank();
            assertThat(en.getProperty("privacy.plan." + plan.id())).as("%s in inglese", plan).isNotBlank();
        }
        assertThat(it.getProperty("privacy.plan.FREE")).isEqualTo("Gratuito");
        assertThat(it.getProperty("privacy.plan.UNLIMITED")).isEqualTo("Senza limiti");
        assertThat(it.getProperty("privacy.plan.trialUntil")).isEqualTo("Prova Premium fino al {0}");
    }

    private static Properties bundle(String name) throws IOException {
        Properties properties = new Properties();
        try (var in = TheSubscriptionDoesNotLookLikeItWorksTest.class.getClassLoader().getResourceAsStream(name)) {
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
