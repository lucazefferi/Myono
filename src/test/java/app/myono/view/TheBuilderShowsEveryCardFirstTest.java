package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanSaveForm;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.service.GymBuilder;

/**
 * <b>Il builder mostra ogni scheda prima di crearla</b> (04/10, Luca: <i>«il builder deve permettere di creare
 * o una singola scheda o più schede in base ai giorni selezionati»</i>).
 *
 * <p>Fino al 04/10 la creazione guidata chiedeva un giorno solo, perché ogni scheda in più sarebbe nata senza
 * che nessuno l'avesse vista. La garanzia resta, cambiata di forma: più schede arrivano nel carosello, una
 * per giorno, e si creano solo dal comando sotto di loro; una sola arriva nell'editor di sempre. Il controller
 * è quello vero ({@link GymPages}), le pagine sono rese. Dal 28/11 le schede le progetta il coach, che qui è il
 * builder finto, e il giorno di ogni scheda è quello che lui ha proposto ({@code GymCard.day}).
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

    /** Una scheda senza un giorno suo. */
    private static GymCard card(String name) {
        return card(name, null);
    }

    private static GymCard card(String name, DayOfWeek day) {
        return new GymCard(name, day, "Perché " + name + ".",
                List.of(new ScannedExercise("Panca piana",
                        List.of(new ScannedSet("8", null, null), new ScannedSet("8", null, null)), null)));
    }

    /** Il modulo con quante volte a settimana, e una o una scheda per volta; i giorni li propone il coach. */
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
    @DisplayName("tre giorni, una scheda per giorno: tre schede nel carosello con il giorno, niente scritto, la casella del calendario")
    void threeCardsAreShownBeforeAnythingIsWritten() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta", DayOfWeek.TUESDAY), card("Trazione", DayOfWeek.THURSDAY),
                        card("Gambe", DayOfWeek.SATURDAY))));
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
        assertThat(count(page, "class=\"gc-card\"")).isEqualTo(3);
        assertThat(count(page, "class=\"pp-row is-rest\"")).as("quattro giorni di riposo").isEqualTo(4);
        assertThat(page).contains("data-gc-day>mar</b>").contains("data-gc-day>gio</b>").contains("data-gc-day>sab</b>")
                .contains("data-gc-now>1</b> di 3").contains("Petto")
                .as("02/01: la settimana del piano, con i giorni delle schede e il riposo, e ogni scheda con il suo nome da toccare")
                .containsPattern("data-pp-card=\"1\" data-day=\"gio\">\\s*<abbr title=\"giovedì\">gio</abbr>").contains("uguale ogni settimana")
                .contains("id=\"pp-schede\"").contains("Tocca una scheda per aprirla")
                .contains("Perché Trazione.").contains("2 × 8")
                .contains("Mettile anche in calendario: dopo apro «Nuovo piano» con la palestra e queste schede già"
                        + " scelte.")
                .contains("Salva le schede")
                .contains("formaction=\"/plans/new/all\"")
                .as("l'editor della scheda singola non c'è: si apre una scheda alla volta, con «Modifica o integra»")
                .doesNotContain("data-plan-create-step=\"2\"");
    }

    /**
     * Una scheda senza il suo giorno: un giorno su una scheda e non sull'altra non dice una settimana, quindi niente
     * giorni su nessuna. La casella del calendario c'è (03/11): le schede vanno nel piano dell'atleta, e lì il giorno lo
     * decide il piano - fino ad allora niente calendario, perché una scheda per giorno andava sul giorno sbagliato.
     */
    @Test
    @DisplayName("una scheda senza il suo giorno: niente giorni sulle schede, e la casella del piano c'è")
    void aCardWithoutItsDayLeavesTheTabsWithoutDays() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta", DayOfWeek.TUESDAY), card("Trazione"))));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("day", 3),
                "true", model, new MockHttpSession(), new MockHttpServletResponse());

        String page = steps(model);
        assertThat(count(page, "class=\"gc-card\"")).isEqualTo(2);
        assertThat(page).as("le schede si vedono, la settimana no").contains("class=\"pp-card\"").doesNotContain("uguale ogni settimana")
                .doesNotContain("data-gc-day").contains("name=\"gymCalendar\"");
    }

    @Test
    @DisplayName("una scheda sola: nell'editor di sempre, con la casella per metterla in tutti i giorni scelti")
    void oneCardGoesToTheEditor() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Total body"))));
        MockHttpSession session = new MockHttpSession();
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", 2), "true",
                model, session, new MockHttpServletResponse());

        assertThat(session.getAttribute("gymBuilderProposal"))
                .as("anche una scheda sola aspetta in sessione (04/12), per «Vuoi aggiungere o modificare qualcosa?»")
                .isNotNull();
        String page = steps(model);
        assertThat(page).contains("data-plan-create-step=\"2\"").contains("value=\"Total body\"")
                .contains("Vuoi aggiungere o modificare qualcosa? Scrivilo qua")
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
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
        when(server.builder.createAll(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymBuilder.Created(List.of(push, pull), null));
        GymBriefForm calendar = new GymBriefForm();
        calendar.setGymCalendar(true);

        MockHttpSession session = proposedFor(server, 2);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createProposed(calendar, session, redirect))
                .as("nessun piano con la palestra: «Nuovo piano», con le schede")
                .isEqualTo("redirect:/piani/nuovo?scheda=" + push + "&scheda=" + pull);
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
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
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
                .isEqualTo("redirect:/plans/new?sport=STRENGTH&strada=coach");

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
        assertThat(server.controller.createStarted(new PlanSaveForm(), askingFor("one", 2), redirect, new org.springframework.mock.web.MockHttpSession()))
                .isEqualTo("redirect:/plans/" + created);
        verify(server.book, never()).takeTheGymDays(any(), any());
        assertThat(redirect.getFlashAttributes().get("savedKey")).isEqualTo("saved.plan");

        GymBriefForm ticked = askingFor("one", 2);
        ticked.setGymCalendar(true);
        redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createStarted(new PlanSaveForm(), ticked, redirect, new org.springframework.mock.web.MockHttpSession()))
                .isEqualTo("redirect:/piani/" + plan);
        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("saved.plan.inThePlan");
    }

    /**
     * Il passo delle volte a settimana: da 1 a 7, già sulla scelta della pagina, e nessun giorno da spuntare (Luca, 14/10: «togli
     * selezione dei giorni e lascia solo selezione quante volte a settimana»). Dal 02/01 con il numero e la settimana di
     * «Nuovo piano», e il luogo nello stesso passo; il passo dell'obiettivo con le domande della palestra del piano (Luca: «Devono essere
     * uguali»): le tessere dell'obiettivo, la durata a slider, la carta delle tre domande.
     */
    @Test
    @DisplayName("il builder come il piano: il numero delle volte da 1 a 7, già su tre, e le domande della palestra del piano")
    void theTimesStepIsDrawn() {
        String page = GymPages.newPage(new GymPages.Server().newPlan("coach"));
        String days = TemplatePages.element(page, "data-plan-create-step=\"days\"");

        assertThat(days).contains("name=\"gymTimes\"").contains("name=\"gymPlace\"").doesNotContain("gymDays");
        assertThat(count(days, "name=\"gymTimes\"")).isEqualTo(1);
        assertThat(days).containsPattern("name=\"gymTimes\"[^>]*min=\"1\"[^>]*max=\"7\" value=\"3\"")
                .contains("data-np-dial").contains("aria-label=\"Una volta in più\"")
                .contains("class=\"plan-segment\"").contains("name=\"gymCards\" value=\"one\"");
        // Dal 05/12 lo scopo è in quattro schermate (TheGoalComesInScreensTest), in un contenitore solo.
        String brief = TemplatePages.element(page, "data-gym-brief");
        assertThat(brief).contains("class=\"plan-goal-tile\"")
                .contains("name=\"gymMinutes\"").contains("name=\"gymMuscles\"")
                .contains("name=\"gymSplit\"")
                .contains("name=\"gymPreferences\"").contains("maxlength=\"1000\"")
                .contains("data-plan-intake-card").contains("id=\"plan-intake-limits\"")
                .contains("34 anni · 78,4 kg");
        assertThat(page).contains("/js/gym-brief.js");
    }

    /**
     * Ogni esercizio di una scheda proposta è del catalogo: arriva nell'editor con il suo id accanto al nome, e la scheda
     * nasce collegata per scelta (05/10, lotto 3). Fino al 28/11 qui c'era anche la riga «il perché è quello standard»
     * delle schede scritte senza il modello, che non esistono più: se il coach non risponde la pagina lo dice.
     */
    @Test
    @DisplayName("dal catalogo: l'id accanto al nome nell'editor, e nessuna riga di avviso")
    void aCatalogueCardCarriesItsIds() {
        GymPages.Server server = new GymPages.Server();
        GymCard day = new GymCard("Total body", "Tutto il corpo in una seduta.",
                List.of(new ScannedExercise("Squat con bilanciere", List.of(new ScannedSet("6-10", null, (short) 105)),
                        "Piedi alla larghezza delle spalle.", "Barbell_Squat")));
        when(server.builder.propose(eq(GymPages.ATHLETE), any())).thenReturn(GymDraft.of(List.of(day)));
        ExtendedModelMap model = new ExtendedModelMap();

        server.controller.draftPlan(new AthleteIntakeForm(), askingFor("one", 1), "true", model,
                new MockHttpSession(), new MockHttpServletResponse());

        String page = steps(model);
        assertThat(page).containsPattern("name=\"exercises\\[0\\]\\.catalogId\" value=\"Barbell_Squat\"")
                .doesNotContain("alert-notice");
    }

    // ---------- «Modifica o integra questa scheda» (14/10) ----------

    /** Una proposta di due schede in sessione, come la lascia «Fammi la proposta». */
    private static MockHttpSession proposed(GymPages.Server server) {
        when(server.builder.propose(eq(GymPages.ATHLETE), any()))
                .thenReturn(GymDraft.of(List.of(card("Spinta"), card("Trazione"))));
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
        assertThat(count(page, "aria-label=\"Modifica o integra questa scheda\"")).isEqualTo(2);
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
                .contains("data-gc-at=\"1\"").contains("data-gc-now>2</b>");
        when(server.builder.createAll(eq(GymPages.ATHLETE), any()))
                .thenReturn(new GymBuilder.Created(List.of(UUID.randomUUID(), UUID.randomUUID()), null));
        server.controller.createProposed(new GymBriefForm(), session, new RedirectAttributesModelMap());
        verify(server.builder).createAll(eq(GymPages.ATHLETE), eq(List.of(card("Spinta"),
                new GymCard("Trazione e spalle", "Perché Trazione.", List.of(new ScannedExercise("Alzate laterali",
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
                .isEqualTo("/plans/new?sport=STRENGTH&strada=coach");
    }
}
