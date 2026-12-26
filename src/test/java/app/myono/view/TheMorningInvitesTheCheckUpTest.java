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
 * <b>Al mattino, prima del check-up, il commento di ieri non resta</b> (01/12, Davide: <i>«al mattino [...] il commento del
 * giorno non deve essere il commento del giorno»</i>). Fino al 20/12 al suo posto c'era una frase di Java («Buongiorno Davide!
 * Compila il check-up…») con il suo bottone; dal 20/12 non c'è (Luca: <i>«Togli questa box sotto alle info che è inutile, anche
 * bottone compila il check-up sotto»</i>): l'invito è l'avviso «Check-up da fare» nella carta della condizione, e qui resta solo
 * il posto del commento, vuoto e nascosto, perché lo script ci mette il commento quando arriva. La riga per chiedere in chat
 * resta. La pagina resa dal controller vero.
 */
class TheMorningInvitesTheCheckUpTest {

    private static Map<DashboardBox, BoxAdvice> yesterday() {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, new BoxAdvice("<p>Il commento di ieri sera.</p>", Instant.parse("2026-09-25T19:00:00Z"),
                BodyPages.NOW.today().minusDays(1), false, 1, "ieri"));
        return stored;
    }

    @Test
    @DisplayName("prima del check-up: niente frase né bottone sotto le tessere, il posto del commento vuoto, la riga per chiedere")
    void nothingTakesThePlace() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(yesterday());
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(true);

        String page = home.render(Map.of());

        // Since 24/12 the place says how to start the day (Luca: «Myono dice vuoto non va bene, ci va messaggio»).
        String place = TemplatePages.element(page, "id=\"comment-load\"");
        assertThat(place).doesNotContain(" hidden").contains("Myono dice")
                .contains(START_THE_DAY).doesNotContain("Buongiorno");
        assertThat(page).doesNotContain("Il commento di ieri sera.").doesNotContain("box-invite-go")
                .as("la riga per chiedere in chat resta").contains("class=\"box-chat-ask\"");
    }

    static final String START_THE_DAY =
            "Compila il check-up e refresha le app dei dispositivi di rilevamento per iniziare la giornata.";

    @Test
    @DisplayName("un commento salvato senza parole non è un riquadro vuoto: c'è la frase per iniziare la giornata")
    void aWordlessCommentSaysHowToStart() throws Exception {
        HomePages home = new HomePages();
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, new BoxAdvice("<p> </p>", Instant.parse("2026-09-25T22:34:00Z"),
                BodyPages.NOW.today(), false, 1, "oggi"));
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(stored);
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(false);

        String page = home.render(Map.of());

        assertThat(page).contains(START_THE_DAY).doesNotContain("ai-feedback-body\"><p> </p>");
    }

    @Test
    @DisplayName("check-up fatto e commento senza parole: la nota della condizione, mai «Compila il check-up»")
    void aCheckUpDoneIsNeverAskedAgain() throws Exception {
        HomePages home = new HomePages();
        when(home.dashboard.summaryFor(BodyPages.ATHLETE)).thenReturn(new app.myono.dto.DashboardSummary(0, null,
                java.util.List.of(), java.util.List.of(), java.util.List.of(),
                app.myono.dto.DashboardSummary.PlannedWeek.none(), new app.myono.dto.ConditionToday(java.util.List.of(),
                        java.util.Set.of(), Instant.parse("2026-09-26T21:52:00Z"), true, 0)));
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, new BoxAdvice("<p> </p>", Instant.parse("2026-09-26T21:53:00Z"),
                BodyPages.NOW.today(), false, 1, "oggi"));
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(stored);
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(false);

        String page = home.render(Map.of());

        // 26/12: «Il check-up l'ho fatto», under «Compila il check-up» at 22:53 with the check-up done at 22:52.
        String place = TemplatePages.element(page, "id=\"comment-load\"");
        assertThat(place).contains("Myono dice").doesNotContain(START_THE_DAY).doesNotContain("dashboard.readiness.");
    }

    @Test
    @DisplayName("fatto il check-up (o con un allenamento di oggi): il commento, e nessun invito")
    void afterTheCheckUpTheComment() throws Exception {
        HomePages home = new HomePages();
        when(home.comments.stored(eq(BodyPages.ATHLETE), any())).thenReturn(yesterday());
        when(home.comments.awaitsTheCheckUp(eq(BodyPages.ATHLETE), any(), any())).thenReturn(false);

        String page = home.render(Map.of());

        assertThat(page).contains("Il commento di ieri sera.").doesNotContain("dashboard.comment.startTheDay").doesNotContain(START_THE_DAY);
    }

    /** Una Home aperta prima del rilascio, o rimasta aperta da ieri, chiede ancora il commento: riceve il posto vuoto. */
    @Test
    @DisplayName("la richiesta del commento in testa che aspetta il check-up riceve il posto vuoto, non un errore")
    void aWaitingRequestGetsThePlace() throws Exception {
        DashboardCommentService comments = org.mockito.Mockito.mock(DashboardCommentService.class);
        when(comments.generate(BodyPages.ATHLETE, DashboardBox.LOAD, true))
                .thenReturn(GymCoachReply.unavailable(DashboardCommentService.AWAITS_THE_CHECK_UP));
        app.myono.service.AthleteClock clock = org.mockito.Mockito.mock(app.myono.service.AthleteClock.class);
        when(clock.now(BodyPages.ATHLETE)).thenReturn(BodyPages.NOW);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new DashboardCommentController(comments, BodyPages.signedIn(),
                org.mockito.Mockito.mock(app.myono.service.PainFollowUp.class), clock, new app.myono.service.AthleteTouches(),
                org.mockito.Mockito.mock(app.myono.service.AiBudgetGuard.class))).build();

        MvcResult result = mvc.perform(MockMvcRequestBuilders.post("/dashboard/comment/load").param("auto", "true"))
                .andReturn();

        assertThat(result.getModelAndView().getViewName()).isEqualTo("fragments/box-comment :: invite");
        assertThat(result.getModelAndView().getModel()).doesNotContainKey("loadInvite");
    }
}
