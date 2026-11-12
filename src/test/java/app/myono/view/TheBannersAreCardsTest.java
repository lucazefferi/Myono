package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import app.myono.view.Cascade.Winner;

/**
 * Gli avvisi in cima alle pagine sono carte come «Imposta il tuo piano» (Luca, 02/11: <i>«Gli avvisi rendili delle carte
 * come quella del piano con link diretto alla sezione appropriata»</i>): erano scatolette con il filo nell'accento, la frase
 * e «Apri il profilo ›». Ora una {@code .card} con il bordo nell'accento da 1,5, il titolo, la frase e il bottone pieno a
 * tutta larghezza, con le regole della carta del piano: una sola, per la carta del piano nella colonna e per gli avvisi
 * sopra di lei. Chiesto alla cascata, sui due contenitori veri, perché una regola scritta dopo può battere quella giusta
 * ({@code src/test/CLAUDE.md}). Il markup lo guardano {@code TheHeavyLegsCardRendersTest} (gli avvisi) e
 * {@code ThePlanNudgeIsOnTheHomeTest} (la carta del piano).
 */
class TheBannersAreCardsTest {

    /** Un avviso, nella pila sopra al {@code <main>}. */
    private static final List<El> BANNER = Cascade.chain("html", "body", "div.setup-banners", "div.card.nudge-card");

    /** La carta del piano, nella colonna della home. */
    private static final List<El> PLAN = Cascade.chain("html", "body", "main.app-shell",
            "form#imposta-piano.card.nudge-card");

    private static List<El> with(List<El> chain, String spec) {
        List<El> longer = new ArrayList<>(chain);
        longer.add(El.of(spec));
        return longer;
    }

    @Test
    @DisplayName("l'avviso e la carta del piano: lo stesso bordo nell'accento, dalla stessa regola")
    void theSameBorder() throws IOException {
        Cascade css = Cascade.app();
        Winner banner = css.winner(BANNER, "border", Context.PHONE);
        Winner plan = css.winner(PLAN, "border", Context.PHONE);

        assertThat(banner).as("il bordo dell'avviso").isNotNull();
        assertThat(banner.value()).isEqualTo("1.5px solid var(--accent)");
        assertThat(plan).as("il bordo della carta del piano").isNotNull();
        assertThat(plan.value()).isEqualTo(banner.value());
        assertThat(banner.selector()).as("una regola per tutte e due, non una copia").endsWith(".card.nudge-card");
        assertThat(plan.selector()).endsWith(".card.nudge-card");
    }

    @Test
    @DisplayName("titolo, frase e bottone a tutta larghezza uguali nei due posti")
    void theSamePieces() throws IOException {
        Cascade css = Cascade.app();
        for (List<El> card : List.of(BANNER, PLAN)) {
            assertThat(Cascade.px(css.winner(with(card, "h2.nudge-card-title"), "font-size", Context.PHONE)))
                    .as("il titolo").isEqualTo(22);
            assertThat(Cascade.px(css.winner(with(card, "p.nudge-card-text"), "font-size", Context.PHONE)))
                    .as("la frase").isEqualTo(16);
            assertThat(css.winner(with(card, "a.btn.btn-primary.nudge-card-go"), "width", Context.PHONE).value())
                    .as("il bottone").isEqualTo("100%");
        }
        assertThat(css.winner(with(BANNER, "a.nudge-card-hit"), "position", Context.PHONE).value())
                .as("la carta intera porta dove porta il bottone").isEqualTo("absolute");
    }

    /**
     * Il passo fra le carte impilate è il gap della pila, 16 come le carte della colonna (erano 8 fra le scatolette). Il
     * margine della carta, che la pila azzera, la cascata di questa classe non lo sa chiedere - le regole sui fratelli di
     * una {@code .card} la fermano - e si è misurato nel browser, a 402 punti: 16 fra due carte (02/11).
     */
    @Test
    @DisplayName("le carte impilate stanno a 16 l'una dall'altra, nella scatola della colonna")
    void stackedOnTheScale() throws IOException {
        Cascade css = Cascade.app();
        List<El> stack = Cascade.chain("html", "body", "div.setup-banners");
        assertThat(Cascade.px(css.winner(stack, "gap", Context.PHONE))).isEqualTo(16);
        assertThat(Cascade.px(css.winner(stack, "margin-top", Context.PHONE))).as("dalla barra").isEqualTo(16);
        assertThat(Cascade.px(css.winner(stack, "max-width", Context.PHONE))).as("la colonna").isEqualTo(520);
    }
}
