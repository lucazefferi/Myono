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
 * Un {@code th:switch} che disegna le sagome delle discipline una per una ha anche «Altro», l'omino che corre (09/11, Luca:
 * <i>«Deve apparire logo omino che corre per le attività "altro"»</i>). Le sagome si scrivono a mano in una decina di posti,
 * e «Altro», arrivato dopo, mancava in sei: la pillola della Home e i cerchi del calendario dicevano «ALTRO» a lettere. La
 * resa della pillola la prova {@code EveryDayShowsItsDisciplineIconTest}; questa guarda i posti che una prova di resa non
 * raggiunge, e il fatto è del sorgente: l'elenco scritto.
 */
class EverySportListNamesTheOtherTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    /** Un ramo di un elenco di sagome: la bici o l'escursione, che ci sono in tutti. */
    private static final Pattern A_SPORT_CASE = Pattern.compile("th:case=\"'(?:hiking|swimming)'\"");
    private static final Pattern OTHER_CASE = Pattern.compile("th:case=\"'other'\"");

    static List<String> listsWithoutTheOther(String template, String name) {
        String code = template.replaceAll("(?s)<!--.*?-->", "");
        List<String> missing = new ArrayList<>();
        Matcher sw = Pattern.compile("th:switch=\"[^\"]*\"").matcher(code);
        List<Integer> starts = new ArrayList<>();
        while (sw.find()) starts.add(sw.start());
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : code.length();
            int fallback = code.indexOf("th:case=\"*\"", starts.get(i));
            if (fallback >= 0 && fallback < end) end = fallback;
            String body = code.substring(starts.get(i), end);
            if (A_SPORT_CASE.matcher(body).find() && !OTHER_CASE.matcher(body).find()) {
                long line = code.substring(0, starts.get(i)).chars().filter(c -> c == '\n').count() + 1;
                missing.add(name + " (vicino alla riga " + line + ")");
            }
        }
        return missing;
    }

    @Test
    @DisplayName("ogni elenco di sagome delle discipline ha anche «Altro»")
    void everyListHasTheOther() throws IOException {
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".html")).toList()) {
                missing.addAll(listsWithoutTheOther(Files.readString(file).replace("\r\n", "\n"),
                        TEMPLATES.relativize(file).toString()));
            }
        }
        assertThat(missing).as("elenchi di sagome senza 'other'").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede un elenco senza «Altro» e lascia passare quello che lo ha, anche col nome in un commento")
    void theGuardSeesTheGap() {
        String without = "<span th:switch=\"${s}\"><span th:case=\"'hiking'\">a</span>"
                + "<!--/* th:case=\"'other'\" */--><span th:case=\"*\">x</span></span>";
        String with = "<span th:switch=\"${s}\"><span th:case=\"'hiking'\">a</span>"
                + "<span th:case=\"'other'\">o</span><span th:case=\"*\">x</span></span>";
        String afterTheFallback = "<span th:switch=\"${s}\"><span th:case=\"'swimming'\">a</span>"
                + "<span th:case=\"*\">x</span></span><span th:case=\"'other'\">o</span>";
        assertThat(listsWithoutTheOther(without, "t")).hasSize(1);
        assertThat(listsWithoutTheOther(with, "t")).isEmpty();
        assertThat(listsWithoutTheOther(afterTheFallback, "t")).hasSize(1);
    }
}
