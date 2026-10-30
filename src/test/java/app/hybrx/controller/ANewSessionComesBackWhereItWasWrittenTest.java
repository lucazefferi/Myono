package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.PlannedSessionForm;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AthleteEventService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.ProgrammeService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.UserService;
import app.hybrx.service.WeekHabits;
import app.hybrx.service.WeekRearrangementService;

/**
 * <b>Un foglio si apre dove è stato chiesto, e un errore torna dentro al foglio che l'ha fatto.</b>
 *
 * <p>Il taglio 3 (26/09) porta l'inserimento a mano nel foglio «Nuova seduta» (mock 04), sull'agenda dal
 * 09/10 (L7): il {@code +} di un giorno e la casella del mese lo aprono con il giorno dentro
 * ({@code ?nuova=GIORNO}), e il foglio delle abitudini si apre anche senza script ({@code ?abitudini}). Tre
 * cose le decide il server e le prova il controller vero:
 * <ul>
 *   <li>quale foglio arriva aperto, e mai due ({@code openSheet}, un attributo solo);</li>
 *   <li>un invio respinto torna col foglio aperto e la frase <b>dentro</b> — un errore in un foglio
 *       chiuso non lo legge nessuno — e con il giorno che l'atleta aveva scelto, che la pagina prima
 *       riscriveva a {@code null} sopra al flash (critica S1);</li>
 *   <li>un errore di un foglio di una seduta torna in quel foglio, aperto sul suo pannello, e non in
 *       cima alla pagina fuori vista (critica S3) - alla settimana della seduta, con quello che era
 *       stato scritto, e in cima solo quando il pannello nella pagina non c'è (verifiche del 26/09;
 *       i fogli delle caselle dal 06/10).</li>
 * </ul>
 */
