package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthletePlan;

/**
 * L'abbonamento è un segnaposto, e la carta non lo presenta come una cosa che funziona (la regola della
 * radice: «Payments and subscriptions are placeholders. They must not be presented as working»); ma dice il
 * piano di chi guarda (T9-D10, Luca, 27/09: <i>«Carta abbonamento deve dire che abbonamento sei»</i>).
 *
 * <p><b>Prima</b> la carta non diceva il piano: il mock aveva «Il tuo piano · Gratuito», ed esistono account
 * {@code PAID} scritti a mano, per cui «Gratuito» sarebbe stato falso. Ora il piano si legge dall'account
 * ({@code users.plan}), con il nome vero di ogni valore: «Gratuito» solo per chi lo è. Il resto com'era: «In
 * arrivo», nessun prezzo, niente da premere, nessun rinnovo o scadenza che non esistono - guardato sulla pagina
 * resa, non sul sorgente, per ogni valore del piano.
 */
class TheSubscriptionDoesNotLookLikeItWorksTest {

    @Test
    @DisplayName("la carta dice il piano dell'atleta, per ogni valore; niente da premere, nessuna cifra")
    void theCardSaysThePlanAndNothingMore() throws IOException {
        Properties it = bundle("messages_it.properties");
        for (AthletePlan plan : AthletePlan.values()) {
            var privacy = new AccountPages.Privacy();
            org.mockito.Mockito.when(privacy.users.planOf(AccountPages.ATHLETE)).thenReturn(plan);
            String card = TemplatePages.element(privacy.page(Map.of()), "class=\"card soon-card\"");

            assertThat(card).as("la carta c'è").contains("In arrivo").contains("Oggi Hybrx non si paga");
            assertThat(card).as("%s: il piano, con la sua parola", plan).contains("Il tuo piano")
                    .contains(it.getProperty("privacy.plan." + plan.id()));
            assertThat(card).doesNotContain("<form", "<button", "<a ", "<input");
            // Il testo che si legge, senza i tag: il disegno della stella ha le sue cifre, e una cifra in un
            // tracciato non è un prezzo.
            String read = card.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " ");
            assertThat(read).doesNotContain("€", "/mese", "/month").doesNotContainIgnoringCase("rinnov")
                    .doesNotContainIgnoringCase("scade").doesNotContainPattern("[0-9]");
            if (plan != AthletePlan.FREE) {
                assertThat(read).as("«Gratuito» solo per chi lo è").doesNotContainIgnoringCase("gratuito");
            }
        }
    }

    @Test
    @DisplayName("ogni valore del piano ha la sua parola, nei due pacchetti: anche uno nuovo")
    void everyPlanHasAWord() throws IOException {
        Properties it = bundle("messages_it.properties");
        Properties en = bundle("messages.properties");
        for (AthletePlan plan : AthletePlan.values()) {
            assertThat(it.getProperty("privacy.plan." + plan.id())).as("%s in italiano", plan).isNotBlank();
            assertThat(en.getProperty("privacy.plan." + plan.id())).as("%s in inglese", plan).isNotBlank();
        }
        assertThat(it.getProperty("privacy.plan.FREE")).isEqualTo("Gratuito");
    }

    private static Properties bundle(String name) throws IOException {
        Properties properties = new Properties();
        try (var in = TheSubscriptionDoesNotLookLikeItWorksTest.class.getClassLoader().getResourceAsStream(name)) {
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
