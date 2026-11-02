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
    @DisplayName("«In programma», «Piano di allenamento», «Attività recenti», ognuno sopra le sue carte")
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
        assertThat(headings).containsExactly("In programma", "Piano di allenamento", "Attività recenti");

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
        assertThat(main.indexOf("<div id=\"nutrition\"")).isLessThan(main.indexOf(">Attività recenti</h2>"));
        assertThat(main.indexOf(">Attività recenti</h2>")).isLessThan(main.indexOf("id=\"sezione-allenamenti\""));

        String programme = TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-programma\"");
        assertThat(programme).as("la carta del programma non ripete il suo nome").doesNotContain("home-section-title");
        assertThat(programme).contains("aria-labelledby=\"sezione-programma-titolo\"");
        assertThat(main).contains("id=\"sezione-programma-titolo\"");

        assertThat(TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-oggi\""))
                .as("«Oggi» tiene il suo titolo dentro la carta").contains("class=\"home-section-title\"");
    }

    /**
     * «Allenamenti» fuori anche lui (Luca, 03/10: <i>«titolo oggi in carta, allenamento fuori»</i>). Sul modello della prova
     * la sezione non si disegna, perche' l'atleta non ha allenamenti: e' il foglio che lo dice, sopra alla sezione e fuori.
     */
    @Test
    @DisplayName("«Allenamenti» e' un titolo fuori dalla sua carta, e la carta non lo ripete")
    void theWorkoutsHeadingIsOutside() throws Exception {
        String page = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/dashboard/index.html")).replaceAll("(?s)<!--.*?-->", "");
        int heading = page.indexOf("<h2 class=\"home-heading\" id=\"sezione-allenamenti-titolo\"");
        int section = page.indexOf("<section class=\"card home-section\" id=\"sezione-allenamenti\"");
        assertThat(heading).isPositive().isLessThan(section);
        assertThat(page.substring(section, page.indexOf("</section>", section)))
                .doesNotContain("home-section-title");
    }
}
