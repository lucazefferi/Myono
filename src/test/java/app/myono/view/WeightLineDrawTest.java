package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La linea del peso corre da sinistra a destra e accende i punti che incontra, in due secondi.
 *
 * <p><i>"Crea animazione della linea del grafico che scorre da sx verso dx toccando i vari punti, in
 * 2 sec."</i>
 *
 * <p>Quello che questi controlli tengono fermo e' il pezzo che si rompe in silenzio. Il disegno e'
 * un tratteggio lungo quanto la linea che viene spostato da un capo all'altro, e la lunghezza vera
 * dipende da quante pesate ci sono e da quanto salgono e scendono: cambia da un atleta all'altro e
 * un fotogramma CSS non puo' conoscerla. {@code pathLength="100"} e' cio' che la rende scrivibile per
 * chiunque - toglierlo lascia un'animazione che sembra funzionare su una serie di dati e non su
 * un'altra.
 */
class WeightLineDrawTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/weight/index.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il percorso dichiara di essere lungo cento, cosi' il fotogramma vale per tutti")
    void thePathIsNormalised() throws IOException {
        assertThat(read(PAGE))
                .contains("pathLength=\"100\"")
                .contains("stroke-dasharray=\"100\"");
    }

    /**
     * Lo scostamento a zero sta nell'attributo, non nel fotogramma.
     *
     * <p>E' quello che tiene giusto il disegno da fermo: chi ha chiesto meno movimento, chi ha gli
     * script spenti e chi arriva a pagina gia' scorsa vede la linea intera, non una linea a meta'.
     * Un fotogramma con "to" al posto di "from" farebbe esattamente il contrario.
     */
    @Test
    @DisplayName("da fermo la linea e' intera, e l'animazione parte da nascosta")
    void theStaticStateIsTheFinishedLine() throws IOException {
        assertThat(read(PAGE)).contains("stroke-dashoffset=\"0\"");
        assertThat(read(CSS)).contains("@keyframes weight-draw { from { stroke-dashoffset: 100; } }");
    }

    /** Due secondi, e a velocita' costante: e' una cosa che avanza lungo un asse del tempo. */
    @Test
    @DisplayName("due secondi, lineari, e solo dove il movimento e' gradito")
    void twoSecondsAtAConstantSpeed() throws IOException {
        String css = read(CSS);

        // La regola la condivide la curva del telefono (23/10): il peso ci sta dentro, con le sue due linee.
        assertThat(css).containsPattern(
                "  \\.weight-chart\\.is-visible \\.weight-line,\n"
                + "  \\.weight-chart\\.is-visible \\.weight-target-line,?[^{]*\\{ animation: weight-draw 2s linear; \\}");
        int movimento = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n"
                + "  /* La riga dell'obiettivo corre con quella del peso");
        assertThat(movimento).as("dentro alla regola del movimento").isGreaterThan(0);
    }

    /**
     * I ventuno ritardi, uno ogni cinque per cento dei due secondi.
     *
     * <p>Sono classi e non stili in linea perche' la Content-Security Policy non ammette i secondi,
     * ed e' lo stesso espediente delle altezze "line-N" di ogni altro grafico qui dentro. Il primo e
     * l'ultimo sono quelli che contano: se l'ultimo non fosse a due secondi, la linea arriverebbe in
     * fondo a un punto che non c'e' ancora.
     */
    @Test
    @DisplayName("ogni punto ha il suo ritardo, dal primo istante all'ultimo")
    void everyDotHasItsMoment() throws IOException {
        String css = read(CSS);

        for (int percent = 0; percent <= 100; percent += 5) {
            assertThat(css)
                    .as("il ritardo del punto al " + percent + "%")
                    .containsPattern("\\.weight-chart\\.is-visible \\.lights-" + percent + "(,[^{]*)? \\{ animation-delay: ");
        }
        assertThat(css).contains(".lights-0 { animation-delay: 0s; }");
        assertThat(css)
                .as("l'ultimo si accende quando la linea finisce di correre")
                .contains(".lights-100 { animation-delay: 2s; }");
        assertThat(css)
                .as("backwards, o il punto e' visibile prima che il suo ritardo scada")
                .contains("animation: weight-dot-in .25s ease-out backwards;");
    }

    /** E il ritardo lo scrive il server sul punto, altrimenti le ventuno regole non toccano nulla. */
    @Test
    @DisplayName("il punto porta addosso la classe del proprio ritardo")
    void theDotCarriesItsClass() throws IOException {
        assertThat(read(PAGE)).contains("th:classappend=\"${dot.lightsAt()}\"");
    }

    /**
     * La riga dell'obiettivo corre con quella del peso, e usa lo stesso espediente.
     *
     * <p>Sono la stessa cosa vista due volte - dove sei e dove volevi essere - e due andature
     * diverse le farebbero leggere come due grafici sovrapposti. Il verde non passa dall'accento:
     * l'accento cambia con il tema scelto dall'atleta, e un obiettivo che diventa rosa o arancione a
     * seconda della giornata smette di essere riconoscibile a colpo d'occhio.
     */
    @Test
    @DisplayName("la riga dell'obiettivo e' verde, tratteggiata, e corre con quella del peso")
    void theTargetRuleRunsWithTheWeightLine() throws IOException {
        assertThat(read(PAGE))
                .contains("<line class=\"weight-target-line\"")
                .as("normalizzata come la linea del peso, o l'animazione dipenderebbe dalla larghezza")
                .contains("pathLength=\"100\" stroke-dasharray=\"100\" stroke-dashoffset=\"0\"");
        assertThat(read(CSS))
                .contains(".weight-target-line {")
                .contains("  stroke: var(--ok);");
    }

    /** E solo quando l'obiettivo cade dentro all'asse: fuori sarebbe una riga incollata a un bordo. */
    @Test
    @DisplayName("nessuna riga verde se l'obiettivo non e' sul grafico")
    void noRuleWhenTheGoalIsOffTheChart() throws IOException {
        assertThat(read(PAGE)).contains("th:if=\"${weightHistory.hasTarget()}\"");
    }
}
