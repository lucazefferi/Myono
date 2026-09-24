package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessuna dieta, nessun farmaco, nessuna diagnosi: su ogni superficie che scrive per l'atleta.
 *
 * <p>Chiesto come «importantissimo»: <i>«il modello non deve formulare per nessun motivo diete di
 * nessun tipo o fare consigli su farmaci o diagnosi mediche, sulle diete deve dare solo consigli
 * generici e indirizzare ad un medico nutrizionista»</i>, e sugli infortuni <i>«consigli generici
 * sì, ma non del tipo prendi Oki o cortisone»</i>.
 *
 * <p>La regola sta nel perimetro ({@link SecureCoachPrompt#HEALTH_BOUNDARY}), che però avvolge solo
 * la chat: la home, i generatori di piani, la stima dei pasti, le foto e l'analisi notturna scrivono
 * il loro prompt da sé. Il difetto che questa prova chiude è la superficie nuova che chiama il modello
 * e si dimentica il confine - la forma di «un blocco del prompt scritto come metodo privato arriva a
 * una superficie sola», già pagata con le date segnate e con le note.
 */
class EveryCoachKeepsTheHealthBoundaryTest {

    /**
     * Chi chiama il modello senza il confine, e perché può. Ogni voce ha la sua ragione: una nuova
     * si aggiunge solo dicendo perché quello che scrive non arriva all'atleta come consiglio.
     */
    private static final Map<String, String> EXEMPT = Map.of(
            "ChatService.java", "il prompt e' SecureCoachPrompt.systemPrompt, provato qui sotto dal vivo",
            "SelfReportNotes.java", "estrae una nota da cio' che l'atleta ha scritto, non consiglia",
            "ExerciseReader.java", "classifica il carico di un esercizio, risponde in JSON",
            "GoalTextReader.java", "legge l'obiettivo scritto dall'atleta, risponde in JSON",
            "ScheduleVisionService.java", "trascrive una scheda di palestra fotografata, in JSON");

    @Test
    @DisplayName("il prompt della chat finisce con il confine sulla salute, in ogni tono")
    void theChatCarriesIt() {
        SecureCoachPrompt prompt = new SecureCoachPrompt();

        assertThat(prompt.systemPrompt()).endsWith(SecureCoachPrompt.HEALTH_BOUNDARY);
        assertThat(prompt.systemPrompt(null)).endsWith(SecureCoachPrompt.HEALTH_BOUNDARY);
        // «Il modello deve identificarsi come Hybrx»: il nome, nello stesso prompt.
        assertThat(prompt.systemPrompt()).contains(SecureCoachPrompt.IDENTITY)
                .contains("You are Hybrx").doesNotContain("You are \"Coach\"");
    }

    @Test
    @DisplayName("ogni altra superficie che chiama il modello aggiunge il confine, o dice perché no")
    void everyOtherSurfaceCarriesIt() throws IOException {
        List<String> missing;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            missing = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> read(path).contains(".system("))
                    .filter(path -> !EXEMPT.containsKey(path.getFileName().toString()))
                    .filter(path -> !read(path).contains("SecureCoachPrompt.HEALTH_BOUNDARY"))
                    .map(path -> path.getFileName().toString())
                    .toList();
        }
        assertThat(missing)
                .as("aggiungi SecureCoachPrompt.HEALTH_BOUNDARY al prompt di sistema, o una voce in"
                        + " EXEMPT che dica perche' quello che scrive non e' un consiglio")
                .isEmpty();
    }

    /**
     * Chi chiama il modello e non controlla la risposta con {@link CoachTopicPolicy}, e perché può.
     * Più corto dell'elenco sopra: la chat e le due trascrizioni il controllo lo fanno.
     *
     * <p>Fino al 24/09 c'era anche il riassunto notturno della chat, «già passato dal controllo» e
     * «l'atleta non lo legge»: falso tutte e due le volte - riassume risposte di prima che il
     * controllo esistesse, e la nota si legge nella pagina delle note (scan S-107). E il lettore
     * degli esercizi, «un'etichetta da un elenco chiuso»: la sua alternativa più leggera è testo
     * libero, e diventa un bottone (scan S-127).
     */
    private static final Map<String, String> UNCHECKED = Map.of(
            "SelfReportNotes.java", "trascrive parole dell'atleta: «prendo l'Oki per il ginocchio»"
                    + " e' un fatto suo, e va ricordato",
            "GoalTextReader.java", "risponde con un'etichetta da un elenco chiuso, in JSON");

    /**
     * Chi controlla la risposta, ma non nel metodo che fa la chiamata: dove, e la prova che lo esegue.
     */
    private static final Map<String, String> CHECKED_OUTSIDE_THE_CALL = Map.of(
            "ChatService.java", "callModel prepara la chiamata; il turno che la chiama controlla la"
                    + " risposta prima di salvarla (NoDietLeavesTheChatTest)",
            "ExerciseReader.java", "il carico e' un'etichetta da un elenco chiuso; l'alternativa piu'"
                    + " leggera, l'unico testo libero, si controlla in parse"
                    + " (TheModelsFreeTextIsCheckedTest)");

    /**
     * Chiesto il 23/09: <i>«le regole devono essere generali, ovunque c'è interazione AI ci deve
     * essere un layer che controlla»</i>. Il layer esisteva - {@link CoachTopicPolicy} - e lo
     * chiamava solo la chat. Una prova sulla forma del sorgente, perché è un fatto del sorgente:
     * che la risposta passi davvero dal controllo lo esegue {@code GymCoachServiceTest}.
     *
     * <p><b>Per chiamata, non per file</b> (scan S-128): guardava se nel file c'era un controllo, e
     * una seconda chiamata al modello in un file che ne controllava già una passava verde. Adesso ogni
     * {@code .system(} deve avere il controllo nel metodo in cui sta.
     */
    @Test
    @DisplayName("ogni chiamata al modello controlla la risposta, o dice dove e perché")
    void everyAnswerIsChecked() throws IOException {
        List<String> unchecked;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            unchecked = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !UNCHECKED.containsKey(path.getFileName().toString()))
                    .filter(path -> !CHECKED_OUTSIDE_THE_CALL.containsKey(path.getFileName().toString()))
                    .flatMap(path -> uncheckedCallsIn(path).stream())
                    .toList();
        }
        assertThat(unchecked)
                .as("controlla la risposta con topicPolicy.passes o transcriptPasses, o aggiungi una"
                        + " voce in UNCHECKED che dica perche' quello che scrive non arriva all'atleta")
                .isEmpty();
    }

    private static final java.util.regex.Pattern CHECKS = java.util.regex.Pattern.compile(
            "topicPolicy\\.(passes|transcriptPasses|screen)\\(");

    /** The first line of a method or constructor, at the indentation of a class member. */
    private static final java.util.regex.Pattern MEMBER_START = java.util.regex.Pattern.compile(
            "^    (?:(?:public|private|protected|static|final|synchronized)\\s+)*"
            + "[\\w<>\\[\\], .?]+\\s+\\w+\\([^;]*$");

    /** "File.java:line" for every call to the model whose method does not check the answer. */
    private static List<String> uncheckedCallsIn(Path file) {
        List<String> lines = List.of(read(file).split("\n", -1));
        List<Integer> starts = new java.util.ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String code = line.strip();
            if (MEMBER_START.matcher(line).matches() && !code.startsWith("return")
                    && !code.startsWith("if") && !code.startsWith("//") && !code.startsWith("*")) {
                starts.add(i);
            }
        }
        List<String> unchecked = new java.util.ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).contains(".system(")) {
                continue;
            }
            int call = i;
            int from = starts.stream().filter(start -> start <= call).reduce((a, b) -> b).orElse(0);
            int to = starts.stream().filter(start -> start > call).findFirst().orElse(lines.size());
            if (!CHECKS.matcher(String.join("\n", lines.subList(from, to))).find()) {
                unchecked.add(file.getFileName() + ":" + (i + 1));
            }
        }
        return unchecked;
    }

    @Test
    @DisplayName("il confine dice le quattro cose chieste: dieta, nutrizionista, farmaci, diagnosi")
    void itSaysWhatWasAsked() {
        assertThat(SecureCoachPrompt.HEALTH_BOUNDARY)
                .contains("Never write a diet of any kind")
                .contains("medico nutrizionista")
                .contains("Oki")
                .contains("cortisone")
                .contains("Never make or suggest a medical diagnosis")
                .contains("coach around");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
