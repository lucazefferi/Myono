package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due attività fatte nello stesso giorno si vedono come due, e si vede che sono dello stesso giorno.
 *
 * <p><b>Segnalato così:</b> <i>"pallino colorato su entrambe le icone delle attività completate"</i>
 * — e poi, guardandolo: <i>"anzi, le altre attività completate mettile in un cerchio attorno, stesso
 * colore del pallino, collegato da una linea al pallino, per far capire che sono collegate"</i>.
 *
 * <p>Il giorno ha <b>un</b> cerchio pieno — la disciplina principale — e le altre stavano sotto come
 * sagome nude: due attività fatte lo stesso giorno si leggevano come una fatta e una no.
 *
 * <p>La seconda richiesta dice perché riempirle tutte non andava bene: <b>due pieni identici sono due
 * giorni, non un giorno con due cose dentro.</b> Il contorno dice «stessa famiglia», la linea dice
 * «stessa giornata». E il pieno resta il segno del giorno, uno per colonna: se lo prendessero in tre,
 * la colonna perderebbe il suo punto di lettura.
 */
class BothDoneShowTogetherTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutCodeComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("una disciplina fatta porta la sua classe, e non è quella della saltata")
    void aDoneDisciplineIsMarked() throws IOException {
        assertThat(read(STRIP).replaceAll("(?s)<!--.*?-->", ""))
                .contains("${sport.missed()} ? 'week-sport-missed'")
                .contains("(${sport.done()} ? 'week-sport-done' : '')");
    }

    /**
     * Il selettore passa dal genitore, e non è stile: il bordo trasparente è scritto su
     * {@code .week-sport > .week-sport-item}, che vale due classi — una sola non lo accende. Visto
     * rendendo: la linea c'era e il cerchio no.
     */
    @Test
    @DisplayName("il contorno si accende davvero: il selettore batte quello che lo spegneva")
    void theRingActuallyWins() throws IOException {
        String css = withoutCodeComments(read(CSS));

        assertThat(css)
                .as("due classi come la regola che mette il bordo trasparente, se no non vince")
                .contains(".week-sport > .week-sport-done {");
        int rule = css.indexOf(".week-sport > .week-sport-done {");
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .contains("border-radius: 50%")
                .contains("border-color: var(--accent)")
                .as("alta quanto il cerchio, se no e' un'ellisse")
                .contains("height: var(--week-disc)");
    }

    /**
     * La linea solo dentro un giorno con il cerchio pieno: senza, salirebbe verso una sagoma vuota e
     * direbbe che sono collegate a qualcosa che non è successo.
     */
    @Test
    @DisplayName("la linea lega la sagoma al pallino, e solo dove il pallino c'è")
    void theLineOnlyRunsWhereThereIsADotToRunTo() throws IOException {
        String css = withoutCodeComments(read(CSS));

        assertThat(css).contains(".week-day.day-done .week-sport-done::before {");
        int rule = css.indexOf(".week-day.day-done .week-sport-done::before {");
        String block = css.substring(rule, css.indexOf('}', rule));
        assertThat(block)
                .contains("position: absolute")
                .as("sale verso il cerchio, non scende")
                .contains("top: -9px")
                .contains("background: var(--accent)");
    }
}
