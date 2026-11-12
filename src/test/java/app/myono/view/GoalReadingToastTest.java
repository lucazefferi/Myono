package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'avviso che dice cosa il coach ha capito resta abbastanza da poterlo leggere.
 *
 * <p><i>"Il toast che appare qui quando fai 'leggi quello che ho scritto' deve rimanere per almeno 7
 * secondi, e poi la scritta del bottone deve essere analizza."</i>
 *
 * <p>Il motivo per cui quattro secondi non bastavano: questo non e' un "salvato". Gli altri avvisi a
 * comparsa confermano un gesto appena fatto e si leggono in una parola; questo porta l'elenco degli
 * obiettivi che il coach ha spuntato al posto dell'atleta, e va confrontato con quello che aveva
 * scritto. Quattro secondi sono il tempo di accorgersi che c'e' un elenco, non di leggerlo.
 */
class GoalReadingToastTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Una curva sua, non solo una durata piu' lunga.
     *
     * <p>Allungando {@code saved-fade} le percentuali restano proporzionali, quindi otto secondi
     * darebbero comunque quattro secondi e mezzo di lettura e il resto in dissolvenza. Qui il pieno
     * arriva fino all'88% di sette secondi e mezzo - circa sei e mezzo - e la dissolvenza sta tutta
     * in fondo.
     */
    @Test
    @DisplayName("l'avviso degli obiettivi letti dura sette secondi e mezzo, pieno fino in fondo")
    void theReadingStaysLongEnoughToBeRead() throws IOException {
        String css = read(CSS);

        assertThat(css).contains(".goal-suggested { animation: goal-read-fade 7.5s ease-out forwards; }");
        int curve = css.indexOf("@keyframes goal-read-fade");
        assertThat(curve).as("ha una curva sua").isGreaterThan(0);
        assertThat(css.substring(curve, css.indexOf('}', css.indexOf("100%", curve))))
                .as("resta pieno fino a quasi la fine invece di sfumare da meta' corsa")
                .contains("4%, 88% { opacity: 1;");
    }

    /** E chi ha chiesto meno movimento se lo tiene fermo, come gli altri tre avvisi. */
    @Test
    @DisplayName("con il movimento ridotto non sparisce affatto")
    void reducedMotionKeepsIt() throws IOException {
        String css = read(CSS);
        int reduced = css.indexOf("@media (prefers-reduced-motion: reduce) {\n  .alert-success,");
        assertThat(reduced).isGreaterThan(0);
        assertThat(css.substring(reduced, css.indexOf("\n}", reduced)))
                .contains(".goal-suggested { animation: none; }");
    }

    /** E il bottone dice cosa fa premerlo. */
    @Test
    @DisplayName("il bottone si chiama Analizza nelle due lingue")
    void theButtonSaysAnalyse() throws IOException {
        assertThat(read(Path.of("src/main/resources/messages_it.properties")))
                .contains("onboarding.goals.read=Analizza");
        assertThat(read(Path.of("src/main/resources/messages.properties")))
                .contains("onboarding.goals.read=Analyse");
    }
}
