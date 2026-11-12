package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le tre colonne di una serie prendono la riga, con le intestazioni del tracker.
 *
 * <p><b>Due richieste, una tabella.</b> Le colonne erano strette quanto il loro contenuto e tutte
 * spinte a sinistra, per non far attraversare all'occhio un vuoto fra «8» e «60»; il vuoto si era
 * spostato dall'altra parte, dove si vedeva: <i>"e fianco gli esercizi c'è troppo spazio, occupa
 * più spazio verso destra"</i>. E poi <i>"metti qualche icona carina"</i>, tre icone accanto alle
 * parole - tolte il 05/10, quando la carta della scheda ha preso il disegno di quella del tracker.
 *
 * <p>Si verificano le <b>proprietà</b>, non i numeri: che le tre colonne dei valori si dividano la
 * riga in parti uguali e possano stringersi sotto il loro contenuto, e che le intestazioni siano le
 * parole del tracker. Un valore scritto qui — «16px
 * per il numero della serie» — sarebbe una prova che si rompe da sola al primo ritocco, e la via
 * più a portata di mano per rifarla verde è cancellarla.
 */
class ThreeColumnsAcrossTheRowTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** La griglia della carta della scheda, senza i commenti che ne parlano. */
    private static String theGrid(String markup) {
        String drawn = markup.replaceAll("(?s)<!--.*?-->", "");
        int open = drawn.indexOf("<div class=\"session-grid session-grid-kg\"");
        assertThat(open).as("la griglia della scheda").isGreaterThan(0);
        return drawn.substring(open, drawn.indexOf("class=\"session-row-n\"", open));
    }

    /** La regola CSS che porta quel nome, presa fino alla sua graffa chiusa. */
    private static String rule(String css, String selector) {
        int at = css.indexOf("\n" + selector + " {");
        assertThat(at).as("la regola " + selector).isGreaterThan(0);
        return css.substring(at, css.indexOf('}', at));
    }

    @Test
    @DisplayName("le tre colonne si dividono la riga, e possono stringersi")
    void theThreeColumnsShareTheRow() throws IOException {
        String css = read(CSS).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(rule(css, ".session-grid-kg"))
                .as("tre colonne uguali che prendono quello che resta della riga, nel tracker e nella scheda")
                .contains("repeat(3, minmax(0, 1fr))")
                .as("e nessun ammasso a sinistra: era quello a lasciare mezza carta vuota")
                .doesNotContain("justify-content");
        assertThat(rule(css, "input.session-box"))
                .as("il numero sta in mezzo alla sua scatola, sotto il suo titolo")
                .contains("text-align: center");
    }

    /**
     * Le intestazioni sono quelle del tracker, con le sue parole e senza icone. Il 26/09 erano tre icone accanto
     * alle parole (<i>"metti qualche icona carina"</i>); il 05/10 Luca ha chiesto la carta della scheda <i>«simile a
     * quando esegui la scheda»</i> e scelto le intestazioni del tracker, RIP · KG · SEC, senza icone. La parola c'è
     * sempre, ed è la stessa chiave dei due lati: una colonna che nella scheda si chiama in un modo e in palestra in
     * un altro sarebbero due tabelle.
     */
    @Test
    @DisplayName("le intestazioni sono quelle del tracker: la parola, con la stessa chiave")
    void theHeadingsAreTheTrackers() throws IOException {
        String grid = theGrid(read(BUILDER));
        String tracker = Files.readString(Path.of("src/main/resources/templates/fragments/workout-tracker.html"),
                StandardCharsets.UTF_8);

        Matcher heads = Pattern.compile("<span class=\"session-grid-h\" th:text=\"(#\\{[^}]+})\">").matcher(grid);
        java.util.List<String> keys = new java.util.ArrayList<>();
        while (heads.find()) {
            keys.add(heads.group(1));
            assertThat(tracker).as("la stessa parola del tracker").contains("th:text=\"" + heads.group(1) + "\"");
        }
        assertThat(keys).containsExactly("#{plan.field.repsShort}", "#{plan.field.weight}", "#{plan.field.restShort}");
        assertThat(grid).as("senza icone").doesNotContain("icons :: icon(");
    }

    /**
     * Le X sono una colonna: quella dell'esercizio nell'angolo della carta, sopra a quelle delle serie - <i>«le x
     * devono essere allineate verticalmente»</i> (Luca, 05/10) - e il nome non le passa sotto. Il foglio di prima
     * aveva messo la crocetta sopra al comando che chiudeva la riga, e sbagliare mira voleva dire cancellare.
     * Chiesto alla cascata: la carta, il modulo della X nell'angolo, la colonna da 44 della griglia.
     */
    @Test
    @DisplayName("la X dell'esercizio sta in colonna con quelle delle serie, e non sul nome")
    void theCrossesAreOneColumn() throws IOException {
        Cascade sheet = Cascade.app();
        String[] card = {"html", "body", "main.app-shell", "div#plan-builder", "section#plan-read.plan-read",
                "ol.plan-read-list", "li.card.plan-read-item"};
        List<Cascade.El> item = Cascade.chain(card);
        List<Cascade.El> remove = Cascade.chain(with(card, "form.plan-line-remove"));
        List<Cascade.El> cross = Cascade.chain(with(card, "form.plan-line-remove", "button.orb-x.plan-exercise-x"));
        List<Cascade.El> top = Cascade.chain(with(card, "form.plan-line", "div.plan-read-top"));

        assertThat(sheet.winner(remove, "position", Cascade.Context.PHONE).value()).isEqualTo("absolute");
        assertThat(Cascade.px(sheet.winner(remove, "right", Cascade.Context.PHONE)))
                .as("il bordo destro della X e' quello della griglia, cioe' l'imbottitura della carta")
                .isEqualTo(Cascade.px(sheet.winner(item, "padding-right", Cascade.Context.PHONE)));
        assertThat(Cascade.px(sheet.winner(cross, "width", Cascade.Context.PHONE))).isEqualTo(44);
        assertThat(rule(read(CSS).replaceAll("(?s)/\\*.*?\\*/", ""), ".session-grid-kg"))
                .as("e la colonna delle X delle serie e' larga quanto lei").containsPattern(" 44px;");
        assertThat(Cascade.px(sheet.winner(top, "padding-right", Cascade.Context.PHONE)))
                .as("il nome si ferma prima della X").isGreaterThanOrEqualTo(44);
    }

    private static String[] with(String[] chain, String... more) {
        String[] out = java.util.Arrays.copyOf(chain, chain.length + more.length);
        System.arraycopy(more, 0, out, chain.length, more.length);
        return out;
    }
}
