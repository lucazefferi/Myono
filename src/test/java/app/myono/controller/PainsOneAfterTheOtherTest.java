package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteNow;
import app.myono.dto.ChatReply;
import app.myono.model.BodyArea;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.ChatService;
import app.myono.service.CoachOperations;
import app.myono.service.PainFollowUp;
import app.myono.util.RateLimiter;

/**
 * «Come va?» un dolore dopo l'altro sulla home, e la chat solo alla fine (15/10). Luca, dopo il polpaccio e il ginocchio
 * mandati in chat uno per volta: <i>«deve prima chiedere tutti dolori memorizzati, prima polpaccio e dopo aver inserito
 * quello appare scala per ginocchio e così via finché non ho risposto a tutti i dolori memorizzati, e solo alla fine
 * aprire la chat e rispondere in merito al quadro generale!»</i>
 */
class PainsOneAfterTheOtherTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final AthleteNow NOW = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 15),
            LocalTime.of(10, 35));
    private static final PainFollowUp.Ask KNEE = new PainFollowUp.Ask(BodyArea.KNEE, BodyArea.Side.RIGHT, "Ginocchio",
            "Ginocchio, lato destro", "Ieri", 2, false, "lunedì 12/10");

    private final ChatService chat = mock(ChatService.class);
    private final PainFollowUp pains = mock(PainFollowUp.class);
    private final MockHttpSession session = new MockHttpSession();
    private final PainRoundController controller = controller();

    private PainRoundController controller() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(ATHLETE)).thenReturn(NOW);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        return new PainRoundController(chat, pains, clock, current, new RateLimiter(), 300);
    }

    private static MockHttpServletRequest htmx() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("HX-Request", "true");
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE,
                new org.springframework.web.servlet.FlashMap());
        request.setAttribute(org.springframework.web.servlet.DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE,
                new org.springframework.web.servlet.support.SessionFlashMapManager());
        return request;
    }

    @Test
    @DisplayName("il polpaccio si segna e la carta diventa il ginocchio, sulla home; dopo il ginocchio, la chat con il quadro")
    void oneAfterTheOtherThenTheChat() {
        when(chat.recordPainNumber(eq(ATHLETE), any(), any(), anyInt())).thenAnswer(said -> Optional.of(
                new CoachOperations.PainNumber(said.getArgument(1, BodyArea.class).name(),
                        said.getArgument(2, BodyArea.Side.class).name(), said.getArgument(3, Integer.class))));
        when(pains.dueFor(any(), eq(NOW), any())).thenReturn(Optional.of(KNEE));
        when(pains.dueCount(any(), eq(NOW))).thenReturn(1L);
        ExtendedModelMap model = new ExtendedModelMap();
        MockHttpServletResponse response = new MockHttpServletResponse();

        String view = controller.answer("CALF", "RIGHT", "1", model, new RedirectAttributesModelMap(), htmx(), response,
                session);

        assertThat(view).as("la carta del dolore dopo, non la chat").isEqualTo("fragments/pain-ask :: painAsk");
        assertThat(response.getHeader("HX-Redirect")).isNull();
        assertThat(model.getAttribute("painAsk")).isEqualTo(KNEE);
        assertThat(model.getAttribute("painAskStep")).isEqualTo(2);
        assertThat(model.getAttribute("painAskOf")).isEqualTo(2L);
        verify(chat).recordPainNumber(ATHLETE, BodyArea.CALF, BodyArea.Side.RIGHT, 1);
        verify(chat, never()).painRound(any(), any());

        when(pains.dueFor(any(), eq(NOW), any())).thenReturn(Optional.empty());
        when(chat.painRound(eq(ATHLETE), any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        MockHttpServletResponse last = new MockHttpServletResponse();

        controller.answer("KNEE", "RIGHT", "2", new ExtendedModelMap(), new RedirectAttributesModelMap(), htmx(), last,
                session);

        assertThat(last.getHeader("HX-Redirect")).isEqualTo("/chat#chat-ultimo");
        verify(chat).painRound(ATHLETE, List.of(new CoachOperations.PainNumber("CALF", "RIGHT", 1),
                new CoachOperations.PainNumber("KNEE", "RIGHT", 2)));
        assertThat(session.getAttribute(PainRoundController.ROUND)).as("il giro è finito").isNull();
    }

    @Test
    @DisplayName("senza script il tocco torna alla home, sulla carta; un modulo scritto a mano non segna niente")
    void withoutScriptAndByHand() {
        when(chat.recordPainNumber(eq(ATHLETE), any(), any(), anyInt())).thenAnswer(said -> Optional.of(
                new CoachOperations.PainNumber(said.getArgument(1, BodyArea.class).name(),
                        said.getArgument(2, BodyArea.Side.class).name(), said.getArgument(3, Integer.class))));
        when(pains.dueFor(any(), eq(NOW), any())).thenReturn(Optional.of(KNEE));

        assertThat(controller.answer("CALF", "RIGHT", "1", new ExtendedModelMap(), new RedirectAttributesModelMap(),
                new MockHttpServletRequest(), new MockHttpServletResponse(), session))
                .isEqualTo("redirect:/dashboard#come-va");

        for (String[] wrong : new String[][] {{"SPLEEN", "RIGHT", "6"}, {"KNEE", "RIGHT", "11"}, {"KNEE", "UP", "6"},
                {"KNEE", "RIGHT", "yes"}}) {
            assertThat(controller.answer(wrong[0], wrong[1], wrong[2], new ExtendedModelMap(),
                    new RedirectAttributesModelMap(), new MockHttpServletRequest(), new MockHttpServletResponse(),
                    session)).isEqualTo("redirect:/dashboard");
        }
        verify(chat, never()).recordPainNumber(any(), eq(BodyArea.KNEE), any(), anyInt());
    }

    @Test
    @DisplayName("lo stesso dolore toccato due volte vale una, con l'ultimo numero; un giro di ieri non conta oggi")
    void theSamePainOnceAndOnlyToday() {
        when(chat.recordPainNumber(eq(ATHLETE), any(), any(), anyInt())).thenAnswer(said -> Optional.of(
                new CoachOperations.PainNumber(said.getArgument(1, BodyArea.class).name(),
                        said.getArgument(2, BodyArea.Side.class).name(), said.getArgument(3, Integer.class))));
        session.setAttribute(PainRoundController.ROUND, new PainRoundController.Round(NOW.today().minusDays(1),
                List.of(new CoachOperations.PainNumber("HIP", "LEFT", 5))));
        when(pains.dueFor(any(), eq(NOW), any())).thenReturn(Optional.of(KNEE));
        controller.answer("CALF", "RIGHT", "3", new ExtendedModelMap(), new RedirectAttributesModelMap(), htmx(),
                new MockHttpServletResponse(), session);
        controller.answer("CALF", "RIGHT", "1", new ExtendedModelMap(), new RedirectAttributesModelMap(), htmx(),
                new MockHttpServletResponse(), session);

        when(pains.dueFor(any(), eq(NOW), any())).thenReturn(Optional.empty());
        when(chat.painRound(eq(ATHLETE), any())).thenReturn(ChatReply.answered(UUID.randomUUID()));
        controller.answer("KNEE", "RIGHT", "2", new ExtendedModelMap(), new RedirectAttributesModelMap(), htmx(),
                new MockHttpServletResponse(), session);

        verify(chat).painRound(ATHLETE, List.of(new CoachOperations.PainNumber("CALF", "RIGHT", 1),
                new CoachOperations.PainNumber("KNEE", "RIGHT", 2)));
    }
}
