package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.BoxAdvice;
import app.hybrx.dto.ChatMessageView;
import app.hybrx.model.ChatMessage;
import app.hybrx.model.DashboardBox;
import app.hybrx.service.AiBudgetGuard;

/**
 * <b>I token di un'azione dell'AI si vedono</b> (04/10, Luca: <i>«ad ogni azione compiuta da ai devi mostrare
 * quanti token sono stati consumati a schermo»</i>, per tutti, «a scopo di debug per ora»; e alla domanda
 * «dove?», tutti e due: l'avviso dopo l'azione, e il numero salvato sotto la risposta della chat e accanto
 * all'ora del commento di una carta). Tutto spento da {@code showTokens} ({@code APP_AI_SHOW_TOKENS=false}).
 */
class TheTokensAreOnScreenTest {

    private static final Instant NOW = Instant.parse("2026-10-04T13:06:00Z");

    private static String chat(boolean showTokens) throws Exception {
        UUID thread = UUID.randomUUID();
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.history.messagesOf(eq(thread), any(), anyInt())).thenReturn(List.of(
                new ChatMessageView(false, "FC medio?", NOW, List.of(), null, null, null),
                new ChatMessageView(true, "<p>A luglio la media era 158 bpm.</p>", NOW.plusSeconds(9), List.of(),
                        null, 1_840, null)));
        BodyPages.Answer answer = chat.get("/chat/" + thread, Map.of());
        Map<String, Object> model = new HashMap<>(answer.model());
        model.put("showTokens", showTokens);
        return CoachPages.render(new BodyPages.Answer(answer.view(), model, answer.redirect(), answer.flash(),
                answer.status(), answer.hxRedirect()));
    }

    @Test
    @DisplayName("sotto la risposta della chat, i token del turno; sotto la domanda niente")
    void underAChatReply() throws Exception {
        String page = chat(true);

        String reply = TemplatePages.element(page, "id=\"chat-ultimo\"");
        assertThat(reply).containsPattern("<p class=\"bubble-tokens\">\\s*1\\.840 token\\s*</p>");
        assertThat(page.split("bubble-tokens\"", -1)).as("una volta sola: la domanda non ne ha").hasSize(2);
        assertThat(chat(false)).as("spento, niente").doesNotContain("bubble-tokens");
    }

    @Test
    @DisplayName("accanto all'ora del commento di una carta, i token della sua scrittura")
    void besideACardsComment() {
        Map<String, Object> model = new HashMap<>();
        model.put("box", DashboardBox.LOAD);
        model.put("boxAdvice", new BoxAdvice("<p>Settimana solida.</p>", NOW, LocalDate.of(2026, 10, 4), false, 1,
                "f", 1_230));
        model.put("boxCommentError", null);
        model.put("boxCommentPending", false);
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));

        model.put("showTokens", true);
        assertThat(TemplatePages.view("fragments/box-comment :: comment", model))
                .containsPattern("class=\"box-advice-when muted\">04/10 15:06 · 1\\.230 token</span>");

        model.put("showTokens", false);
        assertThat(TemplatePages.view("fragments/box-comment :: comment", model))
                .contains("class=\"box-advice-when muted\">04/10 15:06</span>");
    }

    @Test
    @DisplayName("un commento scritto prima, senza il numero, ha l'ora e basta")
    void anOldCommentHasJustItsTime() {
        Map<String, Object> model = new HashMap<>();
        model.put("box", DashboardBox.LOAD);
        model.put("boxAdvice", new BoxAdvice("<p>Settimana solida.</p>", NOW, LocalDate.of(2026, 10, 4), false, 1, "f"));
        model.put("boxCommentError", null);
        model.put("boxCommentPending", false);
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        model.put("showTokens", true);

        assertThat(TemplatePages.view("fragments/box-comment :: comment", model))
                .contains("class=\"box-advice-when muted\">04/10 15:06</span>");
    }

    @Test
    @DisplayName("dopo un redirect, l'avviso arriva già scritto nel vassoio del layout")
    void afterARedirectTheNoteIsInTheTray() {
        Map<String, Object> model = new HashMap<>();
        model.put("showTokens", true);
        model.put("aiTokensSpent", new AiBudgetGuard.Tokens(1_610, 230));

        String tray = TemplatePages.view("fragments/ai-tokens :: tray", model);
        assertThat(tray).contains("id=\"ai-tokens\"").contains("Questa azione: 1.840 token")
                .contains("1.610 in · 230 out");

        model.put("showTokens", false);
        assertThat(TemplatePages.view("fragments/ai-tokens :: tray", model)).doesNotContain("ai-tokens");
    }

    /**
     * Una risposta scritta prima del 04/10 teneva solo i token della sua uscita (l'entrata stava sulla
     * domanda): sommarli direbbe un numero falso, e non si mostra niente.
     */
    @Test
    @DisplayName("una risposta di prima, con la sola uscita, non dice un numero")
    void anOldReplyShowsNoFigure() {
        ChatMessage old = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.ASSISTANT, "ok");
        old.recordTokens(0, 230);
        assertThat(old.tokensUsed()).isNull();

        ChatMessage now = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.ASSISTANT, "ok");
        now.recordTokens(1_610, 230);
        assertThat(now.tokensUsed()).isEqualTo(1_840);

        ChatMessage question = new ChatMessage(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                ChatMessage.Role.USER, "FC medio?");
        question.recordTokens(1_610, 0);
        assertThat(question.tokensUsed()).isNull();
    }
}
