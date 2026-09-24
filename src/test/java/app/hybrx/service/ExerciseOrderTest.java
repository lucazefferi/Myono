package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The order of a schedule is part of the schedule.
 *
 * <p>"Se aggiungo un esercizio nuovo ora va automaticamente in fondo, e esercizi che erano alla fine
 * vengono fagocitati a metà scheda: la progressione nelle schede è importante."
 *
 * <p>Appending is right — the bottom is where somebody is writing — and what was missing is the way
 * to carry it to where it belongs: the drag handle, the same one the library uses. The two arrows
 * and the endpoint behind them are gone (scan S-139): the order is staged on the page and saved with
 * the rest of the schedule.
 */
class ExerciseOrderTest {

    @Test
    @DisplayName("the page offers a drag handle instead of the two move arrows")
    void theDragHandleIsThere() throws IOException {
        String builder = Files.readString(
                Path.of("src/main/resources/templates/fragments/plan-builder.html"),
                StandardCharsets.UTF_8);
        String js = Files.readString(
                Path.of("src/main/resources/static/js/app.js"),
                StandardCharsets.UTF_8);

        assertThat(builder)
                .contains("data-plan-drag-handle")
                /*
                  E' la maniglia della libreria, non una sua: "usa il simbolo presente di fianco a
                  esegui scheda per spostare gli elementi". Stesso segno e stesso gesto in tutti e
                  due i posti dove si riordina qualcosa, quindi qui si verifica proprio quella
                  classe - un disegno suo sarebbe un secondo vocabolario per la stessa azione.
                */
                .containsPattern("class=\"[^\"]*\\bplan-grip\\b[^\"]*\"")
                /*
                  La classe dentro all'attributo, non l'attributo intero: la crocetta adesso porta
                  anche delta-x e orb-x - "tutte le X sono solo una X" - e un confronto sull'attributo
                  esatto falliva su un bottone che c'e' ancora ed e' anche piu' curato di prima.
                  Con i confini di parola, perche' un contains secco su un nome trova anche i nomi
                  piu' lunghi che lo contengono: e' la trappola che questo repository ha gia' pagato.
                */
                .containsPattern("class=\"[^\"]*\\bplan-exercise-remove\\b[^\"]*\"")
                .doesNotContain("data-plan-draft-move=\"up\"")
                .doesNotContain("data-plan-draft-move=\"down\"");

        assertThat(js)
                .contains("startExerciseDrag(event, handle)")
                .contains("document.addEventListener('pointermove', moveExerciseDrag, true)")
                .contains("markDirty();");

        int declaration = js.indexOf("function moveExerciseDrag(event)");
        int binding = js.indexOf("document.addEventListener('pointermove', moveExerciseDrag, true)");
        assertThat(declaration)
                .as("the drag listener must be bound only after its function exists in the same module")
                .isGreaterThan(0)
                .isLessThan(binding);

    }
}
