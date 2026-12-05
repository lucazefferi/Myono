package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBrief;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.service.GymProposals;

/**
 * <b>La proposta della scheda è un lavoro sul server, che la pagina riprende</b> (05/12, DA-FARE §123; Luca: <i>«se cambio
 * app mettendola in background si ferma»</i>). La richiesta che la chiede torna subito con l'attesa, l'attesa chiede se è
 * pronta, e la proposta arriva quando il lavoro finisce - anche a una pagina riaperta. Il controller e le pagine sono quelli
 * veri; il lavoro gira su un esecutore che la prova fa partire quando vuole.
 */
class AProposalSurvivesTheBackgroundTest {

    /** L'esecutore della prova: tiene i lavori finché la prova non li fa girare. */
    private final Queue<Runnable> waiting = new ArrayDeque<>();
    private final Executor later = waiting::add;

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static GymCard card(String name, DayOfWeek day) {
        return new GymCard(name, day, "Perché " + name + ".",
                List.of(new ScannedExercise("Panca piana", List.of(new ScannedSet("8", null, null)), null)));
    }

    private static GymBriefForm threeDays() {
        GymBriefForm form = new GymBriefForm();
        form.setGymTimes("3");
        form.setGymCards("day");
        return form;
    }

    private static String steps(ExtendedModelMap model) {
        return TemplatePages.view("fragments/plan-create :: steps", new HashMap<>(model));
    }

    private GymPages.Server server() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any())).thenReturn(GymDraft.of(List.of(
                card("Spinta", DayOfWeek.TUESDAY), card("Trazione", DayOfWeek.THURSDAY), card("Gambe", DayOfWeek.SATURDAY))));
        server.controller.setProposals(new GymProposals(later));
        return server;
    }

    private void runTheWork() {
        while (!waiting.isEmpty()) {
            waiting.poll().run();
        }
    }

    @Test
    @DisplayName("la richiesta torna con l'attesa, e la proposta arriva quando il lavoro finisce")
    void theProposalArrivesWhenTheWorkEnds() {
        GymPages.Server server = server();
        MockHttpSession session = new MockHttpSession();
        ExtendedModelMap asked = new ExtendedModelMap();

        String view = server.controller.draftPlan(new AthleteIntakeForm(), threeDays(), "true", asked, session,
                new MockHttpServletResponse());

        assertThat(view).isEqualTo("fragments/plan-create :: steps");
        verify(server.builder, never()).propose(any(), any());
        assertThat(steps(asked)).as("l'attesa che chiede se è pronta")
                .contains("hx-get=\"/plans/new/draft/ready\"").contains("Myono sta lavorando alla tua scheda");

        ExtendedModelMap early = new ExtendedModelMap();
        server.controller.draftReady(early, session);
        assertThat(steps(early)).as("ancora in corso: di nuovo l'attesa").contains("hx-get=\"/plans/new/draft/ready\"");

        runTheWork();
        ExtendedModelMap ready = new ExtendedModelMap();
        server.controller.draftReady(ready, session);
        String page = steps(ready);
        assertThat(Pattern.compile("class=\"gym-tab\"").matcher(page).results().count()).isEqualTo(3);
        assertThat(page).doesNotContain("hx-get=\"/plans/new/draft/ready\"");
        assertThat(session.getAttribute("gymBuilderProposal")).as("la proposta in sessione, come prima").isNotNull();

        ExtendedModelMap again = new ExtendedModelMap();
        server.controller.draftReady(again, session);
        assertThat(steps(again)).as("presa una volta sola").contains("La proposta non c&#39;è più");
    }

    @Test
    @DisplayName("un secondo tocco mentre la proposta gira non ne paga un'altra, e la pagina riaperta la aspetta")
    void aSecondTapDoesNotPayTwice() {
        GymPages.Server server = server();

        server.controller.draftPlan(new AthleteIntakeForm(), threeDays(), "true", new ExtendedModelMap(),
                new MockHttpSession(), new MockHttpServletResponse());
        server.controller.draftPlan(new AthleteIntakeForm(), threeDays(), "true", new ExtendedModelMap(),
                new MockHttpSession(), new MockHttpServletResponse());
        runTheWork();

        verify(server.builder, times(1)).propose(any(), any());
        ExtendedModelMap reopened = new ExtendedModelMap();
        server.controller.newPlan("coach", reopened);
        assertThat(reopened.getAttribute("draftPending")).as("la pagina riaperta aspetta la proposta").isEqualTo(true);
    }

    @Test
    @DisplayName("la lingua della pagina viaggia con il lavoro, e una coda piena risponde «occupato»")
    void theLanguageTravelsAndAFullQueueSaysBusy() {
        Locale[] seen = new Locale[1];
        GymProposals proposals = new GymProposals(later);
        proposals.start(GymPages.ATHLETE, null, () -> {
            seen[0] = LocaleContextHolder.getLocale();
            return GymDraft.problem("x");
        });
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        runTheWork();
        assertThat(seen[0]).isEqualTo(Locale.ITALIAN);

        // Il guasto di produzione (05/12, «The request object has been recycled»): nella richiesta vera la lingua è un
        // LocaleContext che la legge dalla richiesta quando gli si chiede, e il lavoro gli chiedeva dopo che la richiesta era
        // finita. Ogni proposta falliva con «Non è andata a buon fine». La lingua si fotografa alla partenza.
        boolean[] requestOver = new boolean[1];
        LocaleContextHolder.setLocaleContext(() -> {
            if (requestOver[0]) {
                throw new IllegalStateException("The request object has been recycled");
            }
            return Locale.ITALIAN;
        });
        GymProposals fromARequest = new GymProposals(later);
        fromARequest.start(GymPages.ATHLETE, null, () -> {
            seen[0] = LocaleContextHolder.getLocale();
            return GymDraft.problem("x");
        });
        requestOver[0] = true;
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        runTheWork();
        assertThat(seen[0]).as("la lingua fotografata alla partenza").isEqualTo(Locale.ITALIAN);
        assertThat(fromARequest.take(GymPages.ATHLETE).orElseThrow().draft().errorKey()).isEqualTo("x");

        GymProposals full = new GymProposals(task -> {
            throw new RejectedExecutionException("full");
        });
        GymBrief brief = null;
        full.start(GymPages.ATHLETE, brief, () -> GymDraft.problem("x"));
        assertThat(full.take(GymPages.ATHLETE).orElseThrow().draft().errorKey()).isEqualTo("plan.write.error.busy");
    }
}
