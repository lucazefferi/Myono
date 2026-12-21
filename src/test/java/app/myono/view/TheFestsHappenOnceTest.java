package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le feste (Luca, 02/10, il quinto gruppo dei mock «Myono in movimento»): allenamento chiuso, record battuto, settimana
 * completata, gara fatta - una volta per evento, e mai per una cosa vecchia. La pagina scrive il segno, app.js fa la festa.
 */
class TheFestsHappenOnceTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il segno porta l'occasione, la chiave, l'ora, il limite e la frase, e non si disegna")
    void theMarkCarriesEverything() {
        String mark = TemplatePages.view("fragments/fest :: mark(kind='record', key='record-42', since=1700000000000, within=21600000)",
                new HashMap<>());
        assertThat(mark).contains("class=\"fest-mark\"").contains(" hidden")
                .contains("data-fest=\"record\"").contains("data-fest-key=\"record-42\"")
                .contains("data-fest-since=\"1700000000000\"").contains("data-fest-within=\"21600000\"")
                .contains("data-fest-label=\"Nuovo record!\"");
    }

    @Test
    @DisplayName("le tre pagine scrivono il segno, ognuna con la sua condizione; niente festa per la seduta chiusa né per la settimana")
    void theFourPagesWriteIt() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/workout-tracker.html")).doesNotContain("fest :: mark");
        assertThat(read("src/main/resources/templates/activity/detail.html"))
                .contains("mark('record', 'record-' + ${activity.id()}, ${activity.startTime().toEpochMilli()}, 259200000)");
        assertThat(read("src/main/resources/templates/fragments/readiness-hero.html")).doesNotContain("fest :: mark");
        assertThat(read("src/main/resources/templates/history/races.html"))
                .contains("done.saysAnything() and race.days() <= 14")
                .contains("mark('gara', 'gara-' + ${race.id()}, null, null)");
        assertThat(read("src/main/resources/templates/fragments/week-strip.html"))
                .contains("th:each=\"done : ${completedToday}\"")
                .contains("done('completato-' + ${done.id()},");
    }

    @Test
    @DisplayName("una volta per chiave, una per pagina, niente per una cosa vecchia e niente con «riduci movimento»")
    void onceAndOnlyWhenFresh() throws IOException {
        String js = read("src/main/resources/static/js/app.js");
        assertThat(js).contains("if (festeggiato(segno)) return;\n      segna(segno);\n      if (fatta || lento || vecchio(segno)) return;");
        assertThat(read("src/main/resources/static/css/app.css"))
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.fest-overlay \\{ display: none; \\}");
    }
}
