package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Un mapper usato da più query legge solo colonne che <b>ogni</b> sua query seleziona.
 *
 * <p><b>S-037, critico.</b> {@code UserDisciplineRepository.map} è condiviso da {@code findFor} e da
 * {@code findForWeek}. Il livello dichiarato (V96) ha aggiunto cinque letture al mapper e cinque
 * colonne alla prima query, e non alla seconda: da quel momento, appena un atleta cambiava i
 * bersagli a metà settimana, ogni lettura della settimana lanciava <i>«The column name
 * years_training was not found in this ResultSet»</i> e la home rispondeva 500 fino al lunedì.
 * {@link MappedColumnsExistTest} confrontava un mapper con la sua query, non con tutte.
 *
 * <p>Un fatto sul sorgente, ed è il tipo giusto: che una stringa SQL nomini una colonna. Si legge ogni
 * {@code jdbc.query("""...""", this::nome ...)} dei repository e si confronta con le letture
 * {@code rs.getXxx("colonna")} dentro il metodo {@code nome}. Una colonna è «selezionata» quando
 * compare come parola nella lista prima del {@code FROM} esterno, anche come alias ({@code AS}).
 */
class SharedMappersReadWhatTheQuerySelectsTest {

    private static final Pattern QUERY = Pattern.compile(
            // Il corpo non attraversa una chiusura di blocco: senza, una query senza mapper si
            // allungava fino alla query dopo e prendeva il suo.
            "jdbc\\.query\\(\\s*\"\"\"((?:(?!\"\"\")[\\s\\S])*)\"\"\"\\s*,\\s*this::(\\w+)");
    private static final Pattern READ = Pattern.compile("rs\\.get\\w+\\(\"([a-z_][a-z0-9_]*)\"");

    @Test
    @DisplayName("ogni query di un mapper condiviso seleziona tutte le colonne che il mapper legge")
    void everyQuerySelectsWhatItsMapperReads() throws IOException {
        List<String> missing = new ArrayList<>();
        int checked = 0;
        try (Stream<Path> files = Files.list(Path.of("src/main/java/app/hybrx/repository"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                Matcher query = QUERY.matcher(source);
                while (query.find()) {
                    String selected = selectList(query.group(1));
                    String mapper = body(source, query.group(2));
                    if (mapper == null) {
                        continue;
                    }
                    checked++;
                    Matcher read = READ.matcher(mapper);
                    while (read.find()) {
                        String column = read.group(1);
                        if (!Pattern.compile("\\b" + column + "\\b").matcher(selected).find()) {
                            missing.add(file.getFileName() + ": " + query.group(2) + " legge "
                                    + column + ", la query non la seleziona");
                        }
                    }
                }
            }
        }
        assertThat(checked).as("le query con un mapper si trovano davvero").isGreaterThanOrEqualTo(2);
        assertThat(missing).as("colonne lette da un mapper e non selezionate: la pagina va in 500")
                .isEmpty();
    }

    /**
     * Le colonne che la query restituisce: la lista del {@code RETURNING} per una scrittura, altrimenti
     * il testo fra il primo SELECT e il primo FROM.
     */
    private static String selectList(String sql) {
        int returning = sql.indexOf("RETURNING");
        if (returning >= 0) {
            return sql.substring(returning);
        }
        int select = sql.indexOf("SELECT");
        int from = sql.indexOf("FROM", select);
        return select < 0 || from < 0 ? sql : sql.substring(select, from);
    }

    /** Il corpo del metodo {@code name}, o null quando non è in questo file. */
    private static String body(String source, String name) {
        Matcher start = Pattern.compile("\\s" + name + "\\(ResultSet").matcher(source);
        if (!start.find()) {
            return null;
        }
        int end = source.indexOf("\n    }", start.end());
        return source.substring(start.end(), end < 0 ? source.length() : end);
    }
}
