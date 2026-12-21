package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.ChatMessageView;
import app.myono.model.AppSection;
import app.myono.service.MealMention;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Registra un pasto» under a coach reply opens the meal sheet with what the athlete said in it (21/12, Luca: <i>«deve
 * mandare alla scheda alimentazione col testo chiesto dall'utente già inserito»</i>). The link names the reply, and the
 * meal page reads the words from there for the athlete who opens it ({@code AMealSaidInChatIsOfferedTest}).
 */
class AMealFromTheChatOpensTheSheetTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    @Test
    @DisplayName("sotto la risposta del coach «Registra un pasto» porta il foglio del pasto e il messaggio da cui leggere")
    void theLinkNamesTheReply() throws Exception {
        UUID thread = UUID.randomUUID();
        UUID replyId = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "ho mangiato un panino", NOW, List.of(), null, null),
                new ChatMessageView(true, "<p>Registro «un panino» nel monitor nutrizionale?</p>", NOW.plusSeconds(1),
                        List.of(AppSection.MEAL_LOG), null, null, null, null, null, null, replyId, null, false, null)));

        String reply = TemplatePages.element(CoachPages.render(chat.get("/chat/" + thread, Map.of())),
                "id=\"chat-ultimo\"");
        assertThat(reply).contains("href=\"/diet?pasto=true&amp;dalla=" + replyId + "#pasto\"")
                .contains(">Registra un pasto<");
    }

    @Test
    @DisplayName("il foglio del pasto si apre con le parole dette in chat già nella casella")
    void theSheetOpensWithTheWords() {
        UUID replyId = UUID.randomUUID();
        BodyPages.Diet diet = new BodyPages.Diet();
        MealMention meals = mock(MealMention.class);
        when(meals.typedFor(BodyPages.ATHLETE, replyId)).thenReturn(Optional.of("un panino"));
        diet.controller.setMealMention(meals);

        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(BodyPages.render("diet/index",
                diet.get(Map.of(), "pasto", "true", "dalla", replyId.toString()).model()), "pasto");
        assertThat(TheBodyWeightTakesACommaTest.field(sheet, "meal")).contains("value=\"un panino\"");

        String plain = TheWeightSheetComesBackAsTypedTest.sheet(BodyPages.render("diet/index",
                diet.get(Map.of(), "pasto", "true").model()), "pasto");
        assertThat(TheBodyWeightTakesACommaTest.field(plain, "meal")).contains("value=\"\"");
    }
}
