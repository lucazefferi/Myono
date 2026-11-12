package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBriefForm;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.service.GymBuilder;
import app.myono.service.GymPlanWriter;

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

    /** Il modulo con quante volte a settimana, e una o una scheda per volta; i giorni li sceglie Hybrx (GymPages.chosenDays). */
    private static GymBriefForm askingFor(String cards, Integer times) {
        GymBriefForm form = new GymBriefForm();
        form.setGymTimes(times == null ? null : String.valueOf(times));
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
                askingFor("day", 3), "true", model, session,
                new MockHttpServletResponse());

        assertThat(view).isEqualTo("fragments/plan-create :: steps");
        verify(server.plans, never()).createBuilderPlans(any(), any());
        verify(server.builder, never()).createAll(any(), any());
        assertThat(session.getAttribute("gymBuilderProposal")).as("la proposta aspetta in sessione").isNotNull();

        String page = steps(model);
        assertThat(count(page, "class=\"gym-tab\"")).isEqualTo(3);
        assertThat(count(page, "class=\"gym-card card\"")).isEqualTo(3);
        assertThat(page).contains("<small>mar</small>").contains("<small>gio</small>").contains("<small>sab</small>")
                .contains("Perché Trazione.").contains("2 × 8")
                .contains("Mettile anche in calendario: dopo apro «Nuovo piano» con la palestra e queste schede già"
                        + " scelte.")
                .contains("Crea le 3 schede")
                .contains("formaction=\"/plans/new/all\"")
                .as("l'editor della scheda singola non c'è: si apre una scheda alla volta, con «Modifica o integra»")
                .doesNotContain("data-plan-create-step=\"2\"");
    }

    /**
     * Il modello ne ha scritte due su tre: quale giorno manca non si sa, quindi niente giorni sulle linguette
     * (GymBrief.fitsTheDays). La casella del calendario c'è (03/11): le schede vanno nel piano dell'atleta, e lì il giorno
     * lo decide il piano - fino ad allora niente calendario, perché una scheda per giorno andava sul giorno sbagliato.
     */
    @Test
    @DisplayName("due schede su tre: niente giorni sulle linguette, e la casella del piano c'è")
    void fewerCardsHaveNoDaysAndNoCalendar() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", 3),
                "true", model, new MockHttpSession(), new MockHttpServletResponse());

        String page = steps(model);
        assertThat(count(page, "class=\"gym-tab\"")).isEqualTo(2);
        assertThat(page).doesNotContain("<small>").contains("name=\"gymCalendar\"");
    }

    @Test
    @DisplayName("una scheda sola: nell'editor di sempre, con la casella per metterla in tutti i giorni scelti")
    void oneCardGoesToTheEditor() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Total body")), null));
        MockHttpSession session = new MockHttpSession();
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", 2), "true",
                model, session, new MockHttpServletResponse());

        assertThat(session.getAttribute("gymBuilderProposal")).isNull();
        String page = steps(model);
        assertThat(page).contains("data-plan-create-step=\"2\"").contains("value=\"Total body\"")
                .contains("Mettila anche in calendario: dopo apro «Nuovo piano» con la palestra e questa scheda già"
                        + " scelta.")
                .doesNotContain("gym-proposal");
    }

    /**
     * Nessuna volta a settimana: il modello non si chiama, e con lo script la frase va nel passo delle volte. Il legame
     * fra i due file si prova sui due lati: l'id che il controller nomina è quello che la pagina ha.
     */
    @Test
    @DisplayName("nessuna volta a settimana: niente modello, e la frase torna nel suo passo")
    void noDayAsksNothing() {
        GymPages.Server server = new GymPages.Server();
        MockHttpServletResponse response = new MockHttpServletResponse();
        ExtendedModelMap model = new ExtendedModelMap();

        String view = server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", null), "true", model,
                new MockHttpSession(), response);

        verify(server.builder, never()).propose(any(), any());
        assertThat(view).isEqualTo("fragments/plan-create :: daysError");
        assertThat(TemplatePages.view(view, new HashMap<>(model))).isEqualTo("Scegli quante volte a settimana, da 1 a 7.");
        String target = response.getHeader("HX-Retarget");
        assertThat(target).isEqualTo("#plan-create-days-error");
        assertThat(GymPages.newPage(server.newPlan("coach"))).contains("id=\"" + target.substring(1) + "\"");
    }

    @Test
    @DisplayName("senza script, nessuna volta a settimana ridisegna la pagina con la frase nel suo passo")
    void noDayWithoutAScriptRedrawsThePage() {
        GymPages.Server server = new GymPages.Server();
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", null), null, model,
                new MockHttpSession(), new MockHttpServletResponse())).isEqualTo("plan/new");

        String error = TemplatePages.element(GymPages.newPage(new HashMap<>(model)), "id=\"plan-create-days-error\"");
        assertThat(error).contains("Scegli quante volte a settimana, da 1 a 7.").contains("data-arrive-here=\"true\"");
    }

    /**
     * <b>«Mettila anche in calendario anche in guidata»</b> (Luca, 03/11; DA-FARE §65, una strada sola). Spuntata, le
     * schede vanno nel piano dell'atleta che ha la palestra, e si arriva alla sua pagina con la frase; senza un piano così si
     * arriva a «Nuovo piano» con le schede già scelte. Fino al 03/11 creava un piano di schede, che dal 02/11 non nasce più
     * da nessun'altra parte.
     */
    @Test
    @DisplayName("creare le schede proposte: dalla sessione; il calendario è il piano dell'atleta, o «Nuovo piano»")
    void theProposalIsCreatedFromTheSession() {
        GymPages.Server server = new GymPages.Server();
        UUID push = UUID.randomUUID();
        UUID pull = UUID.randomUUID();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        when(server.builder.createAll(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymBuilder.Created(List.of(push, pull), null));
        GymBriefForm calendar = new GymBriefForm();
        calendar.setGymCalendar(true);

        MockHttpSession session = proposedFor(server, 2);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createProposed(calendar, session, redirect))
                .as("nessun piano con la palestra: «Nuovo piano», con le schede e le volte dei passi")
                .isEqualTo("redirect:/piani/nuovo?sedute=2&scheda=" + push + "&scheda=" + pull);
        verify(server.builder).createAll(eq(GymPages.ATHLETE), eq(List.of(card("Spinta"), card("Trazione"))));
        verify(server.book).takeTheGymDays(GymPages.ATHLETE, List.of(push, pull));
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("saved.plans.toAPlan");
        assertThat(session.getAttribute("gymBuilderProposal")).as("non si crea due volte").isNull();

        UUID plan = UUID.randomUUID();
        when(server.book.takeTheGymDays(GymPages.ATHLETE, List.of(push, pull)))
                .thenReturn(Optional.of(new app.myono.service.PlanBookService.GymDaysTaken(plan, "Forza e corsa", 6)));
        redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createProposed(calendar, proposedFor(server, 2), redirect))
                .as("con un piano: la sua pagina").isEqualTo("redirect:/piani/" + plan);
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("saved.plans.inThePlan");

        redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createProposed(new GymBriefForm(), proposedFor(server, 2), redirect))
                .as("senza la casella: le schede e basta").isEqualTo("redirect:/allenamento");
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plans");
        verify(server.book, org.mockito.Mockito.times(2)).takeTheGymDays(any(), any());
    }

    /** La proposta in sessione, per {@code times} volte a settimana. */
    private static MockHttpSession proposedFor(GymPages.Server server, int times) {
        MockHttpSession session = new MockHttpSession();
        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", times), "true",
                new ExtendedModelMap(), session, new MockHttpServletResponse());
        return session;
    }

    @Test
    @DisplayName("la casella nomina il piano che prende le schede, quando c'è")
    void theBoxNamesThePlan() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        when(server.book.planWithGymTitle(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of("Forza e corsa"));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", 2), "true", model, new MockHttpSession(),
                new MockHttpServletResponse());

        assertThat(steps(model)).contains("Mettile anche in calendario, nel tuo piano «Forza e corsa»: prendono il posto"
                + " delle sue palestre.").doesNotContain("Nuovo piano");
    }

    @Test
    @DisplayName("una proposta che non c'è più non crea niente, e lo dice")
    void anExpiredProposalCreatesNothing() {
        GymPages.Server server = new GymPages.Server();
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        assertThat(server.controller.createProposed(new GymBriefForm(), new MockHttpSession(), redirect))
                .isEqualTo("redirect:/plans/new?strada=coach");

        verify(server.builder, never()).createAll(any(), any());
        assertThat(redirect.getFlashAttributes().get("draftError")).isEqualTo("plan.brief.error.expired");
    }

    @Test
    @DisplayName("la scheda singola va nel piano solo se la casella è spuntata")
    void theSingleCardGoesToThePlanOnlyWhenTicked() {
        GymPages.Server server = new GymPages.Server();
        UUID created = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        when(server.plans.createStarted(eq(GymPages.ATHLETE), any())).thenReturn(Optional.of(created));
        when(server.book.takeTheGymDays(GymPages.ATHLETE, List.of(created)))
                .thenReturn(Optional.of(new app.myono.service.PlanBookService.GymDaysTaken(plan, "Forza e corsa", 6)));

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createStarted(new PlanSaveForm(), askingFor("one", 2), null, redirect))
                .isEqualTo("redirect:/plans/" + created);
        verify(server.book, never()).takeTheGymDays(any(), any());
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plan");

        GymBriefForm ticked = askingFor("one", 2);
        ticked.setGymCalendar(true);
        redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createStarted(new PlanSaveForm(), ticked, null, redirect))
                .isEqualTo("redirect:/piani/" + plan);
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("saved.plan.inThePlan");
    }

    /**
     * Il passo delle volte a settimana: un menu a tendina da 1 a 7, già sulla scelta della pagina, e nessun giorno da
     * spuntare (Luca, 14/10: «togli selezione dei giorni e lascia solo selezione quante volte a settimana»).
     */
    @Test
    @DisplayName("il passo delle volte: un menu da 1 a 7, già su tre, e niente giorni da spuntare")
    void theTimesStepIsDrawn() {
        String page = GymPages.newPage(new GymPages.Server().newPlan("coach"));
        String days = TemplatePages.element(page, "data-plan-create-step=\"days\"");

        assertThat(days).contains("name=\"gymTimes\"").doesNotContain("gymDays");
        assertThat(count(days, "<option")).isEqualTo(7);
        assertThat(days).containsPattern("value=\"3\"[^>]*selected|selected[^>]*value=\"3\"")
                .contains(">1 volta<").contains(">7 volte<");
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

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", 1), "true", model,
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

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", 1), "true", model,
                new MockHttpSession(), new MockHttpServletResponse());

        assertThat(steps(model)).doesNotContain("alert-notice");
    }

    // ---------- «Modifica o integra questa scheda» (14/10) ----------

    /** Una proposta di due schede in sessione, come la lascia «Fammi la proposta». */
    private static MockHttpSession proposed(GymPages.Server server) {
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymPlanWriter.Draft(List.of(card("Spinta"), card("Trazione")), null));
        MockHttpSession session = new MockHttpSession();
        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", 2), "true", new ExtendedModelMap(), session,
                new MockHttpServletResponse());
        return session;
    }

    /** L'editor come lo manda il browser: il nome, un esercizio con una serie. */
    private static PlanSaveForm typed(String name, String exercise, String reps, String kg, String rest) {
        PlanSaveForm.SetRow set = new PlanSaveForm.SetRow();
        set.setReps(reps);
        set.setWeightKg(kg);
        set.setRestSeconds(rest);
        PlanSaveForm.ExerciseRow row = new PlanSaveForm.ExerciseRow();
        row.setName(exercise);
        row.setSets(List.of(set));
        PlanSaveForm form = new PlanSaveForm();
        form.setName(name);
        form.setExercises(List.of(row));
        return form;
    }

    /**
     * Luca, 14/10: <i>«comando per ogni scheda con scritto "modifica o integra questa scheda" che apre form uguale a quello
     * durante esecuzione per aggiungere esercizi rep e rest»</i>. Ogni scheda proposta ha il comando; aprirlo mette quella
     * scheda nell'editor della creazione, con i comandi per salvarla nella proposta o tornare, e niente si crea.
     */
    @Test
    @DisplayName("ogni scheda proposta si apre nell'editor, e niente si crea")
    void aProposedCardOpensInTheEditor() {
        GymPages.Server server = new GymPages.Server();
        MockHttpSession session = proposed(server);
        ExtendedModelMap tabs = new ExtendedModelMap();
        server.controller.backToProposal(null, "true", tabs, session, new RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletRequest(), new MockHttpServletResponse());
        String page = steps(tabs);
        assertThat(count(page, "Modifica o integra questa scheda")).isEqualTo(2);
        assertThat(page).contains("formaction=\"/plans/new/proposal/1/edit\"");

        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.editProposed(1, "true", model, session, new RedirectAttributesModelMap(),
                new org.springframework.mock.web.MockHttpServletRequest(), new MockHttpServletResponse()))
                .isEqualTo("fragments/plan-create :: steps");
        String editor = steps(model);
        assertThat(editor).contains("data-plan-create-step=\"2\"").contains("value=\"Trazione\"")
                .contains("value=\"Panca piana\"").contains("formaction=\"/plans/new/proposal/1\"")
                .contains("Salva questa scheda").contains("Torna alla proposta")
                .as("da qui non si crea").doesNotContain("Crea scheda").doesNotContain("name=\"gymCalendar\"");
        verify(server.plans, never()).createStarted(any(), any());
        verify(server.builder, never()).createAll(any(), any());
    }

    @Test
    @DisplayName("salvata, la scheda torna nella proposta al suo posto, e si crea con le altre")
    void aSavedCardGoesBackIntoTheProposal() {
        GymPages.Server server = new GymPages.Server();
        MockHttpSession session = proposed(server);
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.saveProposed(1, typed("Trazione e spalle", "Alzate laterali", "12", "8", "60"), "true", model,
                session, new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletRequest(),
                new MockHttpServletResponse());

        String page = steps(model);
        assertThat(page).contains("Trazione e spalle").contains("Alzate laterali")
                .containsPattern("value=\"1\"[^>]*checked|checked[^>]*value=\"1\"");
        when(server.builder.createAll(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymBuilder.Created(List.of(UUID.randomUUID(), UUID.randomUUID()), null));
        server.controller.createProposed(new GymBriefForm(), session, new RedirectAttributesModelMap());
        verify(server.builder).createAll(eq(GymPages.ATHLETE), eq(List.of(card("Spinta"),
                new GymPlanWriter.Day("Trazione e spalle", "Perché Trazione.", List.of(new ScannedExercise("Alzate laterali",
                        List.of(new ScannedSet("12", new java.math.BigDecimal("8"), (short) 60)), null, null))))));
    }

    @Test
    @DisplayName("un carico che non si legge non cambia la proposta, e lo dice; una proposta scaduta torna al builder")
    void aRefusedCardChangesNothing() {
        GymPages.Server server = new GymPages.Server();
        MockHttpSession session = proposed(server);
        Object before = session.getAttribute("gymBuilderProposal");
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.saveProposed(0, typed("Spinta", "Panca piana", "8", "5000", "90"), "true", model, session,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletRequest(),
                new MockHttpServletResponse());

        assertThat(session.getAttribute("gymBuilderProposal")).isSameAs(before);
        assertThat(steps(model)).contains("Un carico si scrive in chili").contains("Salva questa scheda");

        org.springframework.mock.web.MockHttpServletRequest htmx = new org.springframework.mock.web.MockHttpServletRequest();
        htmx.addHeader("HX-Request", "true");
        // Quello che il DispatcherServlet mette su ogni richiesta: il flash in uscita e chi lo salva.
        htmx.setAttribute(org.springframework.web.servlet.DispatcherServlet.OUTPUT_FLASH_MAP_ATTRIBUTE,
                new org.springframework.web.servlet.FlashMap());
        htmx.setAttribute(org.springframework.web.servlet.DispatcherServlet.FLASH_MAP_MANAGER_ATTRIBUTE,
                new org.springframework.web.servlet.support.SessionFlashMapManager());
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(server.controller.editProposed(0, "true", new ExtendedModelMap(), new MockHttpSession(),
                new RedirectAttributesModelMap(), htmx, response)).isNull();
        assertThat(response.getHeader("HX-Redirect")).as("a HTMX mai un redirect: seguito dentro ai passi")
                .isEqualTo("/plans/new?strada=coach");
    }
}
