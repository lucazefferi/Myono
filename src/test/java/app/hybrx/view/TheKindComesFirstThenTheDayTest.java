package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il foglio chiede prima che cos'e', poi il giorno - e il giorno si vede che conta.
 *
 * <p><b>Segnalato cerchiando il campo:</b> <i>"Giorno della gara deve essere prima informazione da
 * inserire ed evidenziala un po' di più altrimenti rischiamo che uno non la inserisca"</i>, e subito
 * dopo <i>"e fai inserire un nome alla gara"</i>.
 *
 * <p>La data stava sotto le pastiglie della disciplina e aveva l'aspetto di ogni altro campo — un
 * rettangolo in mezzo a una colonna di rettangoli, con dentro un valore già scritto. Un valore già
 * scritto è proprio il caso in cui un campo non si tocca: si legge «13 dic 2026», sembra una
 * risposta, si va avanti. Ed è l'unico valore da cui esce tutto il resto: quante settimane ci sono,
 * dove cade il taper, quanto può allungarsi la base. Sbagliarla non dà errore, dà un programma
 * sbagliato.
 *
 * <p><b>Dal 25/09 il tipo viene prima del giorno</b>, ed e' la scelta della pagina C del mock: il tipo
 * cambia cosa se ne fa il coach. Il giorno resta la prima cosa da SCRIVERE, subito sotto. Dal 03/10 il
 * foglio e' un passo solo: le domande del programma stanno in «Nuovo piano», e qui non tornano. Dal 24/10 i tipi sono
 * cinque tessere con la loro sagoma, su una riga («Vorrei cambiare questa schermata per renderlo più mobile friendly»),
 * e i campi stanno in un frammento (eventFields) che il foglio che corregge una data usa uguale: gli id li fa idPrefix.
 */
class TheKindComesFirstThenTheDayTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    @Test
    @DisplayName("prima il tipo, poi il giorno e il nome, e nessuna domanda del programma")
    void theKindComesFirstThenTheDay() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        // Dal 24/10 il fieldset ha anche event-kinds (le cinque tessere): si cerca la prima classe.
        int kinds = page.indexOf("<fieldset class=\"programme-kinds ");
        int when = page.indexOf("<fieldset class=\"programme-when\">");
        int day = page.indexOf("th:id=\"${idPrefix} + 'day'\"");
        int name = page.indexOf("th:id=\"${idPrefix} + 'title'\"");

        assertThat(kinds).as("il tipo, a tessere").isGreaterThan(0);
        assertThat(when).as("poi il riquadro della data").isGreaterThan(kinds);
        assertThat(day).as("la data e' il primo campo del riquadro").isGreaterThan(when);
        assertThat(name).as("e il nome viene dopo la data").isGreaterThan(day);
        String sheet = page.substring(page.indexOf("th:fragment=\"eventSheet\""));
        assertThat(sheet)
                .as("le domande del programma stanno in «Nuovo piano», non nel foglio della data")
                .doesNotContain("name=\"goal\"").doesNotContain("name=\"daysPerWeek\"")
                .doesNotContain("formaction");
    }

    /**
     * <b>Senza scatola</b> dal 29/09: «elimina anche questa scheda verdina» (Luca, sulla data al passo 1). Era un bordo e
     * una faccia dell'accento, sulla data e sul riepilogo del passo 3; quello che dice «questa parte conta» e' ora il
     * titolo nell'accento, la voce e non la cornice.
     */
    @Test
    @DisplayName("la data non ha una scatola; il titolo della data resta nell'accento")
    void theRaceBoxHasNoFrame() throws IOException {
        String css = withoutCodeComments(
                read(Path.of("src/main/resources/static/css/app.css")));

        int when = css.indexOf(".programme-when {");
        assertThat(css.substring(when, css.indexOf('}', when))).contains("border: 0;").doesNotContain("background");
        assertThat(css).as("e il riepilogo del passo 3 se n'e' andato con il passo, il 03/10")
                .doesNotContain(".programme-recap");
        assertThat(css).contains(".programme-setup .programme-when > legend { color: var(--accent-text); }");
    }

    /**
     * Il nome più la data <b>sono</b> una data segnata: scriverla qui vuol dire che la gara si vede
     * nel mese, nella striscia e nei riquadri del coach senza che l'atleta la ribatta. Obbligatorio
     * sempre, dal 03/10: nessuno arriva piu' al foglio da una gara gia' segnata. Che un piano con lo
     * scopo «Gara» segni la sua gara lo prova {@code app.hybrx.service.APlanMarksItsRaceTest}.
     */
    @Test
    @DisplayName("il nome segna la gara sul calendario, ed e' obbligatorio")
    void theNameMarksTheRaceOnTheCalendar() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .as("il campo c'è, ed è obbligatorio come la data")
                .contains("th:id=\"${idPrefix} + 'title'\" name=\"title\"")
                .contains("th:maxlength=\"${T(app.hybrx.dto.TextLimits).EVENT_TITLE}\" required")
                .doesNotContain("fromEvent");
    }
}
