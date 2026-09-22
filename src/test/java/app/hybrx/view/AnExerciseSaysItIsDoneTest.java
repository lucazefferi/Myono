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
 * «tutte spuntate» è vero per definizione e il segno direbbe «fatto» su un esercizio senza serie.
 */
class AnExerciseSaysItIsDoneTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");

    private static WorkoutSetLogView set(boolean completed) {
        return new WorkoutSetLogView(UUID.randomUUID(), (short) 1, "8", null, (short) 90,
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
    @DisplayName("il segno sta attaccato al nome, e solo quando l'esercizio e' finito")
    void theMarkSitsOnTheNameRow() throws IOException {
        String markup = Files.readString(TRACKER, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        int titolo = markup.indexOf("<h3 class=\"session-exercise-name\">");
        int pezzo = markup.indexOf("class=\"session-exercise-title\"");
        int segno = markup.indexOf("class=\"session-done-badge\"");
        assertThat(titolo).as("la riga del nome c'e'").isGreaterThan(0);
        int nome = markup.indexOf("th:text=\"${exercise.exerciseName()}\"", titolo);
        assertThat(pezzo).as("nome e segno sono un pezzo solo").isGreaterThan(titolo);
        // Il NOME dentro al pezzo, non solo il segno: un pezzo che comincia dopo il nome lascia i
        // due figli separati esattamente come prima, ed e' la forma che questa prova deve vedere.
        assertThat(nome).as("il nome sta dentro al pezzo").isGreaterThan(pezzo);
        assertThat(segno).as("e il segno viene dopo di lui, nello stesso pezzo").isGreaterThan(nome);
        assertThat(segno).isLessThan(markup.indexOf("</h3>", titolo));

        // La testata e' un contenitore flessibile che manda a capo: un segno scritto come figlio
        // suo, accanto al nome, finisce da solo su una riga sotto appena il nome e' lungo. Dentro
        // al pezzo il testo scorre come testo, e lo spazio unificatore lo tiene attaccato.
        String dentro = markup.substring(pezzo, markup.indexOf("</h3>", titolo));
        assertThat(dentro)
                .as("e non c'e' spazio fra il nome e il segno che permetta di spezzarli")
                .contains("&#160;")
                .doesNotContainPattern("</span>\\s+<span\\s+class=\"session-done-badge\"");

        assertThat(dentro)
                .as("solo a tutte le serie spuntate")
                .contains("th:if=\"${exercise.allSetsDone()}\"");

        // Un segno e basta non dice niente a chi non lo vede: la parola c'e', per chi legge con uno
        // screen reader, e il glifo sta fuori dall'albero di accessibilita'.
        assertThat(dentro).contains("aria-hidden=\"true\"").contains("#{session.exercise.done}");
    }
}
