package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.AiMemoryRepository;

/**
 * La domanda del coach su una nota da ricontrollare, nel check-up (09/11, Luca: «deve chiedere in chat e nel check-up [...]
 * tipo "come va il gomito, fa sempre male dopo le partite?"»): la domanda nella bolla del coach, e le due risposte che
 * mandano la nota al server; dopo la risposta, la frase al posto dei bottoni.
 */
class TheCheckUpAsksAboutAnOldNoteTest {

    @Test
    @DisplayName("la domanda con «È passato» e «Fa ancora male», e la frase dopo la risposta")
    void theQuestionAndTheAnswer() {
        UUID note = UUID.randomUUID();
        Map<String, Object> model = new HashMap<>();
        model.put("noteQuestion", new AiMemoryRepository.PendingQuestion(note,
                "Come va il gomito, fa ancora male dopo le partite?"));
        String asked = TemplatePages.view("fragments/daily-check-in :: ask", model);

        assertThat(asked).contains("Come va il gomito, fa ancora male dopo le partite?")
                .contains("name=\"nota\" value=\"" + note + "\"")
                .containsPattern("name=\"risposta\" value=\"passato\"[^>]*>È passato<")
                .containsPattern("name=\"risposta\" value=\"ancora\"[^>]*>Fa ancora male<")
                .contains("hx-post=\"/check-up/domanda\"");

        model.put("noteAnswered", "checkin.ask.passed");
        String answered = TemplatePages.view("fragments/daily-check-in :: ask", model);
        assertThat(answered).contains("lo tolgo dalle cose da tenere d&#39;occhio").doesNotContain("name=\"risposta\"");
    }
}
