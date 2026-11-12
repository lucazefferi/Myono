package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code application-prod.properties} tiene i valori di produzione, e niente che non possa stare nel repository.
 *
 * <p>DA-FARE §44, 23/10: i tetti e gli interruttori di produzione sono passati da Railway a quel file, perché un valore
 * in vigore che si legge solo aprendo Railway è un valore che il codice non dice. Luca: <i>«Tranne le variabili sensibili
 * che invece vanno messe nel server»</i>, e lo stesso giorno <i>«le email rimangono su railway»</i>. Il file è nel
 * repository, e la storia del repository è per sempre: una chiave o un indirizzo scritti lì per comodità non si tolgono
 * più. Quindi nel file:
 * <ul>
 *   <li>nessun valore letto da una variabile: il valore di produzione è quello scritto;</li>
 *   <li>nessuna proprietà che nomini una password, un segreto, una chiave o l'indirizzo del database, e nessun valore
 *       con la forma di una chiave;</li>
 *   <li>nessuna email, nemmeno in un commento;</li>
 *   <li>e ogni {@code app.*} scritto lì esiste in {@code application.properties}, dove non è una variabile: una chiave
 *       scritta male non cambierebbe niente senza dirlo, e una variabile nel file comune sarebbe un secondo posto per lo
 *       stesso valore, che in produzione non conta.</li>
 * </ul>
 * Sono fatti sul file, e si leggono dal file. Che la produzione legga davvero quei valori lo prova
 * {@code TheLimitsPageIsCurrentTest}, con Spring Boot e il profilo {@code prod}.
 */
class TheProductionFileHoldsNothingSecretTest {

    private static final Path PRODUCTION = Path.of("src/main/resources/application-prod.properties");
    private static final Path SHARED = Path.of("src/main/resources/application.properties");

    private static final Pattern SECRET_KEY =
            Pattern.compile("(?i)(password|secret|api-?key|credential|private-?key|datasource\\.(url|username))");
    /** Il prefisso delle chiavi di OpenAI, o una corsa di 32 caratteri senza spazi né punti: un gettone, non un valore. */
    private static final Pattern SECRET_VALUE = Pattern.compile("\\bsk-\\w|[A-Za-z0-9+/_=-]{32,}");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");

    @Test
    @DisplayName("nel file di produzione non c'e' una chiave, una password, un'email o una variabile")
    void nothingInTheProductionFileIsSecret() throws IOException {
        assertThat(refusals(read(PRODUCTION))).as("da togliere da application-prod.properties").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede ogni forma che promette, e lascia passare un valore di produzione")
    void theGuardSeesEverySpelling() {
        for (String refused : List.of(
                "spring.datasource.password=hybrx",
                "spring.datasource.url=jdbc:postgresql://db:5432/hybrx",
                "spring.ai.openai.api-key=nothing",
                "app.alert.email-api-key=nothing",
                "app.client-secret=nothing",
                "app.ai.unlimited-accounts=someone@example.com",
                "# scrivere a someone@example.com",
                "app.ai.daily-platform-call-cap=${AI_DAILY_PLATFORM_CALL_CAP:1000}",
                "app.token=sk-proj1",
                "app.signature=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789")) {
            assertThat(refusals(refused)).as(refused).hasSize(1);
        }
        assertThat(refusals("""
                # A value read from ${A_VARIABLE} is explained in a comment, and that is fine.
                app.ai.daily-platform-token-cap=10000000
                app.public-base-url=https://www.myono.it,https://www.hybrx.it
                app.storage.path=/data/fit
                app.ai.insight-cron=0 0 3 * * *
                """)).isEmpty();
    }

    @Test
    @DisplayName("ogni valore di produzione sostituisce una proprieta' del file comune, che non e' una variabile")
    void everyProductionValueReplacesASharedOne() throws IOException {
        Map<String, String> shared = entries(read(SHARED));
        List<String> wrong = new ArrayList<>();
        entries(read(PRODUCTION)).keySet().stream().filter(key -> key.startsWith("app.")).forEach(key -> {
            if (!shared.containsKey(key)) {
                wrong.add(key + ": non c'e' in application.properties (scritta male?)");
            } else if (shared.get(key).contains("${")) {
                wrong.add(key + ": in application.properties e' ancora una variabile, " + shared.get(key));
            }
        });
        assertThat(wrong).isEmpty();
    }

    /** Le righe del file che non possono stare nel repository, con il perché. */
    private static List<String> refusals(String file) {
        List<String> refused = new ArrayList<>();
        for (String line : file.split("\n")) {
            String entry = line.strip();
            if (EMAIL.matcher(entry).find()) {
                refused.add("un'email: " + entry);
                continue;
            }
            if (entry.isEmpty() || entry.startsWith("#") || entry.startsWith("!")) {
                continue;
            }
            int equals = entry.indexOf('=');
            String key = equals < 0 ? entry : entry.substring(0, equals).strip();
            String value = equals < 0 ? "" : entry.substring(equals + 1).strip();
            if (value.contains("${")) {
                refused.add("un valore letto da una variabile: " + key);
            } else if (SECRET_KEY.matcher(key).find()) {
                refused.add("una proprieta' che sta sul server: " + key);
            } else if (SECRET_VALUE.matcher(value).find()) {
                refused.add("un valore con la forma di una chiave: " + key);
            }
        }
        return refused;
    }

    private static Map<String, String> entries(String file) {
        Map<String, String> entries = new TreeMap<>();
        for (String line : file.split("\n")) {
            String entry = line.strip();
            int equals = entry.indexOf('=');
            if (entry.isEmpty() || entry.startsWith("#") || equals < 0) {
                continue;
            }
            entries.put(entry.substring(0, equals).strip(), entry.substring(equals + 1).strip());
        }
        return entries;
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
