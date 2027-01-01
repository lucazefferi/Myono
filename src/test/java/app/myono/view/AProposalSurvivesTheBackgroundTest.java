package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.regex.Matcher;
import java.util.ArrayList;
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

    /** L'id del poller, come lo manda htmx in HX-Target: lo stesso del template, che la prova legge sulla pagina resa. */
    private static final String POLL = "plan-create-poll";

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
        String waiting = steps(asked);
        assertThat(waiting).as("l'attesa, con il poller che chiede se è pronta")
                .contains("id=\"plan-create-poll\"").contains("hx-get=\"/plans/new/draft/ready\"")
                .contains("Myono sta lavorando alla tua scheda");
        assertThat(waiting).as("la barra vera, dal passo vero").contains("id=\"proposal-progress\"")
                .contains("Leggo il tuo profilo").contains("0%").contains("fill-5");
        assertThat(waiting).as("nell'attesa del lavoro niente frasi che girano: ripartivano a ogni giro")
                .doesNotContain("proposal-wait-doing");

        ExtendedModelMap early = new ExtendedModelMap();
        MockHttpServletResponse polled = new MockHttpServletResponse();
        String pollView = server.controller.draftReady(POLL, early, session, polled);
        assertThat(pollView).as("ancora in corso: il poller e la barra, non l'attesa intera")
                .isEqualTo("fragments/plan-create :: draftPolled");
        String poll = TemplatePages.view(pollView, new HashMap<>(early));
        assertThat(poll).contains("id=\"plan-create-poll\"").contains("hx-swap-oob=\"true\"")
                .contains("id=\"proposal-progress\"").doesNotContain("proposal-wait-inner");
        assertThat(polled.getHeader("HX-Retarget")).isNull();

        runTheWork();
        ExtendedModelMap ready = new ExtendedModelMap();
        MockHttpServletResponse arrived = new MockHttpServletResponse();
        assertThat(server.controller.draftReady(POLL, ready, session, arrived))
                .isEqualTo("fragments/plan-create :: steps");
        assertThat(arrived.getHeader("HX-Retarget")).as("la proposta prende il posto dei passi, non del poller")
                .isEqualTo("#plan-create-steps");
        assertThat(arrived.getHeader("HX-Reswap")).isEqualTo("outerHTML");
        String page = steps(ready);
        assertThat(Pattern.compile("class=\"gc-card\"").matcher(page).results().count()).isEqualTo(3);
        assertThat(page).doesNotContain("hx-get=\"/plans/new/draft/ready\"");
        assertThat(session.getAttribute("gymBuilderProposal")).as("la proposta in sessione, come prima").isNotNull();

        ExtendedModelMap again = new ExtendedModelMap();
        MockHttpServletResponse gone = new MockHttpServletResponse();
        server.controller.draftReady(POLL, again, session, gone);
        assertThat(steps(again)).as("presa una volta sola").contains("La proposta non c&#39;è più");
        assertThat(gone.getHeader("HX-Retarget")).isEqualTo("#plan-create-steps");
    }

    @Test
    @DisplayName("una pagina aperta prima del rilascio, che puntava ai passi, riceve i passi interi e al giro dopo il poller")
    void aPageFromBeforeGetsTheWholeSteps() {
        GymPages.Server server = server();
        MockHttpSession session = new MockHttpSession();
        server.controller.draftPlan(new AthleteIntakeForm(), threeDays(), "true", new ExtendedModelMap(), session,
                new MockHttpServletResponse());

        ExtendedModelMap old = new ExtendedModelMap();
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(server.controller.draftReady("plan-create-steps", old, session, response))
                .isEqualTo("fragments/plan-create :: steps");
        assertThat(response.getHeader("HX-Retarget")).isNull();
        assertThat(steps(old)).contains("id=\"plan-create-poll\"").contains("id=\"proposal-progress\"");

        runTheWork();
        ExtendedModelMap ready = new ExtendedModelMap();
        server.controller.draftReady("plan-create-steps", ready, session, new MockHttpServletResponse());
        assertThat(Pattern.compile("class=\"gc-card\"").matcher(steps(ready)).results().count()).isEqualTo(3);
    }

    @Test
    @DisplayName("nelle attese di un bottone restano le frasi che girano, senza la barra: la richiesta non dice a che punto è")
    void aButtonsWaitHasNoBar() {
        String screen = TemplatePages.view("fragments/proposal-wait :: screen(waitId='gym-revise-wait')", new HashMap<>());
        assertThat(screen).contains("proposal-wait-doing").contains("Leggo il tuo profilo")
                .doesNotContain("proposal-progress");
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

    /** 29/12: one answer lost and the page asked no more, at 71% with the plan ready: the last question is asked again. */
    @Test
    @DisplayName("un'attesa che perde una risposta la richiede: ogni domanda che si rifà da sé ha la classe che lo script guarda")
    void aLostAnswerIsAskedAgain() throws Exception {
        String layout = Files.readString(TEMPLATES.resolve("layout.html"));
        assertThat(layout.indexOf("@{/js/keep-asking.js}")).as("fuori da <main>: l'attesa arriva anche senza ricaricare")
                .isGreaterThan(layout.indexOf("</main>"));
        // In seconds: a wait. The pieces of a page that load once, after it, are in milliseconds.
        List<String> polls = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(one -> one.toString().endsWith(".html")).toList()) {
                Matcher tag = Pattern.compile("<[a-z]+\\b[^<]*hx-trigger=[^<]*load delay:\\ds[^<]*>").matcher(Files.readString(file));
                while (tag.find()) {
                    if (tag.group().contains("outerHTML")) {
                        polls.add(file.getFileName().toString());
                        assertThat(tag.group()).as("%s", file).contains("plan-create-poll");
                    }
                }
            }
        }
        assertThat(polls).contains("plan-proposal-wait.html", "plan-create.html", "run-write.html", "sport-card-write.html");
    }

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
}
