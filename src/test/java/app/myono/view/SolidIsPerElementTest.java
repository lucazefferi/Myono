package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Lo spessore di una tessera e' del suo stesso colore — e per un pezzo non lo e' stato, senza che
 * niente si rompesse.
 *
 * <p>{@code --metal-face} e le rampe {@code --lift-edge*} leggono {@code --solid}. Un
 * {@code var()} dentro una custom property si risolve DOVE LA CUSTOM PROPERTY E' DICHIARATA, non
 * dove viene usata: dichiarate su {@code :root}, leggevano il {@code --solid} di {@code :root} e ci
 * restavano anche quando l'elemento che le usa ne aveva dichiarato un altro tre righe sopra. Ogni
 * {@code --solid:} scritto su un elemento in quel foglio — la carta, la casella, la colonna della
 * settimana, il giorno con una gara — non faceva niente.
 *
 * <p>Il guasto non si vede: la faccia si disegna, il fianco si disegna, sono solo sempre del colore
 * della pagina. E' venuto fuori dando la faccia dell'accento alle caselle dell'ultima seduta —
 * {@code --solid} calcolava {@code #ff009f} e la tessera restava blu notte — cioe' con un misurino,
 * perche' a occhio quella tessera era semplicemente "un po' spenta". Da qui il test: e' esattamente
 * il tipo di regola che sparisce in un riordino, perche' rimetterle in {@code :root} sembra piu'
 * ordinato e non rompe niente di visibile.
 *
 * <p>Il commento che spiega tutto questo nel foglio nomina {@code :root} e {@code --metal-face} piu'
 * volte: i commenti si tolgono prima di cercare, se no il test passa sulla spiegazione del difetto
 * invece che sulla cura.
 */
class SolidIsPerElementTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** Le proprieta' composte che leggono --solid, e che percio' vanno calcolate per elemento. */
    private static final List<String> READ_SOLID =
            List.of("--metal-face:", "--plain-face:", "--lift-edge:", "--lift-edge-xs:",
                    "--button-face:", "--button-edge:", "--sign-edge:");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il selettore del blocco in cui cade una posizione: dall'ultima graffa aperta all'indietro. */
    private static String selectorAround(String source, int at) {
        int open = source.lastIndexOf('{', at);
        int before = Math.max(source.lastIndexOf('}', open), source.lastIndexOf('{', open - 1));
        return source.substring(before + 1, open).trim();
    }

    private static List<String> selectorsDeclaring(String source, String property) {
        List<String> found = new ArrayList<>();
        for (int at = source.indexOf(property); at >= 0; at = source.indexOf(property, at + 1)) {
            found.add(selectorAround(source, at));
        }
        return found;
    }

    @Test
    @DisplayName("la faccia e il fianco si calcolano sull'elemento, non su :root")
    void theFaceAndTheEdgeAreComputedPerElement() throws IOException {
        String css = css();

        for (String property : READ_SOLID) {
            List<String> selectors = selectorsDeclaring(css, property);
            assertThat(selectors)
                    .as(property + " e' dichiarata da qualche parte")
                    .isNotEmpty();
            assertThat(selectors)
                    .as(property + " legge --solid: dichiarata su :root lo legge da :root e"
                            + " ignora per sempre quello dell'elemento che la usa")
                    .allSatisfy(selector -> assertThat(selector.split(","))
                            .as("il selettore che la dichiara: ogni elemento o una classe (il vetro di una carta), mai la radice")
                            .noneMatch(part -> part.strip().matches(":root(\\[[^\\]]*])*")));
        }
    }

    /**
     * E --solid resta su :root, che e' l'altra meta' della regola: quello si eredita davvero, ed e'
     * il valore di ripiego dei novantanove elementi che non lo toccano. Toglierlo da li' lascerebbe
     * senza faccia tutto quello che non lo dichiara.
     */
    @Test
    @DisplayName("--solid invece sta su :root, perche' quello si eredita")
    void theColourItselfStaysInheritable() throws IOException {
        String css = css();

        assertThat(selectorsDeclaring(css, "--solid:"))
                .as("il colore della tessera parte da :root e scende per eredita'")
                .anySatisfy(selector -> assertThat(selector).isEqualTo(":root"));
    }
}
