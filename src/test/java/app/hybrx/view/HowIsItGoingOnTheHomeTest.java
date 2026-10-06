package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatReply;
import app.hybrx.model.BodyArea;
import app.hybrx.service.PainFollowUp;

/**
 * «Come va?» sulla home (lotto 3, 06/10), come nel mock approvato da Luca: sopra «In programma», le stesse pillole
 * della chat, e il numero va a {@code /chat/pain}, che lo scrive nella conversazione e ci porta. Zona, lato e numero
 * li controlla il server.
 */
class HowIsItGoingOnTheHomeTest {

    private static final PainFollowUp.Ask KNEE = new PainFollowUp.Ask(BodyArea.KNEE, BodyArea.Side.RIGHT,
            "Ginocchio, lato destro", "Sabato 03/10", 5, false, "martedì 29/09");

    @Test
    @DisplayName("la carta: il dolore, l'ultimo numero, le undici pillole verso /chat/pain, sopra «In programma»")
    void theCardAsks() throws Exception {
        HomePages home = new HomePages();
        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.of(KNEE));

        String page = home.render(Map.of());
        String card = TemplatePages.element(page, "<section class=\"card home-pain-ask\"");

        assertThat(card).contains("Ginocchio, lato destro: come va?")
                .contains("Sabato 03/10 era 5 su 10. Tocca il numero di adesso: la risposta va in chat.")
                .contains("action=\"/chat/pain\"").contains("name=\"area\" value=\"KNEE\"")
                .contains("name=\"side\" value=\"RIGHT\"");
        assertThat(card.split("name=\"decision\"", -1)).as("1-10 e «È passato»").hasSize(12);
        assertThat(page.indexOf("home-pain-ask")).isLessThan(page.indexOf(">In programma</h2>"));

        when(home.painFollowUp.dueFor(any(), any(), any())).thenReturn(Optional.empty());
        assertThat(home.render(Map.of())).doesNotContain("home-pain-ask");
    }

    @Test
    @DisplayName("il tocco va in chat; una zona, un lato o un numero scritti a mano non arrivano al servizio")
    void theTapGoesToTheChat() {
        CoachPages.Chat chat = new CoachPages.Chat();
        when(chat.chat.painFromHome(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(ChatReply.answered(UUID.randomUUID()));

        BodyPages.Answer answer = chat.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "6");
        assertThat(answer.redirect()).isEqualTo("/chat#chat-ultimo");
        verify(chat.chat).painFromHome(any(), org.mockito.ArgumentMatchers.eq(BodyArea.KNEE),
                org.mockito.ArgumentMatchers.eq(BodyArea.Side.RIGHT), org.mockito.ArgumentMatchers.eq(6));

        CoachPages.Chat other = new CoachPages.Chat();
        assertThat(other.post("/chat/pain", "area", "SPLEEN", "side", "RIGHT", "decision", "6").redirect())
                .isEqualTo("/");
        assertThat(other.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "11").redirect())
                .isEqualTo("/");
        assertThat(other.post("/chat/pain", "area", "KNEE", "side", "RIGHT", "decision", "yes").redirect())
                .isEqualTo("/");
        verify(other.chat, never()).painFromHome(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }
}
