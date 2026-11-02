package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>I titoli bianchi fra le carte della home</b> (Luca, 03/10: <i>«Separa le card qua con testo bianco come in esempio "in
 * programma" "alimentazione" "piano di allenamento"»</i>, dal mock del 22/09). Fuori dalle carte, ognuno sopra le carte di cui
 * parla; e la carta del programma non ripete il suo nome dentro, perche' il titolo fuori lo dice gia'.
 */
class TheHomeHasHeadingsBetweenItsCardsTest {

    private static final Pattern HEADING = Pattern.compile("<h2 class=\"home-heading\"[^>]*>([^<]+)</h2>");

    @Test
    @DisplayName("«In programma» e «Piano di allenamento», ognuno sopra le sue carte")
    void eachHeadingSitsOverItsCards() throws Exception {
        String main = new HomePages().render(Map.of());

        List<String> headings = new ArrayList<>();
        Matcher m = HEADING.matcher(main);
        while (m.find()) {
            headings.add(m.group(1).trim());
        }
        // Dal 05/10 il piano sta sopra al cibo (Luca: «sposta intero box piano di allenamento sopra a nutrizione»). E dal
        // 06/10 «Attività recenti» c'è anche su questa home senza storico: dentro c'è «Registra un allenamento».
        // Dal 02/11 «Alimentazione» non è un titoletto: lo dice la carta con la padella in testa al monitor.
        assertThat(headings).as("dal 02/11 «Attività recenti» è dentro la sua carta").containsExactly("In programma", "Piano di allenamento");

        int planned = main.indexOf(">In programma</h2>");
        int food = main.indexOf("<div id=\"nutrition\"");
        int plan = main.indexOf(">Piano di allenamento</h2>");
        // Le carte del giorno programmato piu' vicino stanno sotto «In programma» quando c'e' un giorno programmato
        // (week-strip :: today); questa home non ne ha, e il giorno toccato si apre sotto la settimana (04/10).
        int today = main.indexOf("week-today");
        if (today >= 0) {
            assertThat(planned).isLessThan(today);
            assertThat(today).isLessThan(food);
        }
        assertThat(planned).isLessThan(food);
        assertThat(main.indexOf("week-plans")).as("i giorni da toccare, sotto la settimana").isGreaterThan(plan);
        assertThat(plan).isLessThan(main.indexOf("id=\"sezione-programma\""));
        assertThat(main.indexOf("id=\"sezione-programma\"")).isLessThan(food);
        assertThat(main.indexOf("<div id=\"nutrition\"")).isLessThan(main.indexOf("id=\"sezione-allenamenti\""));

        String programme = TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-programma\"");
        assertThat(programme).as("la carta del programma non ripete il suo nome").doesNotContain("home-section-title");
        assertThat(programme).contains("aria-labelledby=\"sezione-programma-titolo\"");
        assertThat(main).contains("id=\"sezione-programma-titolo\"");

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
        String page = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/dashboard/index.html")).replaceAll("(?s)<!--.*?-->", "");
        int section = page.indexOf("<section class=\"card home-section\" id=\"sezione-allenamenti\"");
        assertThat(section).isPositive();
        assertThat(page.substring(section, page.indexOf("</section>", section)))
                .contains("<h2 class=\"home-section-title\" id=\"sezione-allenamenti-titolo\"");
        assertThat(page).doesNotContain("<h2 class=\"home-heading\" id=\"sezione-allenamenti-titolo\"");
    }

    /** Luca, 02/11: «il titolo attività recenti deve essere bianco» - dentro la carta prendeva l'accento di «Oggi». */
    @Test
    @DisplayName("«Attività recenti» è bianco dentro la sua carta, «Oggi» resta nell'accento")
    void theWorkoutsHeadingIsWhite() throws Exception {
        Cascade css = Cascade.app();
        Cascade.Winner recent = css.winner(Cascade.chain("html", "body", "main", "section#sezione-allenamenti.card.home-section",
                "h2#sezione-allenamenti-titolo.home-section-title"), "color", Cascade.Context.PHONE);
        Cascade.Winner today = css.winner(Cascade.chain("html", "body", "main", "section#sezione-oggi.card.home-section",
                "h2#sezione-oggi-titolo.home-section-title"), "color", Cascade.Context.PHONE);
        assertThat(recent.value()).isEqualTo("var(--ink)");
        assertThat(today.value()).isEqualTo("var(--accent-text)");
    }
}