class ANewSessionComesBackWhereItWasWrittenTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private PlannedSessionController controller;
    private final app.hybrx.service.AdaptedWeekService adaptedWeeks = mock(app.hybrx.service.AdaptedWeekService.class);

    @BeforeEach
    void theController() {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest()));
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
        when(planned.weeksAhead(ATHLETE)).thenReturn(4);
        when(planned.week(eq(ATHLETE), anyInt())).thenReturn(IntStream.range(0, 7)
                .mapToObj(day -> new PlannedSessionService.AgendaDay(MONDAY.plusDays(day), List.of()))
                .toList());
        when(planned.month(eq(ATHLETE), anyInt())).thenReturn(new PlannedSessionService.MonthGrid(
                YearMonth.of(2026, 10), List.of(new PlannedSessionService.MonthCell(
                        LocalDate.of(2026, 10, 1), true, false, false, List.of()))));
        UserService users = mock(UserService.class);
        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(null, null));
        WeekRearrangementService rearrangements = mock(WeekRearrangementService.class);
        when(rearrangements.learned(ATHLETE)).thenReturn(WeekHabits.Learned.nothing());
        controller = new PlannedSessionController(planned,
                mock(TrainingPlanService.class), users, mock(AthleteEventService.class),
                mock(ProgrammeService.class), rearrangements, current, adaptedWeeks,
                PlannedSessionTestAthlete.today());
    }

    @AfterEach
    void forget() {
        RequestContextHolder.resetRequestAttributes();
    }

    private String add(String day) {
        return controller.add(day, null, "RUNNING", "900", null, null, null, null, null, redirect);
    }

    private final RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

    private java.util.Map<String, Object> flash() {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }

    @Test
    @DisplayName("una seduta scritta nel foglio torna all'agenda e dice che è in programma")
    void aSavedSessionComesBackToTheAgenda() {
        when(planned.schedule(eq(ATHLETE), any())).thenReturn(null);

        assertThat(add("2026-10-08")).isEqualTo("redirect:/planned");
        assertThat(flash()).containsEntry("successKey", "planned.saved")
                .doesNotContainKey("newSessionError");
    }

    @Test
    @DisplayName("un ritorno che non è la home non porta altrove: si torna all'agenda, e respinta il foglio non lo ricorda")
    void anyOtherReturnIsTheAgenda() {
        // Luca, 05/10: «Dopo aver inserito [...] mi manda alla pagina per programmare la settimana anziché
        // rimandarmi alla pagina precedente». Dal 09/10 il foglio sta sull'agenda: «agenda», il ritorno che
        // mandavano il + e il mese fino all'8, e un valore qualunque tornano li'.
        when(planned.schedule(eq(ATHLETE), any())).thenReturn(null);
        assertThat(controller.add("2026-10-08", null, "RUNNING", "8", null, null, null, null, "agenda", redirect))
                .isEqualTo("redirect:/planned");
        assertThat(controller.add("2026-10-08", null, "RUNNING", "8", null, null, null, null, "/altrove",
                new RedirectAttributesModelMap())).as("un valore qualunque non porta altrove")
                .isEqualTo("redirect:/planned");

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.distance");
        controller.add("2026-10-08", null, "RUNNING", "900", null, null, null, null, "/altrove", refused);
        assertThat(new java.util.HashMap<String, Object>(refused.getFlashAttributes()))
                .doesNotContainKey("newSessionBack");

        ExtendedModelMap elsewhere = arriving();
        controller.agenda(null, null, null, null, null, null, "2026-10-08", "/altrove", null, java.util.Locale.ITALIAN, elsewhere);
        assertThat(elsewhere.getAttribute("newSessionBack")).isNull();
        assertThat(elsewhere.getAttribute("newSessionClose")).as("dall'agenda la X chiude il foglio e basta").isNull();
    }

    /**
     * Dal 06/10 i fogli delle caselle si aprono anche sulla home, nella piega di una carta del giorno, e il modulo lo dice
     * ({@code back=dashboard}): salvato si torna alla settimana della home; respinto, la home riapre lo stesso foglio con
     * la frase e quello che era stato scritto. Un errore che non e' di un campo va all'agenda, che lo dice in cima.
     */
    @Test
    @DisplayName("un foglio di una casella aperto dalla home torna alla home, salvato o respinto")
    void aSheetOfTheHomeComesBackToTheHome() {
        UUID session = UUID.randomUUID();
        when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn(null);
        assertThat(controller.edit(session, "2026-10-08", null, "RUNNING", "8", null, null, null, null, "dashboard",
                new RedirectAttributesModelMap())).isEqualTo("redirect:/dashboard#sezione-programma");

        when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn("planned.error.distance");
        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        assertThat(controller.edit(session, "2026-10-08", null, "RUNNING", "900", null, null, null, null, "dashboard",
                refused)).isEqualTo("redirect:/dashboard?seduta=" + session + "&foglio=allenamento#allenamento-" + session);
        assertThat(new java.util.HashMap<String, Object>(refused.getFlashAttributes()))
                .containsEntry("sessionError", "planned.error.distance").containsKey("sessionEdit");

        when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn("planned.error.notFound");
        assertThat(controller.edit(session, "2026-10-08", null, "RUNNING", "8", null, null, null, null, "dashboard",
                new RedirectAttributesModelMap())).startsWith("redirect:/planned?seduta=" + session);
    }

    /**
     * Dal 06/10 anche la home apre il foglio («Aggiungi attività» sotto la settimana, Luca: «mi aspetto che al clic di
     * aggiungi attività mi si apra lo stesso foglio [...] come quando sono nel calendario e clicco il più»): salvando
     * si torna alla settimana della home, respinta si resta nel foglio con il ritorno, e la X riporta da dove si è
     * venuti invece di lasciare l'atleta sull'agenda, che non aveva aperto.
     */
    @Test
    @DisplayName("aperta dalla home, una seduta salvata torna alla home; la X riporta dove si era")
    void aSessionOpenedFromTheHomeGoesBackThere() {
        when(planned.schedule(eq(ATHLETE), any())).thenReturn(null);
        assertThat(controller.add("2026-10-08", null, "RUNNING", "8", null, null, null, null, "dashboard", redirect))
                .isEqualTo("redirect:/dashboard#sezione-programma");

        RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.distance");
        controller.add("2026-10-08", null, "RUNNING", "900", null, null, null, null, "dashboard", refused);
        assertThat(new java.util.HashMap<String, Object>(refused.getFlashAttributes()))
                .containsEntry("newSessionBack", "dashboard");

        ExtendedModelMap fromHome = arriving();
        controller.agenda(null, null, null, null, null, null, "", "dashboard", null, java.util.Locale.ITALIAN, fromHome);
        assertThat(fromHome.getAttribute("openSheet")).isEqualTo("new-session");
        assertThat(fromHome.getAttribute("newSessionBack")).isEqualTo("dashboard");
        assertThat(fromHome.getAttribute("newSessionClose")).isEqualTo("/dashboard#sezione-programma");
        ExtendedModelMap refusedArrives = arriving();
        refusedArrives.addAttribute("newSessionError", "planned.error.distance");
        refusedArrives.addAttribute("newSessionBack", "dashboard");
        controller.agenda(null, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, refusedArrives);
        assertThat(refusedArrives.getAttribute("newSessionClose")).as("respinta, la X riporta ancora alla home")
                .isEqualTo("/dashboard#sezione-programma");
        ExtendedModelMap plain = arriving();
        controller.agenda(null, null, null, null, null, null, "", null, null, java.util.Locale.ITALIAN, plain);
        assertThat(plain.getAttribute("newSessionClose")).as("dall'agenda stessa la X chiude e basta").isNull();
        ExtendedModelMap noSheet = arriving();
        controller.agenda(null, null, null, null, null, null, null, "dashboard", null, java.util.Locale.ITALIAN, noSheet);
        assertThat(noSheet.getAttribute("newSessionBack")).as("?da senza il foglio non vale niente").isNull();
    }

    @Test
    @DisplayName("respinta, torna all'agenda col foglio da riaprire, la frase dentro e il giorno che era stato scelto")
    void aRefusedSessionComesBackInsideTheSheet() {
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.distance");

        assertThat(add("2026-10-08")).isEqualTo("redirect:/planned#new-session");
        assertThat(flash())
                .containsEntry("newSessionError", "planned.error.distance")
                .containsEntry("chosenDay", "2026-10-08")
                .as("non in cima alla pagina: dentro al foglio")
                .doesNotContainKey("plannedError");
    }

    @Test
    @DisplayName("respinta, torna alla settimana e al mese che si guardavano")
    void aRefusedSessionKeepsTheWeekBehindTheSheet() {
        controller.agenda(1, 2, null, null, null, null, "2026-10-21", null, null, java.util.Locale.ITALIAN, arriving());
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.distance");

        assertThat(add("2026-10-21")).isEqualTo("redirect:/planned?settimana=2&mese=1#new-session");
    }

    @Test
    @DisplayName("il flash arriva all'agenda: il foglio è aperto e il giorno non si perde")
    void theFlashOpensTheSheetWithItsDay() {
        ExtendedModelMap model = arriving();
        model.addAttribute("newSessionError", "planned.error.distance");
        model.addAttribute("chosenDay", "2026-10-08");

        assertThat(controller.agenda(null, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, model))
                .isEqualTo("training/planned");
        assertThat(model.getAttribute("openSheet")).isEqualTo("new-session");
        assertThat(model.getAttribute("chosenDay"))
                .as("la pagina lo riscriveva a null sopra al flash")
                .isEqualTo("2026-10-08");
    }

    @Test
    @DisplayName("?nuova=GIORNO apre il foglio su quel giorno; un giorno storto lo apre vuoto; senza, resta chiuso")
    void theLinkOfADayOpensTheSheetOnIt() {
        ExtendedModelMap onADay = arriving();
        controller.agenda(null, null, null, null, null, null, "2026-10-08", null, null, java.util.Locale.ITALIAN, onADay);
        assertThat(onADay.getAttribute("openSheet")).isEqualTo("new-session");
        assertThat(onADay.getAttribute("chosenDay")).isEqualTo("2026-10-08");

        ExtendedModelMap bare = arriving();
        controller.agenda(null, null, null, null, null, null, "", null, null, java.util.Locale.ITALIAN, bare);
        assertThat(bare.getAttribute("openSheet")).as("la riga senza giorno").isEqualTo("new-session");
        assertThat(bare.getAttribute("chosenDay")).isNull();

        ExtendedModelMap crooked = arriving();
        controller.agenda(null, null, null, null, null, null, "abc", null, null, java.util.Locale.ITALIAN, crooked);
        assertThat(crooked.getAttribute("openSheet")).isEqualTo("new-session");
        assertThat(crooked.getAttribute("chosenDay")).isNull();

        ExtendedModelMap plain = arriving();
        controller.agenda(null, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, plain);
        assertThat(plain.getAttribute("openSheet")).as("dal menu la pagina arriva quieta").isNull();
    }

    @Test
    @DisplayName("un foglio solo: la seduta chiesta vince su «Nuova seduta», e «Nuova seduta» sulle abitudini")
    void oneSheetAtATime() {
        UUID session = UUID.randomUUID();
        ExtendedModelMap withASession = arriving();
        controller.agenda(null, null, session, "quando", null, null, "", null, null, java.util.Locale.ITALIAN, withASession);
        assertThat(withASession.getAttribute("openSheet")).isEqualTo("quando-" + session);
        ExtendedModelMap withAPanel = arriving();
        controller.agenda(null, null, session, null, null, null, "", null, null, java.util.Locale.ITALIAN, withAPanel);
        assertThat(withAPanel.getAttribute("openSheet"))
                .as("il pannello della seduta aperto, e sopra il foglio modale: due cose aperte insieme")
                .isNull();

        ExtendedModelMap withTheHabits = arriving();
        controller.agenda(null, null, null, null, "", null, "", null, null, java.util.Locale.ITALIAN, withTheHabits);
        assertThat(withTheHabits.getAttribute("openSheet")).isEqualTo("new-session");
    }

    @Test
    @DisplayName("?abitudini apre il foglio delle abitudini sull'agenda, e niente altro lo apre")
    void theHabitsSheetOpensWhenAsked() {
        ExtendedModelMap asked = new ExtendedModelMap();
        controller.agenda(null, null, null, null, "", null, null, null, null, java.util.Locale.ITALIAN, asked);
        assertThat(asked.getAttribute("openSheet")).isEqualTo("week-habits");

        ExtendedModelMap plain = new ExtendedModelMap();
        controller.agenda(null, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, plain);
        assertThat(plain.getAttribute("openSheet")).isNull();
    }

    /**
     * «Ripianifica la settimana» (30/10): ?ripianifica apre il foglio, e la richiesta letta che arriva in flash diventa
     * l'anteprima, calcolata qui dalla settimana di oggi; senza richiesta niente anteprima, e niente da calcolare.
     */
    @Test
    @DisplayName("?ripianifica apre il foglio; la richiesta letta in flash diventa l'anteprima della settimana di oggi")
    void theReplanSheet() {
        ExtendedModelMap asked = new ExtendedModelMap();
        controller.agenda(null, null, null, null, null, null, null, null, "", java.util.Locale.ITALIAN, asked);
        assertThat(asked.getAttribute("openSheet")).isEqualTo("replan");
        assertThat(asked.getAttribute("replanMonday")).isEqualTo(LocalDate.of(2026, 10, 26));
        assertThat(asked.getAttribute("replanPreview")).isNull();
        org.mockito.Mockito.verifyNoInteractions(adaptedWeeks);

        app.hybrx.dto.WeekRequest request = new app.hybrx.dto.WeekRequest(java.util.Set.of(LocalDate.of(2026, 10, 31)),
                java.util.Map.of(), java.util.Map.of());
        app.hybrx.service.AdaptedWeekService.Preview preview = new app.hybrx.service.AdaptedWeekService.Preview(null, true);
        when(adaptedWeeks.ofRequest(ATHLETE, LocalDate.of(2026, 10, 26), request, java.util.Locale.ITALIAN))
                .thenReturn(java.util.Optional.of(preview));
        ExtendedModelMap read = new ExtendedModelMap();
        read.addAttribute("replanRequest", request);
        controller.agenda(null, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, read);
        assertThat(read.getAttribute("openSheet")).as("tornando con la richiesta, il foglio arriva aperto").isEqualTo("replan");
        assertThat(read.getAttribute("replanPreview")).isSameAs(preview);
    }

    @Test
    @DisplayName("un foglio respinto torna alla settimana della sua seduta, sul foglio del campo sbagliato, con quello che era stato scritto")
    void aRefusedEditComesBackInItsPanel() {
        UUID session = UUID.randomUUID();
        when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn("planned.error.distance");

        String to = controller.edit(session, "2026-10-08", "07:15", "WALKING", "900", "50", null,
                "lungo lento", null, null, redirect);

        assertThat(to)
                .as("alla settimana della seduta (?seduta=, che weekOffsetOf cerca fra le sue), e senza"
                        + " script sul pannello: la settimana ricordata puo' non essere la sua")
                .isEqualTo("redirect:/planned?seduta=" + session + "&foglio=allenamento#seduta-" + session);
        assertThat(flash())
                .containsEntry("openSession", session)
                .containsEntry("sessionError", "planned.error.distance")
                .as("i valori scritti tornano nel foglio, non quelli del database")
                .containsEntry("sessionEdit", new PlannedSessionForm("2026-10-08", "07:15", "WALKING",
                        "900", "50", null, "lungo lento"))
                .doesNotContainKey("plannedError");

        when(planned.weekOffsetOf(ATHLETE, session)).thenReturn(java.util.Optional.of(0));
        when(planned.week(ATHLETE, 0)).thenReturn(weekWith(session, MONDAY.plusDays(3)));
        ExtendedModelMap model = arriving();
        controller.agenda(null, null, session, "allenamento", null, null, null, null, null, java.util.Locale.ITALIAN, model);
        assertThat(model.getAttribute("openSession"))
                .as("la pagina che arriva non la riscrive a null: il pannello nasce aperto")
                .isEqualTo(session);
        assertThat(model.getAttribute("openSheet")).as("e il foglio del campo sbagliato")
                .isEqualTo("allenamento-" + session);
        assertThat(model.getAttribute("plannedError")).as("il pannello c'e': la frase sta li'").isNull();
    }

    @Test
    @DisplayName("se il pannello della seduta non c'è nella pagina d'arrivo, la frase va in cima")
    void aRefusalWithoutItsPanelGoesOnTop() {
        UUID gone = UUID.randomUUID();
        ExtendedModelMap model = arriving();
        model.addAttribute("openSession", gone);
        model.addAttribute("sessionError", "planned.error.gone");

        controller.agenda(null, null, gone, null, null, null, null, null, null, java.util.Locale.ITALIAN, model);

        assertThat(model.getAttribute("plannedError"))
                .as("la seduta non c'e' piu': senza questa riga la frase non si leggeva da nessuna parte")
                .isEqualTo("planned.error.gone");

        UUID yesterday = UUID.randomUUID();
        when(planned.week(ATHLETE, 0)).thenReturn(weekWith(yesterday, MONDAY.plusDays(1)));
        ExtendedModelMap past = arriving();
        past.addAttribute("openSession", yesterday);
        past.addAttribute("sessionError", "planned.error.distance");
        controller.agenda(null, 0, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, past);
        assertThat(past.getAttribute("plannedError"))
                .as("un giorno passato della griglia non ha il pannello")
                .isEqualTo("planned.error.distance");

        UUID outside = UUID.randomUUID();
        when(planned.outsideTheWeek(eq(ATHLETE), any())).thenReturn(List.of(
                new app.hybrx.dto.PlannedSessionView(outside, app.hybrx.model.SportType.RUNNING,
                        MONDAY.plusDays(20), null, null, null, null, null, null,
                        app.hybrx.model.PlannedStatus.PLANNED, null, null)));
        ExtendedModelMap listed = arriving();
        listed.addAttribute("openSession", outside);
        listed.addAttribute("sessionError", "planned.error.distance");
        controller.agenda(null, 0, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, listed);
        assertThat(listed.getAttribute("plannedError"))
                .as("una seduta fuori settimana ha il pannello nella sua riga")
                .isNull();
    }

    /**
     * Il foglio da riaprire lo dice la chiave dell'errore, come {@code SECOND_STEP} per «Nuova seduta»: il giorno e
     * l'ora stanno in «Quando», la disciplina e i numeri in «Allenamento». Un errore che non è di un campo - la seduta
     * sparita - torna nel pannello, senza foglio.
     */
    @Test
    @DisplayName("il giorno e l'ora riaprono «Quando», i numeri «Allenamento», il resto il solo pannello")
    void theErrorChoosesTheSheet() {
        UUID session = UUID.randomUUID();
        java.util.Map<String, String> sheets = new java.util.LinkedHashMap<>();
        sheets.put("planned.error.day", "&foglio=quando");
        sheets.put("planned.error.dayRange", "&foglio=quando");
        sheets.put("planned.error.time", "&foglio=quando");
        sheets.put("planned.error.sport", "&foglio=allenamento");
        sheets.put("planned.error.distance", "&foglio=allenamento");
        sheets.put("planned.error.duration", "&foglio=allenamento");
        sheets.put("planned.error.plan", "&foglio=allenamento");
        sheets.put("planned.error.stations", "&foglio=allenamento");
        sheets.put("planned.error.gone", "");
        sheets.forEach((key, sheet) -> {
            when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn(key);
            RedirectAttributesModelMap refused = new RedirectAttributesModelMap();
            assertThat(controller.edit(session, "2026-10-08", null, "RUNNING", "8", null, null, null, null, null, refused))
                    .as(key).isEqualTo("redirect:/planned?seduta=" + session + sheet + "#seduta-" + session);
            assertThat(new java.util.HashMap<String, Object>(refused.getFlashAttributes()))
                    .containsEntry("openSession", session).containsEntry("sessionError", key)
                    .doesNotContainKey("plannedError");
        });
    }

    @Test
    @DisplayName("?foglio apre il foglio di quella seduta; un foglio che non esiste, o senza seduta, niente")
    void theAddressOpensTheSheetOfTheSession() {
        UUID session = UUID.randomUUID();
        for (String sheet : new String[] {"quando", "allenamento", "nota"}) {
            ExtendedModelMap asked = arriving();
            controller.agenda(null, null, session, sheet, null, null, null, null, null, java.util.Locale.ITALIAN, asked);
            assertThat(asked.getAttribute("openSheet")).as(sheet).isEqualTo(sheet + "-" + session);
        }
        ExtendedModelMap crooked = arriving();
        controller.agenda(null, null, session, "seduta", null, null, null, null, null, java.util.Locale.ITALIAN, crooked);
        assertThat(crooked.getAttribute("openSheet")).as("un nome qualunque non apre niente").isNull();

        ExtendedModelMap alone = arriving();
        controller.agenda(null, null, null, "quando", null, null, null, null, null, java.util.Locale.ITALIAN, alone);
        assertThat(alone.getAttribute("openSheet")).as("senza la seduta non c'è il foglio di nessuno").isNull();

        ExtendedModelMap both = arriving();
        controller.agenda(null, null, session, "nota", "", null, null, null, null, java.util.Locale.ITALIAN, both);
        assertThat(both.getAttribute("openSheet")).as("con ?abitudini vince la seduta: un foglio solo")
                .isEqualTo("nota-" + session);
    }

    @Test
    @DisplayName("il rifiuto porta con sé il mese che si stava guardando")
    void aRefusalKeepsTheMonth() {
        controller.agenda(2, null, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, arriving());
        UUID session = UUID.randomUUID();
        when(planned.update(eq(ATHLETE), eq(session), any())).thenReturn("planned.error.gone");

        assertThat(controller.edit(session, "2026-10-08", null, "RUNNING", null, null, null, null, null, null, redirect))
                .isEqualTo("redirect:/planned?seduta=" + session + "&mese=2#seduta-" + session);
    }

    @Test
    @DisplayName("?seduta e ?abitudini insieme: vince il pannello della seduta, un solo foglio")
    void theSessionWinsOverTheHabits() {
        UUID session = UUID.randomUUID();
        ExtendedModelMap both = arriving();
        controller.agenda(null, null, session, null, "", null, null, null, null, java.util.Locale.ITALIAN, both);

        assertThat(both.getAttribute("openSession")).isEqualTo(session);
        assertThat(both.getAttribute("openSheet"))
                .as("un pannello aperto e un foglio modale sopra: due cose aperte insieme")
                .isNull();
    }

    @Test
    @DisplayName("una «Nuova seduta» respinta torna con tutti i campi scritti, sul passo del campo sbagliato")
    void aRefusedSessionComesBackWithEverythingWritten() {
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.distance");

        controller.add("2026-10-08", "07:15", "WALKING", "900", "50", null, "lungo", null, null, redirect);

        assertThat(flash())
                .as("mai una disciplina rimessa di nascosto: la camminata tornava corsa")
                .containsEntry("newSession", new PlannedSessionForm("2026-10-08", "07:15", "WALKING",
                        "900", "50", null, "lungo"))
                .as("i chilometri stanno nel passo 2")
                .containsEntry("newSessionStep", 2);

        RedirectAttributesModelMap day = new RedirectAttributesModelMap();
        when(planned.schedule(eq(ATHLETE), any())).thenReturn("planned.error.dayRange");
        controller.add("2020-01-01", null, "RUNNING", null, null, null, null, null, null, day);
        assertThat(new java.util.HashMap<String, Object>(day.getFlashAttributes()))
                .containsEntry("newSessionStep", 1);
    }

    private ExtendedModelMap arriving() {
        ExtendedModelMap model = new ExtendedModelMap();
        model.addAttribute("today", MONDAY.plusDays(2));
        return model;
    }

    private static List<PlannedSessionService.AgendaDay> weekWith(UUID session, LocalDate on) {
        return IntStream.range(0, 7)
                .mapToObj(MONDAY::plusDays)
                .map(day -> new PlannedSessionService.AgendaDay(day, day.equals(on)
                        ? List.of(new app.hybrx.dto.PlannedSessionView(session,
                                app.hybrx.model.SportType.RUNNING, day, null, null, null, null, null,
                                null, app.hybrx.model.PlannedStatus.PLANNED, null, null))
                        : List.of()))
                .toList();
    }

    @Test
    @DisplayName("l'elenco fuori settimana riceve il lunedì che la griglia ha disegnato")
    void theWeekOnThePageDecidesTheList() {
        when(planned.week(ATHLETE, 2)).thenReturn(IntStream.range(0, 7)
                .mapToObj(day -> new PlannedSessionService.AgendaDay(MONDAY.plusDays(14 + day), List.of()))
                .toList());

        controller.agenda(null, 2, null, null, null, null, null, null, null, java.util.Locale.ITALIAN, arriving());

        org.mockito.Mockito.verify(planned).outsideTheWeek(ATHLETE, MONDAY.plusDays(14));
    }
}
