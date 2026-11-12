package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>I titoli delle sezioni della home stanno dentro le loro carte.</b> Dal 03/10 erano bianchi e fuori (Luca: <i>«Separa le
 * card qua con testo bianco come in esempio "in programma" "alimentazione" "piano di allenamento"»</i>); il 02/11 sono entrati
 * uno per volta: «Alimentazione» e' la carta con la padella, «Attività recenti» e «Piano di allenamento» sono il titolo dentro
 * la carta, bianchi, e «In programma» non c'e' piu' (ogni carta lo dice nel suo occhiello). Gli stacchi restano quelli che
 * davano i titoli: --stacco-sezione. La sera stessa «In programma» torna, ma come carta: la testata con il calendario e la
 * riga di cosa c'e' sotto (mock B, {@link TheComingUpHeadTest}), e il suo titolo sta dentro di lei.
 */
class TheHomeHasHeadingsBetweenItsCardsTest {

    @Test
    @DisplayName("nessun titolo fuori dalle carte, e le sezioni nell'ordine: oggi, in programma, il piano, il cibo, le attività")
    void noHeadingOutsideTheCards() throws Exception {
        String main = new HomePages().render(Map.of());

        // Luca, 02/11: «titolo in programma cancellalo», e «Piani di allenamento portalo dentro la card». Torna come carta
        // (mock B): il titolo c'e' una volta, ed e' quello della testata.
        assertThat(main).doesNotContain("class=\"home-heading\"").containsOnlyOnce(">In programma</h2>");
        assertThat(TemplatePages.element(main, "class=\"card next-planned week-plan coming-up\""))
                .contains(">In programma</h2>");

        int start = main.indexOf("class=\"card coming-up-box\"");
        int plan = main.indexOf("id=\"sezione-programma\"");
        int food = main.indexOf("<div id=\"nutrition\"");
        // Le carte del giorno programmato piu' vicino stanno fra «Inizia un allenamento» e il piano (week-strip :: today).
        int today = main.indexOf("week-today");
        if (today >= 0) {
            assertThat(start).isLessThan(today);
            assertThat(today).isLessThan(plan);
        }
        assertThat(start).isPositive().isLessThan(plan);
        // Dal 05/10 il piano sta sopra al cibo (Luca: «sposta intero box piano di allenamento sopra a nutrizione»).
        assertThat(plan).isLessThan(food);
        assertThat(main.indexOf("week-plans")).as("i giorni da toccare, sotto la settimana").isGreaterThan(plan);
        assertThat(food).isLessThan(main.indexOf("id=\"sezione-allenamenti\""));

        String programme = TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-programma\"");
        assertThat(programme).contains("aria-labelledby=\"sezione-programma-titolo\"")
                .containsOnlyOnce("class=\"home-section-title\"")
                .contains("<h2 class=\"home-section-title\" id=\"sezione-programma-titolo\">Piano di allenamento</h2>");

        assertThat(TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-oggi\""))
                .as("«Oggi» tiene il suo titolo dentro la carta").contains("class=\"home-section-title\"");
    }

    /**
     * «Attività recenti» dentro la sua carta, come «Oggi» (Luca, 02/11: <i>«Scritta attività recenti portala dentro la card
     * lasciando invariata la distanza dalla scheda sopra»</i>). Era fuori dal 03/10 (<i>«titolo oggi in carta, allenamento
     * fuori»</i>).
     */
    @Test
    @DisplayName("«Attività recenti» è il titolo dentro la sua carta, come «Oggi»")
    void theWorkoutsHeadingIsInside() throws Exception {
        String main = new HomePages().render(Map.of());
        assertThat(TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-allenamenti\""))
                .contains("<h2 class=\"home-section-title\" id=\"sezione-allenamenti-titolo\"");
    }

    /**
     * Luca, 02/11: «il titolo attività recenti deve essere bianco» - dentro la carta prendeva l'accento di «Oggi». Lo stesso
     * per «Piano di allenamento», che fuori era bianco.
     */
    @Test
    @DisplayName("«Attività recenti» e «Piano di allenamento» sono bianchi dentro le carte, «Oggi» resta nell'accento")
    void theHeadingsInsideAreWhite() throws Exception {
        Cascade css = Cascade.app();
        for (String sezione : new String[] {"sezione-allenamenti", "sezione-programma"}) {
            Cascade.Winner color = css.winner(Cascade.chain("html", "body", "main", "section#" + sezione + ".card.home-section",
                    "h2#" + sezione + "-titolo.home-section-title"), "color", Cascade.Context.PHONE);
            assertThat(color.value()).as(sezione).isEqualTo("var(--ink)");
        }
        Cascade.Winner today = css.winner(Cascade.chain("html", "body", "main", "section#sezione-oggi.card.home-section",
                "h2#sezione-oggi-titolo.home-section-title"), "color", Cascade.Context.PHONE);
        assertThat(today.value()).isEqualTo("var(--accent-text)");
    }

    /**
     * Lo stacco sotto «Inizia un allenamento» non cambia (Luca, 02/11: «lascia invariati gli spazi tra le card»): lo davano i
     * titoli fuori, 69 punti misurati nel browser prima e dopo. Il piano, invece, dal 02/11 sta a sedici dalle carte in
     * programma sopra di lui, come loro fra di loro (Luca: «accorcia quella distanza»): un gruppo solo con la settimana.
     */
    @Test
    @DisplayName("lo stacco resta sopra «In programma»; il piano sta a sedici dalle carte in programma, come loro")
    void theGapsStay() throws Exception {
        Cascade css = Cascade.app();
        // Lo stacco sopra «In programma» dal 07/11 lo porta la carta: prima stava sotto «Inizia un allenamento», tolto. La
        // cascata qui non si puo' chiedere (la regola con un fratello sulle carte, sotto): si guarda la regola.
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css")))
                .contains(".coming-up-box { padding: 0 0 16px; margin-top: var(--stacco-sezione); }");
        // Sopra la carta del piano la cascata non si puo' chiedere: una regola con un fratello («.card h3 + ul») nomina ogni
        // carta, e Cascade non la sa valutare. Si guarda la regola: il 69 l'ha misurato il browser, prima e dopo.
        String foglio = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        // «Attività recenti» isola i suoi strati dal 03/11, per la foto dello stacco dietro al contenuto: lo stacco resta.
        assertThat(foglio).contains("#sezione-allenamenti { margin-top: var(--stacco-sezione); isolation: isolate; }")
                // Dal 02/11 sera il piano torna allo stacco delle sezioni, sotto l'ultima carta in programma come sopra la testata
                // (Luca: «metti lo stacco di 69 tra l'ultima scheda in programma e la scheda sotto»).
                .contains("#sezione-programma { margin-top: var(--stacco-sezione); isolation: isolate; }");
    }
}
