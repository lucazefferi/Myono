package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il movimento ha un vocabolario solo (Luca, 02/10, dai mock «Myono in movimento»): tre durate e due curve in
 * {@code :root}, e le animazioni nuove li usano invece di scrivere i loro millisecondi. Il primo uso è la seduta
 * trascinata nell'agenda, che si ingrandisce sotto il dito - «Le icone spostabili nella settimana si devono
 * ingrandire di più quando premute per spostarle».
 */
class TheMotionHasOneVocabularyTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("tre durate e due curve, dichiarate una volta")
    void theVocabularyIsDeclared() throws IOException {
        String css = css();
        assertThat(css).contains("--motion-tap: 120ms;").contains("--motion-in: 240ms;")
                .contains("--motion-big: 420ms;")
                .contains("--ease-snap: cubic-bezier(.34, 1.56, .64, 1);")
                .contains("--ease-exit: cubic-bezier(.4, 0, 1, 1);");
        assertThat(css.split("--motion-in:", -1).length - 1).as("una volta sola").isEqualTo(1);
    }

    @Test
    @DisplayName("la seduta trascinata si ingrandisce con lo scatto del sistema, e non con «riduci movimento»")
    void theDraggedSessionGrows() throws IOException {
        String css = css();
        assertThat(css).contains(".agenda-item .agenda-disc {\n"
                + "  transition: transform var(--motion-in) var(--ease-snap)");
        assertThat(css).containsPattern("\\.agenda-item\\.is-dragging \\.agenda-disc \\{\\s*transform: scale\\(1\\.6\\);");
        assertThat(css).containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.agenda-item \\.agenda-disc \\{ transition: none; \\}");
    }

    /**
     * Le transizioni (Luca, 02/10, secondo gruppo dei mock): fra Home, Calendario e Chat la pagina entra dal lato
     * dell'icona toccata, e un foglio sale dal fondo con il rimbalzo. Con il vocabolario del sistema, e ferme con
     * «riduci movimento».
     */
    @Test
    @DisplayName("la pagina entra dal lato dell'icona e il foglio sale col rimbalzo, con le durate del sistema")
    void thePagesAndTheSheetsMoveWithTheSystem() throws IOException {
        String css = css();
        assertThat(css)
                .contains("main.app-shell.is-arriving[data-arrive-from=\"right\"] { animation: page-arrive-right var(--motion-in) var(--ease-snap); }")
                .contains("main.app-shell.is-arriving[data-arrive-from=\"left\"] { animation: page-arrive-left var(--motion-in) var(--ease-snap); }")
                .containsPattern("(?s)@keyframes page-arrive-right \\{\\s*from \\{ transform: translateX\\(24px\\); \\}")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*main\\.app-shell\\.is-arriving,\\s*main\\.app-shell\\.is-arriving\\[data-arrive-from\\] \\{ animation: none; \\}");
        String sheets = Files.readString(Path.of("src/main/resources/static/css/checkin.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheets).contains(".checkin-dialog[open] {\n  animation: checkin-sheet-in var(--motion-big) ease-out;")
                .containsPattern("@keyframes checkin-sheet-in \\{\\s*from \\{ opacity: \\.4; transform: translateY\\(100%\\); \\}\\s*70% \\{ opacity: 1; transform: translateY\\(-6px\\); \\}");
        // Luca, 05/11: «ricarica sempre la pagina con una schermata nera in mezzo», nella webapp e nell'app. La pagina nuova partiva
        // da opacità zero: per un quarto di secondo si vedeva il fondo scuro. Entra di lato già piena, e niente la spegne.
        String arrive = css.substring(css.indexOf("@keyframes page-arrive {"), css.indexOf("@media (prefers-reduced-motion", css.indexOf("@keyframes page-arrive {")));
        assertThat(arrive).as("nessuna delle entrate parte trasparente").doesNotContain("opacity");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("la campana conta al più un fotogramma alla volta: un blocco è una pausa, non un salto")
                .contains("trascorso += Math.min(t - ultimo, FOTOGRAMMA_MAX);");
        assertThat(js).as("il lato lo decide l'ordine delle tre pagine nella barra")
                .contains("arrivato.setAttribute('data-arrive-from', a > da ? 'right' : 'left');");
    }

    /**
     * Le micro-interazioni (Luca, 02/10, terzo gruppo dei mock): la spunta di una serie scatta con un anello che si allarga,
     * solo quando si accende; il salva che sta salvando ha una luce che lo attraversa e la spunta arriva con lo scatto.
     */
    @Test
    @DisplayName("la spunta scatta con l'anello, e il salva ha la luce mentre salva")
    void theGesturesAnswer() throws IOException {
        String css = css();
        assertThat(css).contains(".plan-tick.is-just-ticked > span { animation: tick-pop var(--motion-in) var(--ease-snap); }")
                .containsPattern("\\.plan-tick\\.is-just-ticked::after \\{[^}]*animation: tick-ring var\\(--motion-big\\) var\\(--ease-exit\\) forwards;")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.plan-tick\\.is-just-ticked > span,");
        String sheets = Files.readString(Path.of("src/main/resources/static/css/checkin.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheets).containsPattern("\\.checkin-submit\\.is-saving::after \\{[^}]*animation: save-sweep")
                .contains("transform var(--motion-in) var(--ease-snap);")
                .contains(".checkin-submit.is-saving::after { content: none; }");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).as("solo una spunta che si accende, intera o a metà: toglierla non fa festa")
                .containsPattern("if \\(outcome !== 'undone'\\) \\{\\s*tick\\.classList\\.add\\('is-just-ticked'\\);");
        assertThat(css).as("a metà scatta la metà, e l'anello aspetta la serie intera")
                .contains(".plan-tick.is-just-ticked[aria-pressed=\"mixed\"]::after { content: none; }");
    }

    /**
     * I dati (Luca, 02/10, quarto gruppo dei mock): la settimana si riempie giorno per giorno, a 60 ms di distanza, e il
     * record si accende; una volta per chiave (il lunedi', l'allenamento), e solo con is-visible: lo stato di riposo e'
     * quello finito.
     */
    @Test
    @DisplayName("la settimana si riempie giorno per giorno e il record si accende, una volta sola")
    void theFiguresArriveOnce() throws IOException {
        String css = css();
        assertThat(css).contains(".week-strip.is-visible > li { animation: week-fill var(--motion-in) var(--ease-snap) both; }")
                .contains(".week-strip.is-visible > li:nth-child(7) { animation-delay: 360ms; }")
                .contains(".history-pb.is-visible > .ico { animation: record-pop var(--motion-big) var(--ease-snap) both; }")
                .containsPattern("prefers-reduced-motion: reduce\\)\\s*\\{\\s*\\.week-strip\\.is-visible > li \\{ animation: none; \\}");
        String strip = Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"), StandardCharsets.UTF_8);
        assertThat(strip).contains("th:attr=\"data-seen-once='week-' + ${week.monday()}\"");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains("if (giaVisto(element)) return;");
    }
}
