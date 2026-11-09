package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.TrainingPlanView;

/**
 * <b>La pagina di una scheda, dall'alto</b> (taglio 4a, mock 08, 26/09): l'occhiello «Scheda
 * palestra» e il nome come titolo, «Esegui» ed «Elimina» sotto al titolo e prima degli esercizi
 * (<i>«run it, edit it, delete it … belong together»</i>), la carta «Perché questa scheda» solo sulle
 * schede di Hybrx e chiusa, e i dischi e le icone nell'accento tenue.
 *
 * <p>Le prove che mancavano, trovate dalla verifica delle prove del taglio (26/09): la carta del
 * perché era ridisegnata e nessuna resa la leggeva ({@code GymPages.diHybrx()} scritto per lei e mai
 * usato), il posto dei due comandi non lo diceva nessuno, e il disco del numero o l'icona delle tre
 * carte di {@code /plans/new} nell'accento pieno - quello che <i>«gridava»</i> - restavano verdi (V19,
 * V20).
 */
class TheSchedulePageTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String page(TrainingPlanView plan) {
        return GymPages.planPage(new GymPages.Server().open(plan, null));
    }

    @Test
    @DisplayName("l'occhiello e il titolo, poi «Esegui» ed «Elimina», poi gli esercizi")
    void theHeadThenTheCommandsThenTheExercises() {
        String page = page(GymPages.forzaA());
        String head = TemplatePages.element(page, "class=\"page-top\"");
        assertThat(head).contains("class=\"eyebrow\"").contains("Scheda palestra").contains("Forza A — spinta");
        int title = page.indexOf("<h1");
        int run = page.indexOf("/execute");
        int delete = page.indexOf("/delete\"");
        int exercises = page.indexOf("id=\"plan-read\"");
        assertThat(title).isPositive();
        assertThat(run).as("«Esegui» sotto al titolo").isGreaterThan(title);
        assertThat(delete).as("«Elimina» accanto").isGreaterThan(run);
        assertThat(exercises).as("e gli esercizi dopo tutti e due").isGreaterThan(delete);
    }

    @Test
    @DisplayName("l'occhiello della testata ha una regola sua")
    void theEyebrowIsDrawn() throws IOException {
        assertThat(rulesFor(css(), ".page-top .eyebrow")).isNotEmpty();
    }

    @Test
    @DisplayName("«Perché questa scheda» c'è solo su una scheda di Myono, e nasce chiusa")
    void theWhyCardOnlyForHybrx() {
        String hybrx = page(GymPages.diHybrx());
        String card = TemplatePages.element(hybrx, "plan-why-card");
        assertThat(card).isNotEmpty().contains("Spinta e gambe, per la base dell")
                .contains("class=\"record-ico\"");
        Matcher details = Pattern.compile("<details[^>]*class=\"plan-why\"[^>]*>").matcher(card);
        assertThat(details.find()).isTrue();
        assertThat(details.group()).as("chiusa").doesNotContainPattern("\\sopen");

        assertThat(page(GymPages.daLeggere())).as("una scheda scritta a mano non ha un perché")
                .doesNotContain("plan-why");
    }

    /**
     * Il disco del numero e l'icona delle tre carte: l'accento tenue di sempre, {@code --accent-soft}
     * con {@code --accent-text}. Nessuna regola che li raggiunge li dipinge nell'accento pieno.
     */
    @Test
    @DisplayName("il disco del numero e le icone delle carte non sono nell'accento pieno")
    void theDiscAndTheIconsAreSoft() throws IOException {
        String css = css();
        assertThat(String.join("\n", rulesFor(css, ".session-exercise-n")))
                .contains("background: var(--accent-soft)").contains("color: var(--accent-text)");
        assertThat(String.join("\n", rulesFor(css, ".plan-create-choice-ico")))
                .contains("color: var(--accent-text)");
        assertThat(loud(css)).isEmpty();
        assertThat(loud(".session-exercise-n { background: var(--accent); color: var(--on-accent); }"))
                .as("la guardia lo vede").hasSize(1);
        assertThat(loud(".plan-create-choice-card .plan-create-choice-ico { color: var(--accent); }"))
                .hasSize(1);
    }

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** I corpi delle regole il cui selettore finisce su questo elemento. */
    private static List<String> rulesFor(String css, String selector) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                if (one.strip().replaceAll("\\s+", " ").endsWith(selector)) {
                    found.add(rule.group(2));
                    break;
                }
            }
        }
        return found;
    }

    /** Le regole che dipingono il disco o l'icona nell'accento pieno. */
    private static List<String> loud(String css) {
        List<String> found = new ArrayList<>();
        Pattern full = Pattern.compile("(?:background|background-color|color|--ico-tint)\\s*:\\s*var\\(--accent\\)");
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            for (String one : rule.group(1).split(",")) {
                String part = one.strip();
                if ((part.endsWith(".session-exercise-n") || part.matches(".*\\.plan-create-choice-ico(?: \\.ico)?$"))
                        && full.matcher(rule.group(2)).find()) {
                    found.add(part);
                }
            }
        }
        return found;
    }
}
