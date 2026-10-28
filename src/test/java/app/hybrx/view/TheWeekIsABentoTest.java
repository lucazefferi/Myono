package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La sezione della settimana e' una pila di tessere, come nel mock del bento (Luca, 29/09: <i>«modifica la sezione della
 * settimana cosi', il piu' simile possibile, tranne le icone: voglio le nostre originali»</i>): la testata con il nome, «Il
 * mese» e le frecce; la riga del blocco con la sua barra; i sette giorni; la gara con la penna e la X in due pastiglie; i due
 * comandi in fondo. {@code section.next-workout} non e' piu' una carta.
 */
class TheWeekIsABentoTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("la sezione non e' una carta; la testata sta dentro ogni pannello; i due comandi hanno la loro etichetta")
    void theMarkupIsAStackOfTiles() throws Exception {
        String main = new HomePages().render(Map.of());
        String next = TemplatePages.element(main, "<section class=\"next-workout\"");
        assertThat(next).as("la sezione non e' una carta").isNotEmpty();
        assertThat(main).doesNotContain("class=\"card next-workout\"");
        assertThat(next).contains("class=\"week-head\"").contains("class=\"week-head-title\"")
                .contains("week-head-month").contains("week-panel-when");
        assertThat(next).as("un'etichetta piccola e una frase, sui due comandi")
                .contains("manual-entry-kicker").contains("manual-entry-what").contains("manual-entry-flag");
    }

    @Test
    @DisplayName("le tessere della settimana hanno il materiale del bento: fianco da due, filo di luce, ombra corta")
    void theTilesShareTheMaterial() throws IOException {
        String css = css();
        int at = css.indexOf(".next-workout .week-head,");
        assertThat(at).as("la testata e' nel gruppo del materiale").isPositive();
        String rule = css.substring(at, css.indexOf("}", at));
        assertThat(rule).contains(".next-workout .week-cycle").contains(".next-workout .week-panel > .week-strip")
                .contains(".next-workout .record-tile.event-row > .record-open").contains(".next-commands .manual-entry-open")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-tile)");
    }

    @Test
    @DisplayName("sotto la gara: «+ un'altra» dentro alla carta, le tessere basse col titolo a destra del segno")
    void theCommandsAreLow() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".next-workout .week-dates-more { position: relative; margin: -50px 0 6px; }")
                .contains(".next-workout .week-dates-many .record-tile.event-row > .record-open { min-height: 100px; }")
                .containsPattern("\\.next-commands \\.manual-entry-open \\{\\s*display: grid;\\s*grid-template-columns: 44px minmax\\(0, 1fr\\);");
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"), StandardCharsets.UTF_8))
                .as("la classe la scrive il server").contains("'week-dates-many'");
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .as("la tessera sotto la settimana programma (06/10): la sua parola e' sua, non quella dell'allenamento fatto")
                .contains("home.plan.add=Aggiungi attività");
    }

    /**
     * Le tre settimane della pista hanno le stesse misure (Luca, 29/09, con lo screenshot di due settimane affiancate a meta'
     * scorrimento: testate, blocchi e giorni a quote diverse). Misurato nel browser con tre pannelli: testata 125/131/125,
     * blocco 47/63/63, giorni 138/104/104 - adesso 131, 64 e 138 in tutte e tre.
     */
    @Test
    @DisplayName("le tre settimane hanno la stessa testata, lo stesso blocco e gli stessi giorni: il rientro della pastiglia a tutte")
    void theThreeWeeksLineUp() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        int name = css.indexOf(".week-panel-name {");
        assertThat(css.substring(name, css.indexOf('}', name))).as("il rientro sta sul nome, non solo su quello di oggi")
                .contains("padding: 3px 11px;");
        int now = css.indexOf(".week-panel-now .week-panel-name {");
        assertThat(css.substring(now, css.indexOf('}', now))).doesNotContain("padding");
        int cycle = css.indexOf(".week-cycle {");
        assertThat(css.substring(cycle, css.indexOf('}', cycle))).contains("min-height: 64px;");
        assertThat(css).contains(".week-carousel .week-panel > .week-strip { flex: 1 1 auto; }");
    }

    /**
     * Luca, 28/10, con la cattura della home cerchiata attorno ad «Aggiungi attività» e «Fissa una gara o un evento»:
     * <i>«Rimuovi grassetto»</i>. Le scritte delle tessere sotto la settimana (e di «Registra un allenamento» in «Attività
     * recenti», stessa regola) sono nel peso del testo. Chiesto alla cascata, sulla catena vera.
     */
    @Test
    @DisplayName("le scritte delle tessere sotto la settimana non sono in grassetto")
    void theCommandsAreNotBold() throws IOException {
        var what = Cascade.chain("html", "body", "main.app-shell", "section.next-workout", "div.next-commands",
                "a.manual-entry.manual-entry-open", "span.manual-entry-what");
        assertThat(Cascade.app().winner(what, "font-weight", Cascade.Context.PHONE).value()).isEqualTo("400");
    }
}
