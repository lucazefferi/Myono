package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La gara è la prima cosa che il modulo chiede, e si vede che lo è.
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
 */
class TheRaceComesFirstTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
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
    @DisplayName("il giorno della gara viene prima della disciplina")
    void theRaceDayComesBeforeTheGoal() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int when = page.indexOf("<fieldset class=\"programme-when\">");
        int goals = page.indexOf("<fieldset class=\"programme-goals\">");
        int days = page.indexOf("<fieldset class=\"programme-days-choice\">");

        assertThat(when).as("il riquadro della gara c'è").isGreaterThan(0);
        assertThat(when).as("e apre il modulo").isLessThan(goals).isLessThan(days);
        assertThat(page.indexOf("id=\"race-on\""))
                .as("la data è il primo campo del riquadro")
                .isGreaterThan(when)
                .isLessThan(page.indexOf("id=\"race-name\""));
    }

    /**
     * Un bordo e una faccia, non un colore addosso al testo: il rosa qui dentro vuol dire «scelto» —
     * è la pastiglia accesa, il bordo del giorno di oggi — e tingere l'etichetta di un campo vuoto
     * direbbe che la risposta c'è già.
     */
    @Test
    @DisplayName("il riquadro della gara ha una cornice sua")
    void theRaceBoxIsFramed() throws IOException {
        String css = withoutCodeComments(
                read(Path.of("src/main/resources/static/css/app.css")));

        int rule = css.indexOf(".programme-when {");
        assertThat(rule).isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .contains("border: 1px solid var(--accent-line)")
                .as("e la faccia si ricalcola sull'elemento: un var() dentro una custom property si"
                        + " risolve dove la property è dichiarata")
                .contains("--solid: var(--accent-soft)");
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
                .contains("id=\"race-name\" name=\"raceName\"")
                .contains("th:maxlength=\"${T(app.hybrx.dto.TextLimits).RACE_NAME}\" required");
        assertThat(page)
                .as("e non si richiede a chi arriva dal calendario, dove il nome c'è già")
                .contains("<th:block th:unless=\"${fromEvent}\">");

        assertThat(controller).contains("@RequestParam(required = false) String raceName");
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
                .contains("nameFor(raceName, \"programme.goal.\" + chosen.get().messageSuffix())")
                .contains("if (written != null && !written.isBlank())")
                .contains("return messages.getMessage(fallbackKey, null, fallbackKey,");
        assertThat(controller)
                .as("con lo stesso servizio che scrive le date segnate ovunque, e una volta sola")
                .contains("events.markOnce(currentUser.get().id(), raceOn, marked,")
                .as("e il tipo e' quello scelto nel modulo, che senza scelta resta la gara")
                .contains("kind.isBlank() ? EventKind.RACE : EventKind.from(kind)");
        assertThat(controller)
                .as("e il blocco nasce legato a quella riga, non a nessuna")
                .contains("cycles.open(currentUser.get().id(), chosen.get(), raceOn, race,");
    }
}
