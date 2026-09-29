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
 * <p><b>Dal 25/09 il tipo viene prima del giorno</b>, ed e' la scelta della pagina C del mock: il
 * foglio «Fissa una gara o un evento» ha tre passi per una gara o un test e uno solo per un rientro,
 * un intervento o altro, quindi la prima domanda e' quella che decide quante ne seguono. Il giorno
 * resta la prima cosa da SCRIVERE, subito sotto e nella sua scatola con il bordo dell'accento; e
 * prima di tutte le domande del programma.
 */
class TheKindComesFirstThenTheDayTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/ProgrammeController.java");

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
    @DisplayName("prima il tipo, poi il giorno e il nome, poi il programma")
    void theKindComesFirstThenTheDay() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int kinds = page.indexOf("<fieldset class=\"programme-kinds\">");
        int when = page.indexOf("<fieldset class=\"programme-when\">");
        int day = page.indexOf("id=\"event-day\"");
        int name = page.indexOf("id=\"event-title\"");
        int goals = page.indexOf("<fieldset class=\"programme-goals\">");
        int days = page.indexOf("<fieldset class=\"programme-days-choice\">");

        assertThat(kinds).as("il tipo, a pastiglie").isGreaterThan(0);
        assertThat(when).as("poi il riquadro della data").isGreaterThan(kinds);
        assertThat(day).as("la data e' il primo campo del riquadro").isGreaterThan(when);
        assertThat(name).as("e il nome viene dopo la data").isGreaterThan(day);
        assertThat(goals).as("le domande del programma vengono dopo").isGreaterThan(name);
        assertThat(days).isGreaterThan(goals);
    }

    /**
     * <b>Senza scatola</b> dal 29/09: «elimina anche questa scheda verdina» (Luca, sulla data al passo 1). Era un bordo e
     * una faccia dell'accento, sulla data e sul riepilogo del passo 3; quello che dice «questa parte conta» e' ora il
     * titolo nell'accento, la voce e non la cornice.
     */
    @Test
    @DisplayName("la data e il riepilogo non hanno una scatola; il titolo della data resta nell'accento")
    void theRaceBoxHasNoFrame() throws IOException {
        String css = withoutCodeComments(
                read(Path.of("src/main/resources/static/css/app.css")));

        assertThat(css).doesNotContain(".programme-when,\n.programme-recap {");
        int when = css.indexOf(".programme-when {");
        assertThat(css.substring(when, css.indexOf('}', when))).contains("border: 0;").doesNotContain("background");
        int recap = css.indexOf(".programme-recap {");
        assertThat(css.substring(recap, css.indexOf('}', recap))).doesNotContain("border").doesNotContain("background");
        assertThat(css).contains(".programme-setup .programme-when > legend { color: var(--accent-text); }");
    }

    /**
     * Il nome più la data <b>sono</b> una data segnata: scriverla qui vuol dire che la gara si vede
     * nel mese, nella striscia e nei riquadri del coach senza che l'atleta la ribatta.
     *
     * <p>Solo se non arriva di là: chi entra dalla riga del calendario porta già l'id della gara, e
     * segnarne una seconda con lo stesso giorno sarebbe la stella doppia sul mese e due nomi per la
     * stessa domenica.
     */
    @Test
    @DisplayName("il nome segna la gara sul calendario, e solo se non viene di lì")
    void theNameMarksTheRaceOnTheCalendar() throws IOException {
        String page = withoutMarkupComments(read(PAGE));
        String controller = withoutCodeComments(read(CONTROLLER));

        assertThat(page)
                .as("il campo c'è, ed è obbligatorio come la data")
                .contains("id=\"event-title\" name=\"title\"")
                .contains("th:maxlength=\"${T(app.hybrx.dto.TextLimits).EVENT_TITLE}\" required");
        int unless = page.indexOf("<th:block th:unless=\"${fromEvent}\">", page.indexOf("programme-when"));
        assertThat(unless)
                .as("e non si richiede a chi arriva dal calendario, dove il nome c'è già")
                .isGreaterThan(0)
                .isLessThan(page.indexOf("id=\"event-title\""));

        assertThat(controller).contains("@RequestParam(required = false) String title");
        /*
          SI SEGNA SEMPRE, e non solo quando il nome arriva. Era scritto come un "se": il nome e' un
          campo del modulo, e un piano aperto senza quel campo - o con il campo vuoto - nasceva verso
          una gara che per il resto dell'applicazione non esisteva. Riportato cosi': "un piano per
          una gara non genera l'icona della stella in calendario ne' il promemoria in homepage".

          Quello che resta fermo e' che il nome scritto dall'atleta vinca sul ripiego, e che si passi
          dal servizio che scrive le date segnate ovunque - markOnce invece di add, perche' aprire
          due volte lo stesso piano segnava la stessa gara due volte.
        */
        /*
          Il ripiego sta in nameFor: da quando il modulo fissa anche un rientro o un intervento, la
          stessa scelta serve a due chiamate con due chiavi diverse - "programme.goal.<gara>" qui,
          "event.kind.<tipo>" per una data che un programma non ce l'ha. Scritta due volte sarebbe la
          meta' che il giorno in cui cambia resta indietro.
        */
        assertThat(controller)
                .as("il nome dell'atleta quando c'e', quello del tipo di gara quando non c'e'")
                .contains("nameFor(title, \"programme.goal.\"")
                .contains("if (written != null && !written.isBlank())")
                .contains("return messages.getMessage(fallbackKey, null, fallbackKey,");
        assertThat(controller)
                .as("con lo stesso servizio che scrive le date segnate ovunque, e una volta sola")
                .contains("events.markOnce(currentUser.get().id(), day, marked,")
                .as("e il tipo e' quello scelto nel modulo, che senza scelta resta la gara")
                .contains("kind.isBlank() ? EventKind.RACE");
    }
}
