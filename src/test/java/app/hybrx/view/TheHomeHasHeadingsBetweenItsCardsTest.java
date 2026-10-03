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
    @DisplayName("«In programma», «Alimentazione», «Piano di allenamento», ognuno sopra le sue carte")
    void eachHeadingSitsOverItsCards() throws Exception {
        String main = new HomePages().render(Map.of());

        List<String> headings = new ArrayList<>();
        Matcher m = HEADING.matcher(main);
        while (m.find()) {
            headings.add(m.group(1).trim());
        }
        assertThat(headings).containsExactly("In programma", "Alimentazione", "Piano di allenamento");

        int planned = main.indexOf(">In programma</h2>");
        int food = main.indexOf(">Alimentazione</h2>");
        int plan = main.indexOf(">Piano di allenamento</h2>");
        assertThat(planned).isLessThan(main.indexOf("week-plans"));
        assertThat(main.indexOf("week-plans")).isLessThan(food);
        assertThat(food).isLessThan(main.indexOf("<div id=\"nutrition\""));
        assertThat(main.indexOf("<div id=\"nutrition\"")).isLessThan(plan);
        assertThat(plan).isLessThan(main.indexOf("id=\"sezione-programma\""));

        String programme = TemplatePages.element(main, "<section class=\"card home-section\" id=\"sezione-programma\"");
        assertThat(programme).as("la carta del programma non ripete il suo nome").doesNotContain("home-section-title");
        assertThat(programme).contains("aria-labelledby=\"sezione-programma-titolo\"");
        assertThat(main).contains("id=\"sezione-programma-titolo\"");
    }
}
