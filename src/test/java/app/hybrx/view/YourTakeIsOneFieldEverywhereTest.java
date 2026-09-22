package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Tue considerazioni» è un campo solo, disegnato in un posto solo.
 *
 * <p>Chiesto così: <i>«Tutti devono indicare anche le considerazioni dell'utente, "tue
 * considerazioni", chiuso di default ed espandibile»</i>. Il <i>tutti</i> sono le voci dello
 * storico che verranno — record, gare, test, allenamenti, infortuni — più i posti in cui oggi
 * l'atleta scrive già di suo pugno. Cinque copie sono cinque cose da tenere in pari, e la prima che
 * si sposta senza le altre è la stessa domanda con due facce nella stessa applicazione.
 *
 * <p>Due cose sorvegliate, e la seconda è quella che fa male:
 *
 * <ul>
 *   <li><b>Chiuso di default.</b> Un'area di testo aperta su ogni riga di uno storico è una pagina
 *       che sembra chiedere di compilarla. Un {@code <details>} senza {@code open}.</li>
 *   <li><b>Nessun vincolo del browser lì dentro.</b> Un controllo dentro a un {@code <details>}
 *       chiuso che il browser vuole rifiutare non lo può nemmeno mettere a fuoco per dirlo: scrive
 *       <i>«An invalid form control … is not focusable»</i> in console e l'invio non parte, senza
 *       un messaggio da nessuna parte. È costato una volta, su un riposo di 20 secondi contro uno
 *       {@code step="15"} quattro esercizi più in basso. {@code maxlength} è l'unico ammesso,
 *       perché non rifiuta: taglia.</li>
 * </ul>
 */
class YourTakeIsOneFieldEverywhereTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/your-take.html");

    @Test
    @DisplayName("è un <details> senza open: si apre chi ha qualcosa da dire")
    void itIsClosedUntilSomebodyOpensIt() throws IOException {
        String source = stripComments(Files.readString(FRAGMENT));

        assertThat(source).contains("<details th:fragment=\"take(");
        assertThat(source)
                .as("aperto di default, una pagina di considerazioni vuote sembra un modulo da"
                        + " compilare")
                .doesNotContain("open>")
                .doesNotContain("open=");
    }

    @Test
    @DisplayName("e non porta nessun vincolo che il browser possa rifiutare senza poterlo dire")
    void nothingInsideCanRefuseTheFormSilently() throws IOException {
        String source = stripComments(Files.readString(FRAGMENT));

        for (String attribute : new String[] {"required", "pattern=", "min=", "max=", "step=",
                "minlength=", "type=\"email\"", "type=\"number\""}) {
            assertThat(source)
                    .as(attribute + " dentro a una piega chiusa rifiuta il modulo e non lo può dire")
                    .doesNotContain(attribute);
        }
        assertThat(source)
                .as("maxlength sì: non rifiuta, taglia")
                .contains("th:maxlength=");
    }

    /** Il commento spiega perché quei vincoli non devono esserci, quindi li nomina tutti. */
    private static String stripComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }
}
