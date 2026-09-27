package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'abbonamento è un segnaposto, e la carta non lo presenta come una cosa che funziona (la regola della
 * radice: «Payments and subscriptions are placeholders. They must not be presented as working»; T9-D10).
 *
 * <p>Il mock ha la carta «In arrivo» con sotto «Il tuo piano · Gratuito»: esistono account {@code PAID} scritti a
 * mano, per cui «Gratuito» sarebbe falso, e «Pagante» sembrerebbe un abbonamento che funziona. Quindi niente
 * piano, niente prezzo, niente da premere - guardato sulla pagina resa, non sul sorgente.
 */
class TheSubscriptionDoesNotLookLikeItWorksTest {

    @Test
    @DisplayName("nella carta dell'abbonamento niente da premere, nessuna cifra, nessun «piano»")
    void nothingToPressNoPrice() {
        String page = new AccountPages.Privacy().page(Map.of());
        String card = TemplatePages.element(page, "class=\"card soon-card\"");

        assertThat(card).as("la carta c'è").contains("In arrivo").contains("Oggi Hybrx non si paga");
        assertThat(card).doesNotContain("<form", "<button", "<a ", "<input");
        // Il testo che si legge, senza i tag: il disegno della stella ha le sue cifre, e una cifra in un
        // tracciato non è un prezzo.
        String read = card.replaceAll("(?s)<svg.*?</svg>", "").replaceAll("<[^>]*>", " ");
        assertThat(read).doesNotContain("€", "/mese", "/month")
                .doesNotContainIgnoringCase("il tuo piano").doesNotContainIgnoringCase("gratuito")
                .doesNotContainPattern("[0-9]");
    }
}
