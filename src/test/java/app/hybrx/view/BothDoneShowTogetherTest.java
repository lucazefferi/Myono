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
     * Il selettore passa dal genitore, e non è stile: la regola che riguarda questa voce è scritta su
     * {@code .week-sport > .week-sport-item}, che vale due classi — una sola non la batte. Visto
     * rendendo: la linea c'era e il cerchio no.
     *
     * <p>E l'anello è un'<b>ombra interna</b>, non il bordo. Il bordo qui è largo 1,5 pixel e non è
     * decorativo: esiste trasparente su tutte le voci per pareggiare i riquadri interni, ed è ciò che
     * fa cadere le due spunte sulla stessa verticale. Ingrossarlo — <i>"ispessisci leggermente i
     * bordi del cerchio sotto"</i> — sposterebbe l'ancoraggio della spunta di mezzo pixel, cioè
     * scioglierebbe proprio la cosa che quel bordo serve a tenere. Un'ombra dipinge senza occupare.
     */
    @Test
    @DisplayName("il contorno si accende davvero, e senza toccare la scatola")
    void theRingActuallyWins() throws IOException {
        String css = withoutCodeComments(read(CSS));

        assertThat(css)
                .as("due classi come la regola del genitore, se no non vince")
                .contains(".week-sport > .week-sport-done {");
        int rule = css.indexOf(".week-sport > .week-sport-done {");
        String block = css.substring(rule, css.indexOf('}', rule));
        assertThat(block)
                .contains("border-radius: 50%")
                .as("dipinto con un'ombra interna: il bordo tiene allineate le spunte e non si tocca")
                .contains("box-shadow: inset 0 0 0 2px var(--accent)")
                .as("alta quanto il cerchio, se no e' un'ellisse")
                .contains("height: var(--week-disc)");
        assertThat(block)
                .as("e la larghezza del bordo resta quella di tutte le voci")
                .doesNotContain("border-width");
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
                .contains("top: -11px")
                .contains("background: var(--accent)");
        // "Smussa un po' gli spigoli che si creano fra la linea e i bordi dei cerchi": la linea
        // ENTRA nei due cerchi invece di fermarsi al loro bordo. Una linea che finisce dove comincia
        // una curva fa due angoli acuti, uno per lato - sono quelli gli spigoli. Il raccordo finisce
        // sotto l'anello, che e' pieno e dello stesso colore.
        assertThat(block)
                .as("alta piu' dello spazio che deve coprire, cosi' i raccordi finiscono sotto"
                        + " gli anelli invece di incontrarli")
                .contains("height: 13px")
                .contains("border-radius: 999px");
    }
}
