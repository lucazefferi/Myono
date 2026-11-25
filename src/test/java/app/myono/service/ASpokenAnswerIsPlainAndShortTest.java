package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Quello che il telefono legge ad alta voce è testo, ed è corto</b> (25/11, la chat vocale in prova).
 *
 * <p>Il prompt di un turno a voce chiede due-quattro frasi, ma quello che arriva al telefono può essere una risposta
 * fissa del server, una riscrittura, o un modello che non ha obbedito: un elenco di venti voci o una tabella letti da
 * una voce sono minuti in cui il microfono è chiuso. {@link CoachReplyRenderer#toSpokenText} parte dalla risposta
 * com'è salvata, quindi già controllata, e toglie quello che una voce non sa dire.
 */
class ASpokenAnswerIsPlainAndShortTest {

    private static final String REST = "Il resto lo trovi scritto in chat.";

    private final CoachReplyRenderer renderer = new CoachReplyRenderer();

    private String spoken(String markdown, int most) {
        return CoachReplyRenderer.toSpokenText(renderer.toSafeHtml(markdown), most, REST);
    }

    @Test
    @DisplayName("una risposta breve si legge tutta, senza segni e con l'apostrofo al suo posto")
    void aShortAnswerIsReadWhole() {
        assertThat(spoken("Ecco un'analisi: **cinque e venti** al chilometro, e il cuore *regge*.", 900))
                .isEqualTo("Ecco un'analisi: cinque e venti al chilometro, e il cuore regge.");
    }

    @Test
    @DisplayName("un titolo e le voci di un elenco diventano frasi, con la pausa fra una e l'altra")
    void headingsAndBulletsBecomeSentences() {
        String heard = spoken("""
                Il fiato regge.

                #### Come proteggerti

                - **Ritmo facile:** resta a sei al chilometro
                - **Volume:** non oltre otto chilometri
                """, 900);

        assertThat(heard).doesNotContain("#").doesNotContain("*").doesNotContain("<").doesNotContain("  ")
                .contains("Come proteggerti. Ritmo facile: resta a sei al chilometro. Volume: non oltre otto chilometri.")
                .doesNotContain(". .").doesNotContain(":.");
    }

    @Test
    @DisplayName("una tabella non si legge: se ne va con il suo contenuto")
    void aTableIsNotRead() {
        String heard = spoken("""
                Questa settimana:

                | Giorno | Seduta |
                |---|---|
                | Lunedì | Corsa |
                | Martedì | Palestra |

                In tutto due sedute.
                """, 900);

        assertThat(heard).contains("Questa settimana").contains("In tutto due sedute.")
                .doesNotContain("Lunedì").doesNotContain("Palestra").doesNotContain("|");
    }

    @Test
    @DisplayName("una risposta lunga si ferma alla fine di una frase, e dice che il resto è in chat")
    void aLongAnswerStopsAtASentence() {
        String heard = spoken("Prima frase corta. Seconda frase un poco più lunga della prima. Terza frase che non ci sta.",
                70);

        assertThat(heard).isEqualTo("Prima frase corta. Seconda frase un poco più lunga della prima. " + REST);

        String noStop = spoken("una sola frase lunghissima senza un punto che va avanti per molte parole di fila", 40);
        assertThat(noStop).as("senza una frase intera si taglia all'ultima parola, mai a metà di una")
                .isEqualTo("una sola frase lunghissima senza un." + " " + REST);
    }

    @Test
    @DisplayName("il punto di un numero non è la fine di una frase, nemmeno quando cade sul taglio")
    void theDotOfAFigureIsNotAStop() {
        // «5.» sono gli ultimi due caratteri che ci stanno: tagliato lì, il telefono leggeva «a cinque. Il resto…».
        String heard = spoken("Oggi vai piano. Poi domani corri a 5.20 al chilometro per mezz'ora.", 37);

        assertThat(heard).isEqualTo("Oggi vai piano. " + REST);
    }

    @Test
    @DisplayName("niente da leggere resta niente")
    void nothingStaysNothing() {
        assertThat(CoachReplyRenderer.toSpokenText(null, 900, REST)).isEmpty();
        assertThat(CoachReplyRenderer.toSpokenText("  ", 900, REST)).isEmpty();
    }
}
