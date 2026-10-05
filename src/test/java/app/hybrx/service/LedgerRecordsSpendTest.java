package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni chiamata pagata dice anche quanto e' costata, non solo che c'e' stata.
 *
 * <p>Il registro sapeva rispondere a <i>"quante chiamate ha fatto questo atleta oggi"</i> e non a
 * <i>"quanto e' costato"</i>: i tetti contano righe, e una riga poteva essere una domanda da poche
 * centinaia di token o una foto da venticinquemila. Chiesto per poter fare l'analisi leggendo il
 * database e per poter poi scegliere un tetto sui token.
 *
 * <p>Quello che questo test tiene in piedi non e' la scrittura - quella e' una riga di SQL - ma il
 * fatto che <b>nessun chiamante venga dimenticato</b>. Un registro completo al novanta per cento e'
 * peggio di uno vuoto: sembra una risposta e non lo e', e la categoria che manca e' invisibile
 * proprio quando la si somma alle altre.
 */
class LedgerRecordsSpendTest {

    /** Ogni servizio che chiede una risposta al modello e paga per averla. */
    private static final List<String> BILLED = List.of(
            "ChatService",
            "OneShotCoach",
            "MealEstimateService",
            "GoalTextReader",
            "GymPlanWriter",
            "GymPlanFromCatalog",
            "GymWordsReader",
            // Mancava, e paga anche lui (corsia di servizio): trovato dall'architetto del lotto 5 del catalogo, 05/10.
            "ExerciseReader",
            "PlanProposalService",
            "DietVisionService",
            "ScheduleVisionService",
            "PhotoReadingService",
            "ChatCompactionService",
            "SelfReportNotes");

    @Test
    @DisplayName("ogni servizio che paga una chiamata ne registra il costo")
    void nobodyIsForgotten() throws IOException {
        for (String service : BILLED) {
            assertThat(sourceOf(service))
                    .as("%s prende la risposta e scrive nel registro quanto e' costata", service)
                    .contains("budget.recordSpend(");
        }
    }

    /**
     * E la registrazione avviene <em>dopo</em> la risposta, mai al posto della prenotazione.
     *
     * <p>La riga nasce prima che la chiamata parta, di proposito: un provider che fallisce sempre
     * sta comunque consumando i tentativi dell'atleta, ed e' il caso che il tetto deve prendere. Ne
     * segue che i token non possono essere scritti li' - non esistono ancora - e che una chiamata
     * fallita resta a null, che e' il valore vero.
     */
    @Test
    @DisplayName("il costo si scrive dopo la risposta, non alla prenotazione")
    void theSpendIsWrittenAfterTheAnswer() throws IOException {
        for (String service : BILLED) {
            String source = sourceOf(service);
            // Several names for the same act since the September 2026 audit (M-7): the lanes each
            // got a reservation that counts and records under one lock, and the note reading got
            // its own lane with S-053, the work nobody asked for with S-113. Whichever it is, it is
            // the line that must come first.
            int reserved = List.of("budget.recordCall(", "budget.reserve(",
                            "budget.reservePhoto(", "budget.reserveAdvice(",
                            "budget.reserveNoteRead(", "budget.reserveService(").stream()
                    .mapToInt(name -> indexOrMax(source, name))
                    .min()
                    .orElse(Integer.MAX_VALUE);
            int spent = source.indexOf("budget.recordSpend(");

            assertThat(reserved)
                    .as("%s prenota la riga prima di chiamare il modello", service)
                    .isLessThan(Integer.MAX_VALUE);
            assertThat(spent)
                    .as("%s scrive il costo dopo aver prenotato, non prima", service)
                    .isGreaterThan(reserved);
        }
    }

    private static int indexOrMax(String source, String needle) {
        int at = source.indexOf(needle);
        return at < 0 ? Integer.MAX_VALUE : at;
    }

    /**
     * Il sorgente senza commenti.
     *
     * <p>Diversi di questi file spiegano sopra alla chiamata perche' la riga si scrive prima, e
     * quelle spiegazioni nominano i metodi. Una ricerca ingenua leggerebbe la spiegazione invece
     * del codice - la settima volta che questo progetto ci inciampa.
     */
    private static String sourceOf(String service) throws IOException {
        return Files.readString(
                        Path.of("src/main/java/app/hybrx/service/" + service + ".java"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//.*$", "");
    }
}
