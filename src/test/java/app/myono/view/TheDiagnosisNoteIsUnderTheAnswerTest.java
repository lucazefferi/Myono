package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatMessageView;
import app.myono.model.SupportedLanguage;
import app.myono.service.CoachTopicPolicy;

/**
 * La nota della diagnosi si vede sotto la risposta, nella sua classe, e solo lì (01/12, Luca: <i>«togli la regola su
 * diagnosi, mettiamo un messaggio come questo sotto in caso di controllo diagnosi, in font più piccolo, grigio e
 * corsivo»</i>, e <i>«idem in chat»</i>). In chat la scrive il template dal messaggio; nei riquadri della Home è un
 * paragrafo dell'HTML salvato. La classe è una, quella della regola del foglio di stile.
 */
class TheDiagnosisNoteIsUnderTheAnswerTest {

    private static final String NOTE = CoachTopicPolicy.diagnosisNote(SupportedLanguage.ITALIAN);

    @Test
    @DisplayName("in chat la nota sta sotto la risposta con la diagnosi, con la classe della nota, e non sotto le altre")
    void theNoteIsUnderTheChatAnswer() {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        Instant now = Instant.parse("2026-12-01T08:06:00Z");
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(true, "<p>Oggi scarico.</p>", now, List.of(), null, null, null, null, null, null),
                new ChatMessageView(false, "Mi fa male il polpaccio, 8 su 10", now.plusSeconds(60), List.of(), null,
                        null),
                new ChatMessageView(true, "<p>Potrebbe essere una contrattura del polpaccio.</p>", now.plusSeconds(69),
                        List.of(), null, null, null, null, null, NOTE)));

        String page = CoachPages.render(chat.get("/chat/" + thread, Map.of()));

        String answer = TemplatePages.element(page, "id=\"chat-ultimo\"");
        assertThat(answer).contains("contrattura")
                .contains("<p class=\"" + CoachTopicPolicy.NOTE_CLASS + "\">A scopo puramente informativo. Ricorda che"
                        + " non sono un dispositivo medico");
        assertThat(page.split("class=\"" + CoachTopicPolicy.NOTE_CLASS + "\"", -1))
                .as("una nota sola, sotto la risposta con la diagnosi").hasSize(2);
    }

    /**
     * Chiesto alla cascata, in chat e nel riquadro della Home aperto. <b>Piegato la nota non c'è</b> (Luca, 03/12, con la
     * nota sotto l'anteprima di «Myono dice»: <i>«Il messaggio grigio non lo voglio in home, lì rimane anteprima del messaggio
     * completo, aprendolo in fondo appare il messaggio grigio. Ovunque»</i>): dal 01/12 al 03/12 restava anche a riquadro
     * chiuso.
     */
    @Test
    @DisplayName("la nota è più piccola, grigia del grigio di casa e in corsivo; nel riquadro solo aperto, in fondo")
    void theNoteIsSmallGreyAndItalic() throws java.io.IOException {
        Cascade css = Cascade.app();
        String note = "p." + CoachTopicPolicy.NOTE_CLASS;
        List<Cascade.El> folded = Cascade.placed(Cascade.chain("html", "body", "main.app-shell", "div.box-comment",
                "div.ai-feedback.advice-fold", "div.ai-feedback-box", "div.ai-feedback-body", note), false, true);
        List<List<Cascade.El>> places = List.of(
                Cascade.chain("html", "body", "main.app-shell", "div.chat-thread", "div.bubble.bubble-coach", note),
                // In fondo al corpo, dopo la lettura: mai il primo figlio, che piegato si mostra comunque.
                Cascade.placed(Cascade.chain("html", "body", "main.app-shell", "div.box-comment.is-advice-open",
                        "div.ai-feedback.advice-fold", "div.ai-feedback-box", "div.ai-feedback-body", note), false, true));
        for (List<Cascade.El> place : places) {
            assertThat(css.winner(place, "font-style", Cascade.Context.PHONE).value()).isEqualTo("italic");
            assertThat(css.winner(place, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--mut)");
            assertThat(css.winner(place, "font-size", Cascade.Context.PHONE).value()).isEqualTo("12px");
        }
        // Dal 02/12 la nota si vede solo aperto (Luca: «non mostrare avviso sul dispositivo medico, quello solo quando si clicca
        // "leggi tutto"»): piegato no, aperto sì.
        assertThat(css.winner(places.get(1), "display", Cascade.Context.PHONE).value())
                .as("aperto, la nota in fondo").isEqualTo("block");
        assertThat(css.winner(folded, "display", Cascade.Context.PHONE).value())
                .as("piegato, l'anteprima senza la nota").isEqualTo("none");
    }

    /**
     * Luca, 06/12, cerchiando il secondo paragrafo di «Myono dice» chiuso: <i>«Troppo testo qua, anteprima di massimo 2/3
     * righe poi scritta leggi tutto»</i>. Fino ad allora otto righe (02/12).
     */
    @Test
    @DisplayName("chiuso, il riquadro mostra tre righe e poi «Leggi tutto»")
    void threeLinesThenReadItAll() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> folded = Cascade.chain("html", "body", "main.app-shell", "div.box-comment",
                "div.ai-feedback.advice-fold", "div.ai-feedback-box", "div.ai-feedback-body");
        assertThat(css.winner(folded, "max-height", Cascade.Context.PHONE).value()).isEqualTo("calc(1.5em * 3)");
    }
}
