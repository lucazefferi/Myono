package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una lettura che sta per essere sostituita non si presenta come quella di adesso.
 *
 * <p><b>Quanto è costato.</b> Tre correzioni sono andate in produzione una dopo l'altra — le 23:03,
 * le 23:17, le 23:41 — e l'atleta continuava a rileggere la stessa frase sbagliata delle <b>23:07</b>,
 * con sopra l'ora esatta in cui era stata scritta e nessuna riga che dicesse che stava per essere
 * sostituita. <i>"Corinna ha parlare di 5:11 a km e dire che mandano due sessioni di camminata questa
 * settimana"</i>: aveva ragione su cosa leggeva, e quello che leggeva non era più quello che
 * l'applicazione pensava.
 *
 * <p>Il rifacimento parte <em>proprio perché</em> i fatti o il prompt sono cambiati. Quindi in quel
 * momento l'applicazione sa già che la frase sotto è superata, e mostrarla a grandezza naturale con
 * sopra un "sta guardando" grigio è l'unica cosa che non doveva fare.
 *
 * <p><b>Segnata, non nascosta.</b> Se la chiamata fallisce, una lettura vecchia e dichiarata tale è
 * meglio di uno spazio vuoto — ed è ancora l'ultima cosa che il coach ha detto.
 */
class SupersededCommentTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/box-comment.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String fragment() throws IOException {
        return Files.readString(FRAGMENT, StandardCharsets.UTF_8);
    }

    /**
     * Due frasi, non una, perché i due casi non sono lo stesso.
     *
     * <p>Senza niente sotto, la riga dice cosa comparirà. Con una lettura sotto, deve dire che
     * quella lettura sta per essere sostituita — altrimenti è un'etichetta che non distingue i due
     * stati che esiste per distinguere.
     */
    @Test
    @DisplayName("con una lettura sotto, l'attesa dice che la sta sostituendo")
    void theWaitingLineSaysWhichCaseItIs() throws IOException {
        assertThat(fragment())
                .contains("${boxAdvice != null}")
                .contains("#{dashboard.comment.thinking.again}")
                .contains("#{dashboard.comment.thinking}");
    }

    /** E il testo vecchio si vede che è vecchio, senza sparire. */
    @Test
    @DisplayName("la lettura superata è attenuata e resta leggibile")
    void theOldReadingIsDimmedAndKept() throws IOException {
        assertThat(fragment())
                .as("segnata mentre il rifacimento è in corso")
                .contains("${boxCommentPending ? ' is-superseded' : ''}");
        assertThat(fragment())
                .as("e non tolta: se la chiamata fallisce, una lettura vecchia dichiarata tale è"
                        + " meglio del vuoto")
                .contains("<div class=\"ai-feedback\" th:if=\"${boxAdvice != null}\"");
        assertThat(Files.readString(CSS, StandardCharsets.UTF_8))
                .contains(".ai-feedback.is-superseded { opacity: .5; }");
    }

    /** La frase nuova esiste in tutte e due le lingue, o Thymeleaf stampa la chiave. */
    @Test
    @DisplayName("la frase c'è in italiano e in inglese")
    void bothBundlesHaveIt() throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            Properties loaded = new Properties();
            try (var in = SupersededCommentTest.class.getResourceAsStream(bundle)) {
                loaded.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
            }
            assertThat(loaded.getProperty("dashboard.comment.thinking.again"))
                    .as("%s", bundle)
                    .isNotNull()
                    .isNotBlank();
        }
    }
}
