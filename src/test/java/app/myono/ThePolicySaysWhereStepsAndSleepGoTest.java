package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Finché il coach legge passi e sonno, l'informativa e la domanda del consenso lo dicono (scan S-130).
 *
 * <p>Dal 21/09 {@code RecoveryFacts} mette l'ultima notte e i passi nel prompt della chat e dei
 * riquadri, e quindi li manda al fornitore del modello. L'informativa diceva «I passi e il sonno non
 * entrano nel coach AI», la domanda del consenso non nominava né il coach né il fornitore, e un
 * atleta del pilota diceva sì a quella frase. Il testo si prende dal file, e la condizione dal
 * codice: il giorno che il blocco sparisce dai prompt, questa prova non chiede più niente, e il
 * giorno che qualcuno riscrive la frase di prima va rossa.
 */
class ThePolicySaysWhereStepsAndSleepGoTest {

    private static final String POLICY_IT = "src/main/resources/templates/legal/privacy-policy-it.html";
    private static final String POLICY_EN = "src/main/resources/templates/legal/privacy-policy-en.html";

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static boolean theCoachReadsStepsAndSleep() throws IOException {
        return read("src/main/java/app/myono/service/ChatService.java").contains("RecoveryFacts.appendTo(")
                || read("src/main/java/app/myono/service/DashboardCommentService.java")
                        .contains("RecoveryFacts.appendTo(");
    }

    /** Il punto 5, quello che dice cosa esce verso il fornitore: da lì al punto 6. */
    private static String whatLeaves(String policy, String five, String six) {
        int from = policy.indexOf(five);
        int to = policy.indexOf(six, from);
        assertThat(from).as("il punto 5 c'è ancora").isPositive();
        return policy.substring(from, to);
    }

    /** Le domande del consenso, una per lettura dal 25/10: i pop-up degli interruttori di «I tuoi consensi». */
    private static java.util.List<String> consentQuestions(String bundle) throws IOException {
        Properties messages = new Properties();
        try (var in = Files.newBufferedReader(Path.of(bundle), StandardCharsets.UTF_8)) {
            messages.load(in);
        }
        return messages.stringPropertyNames().stream().filter(key -> key.startsWith("consents.ask."))
                .map(messages::getProperty).toList();
    }

    @Test
    @DisplayName("l'informativa dice che passi e sonno vanno al coach, e non dice più il contrario")
    void thePolicySaysTheyReachTheCoach() throws IOException {
        if (!theCoachReadsStepsAndSleep()) {
            return;
        }
        String it = read(POLICY_IT);
        String en = read(POLICY_EN);
        assertThat(it).doesNotContain("non entrano\n                nel coach").doesNotContain("non entrano nel coach AI");
        assertThat(en).doesNotContain("are not used for AI coaching");
        assertThat(whatLeaves(it, "<h2>5.", "<h2>6.")).contains("i passi e il sonno");
        assertThat(whatLeaves(en, "<h2>5.", "<h2>6.")).contains("the steps and sleep");
    }

    @Test
    @DisplayName("ogni domanda del consenso nomina il coach e il fornitore, in tutte e due le lingue")
    void theConsentQuestionNamesTheProvider() throws IOException {
        if (!theCoachReadsStepsAndSleep()) {
            return;
        }
        // Sei dal 29/11: anche «Accendi tutti» del passo dei consensi dell'ingresso (consents.ask.all); sette dal 09/12,
        // con il battito a riposo e la HRV (consents.ask.heart).
        assertThat(consentQuestions("src/main/resources/messages_it.properties")).hasSize(7)
                .allSatisfy(question -> assertThat(question).contains("coach AI").contains("OpenAI"));
        assertThat(consentQuestions("src/main/resources/messages.properties")).hasSize(7)
                .allSatisfy(question -> assertThat(question).contains("AI coach").contains("OpenAI"));
    }
}
