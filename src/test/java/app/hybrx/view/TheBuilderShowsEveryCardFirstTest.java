package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.AthleteIntakeForm;
import app.hybrx.dto.GymBrief;
import app.hybrx.dto.GymBriefForm;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.ScannedSchedule.ScannedExercise;
import app.hybrx.dto.ScannedSchedule.ScannedSet;
import app.hybrx.service.GymBuilder;
import app.hybrx.service.GymPlanWriter;

/**
 * <b>Il builder mostra ogni scheda prima di crearla</b> (04/10, Luca: <i>«il builder deve permettere di creare
 * o una singola scheda o più schede in base ai giorni selezionati»</i>).
 *
 * <p>Fino al 04/10 la creazione guidata chiedeva un giorno solo, perché ogni scheda in più sarebbe nata senza
 * che nessuno l'avesse vista. La garanzia resta, cambiata di forma: più schede arrivano nelle linguette, una
 * per giorno, e si creano solo dal comando sotto di loro; una sola arriva nell'editor di sempre. Il controller
 * è quello vero ({@link GymPages}), le pagine sono rese.
 */
class TheBuilderShowsEveryCardFirstTest {

    /** I nomi dei giorni li scrive il controller nella lingua della richiesta, che qui è l'italiano. */
    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static GymPlanWriter.Day card(String name) {
        return new GymPlanWriter.Day(name, "Perché " + name + ".",
                List.of(new ScannedExercise("Panca piana",
                        List.of(new ScannedSet("8", null, null), new ScannedSet("8", null, null)), null)));
    }

    private static GymBriefForm askingFor(String cards, String... days) {
        GymBriefForm form = new GymBriefForm();
        form.setGymDays(List.of(days));
        form.setGymCards(cards);
        return form;
    }

    private static String steps(ExtendedModelMap model) {
        return TemplatePages.view("fragments/plan-create :: steps", new HashMap<>(model));
    }

    private static int count(String page, String regex) {
        return (int) Pattern.compile(regex).matcher(page).results().count();
    }

    @Test
    @DisplayName("tre giorni, una scheda per giorno: tre linguette con il giorno, niente scritto, la casella del calendario")
    void threeCardsAreShownBeforeAnythingIsWritten() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione"), card("Gambe")), null));
        MockHttpSession session = new MockHttpSession();
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.draftPlan(new AthleteIntakeForm(),
                askingFor("day", "TUESDAY", "THURSDAY", "SATURDAY"), "true", model, session,
                new MockHttpServletResponse());

        assertThat(view).isEqualTo("fragments/plan-create :: steps");
        verify(server.plans, never()).createBuilderPlans(any(), any());
        verify(server.builder, never()).createAll(any(), any(), any(), anyBoolean());
        assertThat(session.getAttribute("gymBuilderProposal")).as("la proposta aspetta in sessione").isNotNull();

