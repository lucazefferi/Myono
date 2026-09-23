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
 * Il filtro della chat misurato su domande vere, non su parole.
 *
 * <p>Scan di produzione S-061: il filtro rifiutava le domande piu' frequenti che si fanno a un
 * allenatore - <i>«Mi fa male il ginocchio»</i>, <i>«Come faccio a dimagrire?»</i>, <i>«E domani cosa
 * faccio?»</i> - e rispondeva «non sono un motore di ricerca». Sul banco, 5 domande realistiche su 20
 * passavano. Le prove che c'erano controllavano una lista di frasi scelte da chi aveva scritto la
 * lista delle parole, quindi andavano d'accordo per costruzione.
 *
 * <p>Qui le frasi stanno in due file, {@code coach-topic/allowed.txt} e {@code blocked.txt}, e la
 * prova le passa tutte e riporta <b>tutte</b> quelle sbagliate in una volta: un filtro si corregge
 * guardando l'elenco intero dei suoi errori, non il primo. {@code blocked.txt} contiene ogni caso
 * «Block» di {@code docs/prodotto/MODELLO.md} (§10), cosi' allargare il vocabolario non puo' riaprire un buco
 * gia' chiuso.
 */
class CoachTopicCorpusTest {

    private static final Path CORPUS = Path.of("src/test/resources/coach-topic");

    private final CoachTopicPolicy policy = new CoachTopicPolicy();

    @Test
    @DisplayName("ogni domanda da allenatore del corpus arriva al coach")
    void everyRealQuestionIsAllowed() throws IOException {
        List<String> refused = lines("allowed.txt").stream()
                .filter(question -> !policy.allows(question))
                .toList();
        assertThat(refused).as("domande vere rifiutate dal filtro").isEmpty();
    }

    @Test
    @DisplayName("ogni richiesta fuori perimetro del corpus resta fuori")
    void everyOffTopicRequestIsRefused() throws IOException {
        List<String> admitted = lines("blocked.txt").stream()
                .filter(policy::allows)
                .toList();
        assertThat(admitted).as("richieste fuori perimetro ammesse dal filtro").isEmpty();
    }

    private static List<String> lines(String file) throws IOException {
        return Files.readAllLines(CORPUS.resolve(file), StandardCharsets.UTF_8).stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .toList();
    }
}
