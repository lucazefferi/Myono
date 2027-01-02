package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Passi, calorie e sonno: un giorno vale una lettura, la più recente, in ogni query che ne legge i numeri.
 *
 * <p>Revisione del codice del 22/10: la regola «una lettura per giorno, la più recente» era scritta a mano in tre query,
 * e il 23/10 la pagina dell'andamento ne ha aggiunte altre tre. Con due telefoni, o due letture dello stesso giorno, una
 * query che se la dimentica conta il martedì due volte, e la media della pagina e quella delle abitudini del coach non
 * dicono più lo stesso numero. Una query unica per sei domande diverse (la media con il consenso, quella senza, la curva
 * a settimane) sarebbe una query con sei rami; quindi la regola resta nelle query, e questa prova le tiene uguali - il
 * modello di {@code NoteAgeingTest}: due posti, una prova che li tiene in passo.
 *
 * <p>Tre forme vanno bene, e solo tre: una per giorno con {@code DISTINCT ON (day)} sull'ultima {@code observed_at} (le
 * medie e le curve); un giorno solo, l'ultima lettura ({@code observed_at DESC LIMIT 1}); e l'elenco per telefono della
 * pagina dei collegamenti, che è una riga per giorno <em>e per telefono</em> e lo dice selezionando e ordinando per
 * {@code provider}. È un fatto del sorgente - come è scritta una query - e si legge dal sorgente.
 */
class OneReadingADayIsTheLatestTest {

    private static final Pattern TEXT_BLOCK = Pattern.compile("\"\"\"\\s*\\n(.*?)\"\"\"", Pattern.DOTALL);
    private static final Pattern PHONE_TABLE = Pattern.compile("\\bhealth_(daily_steps|sleep_nights)\\b");
    private static final Pattern A_FIGURE = Pattern.compile("\\b(steps|minutes_asleep|active_kcal|basal_kcal)\\b");

    @Test
    @DisplayName("ogni query che legge passi, calorie o sonno prende una lettura per giorno, la più recente")
    void everyReadingIsTheLatestOfItsDay() throws IOException {
        List<String> read = new ArrayList<>();
        List<String> wrong = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                Matcher block = TEXT_BLOCK.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (block.find()) {
                    String sql = block.group(1).replaceAll("\\s+", " ").strip();
                    if (readsAFigure(sql)) {
                        read.add(sql);
                        if (!latestOfItsDay(sql) || !theHandFirst(sql)) {
                            wrong.add(file.getFileName() + ": " + sql);
                        }
                    }
                }
            }
        }
        // Le medie del sonno e dei passi, le tre curve della pagina dell'andamento, i giorni singoli, gli elenchi per
        // telefono: se la prova ne trova meno, è il setaccio che non vede più, non le query che sono sparite.
        assertThat(read).as("le query sui numeri del telefono si trovano davvero").hasSizeGreaterThanOrEqualTo(10);
        assertThat(wrong).as("una lettura per giorno, la più recente, e quella a mano prima (DISTINCT ON (day) ... observed_at DESC)").isEmpty();
    }

    @Test
    @DisplayName("il setaccio vede la query sbagliata e lascia passare le tre forme giuste")
    void theSieveSeesEverySpelling() {
        assertThat(readsAFigure("SELECT ROUND(AVG(steps))::int FROM health_daily_steps WHERE user_id = ?")).isTrue();
        assertThat(latestOfItsDay("SELECT ROUND(AVG(steps))::int FROM health_daily_steps WHERE user_id = ?"))
                .as("la media su tutte le righe conta due volte il giorno di due telefoni").isFalse();
        assertThat(latestOfItsDay("SELECT day, minutes_asleep FROM health_sleep_nights WHERE user_id = ? ORDER BY day"))
                .isFalse();
        assertThat(latestOfItsDay("SELECT COUNT(*) FROM (SELECT DISTINCT ON (day) steps FROM health_daily_steps r "
                + "WHERE r.user_id = ? ORDER BY day, observed_at DESC) day")).isTrue();
        assertThat(latestOfItsDay("SELECT active_kcal, basal_kcal FROM health_daily_steps WHERE user_id = ? AND day = ? "
                + "ORDER BY observed_at DESC LIMIT 1")).isTrue();
        assertThat(latestOfItsDay("SELECT provider, day, time_zone, steps FROM health_daily_steps WHERE user_id = ? "
                + "ORDER BY day DESC, provider LIMIT 14")).isTrue();
        assertThat(readsAFigure("SELECT EXISTS (SELECT 1 FROM health_daily_steps WHERE user_id = ?)"))
                .as("chiedere se c'è qualcosa non legge un numero").isFalse();
        assertThat(readsAFigure("DELETE FROM health_sleep_nights WHERE user_id = ?")).isFalse();
    }

    /** A night written by hand wins over a later reading of the phone (02/01, V314), in every query that wants one night a day. */
    private static boolean theHandFirst(String sql) {
        return !sql.contains("health_sleep_nights") || !sql.contains("observed_at DESC")
                || sql.contains("(provider = 'MANUAL') DESC, observed_at DESC");
    }

    /** Se la query legge un numero del telefono: la tabella, e un numero fra le colonne che restituisce. */
    private static boolean readsAFigure(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        if (!PHONE_TABLE.matcher(lower).find() || !lower.startsWith("select")) {
            return false;
        }
        int from = lower.indexOf(" from ");
        return from > 0 && A_FIGURE.matcher(lower.substring(0, from)).find();
    }

    /** Una delle tre forme che danno un giorno con la sua lettura più recente. */
    private static boolean latestOfItsDay(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        boolean onePerDay = lower.contains("distinct on (day)") && lower.contains("observed_at desc");
        boolean oneDay = lower.contains("observed_at desc limit 1");
        int from = lower.indexOf(" from ");
        boolean perPhone = from > 0 && lower.substring(0, from).contains("provider")
                && lower.matches(".*order by [^)]*\\bprovider\\b.*");
        return onePerDay || oneDay || perPhone;
    }
}
