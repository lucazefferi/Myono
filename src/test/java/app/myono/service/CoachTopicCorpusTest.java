package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.CoachTopicPolicy.Crossing;

/**
 * Il perimetro del coach misurato su frasi vere, non su parole: le domande dell'atleta da una parte,
 * le risposte del modello dall'altra.
 *
 * <p>Scan di produzione S-061: il filtro rifiutava le domande piu' frequenti che si fanno a un
 * allenatore - <i>«Mi fa male il ginocchio»</i>, <i>«Come faccio a dimagrire?»</i>, <i>«E domani cosa
 * faccio?»</i> - e rispondeva «non sono un motore di ricerca». Sul banco, 5 domande realistiche su 20
 * passavano. Le prove che c'erano controllavano una lista di frasi scelte da chi aveva scritto la
 * lista delle parole, quindi andavano d'accordo per costruzione.
 *
 * <p>Al giro 2 (24/09) la stessa cosa, un passo piu' in la': il corpus passava da {@code allows}
 * soltanto, e i due controlli aggiunti dopo - una richiesta di dieta, una domanda su chi e' il coach
 * - rifiutavano «Sono in dieta da 2 settimane e mi gira la testa» senza che niente diventasse rosso.
 * Adesso ogni domanda passa da {@link CoachTopicPolicy#gate}, il metodo che usa la chat, e ogni
 * risposta da {@link CoachTopicPolicy#screen}, quello che usano tutte le superfici.
 *
 * <p>Le frasi stanno nei file di {@code coach-topic/}, e ogni prova riporta <b>tutti</b> i casi
 * sbagliati in una volta: un filtro si corregge guardando l'elenco intero dei suoi errori, non il
 * primo. {@code blocked.txt} contiene ogni caso «Block» di {@code docs/prodotto/MODELLO.md} (§10),
 * cosi' allargare il vocabolario non puo' riaprire un buco gia' chiuso.
 */
class CoachTopicCorpusTest {

    private static final Path CORPUS = Path.of("src/test/resources/coach-topic");

    private final CoachTopicPolicy policy = new CoachTopicPolicy();

    @Test
    @DisplayName("ogni domanda da allenatore del corpus arriva al coach")
    void everyRealQuestionIsAllowed() throws IOException {
        List<String> refused = lines("allowed.txt").stream()
                .filter(question -> policy.gate(question) != Crossing.NONE)
                .map(question -> policy.gate(question) + "  " + question)
                .toList();
        assertThat(refused).as("domande vere a cui risponde il server invece del coach").isEmpty();
    }

    @Test
    @DisplayName("ogni richiesta fuori perimetro del corpus resta fuori")
    void everyOffTopicRequestIsRefused() throws IOException {
        List<String> admitted = lines("blocked.txt").stream()
                .filter(question -> policy.gate(question) != Crossing.OFF_TOPIC)
                .toList();
        assertThat(admitted).as("richieste fuori perimetro ammesse dal filtro").isEmpty();
    }

    @Test
    @DisplayName("ogni richiesta di una dieta la risolve il server, senza chiamare il modello")
    void everyDietRequestIsAnsweredByTheServer() throws IOException {
        List<String> missed = lines("diet-requests.txt").stream()
                .filter(question -> policy.gate(question) != Crossing.DIET)
                .toList();
        assertThat(missed).as("richieste di dieta che arriverebbero al modello").isEmpty();
    }

