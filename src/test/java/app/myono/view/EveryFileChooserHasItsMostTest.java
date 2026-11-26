package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni selettore di più file dice quanti ne prende, con il numero del server (25/11).
 *
 * <p>Luca, con 36 foto scelte sotto «fino a 6»: <i>«ogni selettore di file deve avere un controllo, sia front-end che
 * backend, e rifiutare subito la richiesta se il numero di file è maggiore del max, senza nemmeno leggerli»</i>. Un
 * {@code <input type="file" multiple>} non ha un massimo suo: lo porta {@code data-files-most}, letto da app.js, e il
 * numero viene dalla costante con cui il server rifiuta ({@code PhotoIntake} per le foto), mai scritto a mano - un 6 nel
 * template e un 6 nel server sono due numeri che un giorno non sono più lo stesso.
 *
 * <p>È una prova sulla sorgente perché la cosa provata è la sorgente: che il campo porti l'attributo, e da dove viene il
 * numero. Che il server rifiuti senza aprire niente lo provano {@code PhotoIntakeTest} e
 * {@code OneUploadForReportsAndLabsTest}, chiamandolo.
 */
class EveryFileChooserHasItsMostTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern FILE_INPUT = Pattern.compile("<input\\b[^>]*\\btype=\"file\"[^>]*>", Pattern.DOTALL);
    private static final Pattern MULTIPLE = Pattern.compile("\\smultiple(?=[\\s>/])");
    private static final Pattern FROM_THE_SERVER = Pattern.compile(
            "th:with=\"filesMost=\\$\\{T\\(app\\.myono\\.controller\\.[A-Za-z]+\\)\\.[A-Z_]+(?:\\.photos\\(\\))?}\"");

    /** I campi di più file di tutti i template, senza i commenti: uno spiegato in un commento non è un campo. */
    static List<String> multipleChoosers(String html) {
        String source = COMMENT.matcher(html).replaceAll("");
        List<String> found = new ArrayList<>();
        Matcher input = FILE_INPUT.matcher(source);
        while (input.find()) {
            if (MULTIPLE.matcher(input.group()).find()) {
                found.add(input.group());
            }
        }
        return found;
    }

    /** Se il campo porta il suo massimo, la frase e un numero preso da una costante del server. */
    static boolean saysItsMost(String input) {
        return input.contains("data-files-most=${filesMost}") && input.contains("data-files-most-said=#{")
                && FROM_THE_SERVER.matcher(input).find();
    }

    @Test
    @DisplayName("ogni <input type=file multiple> porta data-files-most da una costante del server, e la frase")
    void everyMultipleChooserSaysItsMost() throws IOException {
        List<String> without = new ArrayList<>();
        int seen = 0;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                for (String input : multipleChoosers(Files.readString(file))) {
                    seen++;
                    if (!saysItsMost(input)) {
                        without.add(TEMPLATES.relativize(file) + ": " + input.replaceAll("\\s+", " "));
                    }
                }
            }
        }
        assertThat(seen).as("la guardia trova i selettori: i referti, la chat, il pasto, gli import...").isGreaterThanOrEqualTo(9);
        assertThat(without).as("selettori di più file senza il loro massimo").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede un campo senza massimo, uno col numero a mano, e lascia passare quello giusto")
    void theGuardSeesWhatItPromises() {
        String bare = "<input type=\"file\" name=\"photo\" accept=\"image/*\" multiple>";
        String byHand = "<input type=\"file\" th:with=\"filesMost=6\" th:attr=\"data-files-most=${filesMost},"
                + "data-files-most-said=#{photo.most.chosen}\" multiple>";
        String right = "<input type=\"file\" th:with=\"filesMost=${T(app.myono.controller.PhotoIntake).PAPER.photos()}\" "
                + "th:attr=\"data-files-most=${filesMost},data-files-most-said=#{photo.most.chosen}\" name=\"photo\" multiple hidden>";
        String single = "<input type=\"file\" name=\"photo\" accept=\"image/*\">";
        String explained = "<!-- un tempo qui c'era <input type=\"file\" multiple> -->";

        assertThat(multipleChoosers(bare + byHand + right + single + explained)).hasSize(3);
        assertThat(saysItsMost(bare)).isFalse();
        assertThat(saysItsMost(byHand)).isFalse();
        assertThat(saysItsMost(right)).isTrue();
    }
}
