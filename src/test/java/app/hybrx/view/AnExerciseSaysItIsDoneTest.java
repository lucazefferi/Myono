package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.WorkoutExerciseLogView;
import app.hybrx.dto.WorkoutSetLogView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un esercizio con tutte le serie spuntate lo dice accanto al proprio nome.
 *
 * <p><i>«Quando ho spuntato tutte le serie deve esserci un'icona vicino al nome esercizio per far
 * capire fatto.»</i> In esecuzione le carte sono chiuse tranne quella su cui si sta lavorando: di
 * un esercizio si vede il nome e basta, e finito o nemmeno cominciato erano identici.
 *
 * <p>La risposta è un metodo, quindi si prova chiamandolo — è l'unica forma che vede anche il caso
 * che una scansione del sorgente non può nemmeno formulare: una lista vuota, dove
 * «tutte spuntate» è vero per definizione e la carta direbbe «fatto» su un esercizio senza serie.
 *
 * <p><b>Prima era una spunta accanto al nome, e non è piaciuta:</b> <i>«non mi piace tanto»</i>. Era
 * anche la stessa cosa detta due volte, visto che ogni riga dentro alla carta la spunta ce l'ha
 * già. Adesso <b>l'esercizio finito si spegne</b> e prende un filo d'accento sul fianco, così
 * l'unica cosa accesa nella pagina è quello che resta da fare.
 */
class AnExerciseSaysItIsDoneTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static WorkoutSetLogView set(boolean completed) {
        return new WorkoutSetLogView(UUID.randomUUID(), "8", null, (short) 90,
                "8", null, (short) 90, completed);
    }

    private static WorkoutExerciseLogView exercise(WorkoutSetLogView... sets) {
        return new WorkoutExerciseLogView(UUID.randomUUID(), "Panca piana", null, null, false,
                null, false, List.of(sets));
    }

    @Test
    @DisplayName("fatto solo quando le serie ci sono TUTTE e sono tutte spuntate")
    void doneOnlyWhenEverySetIsTicked() {
        assertThat(exercise(set(true), set(true), set(true)).allSetsDone())
                .as("tre su tre").isTrue();
        assertThat(exercise(set(true), set(false), set(true)).allSetsDone())
                .as("una in mezzo che manca").isFalse();
        assertThat(exercise(set(false), set(false)).allSetsDone())
                .as("nemmeno cominciato").isFalse();

        // Il caso che rende utile questa prova: allMatch su una lista vuota risponde true, e il
        // segno finirebbe accanto a un esercizio che di serie non ne ha nessuna.
        assertThat(exercise().allSetsDone()).as("nessuna serie non e' 'tutte fatte'").isFalse();
    }

    @Test
    @DisplayName("la carta finita si spegne, e lo dice anche a chi non vede il tono")
    void theFinishedCardGoesQuiet() throws IOException {
        String markup = Files.readString(TRACKER, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        // Lo dice la carta, non il titolo: quello che si abbassa di tono e' tutta la testata
        // chiusa, e il filo sta sul bordo della carta.
        int carta = markup.indexOf("<details class=\"card session-exercise\"");
        assertThat(carta).as("la carta dell'esercizio c'e'").isGreaterThan(0);
        // La proprieta', non l'espressione intera: la stessa th:classappend porta anche
        // is-left-out (gambe pesanti), e un attributo confrontato intero si rompe alla seconda classe.
        assertThat(markup.substring(carta, markup.indexOf('>', carta)))
                .containsPattern("th:classappend=\"[^\"]*exercise\\.allSetsDone\\(\\)\\}? \\? 'is-done'");

        // Un tono piu' basso non si sente: la parola resta, invisibile, accanto al nome.
        // Ancorata alla TESTATA DELLA CARTA: exerciseName() compare anche nel riepilogo della
        // seduta finita, piu' in alto nel file, e cercarlo da solo trova quello.
        int testa = markup.indexOf("<h3 class=\"session-exercise-name\">", carta);
        assertThat(testa).as("la riga del nome c'e'").isGreaterThan(carta);
        String testata = markup.substring(testa, markup.indexOf("</h3>", testa));
        assertThat(testata).contains("th:text=\"${exercise.exerciseName()}\"");
        assertThat(testata)
                .contains("class=\"sr-only\"")
                .contains("th:if=\"${exercise.allSetsDone()}\"")
                .contains("#{session.exercise.done}");

        // E la spunta di prima non e' rimasta in giro: due modi di dire la stessa cosa sono due
        // modi che divergono.
        assertThat(markup).doesNotContain("session-done-badge");
    }

    @Test
    @DisplayName("si spegne la testata, non la carta aperta, e il filo dice che e' un grigio soddisfatto")
    void onlyTheHeadDimsAndTheEdgeIsAccented() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        // Aperta, una tabella di serie al 60% si legge come disabilitata, e quelle righe restano
        // modificabili fino alla fine della seduta: si spegne la testata chiusa, non il contenuto.
        // Nello stesso gruppo della carta conclusa (21/10), che si spegne allo stesso modo.
        assertThat(css).containsPattern("\\.session-exercise\\.is-done > \\.session-exercise-head,?\\s*"
                + "(\\.session-exercise\\.is-concluded > \\.session-exercise-head\\s*)?\\{ opacity:");

        // Il grigio in questa applicazione vuol dire anche "non disponibile", e uno stato non puo'
        // rispondere a due domande: il filo e' nell'accento, cioe' il colore di cio' che e' fatto.
        // In --accent-text dal 26/09: con volt nel chiaro l'accento pieno era un filo giallo chiaro
        // su una carta bianca, cioe' nessun filo (critica della pagina al ridisegno, E8).
        int filo = css.indexOf(".session-exercise.is-done::after {");
        assertThat(filo).as("il filo sul fianco c'e'").isGreaterThan(0);
        assertThat(css.substring(filo, css.indexOf('}', filo)))
                .contains("position: absolute")
                .contains("left: 0")
                .contains("background: var(--accent-text)");

        assertThat(css).doesNotContain("session-done-badge");
    }
}