        String page = steps(model);
        assertThat(count(page, "class=\"gym-tab\"")).isEqualTo(3);
        assertThat(count(page, "class=\"gym-card card\"")).isEqualTo(3);
        assertThat(page).contains("<small>mar</small>").contains("<small>gio</small>").contains("<small>sab</small>")
                .contains("Perché Trazione.").contains("2 × 8")
                .contains("Mettile anche in calendario: martedì, giovedì e sabato, per 4 settimane dalla prossima.")
                .contains("Crea le 3 schede")
                .contains("formaction=\"/plans/new/all\"")
                .as("l'editor della scheda singola non c'è: le schede si correggono dopo, una per una")
                .doesNotContain("data-plan-create-step=\"2\"");
    }

    /**
     * Il modello ne ha scritte due su tre: quale giorno manca non si sa, quindi niente giorni sulle linguette e
     * niente calendario (GymBrief.fitsTheDays), invece di una scheda sul giorno sbagliato.
     */
    @Test
    @DisplayName("due schede su tre: niente giorni sulle linguette e niente calendario")
    void fewerCardsHaveNoDaysAndNoCalendar() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", "TUESDAY", "THURSDAY", "SATURDAY"),
                "true", model, new MockHttpSession(), new MockHttpServletResponse());

        String page = steps(model);
        assertThat(count(page, "class=\"gym-tab\"")).isEqualTo(2);
        assertThat(page).doesNotContain("<small>").doesNotContain("name=\"gymCalendar\"");
    }

    @Test
    @DisplayName("una scheda sola: nell'editor di sempre, con la casella per metterla in tutti i giorni scelti")
    void oneCardGoesToTheEditor() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Total body")), null));
        MockHttpSession session = new MockHttpSession();
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", "MONDAY", "THURSDAY"), "true",
                model, session, new MockHttpServletResponse());

        assertThat(session.getAttribute("gymBuilderProposal")).isNull();
        String page = steps(model);
        assertThat(page).contains("data-plan-create-step=\"2\"").contains("value=\"Total body\"")
                .contains("Mettila anche in calendario: lunedì e giovedì, per 4 settimane dalla prossima.")
                .doesNotContain("gym-proposal");
    }

    /**
     * Nessun giorno: il modello non si chiama, e con lo script la frase va nel passo dei giorni. Il legame
     * fra i due file si prova sui due lati: l'id che il controller nomina è quello che la pagina ha.
     */
    @Test
    @DisplayName("nessun giorno: niente modello, e la frase torna nel passo dei giorni")
    void noDayAsksNothing() {
        GymPages.Server server = new GymPages.Server();
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day"), "true", model,
                new MockHttpSession(), response);

        verify(server.builder, never()).propose(any(), any());
        assertThat(view).isEqualTo("fragments/plan-create :: daysError");
        assertThat(TemplatePages.view(view, new HashMap<>(model))).isEqualTo("Scegli almeno un giorno.");
        String target = response.getHeader("HX-Retarget");
        assertThat(target).isEqualTo("#plan-create-days-error");
        assertThat(GymPages.newPage(server.newPlan("hybrx"))).contains("id=\"" + target.substring(1) + "\"");
    }

    @Test
    @DisplayName("senza script, nessun giorno ridisegna la pagina con la frase nel passo dei giorni")
    void noDayWithoutAScriptRedrawsThePage() {
        GymPages.Server server = new GymPages.Server();
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day"), null, model,
                new MockHttpSession(), new MockHttpServletResponse())).isEqualTo("plan/new");

        String error = TemplatePages.element(GymPages.newPage(new HashMap<>(model)), "id=\"plan-create-days-error\"");
        assertThat(error).contains("Scegli almeno un giorno.").contains("data-arrive-here=\"true\"");
    }

    @Test
    @DisplayName("creare le schede proposte: dalla sessione, con il calendario se spuntato")
    void theProposalIsCreatedFromTheSession() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        when(server.builder.createAll(eq(GymPages.ATHLETE), any(), any(), eq(true)))
                .thenReturn(new GymBuilder.Created(2, 8, null));
        MockHttpSession session = new MockHttpSession();
        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", "MONDAY", "THURSDAY"), "true",
                new ExtendedModelMap(), session, new MockHttpServletResponse());

        GymBriefForm calendar = new GymBriefForm();
        calendar.setGymCalendar(true);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createProposed(calendar, session, redirect)).isEqualTo("redirect:/plans");

        verify(server.builder).createAll(eq(GymPages.ATHLETE),
                eq(List.of(card("Spinta"), card("Trazione"))), any(GymBrief.class), eq(true));
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plans.calendar");
        assertThat(session.getAttribute("gymBuilderProposal")).as("non si crea due volte").isNull();
    }

    @Test
    @DisplayName("una proposta che non c'è più non crea niente, e lo dice")
    void anExpiredProposalCreatesNothing() {
        GymPages.Server server = new GymPages.Server();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        assertThat(server.controller.createProposed(new GymBriefForm(), new MockHttpSession(), redirect))
                .isEqualTo("redirect:/plans/new?strada=hybrx");

        verify(server.builder, never()).createAll(any(), any(), any(), anyBoolean());
        assertThat(redirect.getFlashAttributes().get("draftError")).isEqualTo("plan.brief.error.expired");
    }

    @Test
    @DisplayName("la scheda singola va in calendario solo se la casella è spuntata, nei giorni dei passi prima")
    void theSingleCardGoesOnTheCalendarOnlyWhenTicked() {
        GymPages.Server server = new GymPages.Server();
        UUID created = UUID.randomUUID();
        when(server.plans.createStarted(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of(created));
        when(server.builder.putOnTheCalendar(eq(GymPages.ATHLETE), eq(List.of(created)), any())).thenReturn(8);

        GymBriefForm unticked = askingFor("one", "MONDAY", "THURSDAY");
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        server.controller.createStarted(new PlanSaveForm(), unticked, redirect);
        verify(server.builder, never()).putOnTheCalendar(any(), any(), any());
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plan");

        GymBriefForm ticked = askingFor("one", "MONDAY", "THURSDAY");
        ticked.setGymCalendar(true);
        redirect = new RedirectAttributesModelMap();
        server.controller.createStarted(new PlanSaveForm(), ticked, redirect);
        verify(server.builder).putOnTheCalendar(eq(GymPages.ATHLETE), eq(List.of(created)),
                eq(ticked.read().brief()));
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plan.calendar");
        assertThat(ticked.read().brief().days()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
    }

    /**
     * Le caselle dei giorni stanno dentro la carta, allineate al resto: uscivano di sedici punti per lato,
     * e sul telefono si leggeva come un errore (Luca, 04/10: «sistema, i giorni sbordano»). Chiesto alla
     * cascata, su tre larghezze e senza script: una regola scritta dopo che le rimette fuori va rossa.
     */
    @Test
    @DisplayName("le caselle dei giorni non escono dalla carta")
    void theDaysStayInsideTheCard() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> days = Cascade.chain("html", "body", "main.app-shell", "section.card.plan-create",
                "form.plan-create-wizard.plan-create-wizard-ready", "fieldset.plan-create-step.gym-brief",
                "div.gym-days");
        for (Cascade.Context context : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT,
                new Cascade.Context(412, true, false))) {
            for (String side : List.of("margin-left", "margin-right")) {
                Cascade.Winner winner = css.winner(days, side, context);
                assertThat(winner == null ? null : winner.value()).as("%s a %d punti", side, context.width())
                        .satisfiesAnyOf(value -> assertThat(value).isNull(),
                                value -> assertThat(value).doesNotStartWith("-"));
            }
        }
    }

    /** La pagina del builder com'era nel mock: sette giorni, le ore, l'altra seduta, l'avviso. */
    @Test
    @DisplayName("il passo dei giorni: sette caselle con la data, le ore o l'altra seduta, e l'avviso del giovedì")
    void theDaysStepIsDrawn() {
        String page = GymPages.newPage(new GymPages.Server().newPlan("hybrx"));
        String days = TemplatePages.element(page, "data-plan-create-step=\"days\"");

        assertThat(count(days, "name=\"gymDays\"")).isEqualTo(7);
        assertThat(days).contains(">19–21<").contains(">Corsa<")
                .contains("Palestra giovedì, ripetute venerdì: Hybrx lo sa quando scrive la scheda di giovedì.")
                .containsPattern("value=\"WEDNESDAY\"[^>]*checked|checked[^>]*value=\"WEDNESDAY\"");
        String brief = TemplatePages.element(page, "data-plan-create-step=\"brief\"");
        assertThat(brief).contains("name=\"gymExperience\"").contains("name=\"gymPlace\"")
                .contains("name=\"gymPreferences\"").contains("maxlength=\"300\"")
                .contains("34 anni · 78,4 kg");
    }
    /**
     * Una scheda scritta dal catalogo arriva nell'editor con l'id di ogni esercizio accanto al nome, e la scheda nasce
     * collegata per scelta; scritta senza il modello, la pagina lo dice in una riga (05/10, lotto 3).
     */
    @Test
    @DisplayName("dal catalogo: l'id accanto al nome nell'editor, e la riga quando il perché è quello fisso")
    void aCatalogueCardCarriesItsIdsAndSaysWhenItIsFixed() {
        GymPages.Server server = new GymPages.Server();
        GymPlanWriter.Day day = new GymPlanWriter.Day("Total body", "Tutto il corpo in una seduta.",
                List.of(new ScannedExercise("Squat con bilanciere", List.of(new ScannedSet("6-10", null, (short) 105)),
                        "Piedi alla larghezza delle spalle.", "Barbell_Squat")));
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(day), null, "plan.brief.notice.fixed"));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", "MONDAY"), "true", model,
                new MockHttpSession(), new MockHttpServletResponse());

        String page = steps(model);
        assertThat(page).containsPattern("name=\"exercises\\[0\\]\\.catalogId\" value=\"Barbell_Squat\"")
                .contains("class=\"alert alert-notice\"")
                .contains("il perché di ogni scheda, questa volta, è quello standard");
    }

    @Test
    @DisplayName("una proposta del modello non ha la riga del ripiego")
    void aModelCardHasNoNotice() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Total body")), null));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", "MONDAY"), "true", model,
                new MockHttpSession(), new MockHttpServletResponse());

        assertThat(steps(model)).doesNotContain("alert-notice");
    }
}
