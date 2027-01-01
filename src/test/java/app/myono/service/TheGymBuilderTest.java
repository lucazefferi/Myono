package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.GymBrief;
import app.myono.dto.GymBriefForm;
import app.myono.dto.GymBuilderPage;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * <b>Il builder delle schede</b> (04/10, Luca: <i>«Myono prima di creare la scheda deve raccogliere più
 * dati; il builder deve permettere di creare o una singola scheda o più schede in base ai giorni selezionati;
 * deve tener conto di stile di vita e orari e del profilo»</i>, e sul mock <i>«calendario sì, regole come
 * oggi»</i>; dal 13/11 i giorni di riposo al posto degli orari): cosa la pagina mostra della settimana dopo, cosa arriva al
 * coach che progetta le schede, e cosa si scrive.
 *
 * <p>Dal 28/11 le schede le progetta il coach ({@link GymDesigner}), e qui è finto: i giorni non li sceglie più questa
 * classe e i «bisogni» per le tabelle di Java non ci sono più, quindi le prove su quelli sono andate con loro. Resta
 * quello che il builder fa ancora: la settimana detta al coach riga per riga, e la scrittura.
 */
class TheGymBuilderTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** Domenica 4 ottobre: la settimana dopo comincia lunedì 5. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 4);
    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 5);

    private final TrainingPlanService plans = mock(TrainingPlanService.class);
    private final PlannedSessionService planned = mock(PlannedSessionService.class);
    private final DaysOff daysOff = mock(DaysOff.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final GymDesigner designer = mock(GymDesigner.class);
    private final SessionLoads loads = mock(SessionLoads.class);
    private final GymBuilder builder = new GymBuilder(designer, plans, planned, daysOff, users,
            mock(HistoryAndRecordsService.class), clock, loads);

    /** Un profilo c'è sempre, come in {@code UserService.getProfile}: qui senza età e senza peso. */
    @org.junit.jupiter.api.BeforeEach
    void aProfileWithNothingInIt() {
        org.mockito.Mockito.when(users.getProfile(org.mockito.ArgumentMatchers.any()))
                .thenReturn(mock(app.myono.dto.AthleteProfile.class));
    }

    private static PlannedSessionView session(SportType sport, LocalDate on, SessionKind kind, String km) {
        return new PlannedSessionView(UUID.randomUUID(), sport, on, km == null ? null : new BigDecimal(km),
                null, null, null, null, PlannedStatus.PLANNED, null, null, kind);
    }

    private static GymBrief brief(int times) {
        return new GymBrief(times, false, GymSplit.COACH_DECIDES, 45, GymFocus.COACH_DECIDES,
                GymPlace.FULL_GYM, null, false);
    }

    // ---------- la pagina ----------

    @Test
    @DisplayName("la pagina propone tante volte quante palestre ci sono già la settimana dopo, o tre")
    void thePageProposesTheTimes() {
        when(planned.plannedBetween(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of(
                session(SportType.RUNNING, MONDAY.plusDays(1), SessionKind.EASY_RUN, "8"),
                session(SportType.STRENGTH, MONDAY.plusDays(2), null, null)));

        GymBuilderPage page = builder.page(ATHLETE, TODAY, Locale.ITALIAN);
        assertThat(page.times()).as("una palestra già in calendario").isEqualTo(1);

        when(planned.plannedBetween(ATHLETE, MONDAY, MONDAY.plusDays(6))).thenReturn(List.of());
        assertThat(builder.page(ATHLETE, TODAY, Locale.ITALIAN).times()).isEqualTo(GymBrief.DEFAULT_TIMES);
    }

    // ---------- cosa arriva al coach ----------

    /**
     * La settimana dopo, una riga per giorno, scritta dal server: il coach sceglie i giorni delle schede guardandola, e
     * non deve dedurre da una data che venerdì ci sono le ripetute. Le palestre già in calendario non si dicono: sono
     * quelle che le schede riempiono.
     */
    @Test
    @DisplayName("al coach va la settimana dopo: sette righe, le altre sedute con quella dura segnata, i riposi, i giorni liberi")
    void theCoachHearsTheWeek() {
        when(planned.plannedBetween(ATHLETE, MONDAY.minusDays(1), MONDAY.plusDays(7))).thenReturn(List.of(
                session(SportType.RUNNING, MONDAY.plusDays(1), SessionKind.EASY_RUN, "8"),
                session(SportType.RUNNING, MONDAY.plusDays(4), SessionKind.QUALITY, "10"),
                session(SportType.STRENGTH, MONDAY.plusDays(3), null, null)));
        when(daysOff.restDays(ATHLETE, MONDAY)).thenReturn(java.util.EnumSet.of(DayOfWeek.SUNDAY));

        List<String> week = builder.week(ATHLETE, TODAY);

        assertThat(week).containsExactly("Monday: free", "Tuesday: running, easy run, 8 km", "Wednesday: free",
                "Thursday: free", "Friday: running, quality, 10 km (HARD)", "Saturday: free", "Sunday: REST DAY");
    }

    /**
     * Il lungo si riconosce contro le corse della sua settimana: un 18 km della domenica prima faceva del 16 km di
     * questa domenica una corsa facile, e la scheda del sabato aveva le gambe pesanti. Trovato dallo scan del ramo
     * (05/10) sulla scelta dei giorni di Java; dal 28/11 è la riga che legge il coach, con la stessa lettura.
     */
    @Test
    @DisplayName("il lungo della domenica è duro anche con un lungo più lungo la domenica prima")
    void theLongRunIsHardWhateverTheWeekBefore() {
        PlannedSessionView longRun = session(SportType.RUNNING, MONDAY.plusDays(6), null, "16");
        PlannedSessionView before = session(SportType.RUNNING, MONDAY.minusDays(1), null, "18");
        PlannedSessionView easy = session(SportType.RUNNING, MONDAY.plusDays(2), null, "8");
        when(planned.plannedBetween(ATHLETE, MONDAY.minusDays(1), MONDAY.plusDays(7)))
                .thenReturn(List.of(before, easy, longRun));
        when(daysOff.restDays(ATHLETE, MONDAY)).thenReturn(java.util.Set.of());

        List<String> week = builder.week(ATHLETE, TODAY);

        assertThat(week.get(6)).startsWith("Sunday: running").endsWith("16 km (HARD)");
        assertThat(week.get(2)).as("la corsa corta resta facile").doesNotContain("HARD");
    }

    @Test
    @DisplayName("la proposta è del coach: il brief com'è, la settimana, e nessuna scheda accanto")
    void theProposalIsTheCoachs() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(planned.plannedBetween(any(), any(), any())).thenReturn(List.of());
        when(daysOff.restDays(ATHLETE, MONDAY)).thenReturn(java.util.Set.of());
        GymBrief brief = brief(2);
        GymDraft answer = GymDraft.of(List.of(day("Spinta")));
        when(designer.design(eq(ATHLETE), eq(brief), any(), any())).thenReturn(answer);

        assertThat(builder.propose(ATHLETE, brief)).isSameAs(answer);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> week = ArgumentCaptor.forClass(List.class);
        verify(designer).design(eq(ATHLETE), eq(brief), week.capture(), eq(List.of()));
        assertThat(week.getValue()).hasSize(7).allMatch(line -> line.endsWith(": free"));
    }

    // ---------- le schede che mancano a un piano ----------

    /**
     * Luca, 03/11: <i>«deve guardare che tipo di schede hai già (hai Gambe → scrive una parte alta)»</i>. Fino al 28/11
     * lo decideva lo scheletro di Java dalla forma; ora la forma delle schede spuntate arriva al coach con la richiesta,
     * i giorni restano al piano, e le schede si scrivono tutte.
     */
    @Test
    @DisplayName("le schede di un piano: al coach la forma di quelle dell'atleta e i giorni lasciati al piano, poi scritte")
    void theCardsOfAPlanSayWhatTheAthleteHas() {
        UUID legs = UUID.randomUUID();
        UUID gone = UUID.randomUUID();
        UUID written = UUID.randomUUID();
        SessionLoads.Card card = mock(SessionLoads.Card.class);
        when(card.shape()).thenReturn(SessionLoads.Shape.LEGS);
        when(loads.ofCards(ATHLETE, List.of(legs, gone))).thenReturn(Map.of(legs, card));
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(planned.plannedBetween(any(), any(), any())).thenReturn(List.of());
        when(daysOff.restDays(ATHLETE, MONDAY)).thenReturn(java.util.Set.of());
        when(designer.design(eq(ATHLETE), any(), any(), any())).thenReturn(GymDraft.of(List.of(day("Parte alta"))));
        when(plans.createBuilderPlans(eq(ATHLETE), any())).thenReturn(Optional.of(
                new TrainingPlanService.CoachPlansWritten(1, 1, List.of(written))));

        assertThat(builder.writeForAPlan(ATHLETE, 1, List.of(legs, gone))).containsExactly(written);

        ArgumentCaptor<GymBrief> brief = ArgumentCaptor.forClass(GymBrief.class);
        verify(designer).design(eq(ATHLETE), brief.capture(), any(), eq(List.of("legs")));
        assertThat(brief.getValue().times()).isEqualTo(1);
        assertThat(brief.getValue().daysByThePlan()).as("i giorni li decide il piano").isTrue();
    }

    @Test
    @DisplayName("le schede di un piano: se il coach non risponde non si scrive niente, e senza palestre non lo si chiama")
    void aPlanWithoutAnAnswerWritesNothing() {
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(planned.plannedBetween(any(), any(), any())).thenReturn(List.of());
        when(daysOff.restDays(ATHLETE, MONDAY)).thenReturn(java.util.Set.of());
        when(designer.design(eq(ATHLETE), any(), any(), any())).thenReturn(GymDraft.problem("ai.error"));

        assertThat(builder.writeForAPlan(ATHLETE, 2, List.of())).isEmpty();
        assertThat(builder.writeForAPlan(ATHLETE, 0, List.of())).isEmpty();

        verify(designer, org.mockito.Mockito.times(1)).design(any(), any(), any(), any());
        verify(plans, org.mockito.Mockito.never()).createBuilderPlans(any(), any());
    }

    // ---------- la creazione ----------

    /**
     * Le schede proposte si creano tutte, con il loro perché, e la risposta dà i loro id nell'ordine dei giorni. Il
     * calendario non è più qui (03/11): le schede vanno nel piano dell'atleta, e lo fa il controller
     * ({@code PlanBookService.takeTheGymDays}, provato in {@code TheGuidedCardsGoToThePlanTest}).
     */
    @Test
    @DisplayName("creare le schede proposte: tutte insieme, con il perché, e gli id nell'ordine dei giorni")
    void createAllKeepsTheWordsAndGivesTheIds() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(plans.createBuilderPlans(eq(ATHLETE), any())).thenReturn(Optional.of(
                new TrainingPlanService.CoachPlansWritten(2, 2, List.of(first, second))));
        List<GymCard> days = List.of(day("Spinta"), day("Trazione"));

        GymBuilder.Created created = builder.createAll(ATHLETE, days);

        assertThat(created.cards()).isEqualTo(2);
        assertThat(created.ids()).containsExactly(first, second);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TrainingPlanService.CoachPlanDraft>> drafts = ArgumentCaptor.forClass(List.class);
        verify(plans).createBuilderPlans(eq(ATHLETE), drafts.capture());
        assertThat(drafts.getValue()).extracting(TrainingPlanService.CoachPlanDraft::summary)
                .containsExactly("Perché Spinta.", "Perché Trazione.");
    }

    @Test
    @DisplayName("se le schede non si creano, la frase lo dice")
    void aRefusedCreationSaysSo() {
        when(plans.createBuilderPlans(eq(ATHLETE), any())).thenReturn(Optional.empty());

        GymBuilder.Created created = builder.createAll(ATHLETE, List.of(day("Spinta")));

        assertThat(created.errorKey()).isEqualTo("plan.brief.error.notCreated");
        assertThat(created.ids()).isEmpty();
    }

    private static GymCard day(String name) {
        return new GymCard(name, "Perché " + name + ".",
                List.of(new ScannedExercise("Panca", List.of(new ScannedSet("8", null, null)), null)));
    }

    // ---------- il modulo ----------

    @Test
    @DisplayName("il modulo: da 1 a 7 volte, e quello che non si riconosce torna al suo valore")
    void theFormIsReadOnTheServer() {
        for (String wrong : new String[] {null, "", "0", "8", "3,5", "tre", "-1"}) {
            GymBriefForm form = new GymBriefForm();
            form.setGymTimes(wrong);
            assertThat(form.read().errorKey()).as(String.valueOf(wrong)).isEqualTo("plan.brief.error.noTimes");
        }
        GymBriefForm seven = new GymBriefForm();
        seven.setGymTimes("7");
        assertThat(seven.read().brief().times()).as("sette volte: tutti i giorni").isEqualTo(7);

        GymBriefForm typed = new GymBriefForm();
        typed.setGymTimes(" 2 ");
        typed.setGymCards("one");
        typed.setGymMinutes("1000");
        typed.setGymSplit("<script>");
        typed.setGymPlace("home_dumbbells");
        typed.setGymPreferences("x".repeat(app.myono.dto.TextLimits.GYM_PREFERENCES + 1));
        GymBrief brief = typed.read().brief();
        assertThat(brief.times()).isEqualTo(2);
        assertThat(brief.oneCard()).isTrue();
        assertThat(brief.cards()).isEqualTo(1);
        assertThat(brief.minutes()).isEqualTo(GymBrief.DEFAULT_MINUTES);
        assertThat(brief.split()).isEqualTo(GymSplit.COACH_DECIDES);
        assertThat(brief.place()).isEqualTo(GymPlace.HOME_DUMBBELLS);
        assertThat(brief.words()).hasSize(app.myono.dto.TextLimits.GYM_PREFERENCES);
        assertThat(brief.daysByThePlan()).as("dal modulo i giorni li sceglie il coach").isFalse();
    }

    /** 01/01: the muscles of the figure, the lengths up to two hours and the split, as «Nuovo piano» asks them. */
    @Test
    @DisplayName("«Come vuoi le schede?»: i muscoli toccati, fino a 120 minuti, e vuoto è «Scegli tu, Myono»")
    void theFigureTheLengthAndTheSplitAreRead() {
        GymBriefForm typed = new GymBriefForm();
        typed.setGymTimes("3");
        typed.setGymMuscles(List.of("LATS", "CHEST", "PIZZA", "LATS"));
        typed.setGymMinutes("120");
        typed.setGymSplit("push_pull_legs");
        GymBrief brief = typed.read().brief();
        assertThat(brief.muscles()).containsExactly(app.myono.dto.CatalogExercise.Muscle.CHEST, app.myono.dto.CatalogExercise.Muscle.LATS);
        assertThat(brief.minutes()).isEqualTo(120);
        assertThat(brief.split()).isEqualTo(GymSplit.PUSH_PULL_LEGS);

        typed.setGymMuscles(null);
        typed.setGymMinutes("");
        typed.setGymSplit("");
        assertThat(typed.shape()).isEqualTo(app.myono.dto.PlanShape.NONE);
        assertThat(typed.read().brief().minutes()).isEqualTo(GymBrief.DEFAULT_MINUTES);
    }
}
