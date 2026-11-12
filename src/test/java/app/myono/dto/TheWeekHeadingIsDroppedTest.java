package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>«Lettura della settimana» non si legge mai</b> (Luca, 10/10: <i>«togli sempre la frase "lettura della
 * settimana"»</i>). Il riquadro sotto l'anello chiedeva un titolo sopra ai punti, e il modello scriveva quello;
 * il titolo resta in molti commenti gia' salvati, quindi lo toglie il record che tutti attraversano. Le forme in
 * cui arriva: testo nudo fra due paragrafi (un {@code ###} che il filtro dei tag ha spogliato), un paragrafo o un
 * titolo suo, una riga in coda al verdetto. E la frase dentro a una frase resta.
 */
class TheWeekHeadingIsDroppedTest {

    private static String shown(String html) {
        return new BoxAdvice(html, Instant.EPOCH, LocalDate.EPOCH, false, 0, null).html();
    }

    @Test
    @DisplayName("the heading goes in every shape it arrives in")
    void theHeadingGoes() {
        assertThat(shown("<p>La settimana è completa.</p>\nLettura della settimana\n<p><strong>Bilancio</strong> — tutto fatto.</p>"))
                .doesNotContainIgnoringCase("lettura della settimana").contains("La settimana è completa.").contains("Bilancio");
        assertThat(shown("<p>Verdetto.</p><p>Lettura della settimana</p><p>Punto.</p>"))
                .isEqualTo("<p>Verdetto.</p><p>Punto.</p>");
        assertThat(shown("<p>Verdetto.</p><h4>Lettura della settimana:</h4><p>Punto.</p>"))
                .isEqualTo("<p>Verdetto.</p><p>Punto.</p>");
        assertThat(shown("<p>Verdetto.\nLettura della settimana</p><p>Punto.</p>"))
                .doesNotContainIgnoringCase("lettura della settimana");
        assertThat(shown("<p>Verdict.</p>\nWeek reading\n<p>Point.</p>")).doesNotContainIgnoringCase("week reading");
    }

    @Test
    @DisplayName("inside a sentence the words stay")
    void insideASentenceItStays() {
        String sentence = "<p>Nella lettura della settimana conta la corsa.</p>";
        assertThat(shown(sentence)).isEqualTo(sentence);
    }
}
