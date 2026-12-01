package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.DashboardCommentController;
import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.model.DashboardBox;
import app.myono.service.DashboardCommentService;

/**
 * <b>Al mattino, prima del check-up, la Home invita a farlo</b> (01/12, Davide: <i>«al mattino, quando l'utente apre l'app, il
 * commento del giorno non deve essere il commento del giorno, ma deve essere un messaggio che dice qualcosa tipo buongiorno,
 * nome utente, compila il checkup così iniziamo la giornata»</i>). Al posto del commento in testa la frase di Java con la porta
 * del check-up, senza «Myono dice» né la nota della diagnosi, che sono di quello che scrive il modello; e il commento di ieri
 * non resta sotto. La riga per chiedere in chat resta. La pagina resa dal controller vero.
 */
class TheMorningInvitesTheCheckUpTest {

    private static Map<DashboardBox, BoxAdvice> yesterday() {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, new BoxAdvice("<p>Il commento di ieri sera.</p>", Instant.parse("2026-09-25T19:00:00Z"),
                BodyPages.NOW.today().minusDays(1), false, 1, "ieri"));
        return stored;
    }

    @Test
    @DisplayName("prima del check-up: l'invito con il nome e la porta del check-up, senza il commento di ieri e senza «Myono dice»")
    void theInviteTakesThePlace() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(yesterday());
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(true);
        when(home.comments.morningInvite(eq(BodyPages.ATHLETE), any(), any()))
                .thenReturn(new DashboardCommentService.MorningInvite("dashboard.invite.1", "Davide"));

        String page = home.render(Map.of());

        String invite = TemplatePages.element(page, "class=\"box-comment box-invite\"");
        assertThat(invite).contains("Buongiorno Davide! Compila il check-up, così iniziamo la giornata.")
                .contains("href=\"/check-up?compila=true\"").contains("data-checkin-open")
                .doesNotContain("Myono dice").doesNotContain("coach-note");
        assertThat(page).doesNotContain("Il commento di ieri sera.")
                .as("la riga per chiedere in chat resta").contains("class=\"box-chat-ask\"");
    }

    @Test
    @DisplayName("fatto il check-up (o con un allenamento di oggi): il commento, e nessun invito")
    void afterTheCheckUpTheComment() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(yesterday());
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(false);

        String page = home.render(Map.of());

        assertThat(page).contains("Il commento di ieri sera.").doesNotContain("box-invite");
    }

    /** Una Home aperta prima del rilascio, o rimasta aperta da ieri, chiede ancora il commento: riceve l'invito. */
    @Test
    @DisplayName("la richiesta del commento in testa che aspetta il check-up riceve l'invito, non un errore")
    void aWaitingRequestGetsTheInvite() throws Exception {
        DashboardCommentService comments = org.mockito.Mockito.mock(DashboardCommentService.class);
        when(comments.generate(BodyPages.ATHLETE, DashboardBox.LOAD, true))
                .thenReturn(GymCoachReply.unavailable(DashboardCommentService.AWAITS_THE_CHECK_UP));
        when(comments.morningInvite(eq(BodyPages.ATHLETE), any(), any()))
                .thenReturn(new DashboardCommentService.MorningInvite("dashboard.invite.noName.2", null));
        app.myono.service.AthleteClock clock = org.mockito.Mockito.mock(app.myono.service.AthleteClock.class);
        when(clock.now(BodyPages.ATHLETE)).thenReturn(BodyPages.NOW);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new DashboardCommentController(comments, BodyPages.signedIn(),
                org.mockito.Mockito.mock(app.myono.service.PainFollowUp.class), clock, new app.myono.service.AthleteTouches(),
                org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class))).build();

        MvcResult result = mvc.perform(MockMvcRequestBuilders.post("/dashboard/comment/load").param("auto", "true"))
                .andReturn();

        assertThat(result.getModelAndView().getViewName()).isEqualTo("fragments/box-comment :: invite");
        assertThat(result.getModelAndView().getModel().get("loadInvite"))
                .isEqualTo(new DashboardCommentService.MorningInvite("dashboard.invite.noName.2", null));
    }
}
