package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.view.TemplatePages;

/**
 * La carta di un esercizio sul mock 11 (taglio 4b, 26/09): il segno a sinistra, il nome con il suo numero, la
 * freccia sulla riga del nome, i segni sotto il nome e a sinistra; le serie numerate 1..n. Il segno era il disco con
 * il numero; dal 26/10 e' la miniatura con le foto dell'esercizio, o il manubrio, e il numero e' «Esercizio 1» sopra al
 * nome (Luca: «non mi fa impazzire il numeretto piccolo»).
 *
 * <p>Le richieste scritte che vincono sul mock, e che la prova tiene: <b>niente conto sulla riga del
 * nome</b> (<i>«togli il numero di fianco ai titoli»</i>: il mock ha «0 / 3»); <b>l'esercizio fatto si
 * spegne e tiene il numero</b> (<i>«la spunta accanto al nome non mi piace tanto»</i>: il mock
 * ha la spunta nel cerchio).
 *
 * <p><b>La carta scambiata tiene il suo numero.</b> La risposta a una spunta è la sola carta: il numero
 * glielo scrive il controller ({@code exerciseNumber}), e la prova guarda la terza, non la prima (la
 * prima sarebbe giusta anche con un numero fisso). E le serie si numerano dall'elenco, non dalla
 * posizione salvata: il recupero scrive «Serie 2» leggendo {@code data-set-n}, e deve essere il numero
 * che si vede.
 */
class TheExerciseCardHeadTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private final TrackerPages pages = new TrackerPages();
    private final WorkoutSessionView workout = TrackerPages.perIlDisegno();

    /** Le {@code summary} delle carte, in ordine. */
    private static List<String> heads(String html) {
        List<String> out = new ArrayList<>();
        Matcher summary = Pattern.compile("<summary class=\"card-top session-exercise-head\"").matcher(html);
        while (summary.find()) {
            out.add(TemplatePages.whole(html, summary.start()));
        }
        return out;
    }

    /** Il numero di una testata: «Esercizio 3», sopra al nome. */
    private static String disc(String head) {
        Matcher n = Pattern.compile("<span class=\"exercise-order\" aria-hidden=\"true\">Esercizio ([^<]*)</span>")
                .matcher(head);
        return n.find() ? n.group(1).strip() : null;
    }

    @Test
    @DisplayName("ogni carta ha il suo numero sopra al nome, e la miniatura e' la prima cosa della riga")
    void everyCardHasItsNumber() {
        List<String> heads = heads(pages.with(workout).open(workout.id()).page());

        assertThat(heads).hasSize(3);
        assertThat(heads.stream().map(TheExerciseCardHeadTest::disc).toList()).containsExactly("1", "2", "3");
        for (String head : heads) {
            assertThat(head.indexOf("exercise-thumb")).isNotNegative().isLessThan(head.indexOf("<h3"));
            assertThat(head.indexOf("exercise-order")).isGreaterThan(head.indexOf("<h3"));
            assertThat(head).as("il disco con il numero non c'e' piu'").doesNotContain("\"session-exercise-n\"");
        }
    }

    @Test
    @DisplayName("la terza carta, scambiata dopo una spunta, dice ancora 3")
    void theSwappedCardKeepsItsNumber() {
        WorkoutExerciseLogView third = workout.exercises().get(2);
        TrackerPages.Answer answer = pages.with(workout)
                .save(workout.id(), third.id(), third.sets().get(0).id(), Map.of(), true);

        assertThat(answer.view()).isEqualTo("fragments/workout-tracker :: exerciseCard");
        assertThat(disc(heads(answer.html()).get(0))).isEqualTo("3");
    }

    @Test
    @DisplayName("le serie si numerano 1..n dall'elenco, e data-set-n dice lo stesso numero")
    void theSetsCountFromOne() {
        String page = pages.with(workout).open(workout.id()).page();
        String panca = TemplatePages.element(page, "id=\"session-exercise-" + workout.exercises().get(1).id() + "\"");

        Matcher n = Pattern.compile("<span class=\"session-row-n[^\"]*\">([^<]*)</span>").matcher(panca);
        List<String> numbers = new ArrayList<>();
        while (n.find()) {
            numbers.add(n.group(1).strip());
        }
        assertThat(numbers).containsExactly("1", "2", "3");

        Matcher tick = Pattern.compile("data-set-n=\"(\\d+)\"").matcher(panca);
        List<String> ticks = new ArrayList<>();
        while (tick.find()) {
            ticks.add(tick.group(1));
        }
        assertThat(ticks).containsExactly("1", "2", "3");
        assertThat(panca).contains("aria-label=\"Segna la serie 2 come completata\"");
    }

    @Test
    @DisplayName("l'esercizio fatto si spegne: tiene il numero, nessuna spunta accanto al nome")
    void aDoneExerciseKeepsItsNumber() {
        String head = heads(pages.with(workout).open(workout.id()).page()).get(0);

        assertThat(disc(head)).isEqualTo("1");
        assertThat(head).doesNotContain("&#10003;").doesNotContain("✓").doesNotContain("icon-check")
                .doesNotContain("#i-check");
    }

    @Test
    @DisplayName("sulla riga del nome c'e' il nome e basta: nessun conto delle serie")
    void theNameRowSaysOnlyTheName() {
        for (String head : heads(pages.with(workout).open(workout.id()).page())) {
            String h3 = TemplatePages.element(head, "<h3");
            assertThat(h3).as("niente «0 / 3» accanto al nome").doesNotContainPattern("\\d+\\s*/\\s*\\d+");
            assertThat(head).doesNotContainPattern(">\\s*\\d+\\s*/\\s*\\d+\\s*<");
        }
    }

    @Test
    @DisplayName("tutti i ganci che app.js legge ci sono ancora")
    void everyHookIsStillThere() {
        String page = pages.with(workout).open(workout.id()).page();
        for (String hook : List.of("name=\"toggle\"", "aria-pressed=", "data-set-n=", "data-exercise-name=",
                "name=\"rest-", "name=\"weight-", "name=\"reps-", "data-session-running", "data-session-clock",
                "data-session-started", "data-autosave", "data-autosave-field", "data-autosave-fallback",
                "data-autosave-flag", "class=\"session-cell", "class=\"session-plan", "class=\"session-box\"",
                "class=\"explain session-changed\"", "class=\"card session-exercise", "class=\"note-saved\"",
                "data-add-exercise-cards=\"#workout-tracker .session-exercise\"", "data-invalid-below",
                "data-refused=", "id=\"workout-tracker\"")) {
            assertThat(page).as(hook).contains(hook);
        }
    }

    /** I segni sotto il nome e a sinistra: la seconda riga della griglia, dalla colonna del nome. */
    @Test
    @DisplayName("i segni stanno sotto il nome e a sinistra, la miniatura nella prima colonna")
    void theBadgesSitUnderTheName() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        String grid = rule(css, ".session-exercise > summary {");
        assertThat(grid).contains("grid-template-columns: auto minmax(0, 1fr) auto");
        assertThat(rule(css, ".session-exercise > summary > .session-source {"))
                .contains("grid-column: 2 / -1").contains("grid-row: 2").contains("justify-self: start");
        assertThat(rule(css, ".session-exercise > summary > h3 {")).contains("grid-column: 2");
        assertThat(rule(css, ".session-exercise > summary > .exercise-thumb {")).contains("grid-column: 1");
        // E nessuna regola scritta piu' giu' li rimette sulla riga del nome: ogni regola il cui
        // soggetto e' .session-source e che dice la riga, dice la seconda (verifica delle prove, V25:
        // la prima regola trovata era la sola letta).
        java.util.regex.Matcher each = java.util.regex.Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        int found = 0;
        while (each.find()) {
            boolean subject = java.util.Arrays.stream(each.group(1).split(","))
                    .anyMatch(one -> one.strip().matches("(?s).*\\.session-source(?![\\w-])\\S*"));
            if (!subject) {
                continue;
            }
            found++;
            java.util.regex.Matcher row = java.util.regex.Pattern.compile("grid-row:\\s*([^;]+)").matcher(each.group(2));
            while (row.find()) {
                assertThat(row.group(1).strip()).as(each.group(1).strip()).isEqualTo("2");
            }
        }
        assertThat(found).as("le regole del segno, trovate").isPositive();
    }

    private static String rule(String css, String header) {
        int from = css.indexOf("\n" + header);
        assertThat(from).as(header).isNotNegative();
        return css.substring(from, css.indexOf('}', from) + 1);
    }
}
