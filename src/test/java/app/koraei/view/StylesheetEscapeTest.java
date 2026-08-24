package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessuna sequenza di fuga da linguaggio di programmazione dentro al foglio di stile.
 *
 * <p><b>Il difetto che ha prodotto questo controllo e' costato una regola intera, in silenzio, per
 * settimane.</b> Fra {@code .diet-empty} e {@code .agenda-hint} c'era una riga con scritto {@code
 * \n} - due caratteri, una barra rovesciata e una enne, finita li' da un'elaborazione di testo che
 * non l'aveva convertita in un a capo vero.
 *
 * <p>In CSS quella non e' spazzatura che il parser salta: {@code \n} e' un identificatore con la
 * lettera {@code n} scritta in fuga, quindi il browser leggeva un selettore, ci attaccava quello che
 * seguiva e otteneva {@code n .agenda-hint} - che non corrisponde a niente. La riga sotto l'agenda
 * era senza margine e senza dimensione del carattere, e sembrava una spaziatura sbagliata: e' cosi'
 * che e' stata segnalata, "lunedi' e' troppo attaccato alla frase sopra".
 *
 * <p>Quello che rende il difetto cattivo e' che non si vede: il file resta valido, le graffe restano
 * bilanciate, ogni altra regola funziona, e l'unica traccia e' una regola che non si applica. Questo
 * controllo costa una lettura di file e lo rende impossibile.
 */
class StylesheetEscapeTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /**
     * Le fughe da C e da Java, che in CSS vogliono dire un'altra cosa.
     *
     * <p>{@code \28FF} - la cella braille della presa - e' legittima e resta: e' una fuga CSS vera,
     * esadecimale. Quelle vietate sono le tre che un linguaggio di programmazione scrive per andare
     * a capo, tabulare e tornare a inizio riga.
     */
    @Test
    @DisplayName("nessun \\n, \\t o \\r letterale nel foglio di stile")
    void noProgrammingLanguageEscapesSurvivedIntoTheStylesheet() throws IOException {
        List<String> righe = Files.readAllLines(CSS, StandardCharsets.UTF_8);
        List<String> colpevoli = new ArrayList<>();

        for (int i = 0; i < righe.size(); i++) {
            String riga = righe.get(i);
            if (riga.contains("\\n") || riga.contains("\\t") || riga.contains("\\r")) {
                colpevoli.add("riga " + (i + 1) + ": " + riga.strip());
            }
        }

        assertThat(colpevoli)
                .as("una di queste vale un identificatore, e si mangia il selettore che segue")
                .isEmpty();
    }

    /**
     * E la regola che ne era stata mangiata, come prova del nove.
     *
     * <p>Non e' una duplicazione del controllo sopra: quello dice che il file non ha piu' quelle
     * sequenze, questo dice che la riga sotto l'agenda ha di nuovo il suo margine - i ventidue pixel
     * chiesti - e che sono davvero suoi e non di un selettore storpiato.
     */
    @Test
    @DisplayName("la riga sotto l'agenda ha il suo stacco, e il selettore e' il suo")
    void theAgendaHintKeepsItsOwnRule() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(css).contains("\n.agenda-hint { margin: 0 0 22px;");
    }
}
