package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.WorkoutSessionView;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.EffortAsk;

/**
 * 16/12, Luca, cerchiando «Segnato: «Nella media». La condizione lo conta.» in cima a una seduta finita: «Nel riquadro che
 * ho segnato dev'esserci il commento sull'allenamento che appare a fine sessione». The coach's summary lives in the card of
 * «Quanto hai spinto?», and a tap on the scale from a workout page leaves the summary alone there.
 */
class TheCommentSitsWhereTheEffortWasTest {

    @Test
    @DisplayName("il commento del coach sta nella carta in cima, quella di «Quanto hai spinto?»")
    void theSummaryIsInTheTopCard() {
        TrackerPages pages = new TrackerPages();
        WorkoutSessionView closed = TrackerPages.chiusa(TrackerPages.inCorso());
        pages.with(closed);
        when(pages.sessions.finish(any(), any())).thenReturn(true);

        String html = pages.finish(closed.id(), true).html();

        String card = app.myono.view.TemplatePages.element(html, "class=\"card effort-card session-comment-card");
        assertThat(card).contains("ai-summary-box");
    }

    @Test
    @DisplayName("toccata la scala da una seduta, la riga «Segnato» non c'è: resta il commento")
    void aTapFromAWorkoutLeavesTheComment() {
        EffortAsk efforts = mock(EffortAsk.class);
        when(efforts.rate(any(), any(), anyInt())).thenReturn(true);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(UUID.randomUUID(), "a@b.c", "A", Role.USER));
        EffortController controller = new EffortController(efforts, current, mock(CurrentAthlete.class),
                mock(MessageSource.class));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("HX-Request", "true");

        String view = controller.rate(UUID.randomUUID().toString(), "5", UUID.randomUUID().toString(),
                new ExtendedModelMap(), new RedirectAttributesModelMap(), request, new MockHttpServletResponse(),
                new MockHttpSession());

        assertThat(view).isEqualTo("fragments/effort-ask :: effortGone");
    }
}
