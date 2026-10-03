package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.ObjectMapper;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

/**
 * Una parola della risposta del modello non finisce nel log quando la risposta non è JSON (scan S-250).
 *
 * <p>Sette punti scrivevano {@code e.toString()} di un'eccezione di Jackson. La sorgente è già oscurata
 * ({@code INCLUDE_SOURCE_IN_LOCATION} spento), ma il messaggio porta il gettone che non si legge:
 * {@code {"kcal": diabete-tipo-2}} → <i>«Unrecognized token 'diabete'»</i>, e una risposta in prosa
 * <i>«Pressione alta, prende il Ramipril…»</i> → <i>«Unrecognized token 'Pressione'»</i>. Una parola sola, ma
 * della salute dell'atleta, in un registro che non è il posto dei suoi dati. Nel log va la superficie (il
 * messaggio la dice) e la classe dell'eccezione, mai il testo.
 *
 * <p>Due prove: quella che lo vede accadere su un punto vero, e quella di struttura che tiene tutti i blocchi
 * {@code catch} di una lettura di Jackson - con la prova del suo pattern accanto, perché una guardia su
 * un'assenza fallisce aperta.
 */
class AModelReplyIsNeverQuotedInTheLogTest {

    private static final Path SOURCES = Path.of("src/main/java/app/hybrx");

    /** A Jackson read: the calls whose failure message carries what was being read. */
    private static final Pattern READ = Pattern.compile("\\.(readTree|readValue|treeToValue|convertValue)\\(");

    private static final Pattern CATCH = Pattern.compile("catch\\s*\\(([^)]*?)\\s+(\\w+)\\)\\s*\\{");

    @Test
    @DisplayName("una risposta non JSON: nel log la superficie e la classe, non la parola")
    void theWordStaysOut() {
        Logger logger = (Logger) LoggerFactory.getLogger(DietPlanJson.class);
        ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        try {
            DietPlanJson.read(new ObjectMapper(), "{\"kcal\": diabete-tipo-2}");
            DietPlanJson.read(new ObjectMapper(), "Pressione alta, prende il Ramipril da due anni");
        } finally {
            logger.detachAppender(logged);
        }

        assertThat(logged.list).hasSize(2);
        assertThat(logged.list).allSatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("Diet plan reply").contains("JsonParseException")
                .doesNotContain("diabete").doesNotContain("Pressione").doesNotContain("Ramipril"));
    }

    @Test
    @DisplayName("nessun catch di una lettura di Jackson scrive il testo dell'eccezione")
    void noCatchOfAJacksonReadQuotesTheException() throws IOException {
        List<String> quoting = new ArrayList<>();
        Set<String> seen = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString();
                for (String problem : quotingCatches(withoutComments(Files.readString(file)))) {
                    quoting.add(name + ": " + problem);
                }
                if (!jacksonCatches(withoutComments(Files.readString(file))).isEmpty()) {
                    seen.add(name);
                }
            }
        }

        assertThat(seen).as("la guardia vede i punti dello scan, o guarda il posto sbagliato")
                .contains("ScheduleVisionService.java", "PlanProposalService.java", "GymPlanWriter.java",
                        "MealEstimateService.java", "DietPlanJson.java", "GoalTextReader.java",
                        "DietPlanStore.java", "PhotoReadingService.java");
        assertThat(quoting).as("la classe dell'eccezione, getClass().getSimpleName(), non il suo testo").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede ogni forma che promette di vedere, e lascia passare quella giusta")
    void theGuardSeesEverySpelling() {
        String[] bad = {
                "log.info(\"x: {}\", e.toString());",
                "log.info(\"x: {}\", e.getMessage());",
                "log.info(\"x: {}\", e.getOriginalMessage());",
                "log.warn(\"x\", e);",
                "log.warn(\"x: {}\", String.valueOf(e));"};
        for (String line : bad) {
            String source = "try { root = json.readTree(reply); } catch (Exception e) { " + line + " }";
            assertThat(quotingCatches(source)).as(line).hasSize(1);
        }
        String fine = "try { root = json.readTree(reply); } catch (Exception e) { "
                + "log.info(\"x: {}\", e.getClass().getSimpleName()); }";
        assertThat(quotingCatches(fine)).isEmpty();
        String notJackson = "try { client.call(); } catch (Exception e) { log.info(\"x: {}\", e.toString()); }";
        assertThat(quotingCatches(notJackson)).as("non è una lettura di Jackson").isEmpty();
    }

    /** Every catch block whose try reads with Jackson and whose body writes the exception's text. */
    static List<String> quotingCatches(String source) {
        List<String> problems = new ArrayList<>();
        for (String[] found : jacksonCatches(source)) {
            String variable = found[0];
            String body = found[1];
            Pattern quoted = Pattern.compile("\\b" + variable + "\\.(toString|getMessage|getOriginalMessage|getLocalizedMessage)\\(\\)"
                    + "|valueOf\\(" + variable + "\\)"
                    + "|log\\.\\w+\\([^;]*,\\s*" + variable + "\\s*\\)\\s*;");
            Matcher matcher = quoted.matcher(body);
            if (matcher.find()) {
                problems.add(matcher.group());
            }
        }
        return problems;
    }

    /** The catch blocks whose try block reads with Jackson, as {variable, body}. */
    private static List<String[]> jacksonCatches(String source) {
        List<String[]> found = new ArrayList<>();
        Matcher catchClause = CATCH.matcher(source);
        while (catchClause.find()) {
            int tryEnd = source.lastIndexOf('}', catchClause.start());
            int tryStart = opening(source, tryEnd);
            if (tryStart < 0 || !READ.matcher(source.substring(tryStart, tryEnd)).find()) {
                continue;
            }
            int bodyStart = catchClause.end();
            int bodyEnd = closing(source, bodyStart - 1);
            found.add(new String[] {catchClause.group(2), source.substring(bodyStart, bodyEnd)});
        }
        return found;
    }

    /** The '{' that the '}' at {@code at} closes, skipping over balanced pairs (and other catches). */
    private static int opening(String source, int at) {
        int depth = 0;
        for (int i = at; i >= 0; i--) {
            char c = source.charAt(i);
            if (c == '}') {
                depth++;
            } else if (c == '{' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static int closing(String source, int at) {
        int depth = 0;
        for (int i = at; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return i;
            }
        }
        return source.length();
    }

    /** Block and line comments out, string literals kept: a comment can name the very call it forbids. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "")
                .replaceAll("(?m)\\s//[^\"\\n]*$", "");
    }
}
