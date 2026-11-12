package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Le carte «In programma · oggi» si aprono toccando la carta, non solo la V</b> (Luca, 30/09: <i>«devono espandersi cliccandoci
 * sopra, non solo cliccando la V»</i>). Prima il dito prendeva la sola V, 44 punti nell'angolo. Ora app.js passa il tocco sulla testata
 * della carta al {@code <summary>} della piega. Il legame e' fra due file, e si prova sui due lati: lo script cerca
 * {@code .week-plan > .card-head} e la piega {@code .next-planned-more} sua sorella, e le due carte che la home disegna cosi' - le
 * sedute di oggi e «Dettagli alimentazione» - hanno la testata e la piega figlie dirette della carta.
 */
class TheWholeCardOpensTest {

    @Test
    @DisplayName("lo script passa il tocco sulla testata alla V della piega, e salta i comandi")
    void theScriptForwardsTheTap() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(js).contains("event.target.closest('.week-plan > .card-head')")
                .contains("querySelector(':scope > .next-planned-more > summary')")
                .contains("event.target.closest('a, button, input, select, textarea, summary')");
    }

    @Test
    @DisplayName("le due carte hanno la testata e la piega figlie dirette della carta")
    void theCardsHaveTheShape() throws Exception {
        Pattern shape = Pattern.compile("(?s)class=\"card next-planned week-plan[^\"]*\"[^>]*>\\s*<div class=\"card-head\">.*?</div>\\s*"
                + "(?:<!--.*?-->\\s*)?<details class=\"next-planned-more\">");
        // Dal 02/11 la carta con la padella non si apre più: è la testata di «Alimentazione», e i pasti sono in una tessera sotto.
        for (String template : List.of("fragments/week-strip.html")) {
            String source = Files.readString(Path.of("src/main/resources/templates/" + template));
            assertThat(shape.matcher(source).find()).as(template).isTrue();
        }
    }
}
