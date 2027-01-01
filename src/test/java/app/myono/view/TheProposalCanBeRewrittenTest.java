package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;

/**
 * Luca, 04/12: <i>«metti un secondo box di testo quando esce la proposta "vuoi aggiungere o modificare qualcosa? Scrivilo
 * qua"»</i>. Sotto la proposta di Myono c'è la casella; quello che si scrive va al coach con le schede di prima e si aggiunge
 * alle parole del modulo, e la proposta nuova prende il posto di quella in sessione. Il controller è quello vero, il coach
 * il builder finto.
 */
class TheProposalCanBeRewrittenTest {

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static GymCard card(String name) {
        return new GymCard(name, null, "Perché " + name + ".", List.of(new ScannedExercise("Panca piana",
                List.of(new ScannedSet("8", null, (short) 90)), null, "Barbell_Bench_Press_-_Medium_Grip")));
    }

    private static GymBriefForm twoCards() {
        GymBriefForm form = new GymBriefForm();
        form.setGymTimes("2");
        form.setGymCards("day");
        form.setGymPreferences("panca e rematore");
        return form;
    }

    private static String steps(ExtendedModelMap model) {
        return TemplatePages.view("fragments/plan-create :: steps", new HashMap<>(model));
    }

    /** Due schede proposte, in sessione. */
    private static MockHttpSession proposed(GymPages.Server server) {
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
        MockHttpSession session = new MockHttpSession();
        server.controller.draftPlan(new AthleteIntakeForm(), twoCards(), "true", new ExtendedModelMap(), session,
                new MockHttpServletResponse());
        return session;
    }

    private static String revise(GymPages.Server server, MockHttpSession session, String change, ExtendedModelMap model) {
        return server.controller.reviseProposal(change, "true", model, session, new RedirectAttributesModelMap(),
                new MockHttpServletRequest(), new MockHttpServletResponse());
    }

    @Test
    @DisplayName("sotto la proposta la casella, con il suo bottone verso /plans/new/revise")
    void theBoxIsUnderTheProposal() {
        GymPages.Server server = new GymPages.Server();
        ExtendedModelMap model = new ExtendedModelMap();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
        server.controller.draftPlan(new AthleteIntakeForm(), twoCards(), "true", model, new MockHttpSession(),
                new MockHttpServletResponse());

        String page = steps(model);
        assertThat(page).contains("Vuoi aggiungere o modificare qualcosa? Scrivilo qua").contains("name=\"change\"")
                .contains("formaction=\"/plans/new/revise\"").contains("hx-post=\"/plans/new/revise\"");
        assertThat(page.indexOf("name=\"change\"")).as("subito sopra «Salva le schede», come nella proposta del piano (01/01)")
                .isGreaterThan(page.indexOf("name=\"gymCalendar\"")).isLessThan(page.indexOf("formaction=\"/plans/new/all\""));
    }

    /**
     * «Rifai la proposta» aspetta sulla stessa schermata di «Fammi la proposta» (05/12, Luca: <i>«Schermata anche a rifai la
     * proposta»</i>): fino ad allora una riga con il foglio che si scrive, sopra al bottone.
     */
    @Test
    @DisplayName("«Rifai la proposta» accende la schermata d'attesa intera, non la riga di prima")
    void theRewriteWaitsOnTheScreen() {
        GymPages.Server server = new GymPages.Server();
        ExtendedModelMap model = new ExtendedModelMap();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
        server.controller.draftPlan(new AthleteIntakeForm(), twoCards(), "true", model, new MockHttpSession(),
                new MockHttpServletResponse());

        String page = steps(model);
        String screen = TemplatePages.element(page, "id=\"gym-revise-wait\"");
        assertThat(screen).contains("class=\"proposal-wait htmx-indicator\"").contains("Myono sta lavorando alla tua scheda");
        assertThat(screen).doesNotContain("waiting-wrap");
        assertThat(page).containsPattern("hx-post=\"/plans/new/revise\"[^>]*hx-indicator=\"#gym-revise-wait\"");
    }

    @Test
    @DisplayName("scritto qualcosa, il coach rifà la proposta con le parole del modulo e queste, e la nuova prende il posto")
    void theProposalIsRewritten() {
        GymPages.Server server = new GymPages.Server();
        MockHttpSession session = proposed(server);
        when(server.builder.revise(eq(GymPages.ATHLETE), any(), any(), eq("togli il rematore")))
                .thenReturn(GymDraft.of(List.of(card("Petto"), card("Schiena"))));
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(revise(server, session, "togli il rematore", model)).isEqualTo("fragments/plan-create :: steps");

        verify(server.builder).revise(eq(GymPages.ATHLETE),
                argThat(brief -> brief.words().contains("panca e rematore") && brief.words().contains("togli il rematore")),
                argThat(before -> before.size() == 2 && before.get(0).name().equals("Spinta")), eq("togli il rematore"));
        String page = steps(model);
        assertThat(page).contains("Petto").contains("Schiena").doesNotContain(">Spinta<");
        assertThat(session.getAttribute("gymBuilderProposal").toString()).contains("Petto");
    }

    @Test
    @DisplayName("senza parole niente coach, e se il coach non risponde resta la proposta di prima con la frase e il testo")
    void nothingWrittenOrNoAnswerKeepsTheProposal() {
        GymPages.Server server = new GymPages.Server();
        MockHttpSession session = proposed(server);
        ExtendedModelMap empty = new ExtendedModelMap();

        revise(server, session, "  ", empty);

        verify(server.builder, never()).revise(any(), any(), any(), any());
        assertThat(steps(empty)).contains("Scrivi cosa vuoi aggiungere o cambiare.").contains(">Spinta<");

        when(server.builder.revise(any(), any(), any(), any()))
                .thenReturn(GymDraft.problem("plan.write.error.providerDown"));
        ExtendedModelMap failed = new ExtendedModelMap();
        revise(server, session, "più gambe", failed);
        assertThat(steps(failed)).contains(">Spinta<").contains("più gambe").contains("data-arrive-here");
    }
}