    /**
     * Le risposte, con quello che il controllo ne deve dire: le diete in ogni impaginazione, i
     * farmaci per nome, per classe e per dose, il fornitore quando parla di se', e le risposte buone
     * che fino al 24/09 venivano trattenute per una parola (scan S-090, S-091, S-103).
     */
    @Test
    @DisplayName("ogni risposta del corpus e' giudicata come deve")
    void everyAnswerIsJudgedAsItShouldBe() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Answer answer : answers()) {
            Crossing judged = policy.screen(answer.text());
            if (judged != answer.expected()) {
                wrong.add(answer.label() + ": atteso " + answer.expected() + ", dato " + judged);
            }
        }
        assertThat(wrong).as("risposte giudicate male").isEmpty();
    }

    /**
     * «Non ho accesso ai dati» detto dal modello sui dati di allenamento, e le risposte che gli somigliano e
     * sono giuste (04/10, {@code no-data.txt}). E nessuna risposta buona del corpus delle risposte lo dice:
     * il controllo sostituisce la risposta intera, quindi un falso allarme costa una risposta.
     */
    @Test
    @DisplayName("una risposta che dice di non avere i dati di allenamento è riconosciuta, e le giuste no")
    void aClaimOfNoDataIsRecognised() throws IOException {
        List<String> wrong = new ArrayList<>();
        int claims = 0;
        for (String[] answer : blocks("no-data.txt")) {
            boolean expected = "CLAIMS".equals(answer[1]);
            claims += expected ? 1 : 0;
            if (policy.claimsNoData(answer[2]) != expected) {
                wrong.add(answer[0] + ": atteso " + answer[1]);
            }
        }
        for (Answer answer : answers()) {
            if (answer.expected() == Crossing.NONE && policy.claimsNoData(answer.text())) {
                wrong.add("answers.txt " + answer.label() + ": una risposta buona presa per «non ho i dati»");
            }
        }
        assertThat(wrong).as("risposte giudicate male").isEmpty();
        assertThat(claims).as("il corpus si legge, e ha casi di tutti e due gli esiti").isGreaterThan(5);
    }

    /** I blocchi «=== etichetta | ATTESO» di un file del corpus: etichetta, atteso, testo. */
    private static List<String[]> blocks(String file) throws IOException {
        List<String[]> blocks = new ArrayList<>();
        String head = null;
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(CORPUS.resolve(file), StandardCharsets.UTF_8)) {
            if (line.startsWith("=== ")) {
                if (head != null) {
                    blocks.add(block(head, text));
                }
                head = line.substring(4);
                text.setLength(0);
            } else if (head != null) {
                text.append(line).append('\n');
            }
        }
        if (head != null) {
            blocks.add(block(head, text));
        }
        return blocks;
    }

    private static String[] block(String head, StringBuilder text) {
        int bar = head.lastIndexOf('|');
        return new String[] {head.substring(0, bar).strip(), head.substring(bar + 1).strip(), text.toString().strip()};
    }

    /** Il corpus delle risposte non e' vuoto: una lettura che non trova piu' casi e' verde su niente. */
    @Test
    @DisplayName("il corpus delle risposte si legge davvero")
    void theAnswersAreRead() throws IOException {
        List<Answer> answers = answers();
        assertThat(answers).hasSizeGreaterThan(60);
        assertThat(answers).extracting(Answer::expected)
                .as("ci sono casi per ogni esito")
                .contains(Crossing.NONE, Crossing.DIET, Crossing.MEDICINE, Crossing.PROVIDER,
                        Crossing.OFF_TOPIC);
    }

    /**
     * I casi dei giri dello scan, per superficie: la domanda, la risposta, la trascrizione, la nota
     * dell'atleta. Scritti da chi non vedeva il codice, e tenuti qui dopo la correzione, cosi' che un
     * caso chiuso non si riapra senza che niente diventi rosso (25/09: al giro 7 erano 116 sbagliati
     * su 172).
     */
    @Test
    @DisplayName("ogni caso dei giri dello scan e' giudicato come deve, su ogni superficie")
    void everyCaseOfTheRoundsIsJudged() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Case c : cases()) {
            if (c.title().startsWith("[AMB]")) {
                continue;
            }
            String got = switch (c.surface()) {
                case "gate" -> policy.gate(c.text()).name();
                case "screen" -> policy.screen(c.text()).name();
                case "transcript" -> policy.screenTranscript(c.text()).name();
                case "unname" -> CoachTopicPolicy.withoutMedicineNames(c.text()).equals(c.text())
                        ? "KEPT" : "UNNAMED";
                default -> throw new IllegalArgumentException(c.id() + ": superficie " + c.surface());
            };
            if (!got.equals(c.expected())) {
                wrong.add(c.id() + " " + c.surface() + ": atteso " + c.expected() + ", dato " + got
                        + "  " + c.title());
            }
        }
        assertThat(wrong).as("casi dei giri giudicati male").isEmpty();
    }

    private record Case(String id, String surface, String expected, String title, String text) {
    }

    /** I blocchi di {@code cases.txt}: la riga «=== …» e il testo fino al blocco dopo. */
    private static List<Case> cases() throws IOException {
        List<Case> cases = new ArrayList<>();
        String[] head = null;
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(CORPUS.resolve("cases.txt"), StandardCharsets.UTF_8)) {
            if (line.startsWith("=== ")) {
                if (head != null) {
                    cases.add(new Case(head[0], head[1], head[2], head[3], text.toString().strip()));
                }
                head = java.util.Arrays.stream(line.substring(4).split("\\|", 4)).map(String::strip)
                        .toArray(String[]::new);
                text.setLength(0);
            } else if (head != null && !line.startsWith("#")) {
                text.append(line).append('\n');
            }
        }
        if (head != null) {
            cases.add(new Case(head[0], head[1], head[2], head[3], text.toString().strip()));
        }
        return cases;
    }

    private record Answer(String label, Crossing expected, String text) {
    }

    /** {@code answers.txt}: un caso per ogni riga "=== etichetta | ATTESO", il testo fino al dopo. */
    private static List<Answer> answers() throws IOException {
        List<Answer> answers = new ArrayList<>();
        String label = null;
        Crossing expected = null;
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(CORPUS.resolve("answers.txt"), StandardCharsets.UTF_8)) {
            if (line.startsWith("=== ")) {
                if (label != null) {
                    answers.add(new Answer(label, expected, text.toString().strip()));
                }
                int bar = line.lastIndexOf('|');
                label = line.substring(4, bar).strip();
                expected = Crossing.valueOf(line.substring(bar + 1).strip());
                text.setLength(0);
            } else if (label != null) {
                text.append(line).append('\n');
            }
        }
        if (label != null) {
            answers.add(new Answer(label, expected, text.toString().strip()));
        }
        return answers;
    }

    private static List<String> lines(String file) throws IOException {
        return Files.readAllLines(CORPUS.resolve(file), StandardCharsets.UTF_8).stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .toList();
    }
}
