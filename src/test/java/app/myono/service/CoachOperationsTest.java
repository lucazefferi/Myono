package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.support.ResourceBundleMessageSource;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.GoalsForm;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.model.ChatConversation;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatRepository;

/**
 * The operational boundary: proposing is inert, confirmation is server-bound and exactly once.
 */
class CoachOperationsTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();

    private ChatRepository conversations;
    private UserService users;
    private GymBuilder gymBuilder;
    private AthleteLanguage language;
    private PlannedSessionService planned;
    private AthleteClock clock;
    private AthleteEventService events;
    private HistoryAndRecordsService history;
    private CoachOperations operations;
    private ChatConversation conversation;
    private WeekRearrangementService rearrangements;
    private app.myono.repository.PainReportRepository pains;
    private WorkoutFromPhoto photos;
    private MemoryService memory;

    private final TrainingPlanService trainingPlans = mock(TrainingPlanService.class);
    private final WeightLogService weights = mock(WeightLogService.class);
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final ManualActivityService manual = mock(ManualActivityService.class);
    private final PlanBookService book = mock(PlanBookService.class);
    private final SchedulePlanService schedulePlans = mock(SchedulePlanService.class);
    private CoachGestures gestures;

    @SuppressWarnings("unchecked")
    private app.myono.repository.ChatMessageRepository chatMessages;

    @BeforeEach
    void setUp() {
        conversations = mock(ChatRepository.class);
        events = mock(AthleteEventService.class);
        history = mock(HistoryAndRecordsService.class);
        users = mock(UserService.class);
        gymBuilder = mock(GymBuilder.class);
        language = mock(AthleteLanguage.class);
        planned = mock(PlannedSessionService.class);
        clock = mock(AthleteClock.class);
        rearrangements = mock(WeekRearrangementService.class);
        // Un dolore passato non rimette niente, finché una prova non dice altro (03/11: un record, che il finto darebbe null).
        when(rearrangements.restoreAfterPain(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any(), any()))
                .thenReturn(WeekRearrangementService.Restored.NOTHING);
        pains = mock(app.myono.repository.PainReportRepository.class);
        photos = mock(WorkoutFromPhoto.class);
        memory = mock(MemoryService.class);
        when(clock.today(any(java.util.UUID.class))).thenReturn(java.time.LocalDate.of(2026, 8, 26));
        ObjectProvider<GymBuilder> gymBuilders = mock(ObjectProvider.class);
        ObjectProvider<NutritionService> nutrition = mock(ObjectProvider.class);
        when(gymBuilders.getObject()).thenReturn(gymBuilder);
        when(nutrition.getObject()).thenReturn(mock(NutritionService.class));
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("messages");
        messageSource.setDefaultEncoding("UTF-8");

        conversation = new ChatConversation(conversationId, athlete, "change my plan");
        when(conversations.lockByIdAndUserId(conversationId, athlete))
                .thenReturn(java.util.Optional.of(conversation));
        when(conversations.findByIdAndUserId(conversationId, athlete))
                .thenReturn(java.util.Optional.of(conversation));

        chatMessages = org.mockito.Mockito.mock(app.myono.repository.ChatMessageRepository.class);
        CoachPendingActions pending = new CoachPendingActions(conversations, chatMessages);
        operations = new CoachOperations(
                conversations,
                pending,
                users,
                nutrition,
                mock(DietPlanStore.class),
                planned,
                trainingPlans,
                gymBuilders,
                app.myono.TestJson.mapper(),
                language,
                messageSource,
                clock,
                events,
                rearrangements, new CoachTopicPolicy(), history,
                memory, pains, photos, org.mockito.Mockito.mock(ObjectProvider.class),
                org.mockito.Mockito.mock(ObjectProvider.class), weights, results, gesturesFor(pending, messageSource));
    }

    /** Il secondo giro (04/11), con la stessa proposta in attesa e gli stessi servizi finti della pagina. */
    @SuppressWarnings("unchecked")
    private ObjectProvider<CoachGestures> gesturesFor(CoachPendingActions pending, ResourceBundleMessageSource source) {
        ObjectProvider<PlanBookService> books = mock(ObjectProvider.class);
        when(books.getObject()).thenReturn(book);
        ObjectProvider<SchedulePlanService> schedules = mock(ObjectProvider.class);
        when(schedules.getObject()).thenReturn(schedulePlans);
        ObjectProvider<PlanCalendar> calendars = mock(ObjectProvider.class);
        when(calendars.getIfAvailable()).thenReturn(calendar);
        gestures = new CoachGestures(pending, app.myono.TestJson.mapper(), language, source, clock, events,
                planned, trainingPlans, manual, books, schedules, calendars);
        ObjectProvider<CoachGestures> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(gestures);
        return provider;
    }

    private ToolContext context(String currentMessage) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, athlete,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, currentMessage));
    }

    @Test
    @DisplayName("a goals proposal writes nothing before a later exact confirmation")
    void goalsNeedALaterExactConfirmationAndApplyOnce() {
        when(users.getGoalsForm(athlete))
                .thenReturn(GoalsForm.of(List.of(), null, List.of()));
        when(users.validateGoals(eq(athlete), any(GoalsForm.class))).thenReturn(null);
        when(users.updateGoals(eq(athlete), any(GoalsForm.class), any())).thenReturn(null);

        Map<String, Object> proposed = operations.proposeGoalChanges(
                List.of("RUN_5K", "RUN_10K", "HALF_MARATHON", "BODYBUILDING", "WEIGHT_GAIN"),
                "78",
                List.of(new CoachOperations.DisciplineTarget(
                        "RUNNING", new BigDecimal("40"), 3, true)),
                context("Portami a tre corse e 40 km, obiettivo maratona."));

        assertThat(proposed.get("status")).isEqualTo("confirmation_required");
        assertThat(proposed.get("summary").toString())
                .contains("5k", "10k", "Mezza maratona", "Bodybuilding", "Prendere peso")
                .contains("peso obiettivo 78 kg", "Corsa 3 sedute, 40 km")
                .doesNotContain("RUN_5K", "RUNNING", "STRENGTH");
        assertThat(conversation.getPendingActionType()).isEqualTo("GOALS_UPDATE");
        verify(users, never()).updateGoals(any(), any(), any());

        Map<String, Object> conditional =
                operations.confirmPendingChange(context("Sì, ma solo se sto bene."));
        assertThat(conditional)
                .containsEntry("status", "not_applied")
                .containsEntry("reason", "explicit_confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo("GOALS_UPDATE");
        verify(users, never()).updateGoals(any(), any(), any());

        Map<String, Object> questioning = operations.confirmPendingChange(context("Sì?"));
        assertThat(questioning)
                .containsEntry("status", "not_applied")
                .containsEntry("reason", "explicit_confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo("GOALS_UPDATE");
        verify(users, never()).updateGoals(any(), any(), any());

        Map<String, Object> confirmed = operations.confirmPendingChange(context("Sì."));
        assertThat(confirmed)
                .containsEntry("status", "applied")
                .containsEntry("action", "goals_updated");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(users).updateGoals(eq(athlete), any(GoalsForm.class), any());

        Map<String, Object> repeated = operations.confirmPendingChange(context("Confermo"));
        assertThat(repeated)
                .containsEntry("status", "not_applied")
                .containsEntry("reason", "no_live_proposal");
        verify(users).updateGoals(eq(athlete), any(GoalsForm.class), any());
    }

    @Test
    @DisplayName("operation summaries follow the athlete language instead of Java enum names")
    void summaryIsEnglishWhenTheAthleteUsesEnglish() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ENGLISH);
        when(users.getGoalsForm(athlete))
                .thenReturn(GoalsForm.of(List.of(), null, List.of()));
        when(users.validateGoals(eq(athlete), any(GoalsForm.class))).thenReturn(null);

        Map<String, Object> proposed = operations.proposeGoalChanges(
                List.of("MARATHON"),
                null,
                List.of(new CoachOperations.DisciplineTarget(
                        "RUNNING", new BigDecimal("40"), 3, true)),
                context("Set marathon, three runs and 40 km."));

        assertThat(proposed.get("summary").toString())
                .contains("Update goals", "Marathon", "Running", "3 sessions", "40 km")
                .doesNotContain("Aggiornare", "MARATHON", "RUNNING");
    }

    /**
     * Quello che l'atleta ha detto in chat arriva al coach che progetta, con le sue parole (28/11): fino ad allora passava
     * solo il numero dei giorni, e «a casa» o «45 minuti» si perdevano per strada.
     */
    @Test
    @DisplayName("generated gym cards stay inert until confirmation, and the athlete's words reach the designer")
    void gymDraftIsNotStoredBeforeConfirmation() {
        List<GymCard> draft = List.of(new GymCard(
                "Gambe", "Una seduta per le gambe.",
                List.of(new ScannedExercise(
                        "Squat",
                        List.of(new ScannedSet("5", null, (short) 120)),
                        "Piedi larghi quanto le spalle, schiena neutra."))));
        when(gymBuilder.propose(eq(athlete), any(GymBrief.class))).thenReturn(GymDraft.of(draft));
        when(gymBuilder.createAll(eq(athlete), any()))
                .thenReturn(new GymBuilder.Created(List.of(UUID.randomUUID()), null));

        Map<String, Object> proposed = operations.proposeGymPlans(1, 45, "home_dumbbells", "  solo gambe, a casa ",
                context("Preparami una scheda gambe."));

        assertThat(proposed.get("status")).isEqualTo("confirmation_required");
        assertThat(proposed.get("summary").toString())
                .contains("Creare schede palestra", "Gambe", "1 serie");
        assertThat(conversation.getPendingActionType()).isEqualTo("GYM_PLAN_CREATE");
        verify(gymBuilder, never()).createAll(any(), any());
        org.mockito.ArgumentCaptor<GymBrief> brief = org.mockito.ArgumentCaptor.forClass(GymBrief.class);
        verify(gymBuilder).propose(eq(athlete), brief.capture());
        assertThat(brief.getValue().times()).isEqualTo(1);
        assertThat(brief.getValue().minutes()).isEqualTo(45);
        assertThat(brief.getValue().place()).isEqualTo(app.myono.model.GymPlace.HOME_DUMBBELLS);
        assertThat(brief.getValue().words()).isEqualTo("solo gambe, a casa");

        Map<String, Object> confirmed = operations.confirmPendingChange(context("Procedi"));

        assertThat(confirmed)
                .containsEntry("status", "applied")
                .containsEntry("action", "gym_plans_created");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<GymCard>> written = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(gymBuilder).createAll(eq(athlete), written.capture());
        assertThat(written.getValue()).as("le schede confermate sono quelle proposte").isEqualTo(draft);
    }

    @Test
    @DisplayName("a designer that does not answer leaves nothing to confirm")
    void aFailedGymDraftIsNotPending() {
        when(gymBuilder.propose(eq(athlete), any(GymBrief.class))).thenReturn(GymDraft.problem("ai.error"));

        Map<String, Object> proposed = operations.proposeGymPlans(2, null, null, null, context("Due schede."));

        assertThat(proposed).containsEntry("status", "not_created").containsEntry("reason", "ai.error");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /**
     * Il coach non scrive piu' settimane intere dal 09/10 (L7): lo strumento e la conferma sono andati. Una
     * richiesta «aggiungi la settimana» rimasta in sospeso da prima del rilascio (vive 24 ore) non si applica
     * con un «sì": si chiude e basta, perche' il server non sa piu' cosa voleva dire. V153 le ha chiuse tutte nel
     * database; la prova resta per ogni tipo che il codice non conosce piu'.
     */
    @Test
    @DisplayName("a week left pending from before 09/10 is closed by a yes, never applied")
    void aLeftoverWeekIsClosedNotApplied() {
        conversation.proposeAction("TRAINING_WEEK_CREATE", "{\"sessionIds\":[\"" + UUID.randomUUID() + "\"]}",
                "Aggiungere allenamenti", java.time.Instant.now());

        Map<String, Object> confirmed = operations.confirmPendingChange(context("Sì"));

        assertThat(confirmed).containsEntry("status", "not_applied").containsEntry("reason", "unknown_action");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(planned, never()).adopt(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("a live proposal is never silently replaced by another tool call")
    void liveProposalMustBeConfirmedOrCancelledFirst() {
        when(users.getGoalsForm(athlete))
                .thenReturn(GoalsForm.of(List.of(), null, List.of()));
        when(users.validateGoals(eq(athlete), any(GoalsForm.class))).thenReturn(null);

        Map<String, Object> first = operations.proposeGoalChanges(
                List.of("MARATHON"), null, null,
                context("Imposta la maratona come obiettivo."));
        String firstSummary = (String) first.get("summary");
        // Fra i due turni il server ha scritto la domanda della proposta: è lei l'ultima cosa detta, e aspetta il sì.
        app.myono.model.ChatMessage asked = new app.myono.model.ChatMessage(java.util.UUID.randomUUID(), conversationId,
                athlete, app.myono.model.ChatMessage.Role.ASSISTANT, "Riepilogo:\n\n" + firstSummary + "\n\nConfermi?");
        org.springframework.test.util.ReflectionTestUtils.setField(asked, "createdAt",
                conversation.getPendingActionCreatedAt().plusSeconds(1));
        when(chatMessages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversationId), eq(athlete), any()))
                .thenReturn(List.of(asked));

        Map<String, Object> second = operations.proposeGoalChanges(
                List.of("RUN_5K"), null, null,
                context("Anzi, imposta i 5 km."));

        assertThat(second)
                .containsEntry("status", "pending_proposal_exists")
                .containsEntry("summary", firstSummary);
        assertThat(conversation.getPendingActionPayload()).contains("MARATHON");
        assertThat(conversation.getPendingActionPayload()).doesNotContain("RUN_5K");
        verify(users, never()).updateGoals(any(), any(), any());
    }

    @Test
    @DisplayName("an omitted discipline field preserves the athlete's current value")
    void partialDisciplinePatchDoesNotClearOtherTargets() {
        when(users.getGoalsForm(athlete)).thenReturn(GoalsForm.of(
                List.of(),
                null,
                List.of(new AthleteDiscipline(
                        SportType.RUNNING, new BigDecimal("40"), 3))));
        when(users.validateGoals(eq(athlete), any(GoalsForm.class))).thenReturn(null);

        operations.proposeGoalChanges(
                null,
                null,
                List.of(new CoachOperations.DisciplineTarget(
                        "RUNNING", null, 4, true)),
                context("Porta la corsa a quattro sedute."));

        assertThat(conversation.getPendingActionPayload())
                .contains("\"weeklyKm\":40")
                .contains("\"weeklySessions\":4");
    }

    /**
     * La disciplina scritta nell'ingresso (28/11, V261) resta quando il coach cambia le sedute di un'altra: il «Sì» salva
     * l'elenco intero (DELETE e INSERT), e la proposta che la lasciava fuori la cancellava senza dirlo (la revisione del 28/11).
     */
    @Test
    @DisplayName("a discipline the athlete wrote stays when the coach changes another one")
    void theWrittenDisciplineSurvivesAProposal() {
        when(users.getGoalsForm(athlete)).thenReturn(GoalsForm.of(List.of(), null, List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3),
                new AthleteDiscipline(SportType.OTHER, null, null,
                        new AthleteDiscipline.Level(4, null, null, null, null), "Motocross"))));
        when(users.validateGoals(eq(athlete), any(GoalsForm.class))).thenReturn(null);

        operations.proposeGoalChanges(null, null,
                List.of(new CoachOperations.DisciplineTarget("RUNNING", null, 4, true)),
                context("Porta la corsa a quattro sedute."));

        assertThat(conversation.getPendingActionPayload())
                .contains("\"sport\":\"OTHER\"")
                .contains("\"sportName\":\"Motocross\"");
    }

    // ---- Modifiche alla singola seduta, di questa settimana o della prossima ----

    private static final java.time.LocalDate MON = java.time.LocalDate.of(2026, 8, 24);
    private static final java.time.LocalDate SUN = java.time.LocalDate.of(2026, 8, 30);
    private static final java.time.LocalDate NEXT_SUN = SUN.plusDays(7);
    private static final java.time.LocalDate TODAY = java.time.LocalDate.of(2026, 8, 26);

    private PlannedSessionView weekSession(java.util.UUID id, SportType sport, java.time.LocalDate day) {
        return new PlannedSessionView(id, sport, day, null,
                sport.isDistanceBased() ? new java.math.BigDecimal("8.0") : null, null, null, null,
                null, PlannedStatus.PLANNED, null, null);
    }

    @Test
    @DisplayName("cancelling this week's session writes nothing until a later confirmation, then skips it")
    void cancelSessionIsTwoTurnAndReversible() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN))
                .thenReturn(List.of(weekSession(gym, SportType.STRENGTH, TODAY)));

        Map<String, Object> proposed = operations.proposePlannedSessionChange(
                "CANCEL", gym.toString(), null, null, null,
                context("Oggi non riesco ad andare in palestra, annulla la seduta di pesi"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString()).contains("Palestra");
        assertThat(conversation.getPendingActionType()).isEqualTo("WEEK_SESSION_EDIT");
        verify(planned, never()).skip(any(), any());

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));
        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "session_cancelled");
        verify(planned).skip(athlete, gym);
        verify(planned, never()).remove(any(), any());
        verify(events).calledOffInChat(athlete, SportType.STRENGTH, TODAY);
    }

    /**
     * Due azioni chieste insieme, con un sì (09/11, Luca: «Deve poter eseguire doppie azioni assieme»): le due proposte dello
     * stesso giro vanno in un pacchetto, e il sì le applica tutte e due; il pacchetto si chiude.
     */
    @Test
    @DisplayName("due sedute tolte nello stesso giro: un pacchetto, e il sì le toglie tutte e due")
    void twoActionsTogetherWithOneYes() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(run, SportType.RUNNING, TODAY.plusDays(1))));

        operations.proposePlannedSessionChange("CANCEL", gym.toString(), null, null, null,
                context("Togli la palestra di oggi e la corsa di domani"));
        Map<String, Object> second = operations.proposePlannedSessionChange("CANCEL", run.toString(), null, null, null,
                context("Togli la palestra di oggi e la corsa di domani"));

        assertThat(second).containsEntry("status", "confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachPendingActions.TOGETHER);
        assertThat(conversation.getPendingActionSummary()).startsWith("1. ").contains("\n2. ");
        verify(planned, never()).skip(any(), any());

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "actions_together")
                .containsEntry("count", 2);
        verify(planned).skip(athlete, gym);
        verify(planned).skip(athlete, run);
        assertThat(conversation.getPendingActionType()).as("il pacchetto è chiuso").isNull();
    }

    /**
     * Il buongiorno che consiglia di annullare la forza di oggi e di domani (27/11): la stessa proposta della chat, in un
     * pacchetto, che il sì applica. Una seduta già fatta, o che non è di oggi o di domani, non entra.
     */
    @Test
    @DisplayName("dal messaggio della giornata: le sedute di oggi e domani da fare in un pacchetto, il resto fuori, e il sì le toglie")
    void theDayMessageProposesTheCancels() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        java.util.UUID tomorrow = java.util.UUID.randomUUID();
        java.util.UUID done = java.util.UUID.randomUUID();
        PlannedSessionView finished = new PlannedSessionView(done, SportType.RUNNING, TODAY, null, null, null, null, null,
                null, PlannedStatus.DONE, null, null);
        when(planned.plannedBetween(athlete, TODAY, TODAY.plusDays(1))).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(tomorrow, SportType.STRENGTH, TODAY.plusDays(1)),
                finished));
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(tomorrow, SportType.STRENGTH, TODAY.plusDays(1))));

        var proposed = operations.proposeCancelsFromTheDay(athlete, conversationId,
                List.of(gym, tomorrow, done, java.util.UUID.randomUUID()));

        assertThat(proposed).isPresent();
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachPendingActions.TOGETHER);
        assertThat(conversation.getPendingActionSummary()).startsWith("1. ").contains("\n2. ").doesNotContain("3. ");
        verify(planned, never()).skip(any(), any());

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("count", 2);
        verify(planned).skip(athlete, gym);
        verify(planned).skip(athlete, tomorrow);
        verify(planned, never()).skip(athlete, done);
        assertThat(operations.proposeCancelsFromTheDay(athlete, conversationId, List.of(done))).as("niente da proporre")
                .isEmpty();
    }

    /** Un «No» alla proposta di annullare tiene le sedute (27/11): l'evento con le sedute, che SessionVerdicts segna. */
    @Test
    @DisplayName("«No» a un annullamento pubblica le sedute tenute")
    void aNoKeepsTheSessions() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, TODAY, TODAY.plusDays(1))).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY)));
        org.springframework.context.ApplicationEventPublisher publisher =
                mock(org.springframework.context.ApplicationEventPublisher.class);
        operations.setEventPublisher(publisher);
        operations.proposeCancelsFromTheDay(athlete, conversationId, List.of(gym));

        operations.cancelPendingChange(context("No"));

        verify(publisher).publishEvent(new CoachOperations.CancelRefused(athlete, List.of(gym)));
        verify(planned, never()).skip(any(), any());
    }

    /** E se una delle due non si può più fare, non si applica niente, e la risposta dice quale. */
    @Test
    @DisplayName("una delle due non si può più fare: niente applicato, e la risposta la nomina")
    void oneThatCannotBeDoneStopsThemAll() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(run, SportType.RUNNING, TODAY.plusDays(1))));
        operations.proposePlannedSessionChange("CANCEL", gym.toString(), null, null, null, context("Togli tutte e due"));
        operations.proposePlannedSessionChange("CANCEL", run.toString(), null, null, null, context("Togli tutte e due"));
        // Fra la proposta e il sì la corsa è sparita (tolta da un'altra pagina).
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(weekSession(gym, SportType.STRENGTH, TODAY)));

        Map<String, Object> refused = operations.confirmPendingChange(context("Sì"));

        assertThat(refused.get("status")).isNotEqualTo("applied");
        assertThat(refused.get("step").toString()).as("quale delle due l'ha fermato").contains("2").isNotBlank();
    }

    @Test
    @DisplayName("a session that is not in this week or the next cannot be proposed for change")
    void refusesSessionOutsideCurrentWeek() {
        when(planned.plannedBetween(athlete, MON, NEXT_SUN))
                .thenReturn(List.of(weekSession(java.util.UUID.randomUUID(), SportType.RUNNING, TODAY)));

        Map<String, Object> proposed = operations.proposePlannedSessionChange(
                "CANCEL", java.util.UUID.randomUUID().toString(), null, null, null,
                context("annulla quella seduta"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "session_not_this_week_or_next");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("a move stays inside the session's own week and is applied only after confirmation")
    void moveStaysInsideTheWeekAndConfirms() {
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN))
                .thenReturn(List.of(weekSession(run, SportType.RUNNING, TODAY)));
        when(planned.moveTo(eq(athlete), eq(run), any())).thenReturn(null);

        // In un'altra settimana: rifiutato subito, e il coach sa cosa fare invece.
        Map<String, Object> otherWeek = operations.proposePlannedSessionChange(
                "MOVE", run.toString(), SUN.plusDays(1).toString(), null, null,
                context("spostala a lunedì prossimo"));
        assertThat(otherWeek).containsEntry("status", "rejected").containsEntry("reason", "day_in_another_week");
        assertThat(otherWeek.get("instead").toString()).contains("proposeWeekRearrangement");

        // Oltre la domenica della settimana dopo: fuori dalla finestra.
        Map<String, Object> tooFar = operations.proposePlannedSessionChange(
                "MOVE", run.toString(), NEXT_SUN.plusDays(1).toString(), null, null,
                context("spostala fra due settimane"));
        assertThat(tooFar).containsEntry("status", "rejected").containsEntry("reason", "day_not_this_week_or_next");
        assertThat(conversation.getPendingActionType()).isNull();

        // Dentro la settimana: proposta, poi conferma applica.
        Map<String, Object> proposed = operations.proposePlannedSessionChange(
                "MOVE", run.toString(), TODAY.plusDays(1).toString(), null, null,
                context("sposta la corsa a domani"));
        assertThat(proposed).containsEntry("status", "confirmation_required");

        operations.confirmPendingChange(context("Sì"));
        verify(planned).moveTo(athlete, run, TODAY.plusDays(1));
    }

    /**
     * <b>Di domenica sera la seduta di domani si sposta.</b> Riportato il 04/10 alle 20:06 da Luca, con
     * quattro schermate: le ripetute di lunedì da scambiare con il lento di mercoledì, e il coach che
     * risponde «la settimana del 5 ottobre è già chiusa». La finestra era da oggi a questa domenica, cioè
     * oggi; adesso arriva alla domenica della settimana dopo.
     */
    @Test
    @DisplayName("di domenica sera, la seduta di domani si propone e si sposta dopo il sì")
    void onSundayEveningTomorrowsSessionMoves() {
        when(clock.today(any(java.util.UUID.class))).thenReturn(SUN);
        java.util.UUID intervals = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN))
                .thenReturn(List.of(weekSession(intervals, SportType.RUNNING, SUN.plusDays(1))));
        when(planned.moveTo(eq(athlete), eq(intervals), any())).thenReturn(null);

        Map<String, Object> proposed = operations.proposePlannedSessionChange(
                "MOVE", intervals.toString(), SUN.plusDays(2).toString(), null, null,
                context("sposta le ripetute di domani a martedì"));
        assertThat(proposed).containsEntry("status", "confirmation_required");

        operations.confirmPendingChange(context("Sì"));
        verify(planned).moveTo(athlete, intervals, SUN.plusDays(2));
    }

    /**
     * Una mossa sopra un giorno che ha già una seduta non si propone da sola.
     *
     * <p>Riportato: <i>«Domani ho già palestra in programma, puoi rimescolare la mia settimana
     * spostando corsa a domani?»</i> - e le ripetute sono finite sopra la palestra. La mossa singola
     * rimanda alla riorganizzazione della settimana, con la seduta fissata su quel giorno.
     */
    @Test
    @DisplayName("spostare una seduta su un giorno che ne ha già una rimanda alla settimana intera")
    void aMoveOntoATakenDayIsSentToTheRearrangement() {
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(run, SportType.RUNNING, TODAY),
                weekSession(java.util.UUID.randomUUID(), SportType.STRENGTH, TODAY.plusDays(1))));

        Map<String, Object> proposed = operations.proposePlannedSessionChange(
                "MOVE", run.toString(), TODAY.plusDays(1).toString(), null, null,
                context("sposta la corsa a domani"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "day_already_has_a_session");
        assertThat(proposed.get("instead").toString()).contains("proposeWeekRearrangement");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /**
     * <b>Annulla quella del giorno, e sposta l'altra lì: un sì solo</b> (09/11, Luca in chat: «Sposta la palestra di oggi a
     * domani e annulla la corsa di domani»). La mossa era rifiutata per la corsa che l'atleta stava togliendo, e il modello
     * passava al riorganizzatore, che non annulla e toglieva la palestra. Con l'annullamento proposto nello stesso giro, prima,
     * il giorno è libero: un pacchetto, e al sì prima la corsa saltata, poi la palestra spostata.
     */
    @Test
    @DisplayName("annullata nello stesso giro la seduta di domani, la palestra ci si sposta: un pacchetto, nell'ordine")
    void aCancelInTheSameTurnFreesTheDay() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(run, SportType.RUNNING, TODAY.plusDays(1))));
        when(planned.moveTo(eq(athlete), eq(gym), any())).thenReturn(null);
        String asked = "Sposta la palestra di oggi a domani e annulla la corsa di domani";

        operations.proposePlannedSessionChange("CANCEL", run.toString(), null, null, null, context(asked));
        Map<String, Object> move = operations.proposePlannedSessionChange(
                "MOVE", gym.toString(), TODAY.plusDays(1).toString(), null, null, context(asked));

        assertThat(move).containsEntry("status", "confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachPendingActions.TOGETHER);

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(planned);
        order.verify(planned).skip(athlete, run);
        order.verify(planned).moveTo(athlete, gym, TODAY.plusDays(1));
    }

    /** E la mossa chiesta prima dell'annullamento è rifiutata, dicendo come farla: prima l'annullamento, poi lei. */
    @Test
    @DisplayName("la mossa prima dell'annullamento: rifiutata, con il modo di farla")
    void aMoveBeforeTheCancelSaysHow() {
        java.util.UUID gym = java.util.UUID.randomUUID();
        java.util.UUID run = java.util.UUID.randomUUID();
        when(planned.plannedBetween(athlete, MON, NEXT_SUN)).thenReturn(List.of(
                weekSession(gym, SportType.STRENGTH, TODAY), weekSession(run, SportType.RUNNING, TODAY.plusDays(1))));

        Map<String, Object> move = operations.proposePlannedSessionChange(
                "MOVE", gym.toString(), TODAY.plusDays(1).toString(), null, null,
                context("Sposta la palestra di oggi a domani e annulla la corsa di domani"));

        assertThat(move).containsEntry("reason", "day_already_has_a_session");
        assertThat(move.get("instead").toString()).contains("CANCEL first").contains("this MOVE again");
    }

    /**
     * Una data nominata parlando si propone, non si scrive.
     *
     * <p><b>Chiesto così:</b> <i>"se l'utente scrive in chat o da qualsiasi altra parte un evento
     * particolare pianificato, il coach deve proporsi di aggiungerlo al calendario o chiedergli se
     * vuole aggiungerlo lui"</i>.
     *
     * <p>Proporre e non scrivere, come tutto il resto qui dentro: una data che l'atleta non ha
     * confermato è una data che il modello ha dedotto, e una gara dedotta cambia la settimana di
     * qualcuno.
     */
    @Test
    @DisplayName("una gara nominata in chat si propone, e si scrive solo dopo il sì")
    void anEventMentionedInChatIsProposedNotWritten() {
        java.time.LocalDate raceDay = TODAY.plusDays(23);

        Map<String, Object> proposed = operations.proposeAthleteEvent(
                raceDay.toString(), "RACE", "Mezza di Verona", "voglio stare sotto l'ora e trenta",
                "RUNNING", context("fra tre settimane e mezza ho la mezza di Verona"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString())
                .as("il riassunto dice che cosa si sta per segnare, con le parole dell'atleta, e lo sport")
                .contains("Mezza di Verona")
                .contains("Gara").contains("Sport: Corsa.");
        assertThat(conversation.getPendingActionType()).isEqualTo("EVENT_CREATE");
        verify(events, never()).add(any(), any(), any(), any(), any(), any());

        when(events.add(any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(java.util.UUID.randomUUID()));
        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied")
                .containsEntry("action", "event_created");
        // Lo sport che il riassunto ha mostrato (M6, 01/11): fino ad allora la gara si scriveva senza, e valeva come una corsa.
        verify(events).add(athlete, raceDay, app.myono.model.EventKind.RACE, "Mezza di Verona",
                "voglio stare sotto l'ora e trenta", app.myono.model.SportType.RUNNING);
    }

    /**
     * Una gara senza sport non si propone (M6, 01/11): il coach chiede quale, invece di indovinarlo. Un intervento non ne
     * ha uno, e lo sport che il modello passasse non si salva.
     */
    @Test
    @DisplayName("una gara senza sport non si propone: il coach chiede quale; un intervento non ne porta uno")
    void aRaceNeedsItsSport() {
        Map<String, Object> proposed = operations.proposeAthleteEvent(
                TODAY.plusDays(10).toString(), "RACE", "Gara di domenica", null, null, context("domenica ho una gara"));
        assertThat(proposed).containsEntry("status", "rejected").containsEntry("reason", "sport_required");
        assertThat(conversation.getPendingActionType()).isNull();
        assertThat(operations.proposeAthleteEvent(TODAY.plusDays(10).toString(), "RACE", "Gara", null, "SCACCHI",
                context("domenica ho una gara di scacchi"))).as("uno sport che non c'è è come nessuno")
                .containsEntry("reason", "sport_required");

        Map<String, Object> surgery = operations.proposeAthleteEvent(TODAY.plusDays(12).toString(), "SURGERY",
                "Menisco", null, "RUNNING", context("il 12 mi opero al menisco"));
        assertThat(surgery).containsEntry("status", "confirmation_required");
        assertThat(surgery.get("summary").toString()).doesNotContain("Sport:");
        when(events.add(any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(java.util.UUID.randomUUID()));
        operations.confirmPendingChange(context("Sì"));
        verify(events).add(athlete, TODAY.plusDays(12), app.myono.model.EventKind.SURGERY, "Menisco", null, null);
    }

    /**
     * Il passato non si segna sul calendario.
     *
     * <p>Una data già trascorsa raccontata a voce è un ricordo, non un appuntamento. Segnarla
     * riempirebbe il calendario di cose da cui l'allenamento non dipende più — ed è la direzione
     * sbagliata proprio del difetto da cui nasce questa funzione, che era una gara passata letta
     * come ancora in arrivo.
     */
    @Test
    @DisplayName("una data già passata non si propone, e non lascia niente in sospeso")
    void aDayAlreadyGoneIsRefused() {
        Map<String, Object> proposed = operations.proposeAthleteEvent(
                TODAY.minusDays(1).toString(), "RACE", "Gara 5 km", null,
                "RUNNING", context("ieri ho fatto una gara da 5 km"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "day_not_in_the_future");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(events, never()).add(any(), any(), any(), any(), any(), any());
    }

    /** Senza un nome la riga direbbe "GARA" e basta, e fra un mese non si saprebbe quale. */
    @Test
    @DisplayName("senza il nome non c'è niente da segnare")
    void aNamelessEventIsRefused() {
        Map<String, Object> proposed = operations.proposeAthleteEvent(
                TODAY.plusDays(10).toString(), "RACE", "   ", null, "RUNNING", context("ho una gara"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "title_required");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /**
     * La nota di una data la scrive il modello, e va sul calendario e in ogni prompt come «la loro
     * nota» (scan S-127): il riassunto a cui l'atleta dice sì la mostra, così quello che si salva è
     * quello che ha visto.
     */
    @Test
    @DisplayName("il riassunto di una data mostra anche la nota che si salverà")
    void theSummaryShowsTheNote() {
        Map<String, Object> proposed = operations.proposeAthleteEvent(
                TODAY.plusDays(23).toString(), "RACE", "Mezza di Verona",
                "voglio stare sotto l'ora e trenta",
                "RUNNING", context("fra tre settimane ho la mezza di Verona, voglio stare sotto l'ora e trenta"));

        assertThat(proposed.get("summary").toString())
                .contains("Mezza di Verona")
                .contains("voglio stare sotto l'ora e trenta");
    }

    /** E una nota che il controllo non mostrerebbe non si propone nemmeno. */
    @Test
    @DisplayName("una data con un farmaco nella nota non si propone, e non resta niente in sospeso")
    void aNoteNamingAMedicineIsNotProposed() {
        Map<String, Object> proposed = operations.proposeAthleteEvent(
                TODAY.plusDays(4).toString(), "RACE", "Mezza di Verona",
                "Sera prima pasta in bianco, al mattino un Oki",
                "RUNNING", context("domenica ho la mezza di Verona"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", "not_allowed");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(events, never()).add(any(), any(), any(), any(), any(), any());
    }

    // ---------- gli infortuni (25/09: «Massimo 10 infortuni aperti … il modello deve chiedere quale») ----------

    /** Un infortunio raccontato in chat si propone, e si scrive solo al sì dell'atleta. */
    @Test
    @DisplayName("un infortunio raccontato in chat si propone, e si scrive solo alla conferma")
    void anInjuryIsProposedNotWritten() {
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(true);
        java.time.LocalDate since = TODAY.minusDays(2);

        Map<String, Object> proposed = operations.proposeInjury("Ginocchio destro", since.toString(),
                "fa male in discesa", null, context("da due giorni mi fa male il ginocchio destro in discesa"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString()).contains("Ginocchio destro");
        verify(history, never()).hurt(any(), any(), any(), any());

        when(history.hurt(any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(java.util.UUID.randomUUID()));
        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "injury_created");
        verify(history).hurt(athlete, "Ginocchio destro", since, "fa male in discesa", null, null);
    }

    /**
     * Con dieci aperti non si propone: lo strumento li elenca, e il coach chiede quale è guarito.
     * «Deve chiedere quale cancellare tramite chat» - segnato guarito e non cancellato, deciso lo
     * stesso giorno: resta nello storico.
     */
    @Test
    @DisplayName("con dieci aperti il coach riceve l'elenco e deve chiedere quale è guarito")
    void atTenTheCoachMustAsk() {
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(false);
        AthleteInjuryFixture open = new AthleteInjuryFixture(athlete, "Polpaccio sinistro");
        when(history.openInjuries(athlete)).thenReturn(List.of(open.injury()));

        Map<String, Object> refused = operations.proposeInjury("Ginocchio destro", TODAY.toString(),
                null, null, context("mi fa male il ginocchio"));

        assertThat(refused).containsEntry("status", "rejected")
                .containsEntry("reason", "too_many_open_injuries");
        assertThat(refused.get("openInjuries").toString()).contains("Polpaccio sinistro");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("nominato quello guarito, una conferma sola lo segna guarito e aggiunge il nuovo")
    void oneHealedOneAdded() {
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(false);
        AthleteInjuryFixture calf = new AthleteInjuryFixture(athlete, "Polpaccio sinistro");
        when(history.openInjuries(athlete)).thenReturn(List.of(calf.injury()));

        Map<String, Object> proposed = operations.proposeInjury("Ginocchio destro", TODAY.toString(),
                null, calf.injury().getId().toString(), context("il polpaccio è passato"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString()).contains("Polpaccio sinistro").contains("Ginocchio destro");

        when(history.healed(athlete, calf.injury().getId(), TODAY)).thenReturn(HistoryAndRecordsService.Healing.DONE);
        when(history.hurt(any(), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(java.util.UUID.randomUUID()));
        assertThat(operations.confirmPendingChange(context("sì")))
                .containsEntry("status", "applied").containsEntry("action", "injury_created");
        verify(history).healed(athlete, calf.injury().getId(), TODAY);
        verify(history).hurt(athlete, "Ginocchio destro", TODAY, null, null, null);
    }

    @Test
    @DisplayName("un id che non è un suo infortunio aperto non si propone")
    void aStrangersInjuryIsNotHealed() {
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(false);
        when(history.openInjuries(athlete)).thenReturn(List.of());

        Map<String, Object> refused = operations.proposeInjury("Ginocchio destro", TODAY.toString(),
                null, java.util.UUID.randomUUID().toString(), context("mi fa male il ginocchio"));

        assertThat(refused).containsEntry("status", "rejected").containsEntry("reason", "injury_not_open");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /** Un infortunio che comincia domani non è un infortunio. */
    @Test
    @DisplayName("un inizio nel futuro non si propone")
    void aFutureStartIsRefused() {
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(true);

        assertThat(operations.proposeInjury("Ginocchio", TODAY.plusDays(1).toString(), null, null,
                context("ginocchio"))).containsEntry("reason", "day_in_the_future");
    }

    /** Un infortunio aperto di un atleta, per le prove: l'entità vera, con un id suo. */
    private record AthleteInjuryFixture(app.myono.model.AthleteInjury injury) {
        AthleteInjuryFixture(java.util.UUID athlete, String name) {
            this(new app.myono.model.AthleteInjury(athlete, name, java.time.LocalDate.of(2026, 8, 1), null));
        }
    }

    // ---------- un dolore (05/10) ----------

    /** Il giorno di oggi per {@link #clock}: mercoledì 26/08/2026. */
    private static final LocalDate PAIN_DAY = LocalDate.of(2026, 8, 26);

    private static PainAdaptation.Planned easyRun(LocalDate day, String km) {
        return new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING, app.myono.model.SessionKind.EASY_RUN,
                day, new BigDecimal(km), null, null);
    }

    @Test
    @DisplayName("un dolore: la domanda è del server, con la zona e il lato; una zona che non esiste si rifiuta")
    void aPainIsAskedHowMuch() {
        Map<String, Object> refused = operations.reportPain("SPLEEN", null, null, null, context("mi fa male la milza"));
        assertThat(refused).containsEntry("status", "rejected").containsEntry("reason", "unknown_area_or_side");
        assertThat(conversation.getPendingActionType()).isNull();

        Map<String, Object> asked = operations.reportPain("calf", "right", false, null, context("mi fa male il polpaccio"));

        assertThat(asked).containsEntry("status", "confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_RATE);
        assertThat(asked.get("summary").toString())
                .startsWith("Polpaccio, lato destro: quanto fa male adesso, da 1 a 10?")
                .contains("medico o a un fisioterapista");
        assertThat(asked.get("note").toString()).as("la scala va sotto, e la domanda dell'atleta ha la sua risposta (16/10)")
                .contains("UNDER your reply").contains("answer EVERYTHING ELSE");
        verify(pains, never()).save(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    /**
     * Un dolore che ha già il numero di oggi non si richiede a ogni domanda (16/10). Luca, con la scala sotto la seconda
     * domanda della sera, un quarto d'ora dopo l'«1» al polpaccio: <i>«Non deve chiedere sempre di inserire valore a ogni
     * domanda»</i>. Detto peggiorato, sì.
     */
    @Test
    @DisplayName("un dolore con il numero di oggi non si richiede; detto cambiato, sì")
    void aPainRatedTodayIsNotAskedAgain() {
        when(clock.zoneOf(athlete)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 1, PAIN_DAY.minusDays(3),
                PAIN_DAY.atTime(19, 40).atZone(java.time.ZoneId.of("Europe/Rome")).toInstant())));

        Map<String, Object> again = operations.reportPain("CALF", "RIGHT", false, null,
                context("di mesopiede mi si strina il polpaccio"));

        assertThat(again).containsEntry("status", "already_rated_today").containsEntry("intensity", 1);
        assertThat(conversation.getPendingActionType()).as("nessuna scala").isNull();

        Map<String, Object> worse = operations.reportPain("CALF", "RIGHT", false, true,
                context("ora il polpaccio fa più male"));
        assertThat(worse).containsEntry("status", "confirmation_required");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_RATE);
    }

    @Test
    @DisplayName("una proposta del dolore salvata senza il lato è non valida, detta, non un NullPointerException preso")
    void aHalfStoredPainProposalIsInvalid() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio destro"));
        conversation.proposeAction(CoachOperations.PAIN_RATE, "{\"area\":\"CALF\"}", "Quanto fa male?",
                java.time.Instant.now());

        Map<String, Object> rated = operations.ratePain(athlete, conversationId, 4);

        assertThat(rated).containsEntry("status", "not_applied").containsEntry("reason", "invalid_stored_proposal");
    }

    @Test
    @DisplayName("4/10 e un lento sabato: la proposta sulla riga, senza la regola, e niente scritto prima del sì")
    void aModeratePainIsProposedWithItsReason() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio destro"));
        PainAdaptation.Planned friday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                app.myono.model.SessionKind.QUALITY, PAIN_DAY.plusDays(2), new BigDecimal("7"), null, null);
        PainAdaptation.Planned saturday = easyRun(PAIN_DAY.plusDays(3), "10");
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 4, PAIN_DAY))
                .thenReturn(new PainAdaptation.Week(PainAdaptation.rows(app.myono.model.BodyArea.CALF, 4, PAIN_DAY,
                        List.of(friday, saturday)), List.of(), List.of(), List.of(), List.of(), List.of()));

        Map<String, Object> rated = operations.ratePain(athlete, conversationId, 4);

        assertThat(rated).containsEntry("status", "rated");
        // Luca, 02/11: la regola («con un dolore da 3 a 5 su 10 ci si allena, con il 20% in meno») non si scrive più; resta
        // quello che si propone, e per le ripetute anche il ritmo.
        // E dal 12/11 in una frase, senza elenco né date (Luca: «Troppo elenco puntato, troppi numeri»).
        assertThat(rated.get("reply").toString()).startsWith("Per il dolore (polpaccio, lato destro) cambio così: ")
                .contains("Ripetute di venerdì a 5,5 km, a ritmo facile finché fa male; Fondo lento di sabato a 8 km.")
                .doesNotContain("Perché").doesNotContain("%").doesNotContain("\n- ").doesNotContain("/08")
                .doesNotContain("Riepilogo").endsWith("Confermi?");
        verify(pains).save(athlete, app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY);
        assertThat(conversation.getPendingActionType()).isEqualTo("WEEK_REARRANGE");
        verify(rearrangements, never()).apply(any(), any());
        // La riga del check-up (03/11): «Ho una proposta per 2 sedute», e solo per il dolore che l'ha fatta.
        CoachPendingActions.Pending proposal = CoachPendingActions.Pending.of(conversation);
        assertThat(operations.sessionsProposedFor(proposal, app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.RIGHT)).isEqualTo(2);
        assertThat(operations.sessionsProposedFor(proposal, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT)).as("un'altra zona").isZero();
    }

    /**
     * «Com'è adesso?» su un dolore aperto (16/11, Luca: «Infortuni deve chiedere con colori di aggiornare se è migliorato
     * peggiorato o passato»): la domanda la scrive Java, e i tre bottoni decidono senza il modello. Peggiorato e migliorato
     * chiedono il numero con la scala che c'è già (PAIN_RATE), che poi rifà la proposta; passato toglie il dolore come lo 0.
     */
    @Test
    @DisplayName("«com'è adesso?» su un dolore: peggiorato chiede il numero con la scala, passato lo toglie")
    void aPainCheckAsksTheNumberOrForgetsThePain() {
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.HAMSTRINGS, app.myono.model.BodyArea.Side.LEFT, 6, PAIN_DAY.minusDays(4),
                PAIN_DAY.minusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant())));

        String asked = operations.proposePainCheck(athlete, conversationId, app.myono.model.BodyArea.HAMSTRINGS,
                app.myono.model.BodyArea.Side.LEFT, null).orElseThrow();

        assertThat(asked).isEqualTo("Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_CHECK);

        Map<String, Object> worse = operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.WORSE);

        assertThat(worse).containsEntry("status", "rated");
        assertThat(worse.get("reply").toString()).startsWith("Mi dispiace.")
                .contains("Femorale, lato sinistro: quanto fa male adesso, da 1 a 10?");
        assertThat(conversation.getPendingActionType()).as("la scala, che rifà la proposta").isEqualTo(
                CoachOperations.PAIN_RATE);

        conversation.clearPendingAction();
        operations.proposePainCheck(athlete, conversationId, app.myono.model.BodyArea.HAMSTRINGS,
                app.myono.model.BodyArea.Side.LEFT, null);
        Map<String, Object> gone = operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.GONE);

        assertThat(gone).containsEntry("status", "rated");
        verify(pains).passed(athlete, app.myono.model.BodyArea.HAMSTRINGS, app.myono.model.BodyArea.Side.LEFT);
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /**
     * La strada (b) di Luca (16/11): l'atleta parla in chat di un dolore già aperto senza un numero, e il coach chiede la carta
     * con lo strumento. Una volta nel giro, e mai con il numero detto o già dato oggi.
     */
    @Test
    @DisplayName("lo strumento «com'è adesso?»: la carta senza un numero; mai con il numero detto o di oggi, una volta nel giro")
    void theCoachAsksHowItIsNow() {
        when(clock.zoneOf(athlete)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.HAMSTRINGS, app.myono.model.BodyArea.Side.LEFT, 6, PAIN_DAY.minusDays(5),
                PAIN_DAY.minusDays(3).atTime(19, 0).atZone(java.time.ZoneId.of("Europe/Rome")).toInstant())));

        Map<String, Object> number = operations.askHowItIsNow("HAMSTRINGS", "LEFT", null,
                context("il femorale oggi è a 4 su 10"));
        assertThat(number).containsEntry("status", "rejected").containsEntry("reason", "they_gave_a_number");
        assertThat(conversation.getPendingActionType()).isNull();

        Map<String, Object> asked = operations.askHowItIsNow("HAMSTRINGS", "LEFT", null,
                context("ieri ho corso piano, il femorale tirava un po'"));
        assertThat(asked).containsEntry("status", "asked");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_CHECK);
        assertThat(conversation.getPendingActionSummary()).isEqualTo(
                "Femorale, lato sinistro: com'è adesso rispetto all'ultima volta?");

        assertThat(operations.askHowItIsNow("HAMSTRINGS", "LEFT", null, context("e il femorale?")))
                .as("una volta nel giro").containsEntry("status", "not_asked");

        conversation.clearPendingAction();
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.HAMSTRINGS, app.myono.model.BodyArea.Side.LEFT, 6, PAIN_DAY.minusDays(5),
                PAIN_DAY.atTime(8, 0).atZone(java.time.ZoneId.of("Europe/Rome")).toInstant())));
        assertThat(operations.askHowItIsNow("HAMSTRINGS", "LEFT", null, context("il femorale tira")))
                .as("il numero è di stamattina").containsEntry("status", "already_rated_today");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("«com'è adesso?» su un infortunio: passato lo segna guarito da oggi; un dolore che non c'è non si chiede")
    void anInjuryCheckHealsIt() {
        AthleteInjuryFixture calf = new AthleteInjuryFixture(athlete, "Polpaccio sinistro");
        when(history.openInjuries(athlete)).thenReturn(List.of(calf.injury()));
        when(history.healed(athlete, calf.injury().getId(), TODAY)).thenReturn(HistoryAndRecordsService.Healing.DONE);

        assertThat(operations.proposePainCheck(athlete, conversationId, null, null, calf.injury().getId())).isPresent();
        Map<String, Object> gone = operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.GONE);

        assertThat(gone).containsEntry("status", "rated");
        assertThat(gone.get("reply").toString()).contains("«Polpaccio sinistro» guarito da oggi");
        verify(history).healed(athlete, calf.injury().getId(), TODAY);

        assertThat(operations.proposePainCheck(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, null)).as("nessun dolore aperto lì").isEmpty();
    }

    /**
     * La revisione del 16/11: la zona veniva solo dalla colonna, vuota per ogni infortunio scritto a mano, e Migliorato
     * rispondeva «Segnato» senza salvare niente; e senza il lato il numero apriva un dolore doppione. Ora la zona e il lato
     * del nome, e il numero va sulla scala di quel dolore (Luca: «Migliorato chiede sempre numero»).
     */
    @Test
    @DisplayName("«com'è adesso?» su un infortunio scritto a mano: migliorato chiede il numero sulla zona e sul lato del nome")
    void anInjuryNamedByHandAsksTheNumberOnItsZoneAndSide() throws Exception {
        AthleteInjuryFixture ankle = new AthleteInjuryFixture(athlete, "Distorsione caviglia sinistra");
        when(history.openInjuries(athlete)).thenReturn(List.of(ankle.injury()));

        operations.proposePainCheck(athlete, conversationId, null, null, ankle.injury().getId()).orElseThrow();
        CoachOperations.PainCheckPayload card = app.myono.TestJson.mapper().readValue(
                conversation.getPendingActionPayload(), CoachOperations.PainCheckPayload.class);
        assertThat(card.area()).isEqualTo("ANKLE_FOOT");
        assertThat(card.side()).isEqualTo("LEFT");

        Map<String, Object> better = operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.BETTER);

        assertThat(better.get("reply").toString()).startsWith("Bene che vada meglio.").contains("da 1 a 10");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_RATE);
        assertThat(conversation.getPendingActionPayload()).contains("\"ANKLE_FOOT\"").contains("\"LEFT\"");

        assertThat(operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.BETTER))
                .as("il secondo tocco: la carta non c'è più").containsEntry("status", "not_applied");
        assertThat(conversation.getPendingActionType()).as("la scala resta").isEqualTo(CoachOperations.PAIN_RATE);
    }

    @Test
    @DisplayName("un infortunio senza una zona sola: migliorato non dice «Segnato», dice che non ha salvato niente")
    void anInjuryWithoutAZoneSaysNothingWasSaved() {
        AthleteInjuryFixture stress = new AthleteInjuryFixture(athlete, "Frattura da stress");
        when(history.openInjuries(athlete)).thenReturn(List.of(stress.injury()));

        operations.proposePainCheck(athlete, conversationId, null, null, stress.injury().getId()).orElseThrow();
        Map<String, Object> worse = operations.answerPainCheck(athlete, conversationId, CoachOperations.PainCheck.WORSE);

        assertThat(worse.get("reply").toString()).contains("«Frattura da stress»").contains("non ho salvato niente")
                .doesNotContain("Segnato");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(pains, never()).save(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    @DisplayName("lo strumento: il lato sbagliato torna con gli aperti; un infortunio con il numero di oggi non si richiede")
    void theToolSaysWhatIsOpenAndKnowsTodaysNumber() {
        when(clock.zoneOf(athlete)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        AthleteInjuryFixture hamstring = new AthleteInjuryFixture(athlete, "Stiramento femorale sinistro");
        when(history.openInjuries(athlete)).thenReturn(List.of(hamstring.injury()));
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.HAMSTRINGS, app.myono.model.BodyArea.Side.LEFT, 4, PAIN_DAY.minusDays(5),
                PAIN_DAY.atTime(8, 0).atZone(java.time.ZoneId.of("Europe/Rome")).toInstant())));

        Map<String, Object> wrongSide = operations.askHowItIsNow("HAMSTRINGS", "RIGHT", null,
                context("il femorale destro tira"));
        assertThat(wrongSide).containsEntry("status", "rejected").containsEntry("reason", "nothing_open_named")
                .containsEntry("openPains", List.of("HAMSTRINGS LEFT"));

        assertThat(operations.askHowItIsNow(null, null, hamstring.injury().getId().toString(),
                context("lo stiramento come va")))
                .as("la carta di stamattina ha già il numero").containsEntry("status", "already_rated_today");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("«migliorato», «peggio», «passato» scritti valgono come i tre bottoni")
    void theThreeWordsAreTheThreeTaps() {
        assertThat(CoachOperations.typedCheck("È migliorato")).isEqualTo(CoachOperations.PainCheck.BETTER);
        assertThat(CoachOperations.typedCheck("va meglio")).isEqualTo(CoachOperations.PainCheck.BETTER);
        assertThat(CoachOperations.typedCheck("Peggio")).isEqualTo(CoachOperations.PainCheck.WORSE);
        assertThat(CoachOperations.typedCheck("passato")).isEqualTo(CoachOperations.PainCheck.GONE);
        assertThat(CoachOperations.typedCheck("è migliorato ma corro piano")).as("una frase è una domanda").isNull();
        assertThat(CoachOperations.typedCheck("sì")).isNull();
    }

    /**
     * La carta della chat (16/11, la vetrina): quello che i passi non dicono lo scrive Java quando la proposta nasce - le
     * sedute a ritmo facile e i giorni della palestra che resta e si alleggerisce all'apertura -, e la frase della palestra sta
     * nel primo paragrafo, quello che la carta prende in chat (ProposalCards.placed).
     */
    @Test
    @DisplayName("un dolore con le ripetute e una palestra: la proposta porta il ritmo facile e i giorni della palestra")
    void aPainProposalCarriesItsCard() throws Exception {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio destro"));
        PainAdaptation.Planned friday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                app.myono.model.SessionKind.QUALITY, PAIN_DAY.plusDays(2), new BigDecimal("7"), null, null);
        PainAdaptation.Planned saturday = easyRun(PAIN_DAY.plusDays(3), "10");
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 4, PAIN_DAY))
                .thenReturn(new PainAdaptation.Week(PainAdaptation.rows(app.myono.model.BodyArea.CALF, 4, PAIN_DAY,
                        List.of(friday, saturday)), List.of(PAIN_DAY.plusDays(1)), List.of(), List.of(), List.of(),
                        List.of()));

        operations.ratePain(athlete, conversationId, 4);

        CoachOperations.RearrangePayload payload = app.myono.TestJson.mapper().readValue(
                conversation.getPendingActionPayload(), CoachOperations.RearrangePayload.class);
        assertThat(payload.card()).isEqualTo(new CoachOperations.PainCard("pain", List.of(friday.id()),
                List.of(PAIN_DAY.plusDays(1).toString())));
        assertThat(conversation.getPendingActionSummary().split("\n\n", 2)[0])
                .as("la palestra nel paragrafo delle sedute che cambiano").contains("Fondo lento di sabato a 8 km.")
                .contains("resta com'è: quando apri l'allenamento");
    }

    /**
     * Una seduta già alleggerita non si riduce di nuovo (V146, 06/10): da 10 km a 8 per un dolore da 4, e il 4 di oggi
     * chiede ancora 8, quindi niente proposta e la seduta nominata. Fino al 06/10 il freno era il numero di prima nella
     * stessa fascia, e un dolore sceso a 2 e risalito riduceva di nuovo.
     */
    @Test
    @DisplayName("una seduta già alleggerita non si riduce di nuovo, e si dice; lo 0 cancella il dolore")
    void anEasedSessionIsNotCutTwiceAndZeroForgets() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa ancora male"));
        PainAdaptation.Planned eased = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                app.myono.model.SessionKind.EASY_RUN, PAIN_DAY.plusDays(3), new java.math.BigDecimal("8"), null, null,
                new java.math.BigDecimal("10"), null);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.CALF, 4, PAIN_DAY, List.of(eased), Map.of(),
                        List.of()));

        Map<String, Object> again = operations.ratePain(athlete, conversationId, 4);

        assertThat(again.get("reply").toString()).startsWith("Segnato: polpaccio, lato destro, 4/10.")
                .contains("Fondo lento di sabato: la seduta è già alleggerita e resta così.")
                .doesNotContain("Confermi?");
        assertThat(conversation.getPendingActionType()).isNull();

        operations.reportPain("CALF", "RIGHT", false, null, context("è passato"));
        Map<String, Object> gone = operations.ratePain(athlete, conversationId, 0);

        assertThat(gone.get("reply").toString()).contains("ho tolto il dolore (polpaccio, lato destro)");
        verify(pains).passed(athlete, app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT);
    }

    @Test
    @DisplayName("6/10: due strade nella proposta, e ognuna applica i suoi passi, tutti insieme")
    void aSeverePainOffersTwoWays() {
        operations.reportPain("CALF", null, false, null, context("mi fa male il polpaccio"));
        PainAdaptation.Planned tomorrow = easyRun(PAIN_DAY.plusDays(1), "9");
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 6, PAIN_DAY))
                .thenReturn(new PainAdaptation.Week(PainAdaptation.rows(app.myono.model.BodyArea.CALF, 6, PAIN_DAY, List.of(tomorrow)), List.of(), List.of(), List.of(), List.of(), List.of()));

        Map<String, Object> rated = operations.ratePain(athlete, conversationId, 6);

        assertThat(rated.get("reply").toString()).contains("Fondo lento di domani da togliere, o da fare a 4,5 km.")
                .doesNotContain("Perché").doesNotContain("sopra 5").endsWith("Le tolgo, le riduco, o lascio tutto com'è?");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_CHOICE);
        assertThat(operations.sessionsProposedFor(CoachPendingActions.Pending.of(conversation),
                app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.NONE)).as("le due strade, una seduta")
                .isEqualTo(1);

        app.myono.repository.PlannedSessionEaseRepository.ForPain calf =
                new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.CALF,
                        app.myono.model.BodyArea.Side.NONE);
        when(rearrangements.apply(eq(athlete), any(), eq(calf)))
                .thenReturn(new WeekRearrangementService.Applied(null, List.of()));
        Map<String, Object> applied = operations.choosePain(athlete, conversationId, false);

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "week_rearranged");
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<WeekRearrangementService.Step>> steps =
                org.mockito.ArgumentCaptor.forClass(List.class);
        // Con il dolore (V194, 03/11): le sedute accorciate ricordano per quale, e così il loro «annulla».
        verify(rearrangements).apply(eq(athlete), steps.capture(), eq(calf));
        assertThat(steps.getValue()).extracting(WeekRearrangementService.Step::op).containsExactly("SHORTEN");
        assertThat(conversation.getPendingActionType()).isNull();
        assertThat(conversation.getRearrangementUndo()).as("e si può tornare indietro").isNotNull()
                .contains("\"pain\":{\"area\":\"CALF\",\"side\":\"NONE\"}");
    }

    @Test
    @DisplayName("8/10 dice di farlo vedere; un numero sotto un'altra proposta non scrive niente")
    void aStrongPainSendsToADoctorAndAStrayNumberWritesNothing() {
        operations.reportPain("KNEE", "LEFT", false, null, context("mi fa male il ginocchio"));
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 8, PAIN_DAY))
                .thenReturn(new PainAdaptation.Week(List.of(), List.of(), List.of(), List.of(), List.of(), List.of()));
        Map<String, Object> strong = operations.ratePain(athlete, conversationId, 8);
        assertThat(strong.get("reply").toString()).contains("nessuna seduta in programma carica questa zona")
                .contains("fallo vedere a un medico o a un fisioterapista");

        conversation.proposeAction("EVENT_CREATE", "{}", "Segnare la mezza.", java.time.Instant.now());
        Map<String, Object> stray = operations.ratePain(athlete, conversationId, 5);

        assertThat(stray).containsEntry("reason", "no_live_proposal");
        assertThat(conversation.getPendingActionType()).isEqualTo("EVENT_CREATE");
        verify(pains, never()).save(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.LEFT, 5,
                PAIN_DAY);
    }

    /**
     * La scheda non si cambia dalla chat, e la risposta lo dice: «nessuna seduta carica la zona» con un giorno di
     * gambe in calendario sarebbe falso. Dal lotto 2 (06/10) dice dove si alleggerisce: nell'allenamento.
     */
    @Test
    @DisplayName("con una palestra che carica la zona, la risposta dice che la scheda resta e che i chili arrivano nell'allenamento")
    void theGymIsNamedNotSkippedInSilence() {
        operations.reportPain("QUADS", "RIGHT", false, null, context("mi fa male il quadricipite"));
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.QUADS, 5, PAIN_DAY))
                .thenReturn(new PainAdaptation.Week(List.of(), List.of(PAIN_DAY.plusDays(1)), List.of(), List.of(),
                        List.of(), List.of()));

        String reply = operations.ratePain(athlete, conversationId, 5).get("reply").toString();

        assertThat(reply).startsWith("Segnato: quadricipite, lato destro, 5/10.")
                .contains("La palestra di domani resta com'è: quando apri l'allenamento ti dico come alleggerire gli"
                        + " esercizi che caricano la zona.")
                .doesNotContain("nessuna seduta in programma carica questa zona");
    }

    /**
     * Luca, 06/10: <i>«semplicemente dire non ho dati a sufficienza [...] ma ti consiglio comunque di stare attento, o
     * di darmi informazioni migliori in modo tale che ti posso scrivere qualcosina in chat»</i>. Prima un Hyrox senza
     * durata, un corso e una gara si tacevano, e la risposta diceva che nessuna seduta caricava la zona.
     */
    @Test
    @DisplayName("una gara che carica la zona e quello di cui mancano i dati sono detti, con il consiglio di stare attento")
    void whatHasNoDataIsSaidNotDenied() {
        operations.reportPain("KNEE", null, false, null, context("mi fa male il ginocchio"));
        PainAdaptation.Planned bareHyrox = new PainAdaptation.Planned(UUID.randomUUID(), SportType.HYROX, null,
                PAIN_DAY.plusDays(1), null, null, null);
        PainAdaptation.Planned course = new PainAdaptation.Planned(UUID.randomUUID(), SportType.TRAINING, null,
                PAIN_DAY.plusDays(2), null, (short) 50, null);
        PainAdaptation.Race half = new PainAdaptation.Race(PAIN_DAY.plusDays(4), "Mezza di Bergamo", SportType.RUNNING);
        PainAdaptation.Race unnamed = new PainAdaptation.Race(PAIN_DAY.plusDays(5), "Gara del paese", null);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.KNEE, 4, PAIN_DAY, List.of(bareHyrox, course),
                        Map.of(), List.of(half, unnamed)));

        String reply = operations.ratePain(athlete, conversationId, 4).get("reply").toString();

        assertThat(reply).startsWith("Segnato: ginocchio, 4/10.")
                .contains("Mezza di Bergamo di domenica resta com'è: se a ridosso fa ancora male, ne parliamo qui. "
                        + "Hyrox di domani: la seduta carica anche questa zona e non ha una durata da accorciare; prendila"
                        + " con calma, o saltala se fa male. "
                        + "Altro allenamento di venerdì: non so cosa carica. "
                        + "Gara del paese di lunedì: non so di che disciplina è. "
                        + "Se mi scrivi qui cosa fai, ti dico come adattarti.")
                .doesNotContain("nessuna seduta in programma carica questa zona");
        assertThat(conversation.getPendingActionType()).as("niente da confermare: nessuna seduta si cambia").isNull();
    }

    /**
     * Luca, 03/11, su «Forza, giovedì 05/11: non so cosa carica»: <i>«Dovrebbe leggere la scheda e capire cosa tocca,
     * analizza»</i>. Quello che ancora non si sa collocare si dice per nome, così l'atleta sa a cosa rispondere: uno, due, e
     * oltre quattro quanti altri.
     */
    @Test
    @DisplayName("una scheda che non si sa nomina gli esercizi che non si sono saputi collocare")
    void theUnplacedExercisesAreNamed() {
        operations.reportPain("KNEE", null, false, null, context("mi fa male il ginocchio"));
        UUID metabolic = UUID.randomUUID();
        UUID legs = UUID.randomUUID();
        UUID circuit = UUID.randomUUID();
        PainAdaptation.Planned thursday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH, null,
                PAIN_DAY.plusDays(1), null, null, metabolic);
        PainAdaptation.Planned friday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH, null,
                PAIN_DAY.plusDays(2), null, null, legs);
        PainAdaptation.Planned saturday = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH, null,
                PAIN_DAY.plusDays(3), null, null, circuit);
        java.util.Map<UUID, Boolean> loads = new java.util.HashMap<>();
        loads.put(metabolic, null);
        loads.put(legs, null);
        loads.put(circuit, null);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.KNEE, 4, PAIN_DAY,
                        List.of(thursday, friday, saturday), loads,
                        Map.of(metabolic, List.of("Burpee", "Rematore con elastico"), legs, List.of("Pressa a modo mio"),
                                circuit, List.of("A", "B", "C", "D", "E", "F")),
                        List.of()));

        String reply = operations.ratePain(athlete, conversationId, 4).get("reply").toString();

        assertThat(reply).contains("Palestra di domani: non so cosa caricano Burpee e Rematore con elastico. ")
                .contains("Palestra di venerdì: non so cosa carica Pressa a modo mio. ")
                .contains("Palestra di sabato: non so cosa caricano A, B, C, D e altri 2. ")
                .as("la richiesta di scrivere, una volta sola").containsOnlyOnce("Se mi scrivi qui");
    }

    /** Luca, 06/10: una seduta che carica la zona ma è troppo corta per ridurla, «dirlo», e non fra quelle senza dati. */
    @Test
    @DisplayName("mezzo chilometro di corsa con il ginocchio a 4: la seduta è già corta, resta com'è, e se fa male si salta")
    void aSessionTooShortIsSaidNotHidden() {
        operations.reportPain("KNEE", null, false, null, context("mi fa male il ginocchio"));
        PainAdaptation.Planned shakeout = new PainAdaptation.Planned(UUID.randomUUID(), SportType.RUNNING,
                app.myono.model.SessionKind.EASY_RUN, PAIN_DAY.plusDays(1), new java.math.BigDecimal("0.5"), null, null);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.KNEE, 4, PAIN_DAY, List.of(shakeout),
                        Map.of(), List.of()));

        String reply = operations.ratePain(athlete, conversationId, 4).get("reply").toString();

        assertThat(reply).startsWith("Segnato: ginocchio, 4/10.")
                .contains("Fondo lento di domani: la seduta è già corta e resta così. Se fa male, valuta di saltarla.")
                .doesNotContain("Se mi scrivi qui").doesNotContain("nessuna seduta in programma carica questa zona");
        assertThat(conversation.getPendingActionType()).as("niente da confermare").isNull();
    }

    @Test
    @DisplayName("una proposta con le sue righe dice anche quello di cui mancano i dati, prima della domanda")
    void aProposalAlsoSaysWhatHasNoData() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio"));
        PainAdaptation.Planned saturday = easyRun(PAIN_DAY.plusDays(3), "10");
        PainAdaptation.Planned gymWithoutCard = new PainAdaptation.Planned(UUID.randomUUID(), SportType.STRENGTH, null,
                PAIN_DAY.plusDays(1), null, (short) 60, null);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.CALF, 4, PAIN_DAY,
                        List.of(saturday, gymWithoutCard), Map.of(), List.of()));

        String reply = operations.ratePain(athlete, conversationId, 4).get("reply").toString();

        assertThat(reply).contains("Fondo lento di sabato a 8 km.")
                .contains("Palestra di domani: non ha una scheda. Se mi scrivi qui cosa fai, ti dico come adattarti.");
        assertThat(conversation.getPendingActionSummary()).contains("Palestra di domani: non ha una scheda.");
        assertThat(conversation.getPendingActionType()).isEqualTo("WEEK_REARRANGE");
    }

    /**
     * «Come va?» dalla home, un dolore alla volta (15/10): il numero si segna e basta - niente in attesa, niente righe -
     * e un dolore che non c'è più non scrive niente.
     */
    @Test
    @DisplayName("il numero della home si segna senza domande in attesa; un dolore che non c'è più no; 0 lo toglie")
    void theHomeRecordsTheNumber() {
        when(pains.intensityOf(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(5));

        assertThat(operations.recordPainNumber(athlete, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 3)).isPresent();
        verify(pains).save(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 3, PAIN_DAY);
        assertThat(conversation.getPendingActionType()).isNull();

        assertThat(operations.recordPainNumber(athlete, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 0)).isPresent();
        verify(pains).passed(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT);
        // E le note su quel dolore si chiudono (07/11, Luca: «se nel checkup mattutino sui dolori segna è passato»).
        verify(memory).closeNotesAboutAPainGone(athlete, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT);

        assertThat(operations.recordPainNumber(athlete, app.myono.model.BodyArea.HIP,
                app.myono.model.BodyArea.Side.LEFT, 4)).as("nessun dolore all'anca").isEmpty();
        verify(pains, never()).save(eq(athlete), eq(app.myono.model.BodyArea.HIP), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    /**
     * La fine del giro (15/10, Luca: «solo alla fine aprire la chat e rispondere in merito al quadro generale»): una riga
     * con tutti i numeri, la frase di ognuno, e una proposta sola - quella del dolore più forte che ha sedute da
     * cambiare.
     */
    @Test
    @DisplayName("il quadro: tutti i numeri, la frase di ognuno, e una proposta sola per il dolore più forte")
    void theRoundAnswersTheWholePicture() {
        PainAdaptation.Week knee = PainAdaptation.week(app.myono.model.BodyArea.KNEE, 6, PAIN_DAY, List.of(), Map.of(),
                List.of());
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 6, PAIN_DAY)).thenReturn(knee);
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.HIP, 4, PAIN_DAY)).thenReturn(
                PainAdaptation.week(app.myono.model.BodyArea.HIP, 4, PAIN_DAY, List.of(), Map.of(), List.of()));

        CoachOperations.HomeTurn turn = operations.painRound(athlete, conversationId, List.of(
                new CoachOperations.PainNumber("CALF", "RIGHT", 1),
                new CoachOperations.PainNumber("KNEE", "RIGHT", 6),
                new CoachOperations.PainNumber("HIP", "LEFT", 4),
                new CoachOperations.PainNumber("SHOULDER", "LEFT", 0)));

        assertThat(turn.said()).isEqualTo("Polpaccio, lato destro: 1 su 10.\nGinocchio, lato destro: 6 su 10.\n"
                + "Anca, lato sinistro: 4 su 10.\nSpalla, lato sinistro: è passato.");
        assertThat(turn.answered()).startsWith("Il quadro dei dolori di oggi:")
                .contains("Segnato: polpaccio, lato destro, 1/10. Per ora ci si allena come previsto")
                .contains("nessuna seduta in programma carica questa zona")
                .contains("Bene: ho tolto il dolore (spalla, lato sinistro)");
        assertThat(conversation.getPendingActionType()).as("nessuna seduta da cambiare, nessuna proposta").isNull();

        // Il giro del 15/10: polpaccio 1 e ginocchio 2, una frase sola - non due volte «ci si allena come previsto».
        CoachOperations.HomeTurn mild = operations.painRound(athlete, conversationId, List.of(
                new CoachOperations.PainNumber("CALF", "RIGHT", 1), new CoachOperations.PainNumber("KNEE", "RIGHT", 2)));
        assertThat(mild.answered()).isEqualTo("Il quadro dei dolori di oggi:\n\nSegnati: polpaccio, lato destro, 1/10; "
                + "ginocchio, lato destro, 2/10. Per ora ci si allena come previsto: se uno sale, o la "
                + "mattina dopo è peggio, dimmelo.");
    }

    /**
     * Il quadro con sedute da cambiare (15/10): la proposta è una, quella del dolore più forte che ne ha; l'altro dolore
     * medio dice il suo numero, e la proposta aspetta il Sì in chat come ogni settimana riorganizzata.
     */
    @Test
    @DisplayName("il quadro con due dolori medi: una proposta sola, per il più forte, in attesa del Sì")
    void theRoundProposesForTheStrongest() {
        PainAdaptation.Planned saturday = easyRun(PAIN_DAY.plusDays(3), "10");
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.CALF, 4, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.CALF, 4, PAIN_DAY, List.of(saturday), Map.of(),
                        List.of()));
        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.KNEE, 3, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.KNEE, 3, PAIN_DAY, List.of(saturday), Map.of(),
                        List.of()));

        CoachOperations.HomeTurn turn = operations.painRound(athlete, conversationId, List.of(
                new CoachOperations.PainNumber("KNEE", "RIGHT", 3), new CoachOperations.PainNumber("CALF", "RIGHT", 4)));

        assertThat(turn.answered()).contains("Segnato: ginocchio, lato destro, 3/10.")
                .contains("Fondo lento di sabato a 8 km")
                .as("il polpaccio è detto dalla proposta, una volta").containsOnlyOnce("polpaccio");
        assertThat(conversation.getPendingActionType()).isEqualTo("WEEK_REARRANGE");
        assertThat(conversation.getPendingActionSummary()).as("la proposta del polpaccio, il più forte")
                .contains("olpaccio, lato destro").doesNotContain("inocchio");
    }

    /**
     * Il settimo giorno (lotto 3, 06/10): «Segnalo fra gli infortuni» propone l'infortunio con la zona, il lato e il
     * giorno del primo «mi fa male», e lo segna solo il Sì in chat (Luca: conferma in chat). Al Sì la riga del dolore
     * se ne va, e il consiglio in palestra lo porta l'infortunio (L1).
     */
    @Test
    @DisplayName("al settimo giorno: la proposta con zona, lato e giorno; il Sì la segna e il dolore se ne va")
    void theSeventhDayProposesTheInjury() {
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY.minusDays(8),
                java.time.Instant.now())));
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(true);
        when(history.hurt(eq(athlete), any(), any(), any(), any(), any()))
                .thenReturn(java.util.Optional.of(UUID.randomUUID()));

        String said = operations.proposeInjuryFromPain(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow();

        assertThat(said).contains("Aggiungere «Ginocchio, lato destro» ai tuoi infortuni, dal 18 agosto 2026.")
                .contains("Il consiglio in palestra resta finché non lo segni guarito.").endsWith("Confermi?");
        assertThat(conversation.getPendingActionType()).isEqualTo("INJURY_CREATE");

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        verify(history).hurt(athlete, "Ginocchio, lato destro", PAIN_DAY.minusDays(8), null,
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT);
        verify(pains).forget(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT);
    }

    @Test
    @DisplayName("con dieci infortuni aperti non si propone, e la frase dice cosa fare; un dolore passato non dice niente")
    void tenOpenInjuriesOrAPassedPain() {
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY.minusDays(8),
                java.time.Instant.now())));
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(false);

        assertThat(operations.proposeInjuryFromPain(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT)).hasValueSatisfying(said -> assertThat(said)
                        .startsWith("Hai già dieci infortuni aperti"));
        assertThat(conversation.getPendingActionType()).isNull();

        assertThat(operations.proposeInjuryFromPain(athlete, conversationId, app.myono.model.BodyArea.WRIST,
                app.myono.model.BodyArea.Side.LEFT)).as("nessun dolore al polso").isEmpty();
    }

    /**
     * Una proposta ancora aperta nella conversazione non si sostituisce (06/10): «Segnalo fra gli infortuni» dalla home
     * scriveva «Confermi?» sotto il suo riepilogo, e i bottoni - e il «sì» - confermavano l'altra.
     */
    @Test
    @DisplayName("«Segnalo fra gli infortuni» con un'altra proposta aperta: la ripete e chiede di chiuderla")
    void anOpenProposalStopsTheInjury() {
        conversation.proposeAction("WEEK_REARRANGE", "{}", "Sposto la corsa di sabato a domenica.",
                java.time.Instant.now());
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY.minusDays(8),
                java.time.Instant.now())));
        when(history.hasRoomForAnOpenInjury(athlete)).thenReturn(true);

        String said = operations.proposeInjuryFromPain(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow();

        assertThat(said).startsWith("Prima c'è da chiudere la proposta ancora aperta")
                .contains("Sposto la corsa di sabato a domenica.").doesNotContain("Confermi?");
        assertThat(conversation.getPendingActionType()).isEqualTo("WEEK_REARRANGE");
    }

    /**
     * «Come va?» con la domanda di un altro dolore aperta in chat (06/10; dal 15/10 è «Aggiungi un dolore» della pagina
     * a passare di qui, la home non usa più la chat per il numero): prima la domanda della home non
     * entrava, il numero passava lo stesso, e il 6 del ginocchio si segnava sulla spalla. Ora si ferma e lo dice; la
     * stessa domanda già aperta - lo stesso ginocchio - vale come fatta.
     */
    @Test
    @DisplayName("«Come va?» del ginocchio con la domanda della spalla aperta: si ferma; con quella del ginocchio, no")
    void anOpenQuestionOnAnotherPainStopsTheHome() {
        when(pains.intensityOf(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(5));
        operations.reportPain("SHOULDER", "LEFT", false, null, context("mi fa male la spalla"));

        CoachOperations.AskedAgain asked = operations.askNew(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow();
        assertThat(asked.blocked()).startsWith("Prima c'è da chiudere la proposta ancora aperta")
                .contains("Spalla, lato sinistro: quanto fa male adesso");
        assertThat(conversation.getPendingActionPayload()).contains("SHOULDER");

        conversation.clearPendingAction();
        operations.reportPain("KNEE", "RIGHT", false, null, context("mi fa male il ginocchio"));
        assertThat(operations.askNew(athlete, conversationId, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT)).get().extracting(CoachOperations.AskedAgain::blocked).isNull();
    }

    /**
     * «Aggiungi un dolore» dalla pagina (06/10): la domanda del numero si mette in attesa anche per un dolore che non c'è
     * ancora, e il numero passa da ratePain, che lo scrive.
     */
    @Test
    @DisplayName("un dolore nuovo dalla pagina: la domanda in attesa senza un dolore aperto, e il numero si scrive")
    void aNewPainIsAskedWithoutAnOpenOne() {
        when(pains.intensityOf(any(), any(), any())).thenReturn(java.util.Optional.empty());
        assertThat(operations.askNew(athlete, conversationId, app.myono.model.BodyArea.HIP,
                app.myono.model.BodyArea.Side.LEFT)).contains(new CoachOperations.AskedAgain("Anca, lato sinistro", null));
        assertThat(conversation.getPendingActionType()).isEqualTo("PAIN_RATE");

        when(rearrangements.forPain(athlete, app.myono.model.BodyArea.HIP, 2, PAIN_DAY))
                .thenReturn(PainAdaptation.week(app.myono.model.BodyArea.HIP, 2, PAIN_DAY, List.of(), Map.of(),
                        List.of()));
        assertThat(operations.ratePain(athlete, conversationId, 2)).containsEntry("status", "rated");
        verify(pains).save(athlete, app.myono.model.BodyArea.HIP, app.myono.model.BodyArea.Side.LEFT, 2, PAIN_DAY);
    }

    // ---------- un allenamento da una foto (10/10) ----------

    private ToolContext withAPhoto(String currentMessage) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, athlete,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, currentMessage,
                CoachTools.PHOTOS_KEY, 1));
    }

    /** I numeri di una corsa di ripetute come li legge il modello dallo screen. */
    private Map<String, Object> proposeTheRun(ToolContext context) {
        return operations.proposeWorkoutFromPhoto("RUNNING", null, "18:30", 7.47, 2292, 158, 176, 172, null, null,
                null, null,
                List.of(new WorkoutFromPhoto.Lap(1700, 600), new WorkoutFromPhoto.Lap(800, 220)), null, null, null, null,
                context);
    }

    private void theReadingSays(WorkoutFromPhoto.Where where, app.myono.model.Activity which) {
        when(photos.find(eq(athlete), any())).thenReturn(new WorkoutFromPhoto.Found(where, which));
        when(photos.find(eq(athlete), any(), any())).thenReturn(new WorkoutFromPhoto.Found(where, which));
        when(photos.describe(any(WorkoutFromPhoto.Read.class), any())).thenReturn("Corsa del 26/8: 7,47 km in 38:12");
        when(photos.describe(any(app.myono.model.Activity.class), any())).thenReturn("«Corsa» delle 21:29, 7,5 km");
        when(photos.origin(any(app.myono.model.Activity.class), any())).thenReturn("che avevi scritto a mano");
    }

    private static app.myono.model.Activity typedRun() {
        app.myono.model.Activity typed = new app.myono.model.Activity(UUID.randomUUID(), UUID.randomUUID(),
                java.time.Instant.parse("2026-08-26T19:29:00Z"), "RUNNING");
        typed.setSource(app.myono.model.Activity.SOURCE_MANUAL);
        return typed;
    }

    @Test
    @DisplayName("senza una foto nel messaggio i numeri non vengono da uno screen: rifiutati, niente in attesa")
    void noPhotoNoWorkout() {
        assertThat(proposeTheRun(context("ho fatto 7,5 km"))).containsEntry("reason", "no_photo_in_this_message");
        assertThat(conversation.getPendingActionType()).isNull();
        verify(photos, never()).find(any(), any());
        verify(photos, never()).find(any(), any(), any());
    }

    /** Una lettura senza niente oltre a distanza e durata: quello che resta quando il dispositivo ha già tutto. */
    private static WorkoutFromPhoto.Read nothingMore() {
        return new WorkoutFromPhoto.Read(app.myono.model.SportType.RUNNING, java.time.LocalDate.of(2026, 8, 26), null,
                2292, new java.math.BigDecimal("7.47"), null, null, null, null, null, null, null, List.of(), null, null);
    }

    @Test
    @DisplayName("un allenamento che un dispositivo ha già, con tutto quello che lo screen porta: vince lui, niente da proporre")
    void theDeviceWinsBeforeTheQuestion() {
        app.myono.model.Activity fromTheWatch = typedRun();
        fromTheWatch.setSource("WATCH");
        theReadingSays(WorkoutFromPhoto.Where.ALREADY_RECORDED, fromTheWatch);
        when(photos.missingFrom(eq(athlete), any(), any())).thenReturn(nothingMore());

        assertThat(proposeTheRun(withAPhoto("guarda"))).containsEntry("status", "already_recorded");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /**
     * Il difetto del 01/11 (Luca, con la corsa di HealthKit e gli screenshot dell'orologio: <i>«ho caricato screen ma non ha
     * voluto integrare i dati mancanti solo perché alcuni lo aveva già»</i>): al dispositivo mancano il battito e i giri, e la
     * foto li propone, con la domanda; al «sì» vanno su quell'allenamento, dove {@code WorkoutFromPhoto.attach} scrive solo
     * quello che manca.
     */
    @Test
    @DisplayName("al dispositivo manca il battito e i giri: la foto li propone, e al «sì» vanno su di lui")
    void whatTheDeviceLacksIsAdded() {
        app.myono.model.Activity fromHealth = typedRun();
        fromHealth.setSource("HEALTHKIT");
        theReadingSays(WorkoutFromPhoto.Where.ALREADY_RECORDED, fromHealth);
        WorkoutFromPhoto.Read missing = new WorkoutFromPhoto.Read(app.myono.model.SportType.RUNNING,
                java.time.LocalDate.of(2026, 8, 26), null, 2292, new java.math.BigDecimal("7.47"), 158, 176, null, null,
                null, null, null, List.of(new WorkoutFromPhoto.Lap(1700, 600), new WorkoutFromPhoto.Lap(800, 220)), null, null);
        when(photos.missingFrom(eq(athlete), any(), any())).thenReturn(missing);
        when(photos.describeTheExtras(eq(missing), any())).thenReturn("battito medio 158, massimo 176, 2 giri");

        Map<String, Object> proposed = proposeTheRun(withAPhoto("guarda"));
        assertThat(proposed.get("summary").toString()).contains("viene da Salute", "i suoi numeri restano",
                "battito medio 158, massimo 176, 2 giri");
        assertThat(conversation.getPendingActionType()).isEqualTo("WORKOUT_PHOTO");
        verify(photos, never()).attach(any(), any(), any());

        when(photos.attach(eq(athlete), eq(fromHealth.getId()), any())).thenReturn(true);
        assertThat(operations.confirmPendingChange(context("sì"))).containsEntry("action", "workout_attached");
        verify(photos).attach(eq(athlete), eq(fromHealth.getId()), any(WorkoutFromPhoto.Read.class));
    }

    @Test
    @DisplayName("nessuno quel giorno: la proposta con i numeri letti, e al «sì» un allenamento nuovo")
    void aNewWorkoutAfterYes() {
        theReadingSays(WorkoutFromPhoto.Where.NEW, null);

        Map<String, Object> proposed = proposeTheRun(withAPhoto("guarda"));
        assertThat(proposed.get("summary").toString()).contains("7,47 km in 38:12", "allenamento nuovo");
        assertThat(conversation.getPendingActionType()).isEqualTo("WORKOUT_PHOTO");
        verify(photos, never()).create(any(), any(), any());

        assertThat(operations.confirmPendingChange(context("sì"))).containsEntry("action", "workout_saved");
        verify(photos).create(eq(athlete), any(WorkoutFromPhoto.Read.class), any());
    }

    @Test
    @DisplayName("un dispositivo arrivato fra la domanda e il «sì»: vince lui anche lì, e la foto non si scrive")
    void theDeviceWinsAfterTheQuestionToo() {
        theReadingSays(WorkoutFromPhoto.Where.NEW, null);
        proposeTheRun(withAPhoto("guarda"));
        theReadingSays(WorkoutFromPhoto.Where.ALREADY_RECORDED, typedRun());

        assertThat(operations.confirmPendingChange(context("sì"))).containsEntry("reason", "already_recorded");
        verify(photos, never()).create(any(), any(), any());
    }

    @Test
    @DisplayName("uno scritto a mano che torna: al «sì» i numeri vanno su quello, con le cifre lette intatte")
    void onTheOneWrittenByHand() {
        app.myono.model.Activity typed = typedRun();
        theReadingSays(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN, typed);
        when(photos.attach(eq(athlete), eq(typed.getId()), any())).thenReturn(true);

        assertThat(proposeTheRun(withAPhoto("guarda")).get("summary").toString()).contains("scritto a mano");
        assertThat(operations.confirmPendingChange(context("sì"))).containsEntry("action", "workout_attached");

        org.mockito.ArgumentCaptor<WorkoutFromPhoto.Read> read = org.mockito.ArgumentCaptor.forClass(WorkoutFromPhoto.Read.class);
        verify(photos).attach(eq(athlete), eq(typed.getId()), read.capture());
        assertThat(read.getValue().km()).isEqualByComparingTo("7.47");
        assertThat(read.getValue().start()).isEqualTo(java.time.LocalTime.of(18, 30));
        assertThat(read.getValue().laps()).containsExactly(new WorkoutFromPhoto.Lap(1700, 600),
                new WorkoutFromPhoto.Lap(800, 220));
    }

    /** Luca: «se ha un dubbio deve chiedere se associarlo a un allenamento già presente o crearne uno nuovo». */
    @Test
    @DisplayName("un dubbio: due strade e il «No», e ognuna fa quello che dice")
    void aDoubtHasTwoWays() {
        app.myono.model.Activity typed = typedRun();
        theReadingSays(WorkoutFromPhoto.Where.IN_DOUBT, typed);
        when(photos.attach(eq(athlete), eq(typed.getId()), any())).thenReturn(true);

        proposeTheRun(withAPhoto("guarda"));
        assertThat(conversation.getPendingActionType()).isEqualTo("WORKOUT_PHOTO_CHOICE");
        assertThat(conversation.getPendingActionSummary()).contains("Li aggiungo a quello, o è un altro allenamento?");
        assertThat(operations.confirmPendingChange(context("sì")))
                .as("un «sì» non sceglie fra due strade").containsEntry("reason", "unknown_action");

        proposeTheRun(withAPhoto("guarda"));
        assertThat(operations.chooseWorkout(athlete, conversationId, true)).containsEntry("action", "workout_attached");
        verify(photos).attach(eq(athlete), eq(typed.getId()), any());

        theReadingSays(WorkoutFromPhoto.Where.IN_DOUBT, typed);
        proposeTheRun(withAPhoto("guarda"));
        when(photos.find(eq(athlete), any())).thenReturn(new WorkoutFromPhoto.Found(WorkoutFromPhoto.Where.IN_DOUBT, typed));
        assertThat(operations.chooseWorkout(athlete, conversationId, false)).containsEntry("action", "workout_saved");
        verify(photos).create(eq(athlete), any(WorkoutFromPhoto.Read.class), any());
        assertThat(CoachOperations.typedWorkoutWay("Aggiungili a quello")).isTrue();
        assertThat(CoachOperations.typedWorkoutWay("è un altro allenamento")).isFalse();
        assertThat(CoachOperations.typedWorkoutWay("sì")).isNull();
    }

    @Test
    @DisplayName("dal «+» di un allenamento la lettura cerca quello, e senza il «+» nessuno")
    void theChosenWorkoutGoesToTheReading() {
        app.myono.model.Activity typed = typedRun();
        theReadingSays(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN, typed);
        UUID chosen = UUID.randomUUID();
        Map<String, Object> keys = new java.util.HashMap<>(withAPhoto("").getContext());
        keys.put(CoachTools.ONTO_KEY, chosen);

        proposeTheRun(new ToolContext(keys));
        verify(photos).find(eq(athlete), any(), eq(chosen));

        proposeTheRun(withAPhoto("guarda"));
        verify(photos).find(eq(athlete), any(), org.mockito.ArgumentMatchers.isNull());
    }

    // ---------- chiudere una nota (23/10: «parlo di spalla e mi chiede di annullare la nota … del ginocchio») ----------

    private final UUID kneeNote = UUID.randomUUID();
    private final UUID shoulderNote = UUID.randomUUID();

    private void twoOpenNotes() {
        java.time.Instant written = java.time.Instant.parse("2026-07-01T10:00:00Z");
        when(memory.listOpen(athlete)).thenReturn(List.of(
                new app.myono.dto.MemoryEntry(kneeNote, "Ho operato il crociato anteriore del ginocchio destro nel"
                        + " 2009, lesionato menisco mediale nel 2022", app.myono.model.MemorySource.SELF_REPORT,
                        written, written, null),
                new app.myono.dto.MemoryEntry(shoulderNote, "Dolore alla spalla destra nelle spinte",
                        app.myono.model.MemorySource.SELF_REPORT, written, written, null)));
    }

    /** Il caso della cattura: la proposta non parte, e non resta niente a cui dire sì. */
    @Test
    @DisplayName("parlando della spalla non si propone di chiudere la nota sul ginocchio")
    void theShoulderDoesNotCloseTheKneeNote() {
        twoOpenNotes();

        Map<String, Object> proposed = operations.proposeNoteClosed(kneeNote.toString(), "sta guarendo",
                context("La spalla dx sta gradualmente guarendo, ho ricominciato a fare le spinte con manubri su"
                        + " panca inclinata con carico ridotto"));

        assertThat(proposed).containsEntry("status", "rejected")
                .containsEntry("reason", NoteCloseEvidence.ANOTHER_AREA);
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("e la nota sulla spalla si propone quando è passata, non mentre migliora")
    void theShoulderNoteClosesWhenItHasPassed() {
        twoOpenNotes();

        assertThat(operations.proposeNoteClosed(shoulderNote.toString(), null,
                context("la spalla sta gradualmente guarendo")))
                .containsEntry("reason", NoteCloseEvidence.STILL_HEALING);
        assertThat(conversation.getPendingActionType()).isNull();

        Map<String, Object> proposed = operations.proposeNoteClosed(shoulderNote.toString(), "è guarita",
                context("la spalla è guarita, non mi fa più male"));
        assertThat(proposed.get("summary").toString()).contains("Dolore alla spalla destra");
        assertThat(conversation.getPendingActionType()).isEqualTo("NOTE_CLOSE");
    }

    /**
     * Il carico proposto dal coach (31/10): la scheda, l'esercizio e il carico li controlla il server; al «sì» cambia, e
     * prima non cambia niente. Più del 15% in una volta, un esercizio che non c'è, o lo stesso carico: rifiutati.
     */
    @Test
    @DisplayName("una proposta di carico: rifiutata fuori misura, applicata solo al sì")
    void aLoadChangeIsProposedThenApplied() {
        UUID planId = UUID.randomUUID();
        UUID benchId = UUID.randomUUID();
        when(trainingPlans.find(athlete, planId)).thenReturn(java.util.Optional.of(new app.myono.dto.TrainingPlanView(
                planId, "Forza A", null, List.of(new app.myono.dto.PlanExerciseView(benchId, "Panca piana", null,
                        List.of(new app.myono.dto.PlanSetView(UUID.randomUUID(), (short) 1, "5", new BigDecimal("80"),
                                (short) 120)), null)), 1)));

        assertThat(operations.proposeLoadChange(planId.toString(), "Panca piana", "95", context("Alziamo la panca?")))
                .containsEntry("reason", "load_change_out_of_range");
        assertThat(operations.proposeLoadChange(planId.toString(), "Squat", "85", context("Alziamo la panca?")))
                .containsEntry("reason", "unknown_exercise");
        assertThat(operations.proposeLoadChange(planId.toString(), "Panca piana", "80", context("Alziamo la panca?")))
                .containsEntry("reason", "load_change_out_of_range");

        Map<String, Object> proposed = operations.proposeLoadChange(planId.toString(), "panca piana", "82,5",
                context("Alziamo la panca?"));
        assertThat(proposed).containsEntry("status", "confirmation_required")
                .containsEntry("summary", "Portare Panca piana della scheda «Forza A» da 80 a 82,5 kg, ogni serie in proporzione.");
        org.mockito.Mockito.verify(trainingPlans, org.mockito.Mockito.never()).scaleLoad(any(), any(), any(), any(), any());

        when(trainingPlans.scaleLoad(athlete, planId, benchId, new BigDecimal("80"), new BigDecimal("82.5")))
                .thenReturn(true);
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied")
                .containsEntry("action", "load_changed");
    }

    // ---------- il coach fa quello che l'atleta fa nell'app (04/11, DA-FARE §54) ----------

    /** Quello che Luca ha scritto il 31/10, dopo «È passato solo il ginocchio, la spalla ancora fa lievemente male». */
    private static final String KNEE_HEALED = "Segna te il ginocchio guarito";

    private final UUID bothNote = UUID.randomUUID();

    private void aNoteWithShoulderAndKnee() {
        java.time.Instant written = java.time.Instant.parse("2026-07-01T10:00:00Z");
        when(memory.listOpen(athlete)).thenReturn(List.of(new app.myono.dto.MemoryEntry(bothNote,
                "Fastidio alla spalla destra e al ginocchio destro", app.myono.model.MemorySource.SELF_REPORT,
                written, written, null)));
    }

    /**
     * Il caso di Luca, intero: la nota con spalla e ginocchio non si chiude per il ginocchio (era il difetto a), si propone
     * riscritta con la sola spalla, e al sì la riscrive il servizio della pagina - dopo il commit della conferma, perché
     * paga un embedding.
     */
    @Test
    @DisplayName("«segna il ginocchio guarito» su spalla e ginocchio: non si chiude, si riscrive con la spalla, al sì")
    void theKneeHealedRewritesTheNote() {
        aNoteWithShoulderAndKnee();

        assertThat(operations.proposeNoteClosed(bothNote.toString(), "ginocchio guarito", context(KNEE_HEALED)))
                .containsEntry("status", "rejected").containsEntry("reason", NoteCloseEvidence.PARTLY);
        assertThat(conversation.getPendingActionType()).isNull();

        Map<String, Object> proposed = operations.proposeNoteRewrite(bothNote.toString(),
                "Fastidio alla spalla destra", "il ginocchio guarito", context(KNEE_HEALED));
        assertThat(proposed).containsEntry("status", "confirmation_required");
        // Davide, 28/11, su una nota lunga riportata due volte quasi uguale: il riepilogo dice cosa si toglie e la nota nuova,
        // non anche la vecchia per intero.
        assertThat(proposed.get("summary").toString()).isEqualTo("Aggiornare la nota così:"
                + " «Fastidio alla spalla destra». Hai detto: «il ginocchio guarito».");
        verify(memory, never()).editNote(any(), any(), any());

        Map<String, Object> confirmed = operations.confirmPendingChange(context("Sì"));
        assertThat(confirmed).containsEntry("status", CoachOperations.AFTER_THE_YES);
        verify(memory, never()).editNote(any(), any(), any());
        assertThat(operations.writeAfterTheYes(athlete, confirmed)).containsEntry("status", "applied")
                .containsEntry("action", "note_rewritten");
        verify(memory).editNote(athlete, bothNote, "Fastidio alla spalla destra");
    }

    @Test
    @DisplayName("una nota riscritta non aggiunge zone, cita le parole dell'atleta, e non si riscrive se è cambiata")
    void aRewriteKeepsToTheNote() {
        aNoteWithShoulderAndKnee();

        assertThat(operations.proposeNoteRewrite(bothNote.toString(), "Fastidio alla spalla e al polso destro",
                "il ginocchio guarito", context(KNEE_HEALED))).containsEntry("reason", "adds_another_body_area");
        assertThat(operations.proposeNoteRewrite(bothNote.toString(), "Fastidio alla spalla destra",
                "il ginocchio è guarito del tutto", context(KNEE_HEALED)))
                .as("parole che l'atleta non ha scritto").containsEntry("reason", "their_words_required");
        assertThat(conversation.getPendingActionType()).isNull();

        operations.proposeNoteRewrite(bothNote.toString(), "Fastidio alla spalla destra", "ginocchio guarito",
                context(KNEE_HEALED));
        // Corretta dalla pagina fra la proposta e il sì: non si riscrive sopra.
        java.time.Instant written = java.time.Instant.parse("2026-07-01T10:00:00Z");
        when(memory.listOpen(athlete)).thenReturn(List.of(new app.myono.dto.MemoryEntry(bothNote,
                "Fastidio alla spalla destra, e il ginocchio a posto", app.myono.model.MemorySource.SELF_REPORT,
                written, written, null)));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "note_changed");
        verify(memory, never()).editNote(any(), any(), any());
    }

    /** «Ginocchio destro», aperto dal 1° agosto e scritto per nome: l'unico infortunio aperto dell'atleta. */
    private app.myono.model.AthleteInjury openKneeInjury() {
        app.myono.model.AthleteInjury knee = new app.myono.model.AthleteInjury(athlete, "Ginocchio destro",
                LocalDate.of(2026, 8, 1), null);
        when(history.openInjuries(athlete)).thenReturn(List.of(knee));
        return knee;
    }

    /**
     * La risposta che ha aperto §54 era «Non posso segnare come guarita la voce del ginocchio da qui; chiudila nella
     * sezione Infortuni». Ora si propone, con le parole dell'atleta nel riepilogo, e al sì la scrive il servizio della
     * spunta della pagina.
     */
    @Test
    @DisplayName("l'infortunio al ginocchio si propone guarito dalle parole dell'atleta, e il sì lo segna")
    void theKneeInjuryIsMarkedHealed() {
        app.myono.model.AthleteInjury knee = openKneeInjury();
        when(history.healed(athlete, knee.getId(), LocalDate.of(2026, 8, 26)))
                .thenReturn(HistoryAndRecordsService.Healing.DONE);

        Map<String, Object> proposed = operations.proposeInjuryHealed(knee.getId().toString(), null, "il ginocchio guarito",
                context(KNEE_HEALED));
        assertThat(proposed.get("summary")).isEqualTo("Segnare «Ginocchio destro» come guarito dal 26 agosto 2026."
                + " Hai detto: «il ginocchio guarito».");
        verify(history, never()).healed(any(), any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied")
                .containsEntry("action", "injury_healed");
        verify(history).healed(athlete, knee.getId(), LocalDate.of(2026, 8, 26));
    }

    @Test
    @DisplayName("«va meglio», un'altra zona, nessuna parola o un id sbagliato: l'infortunio resta aperto")
    void theInjuryIsNotHealedByTheCoach() {
        app.myono.model.AthleteInjury knee = openKneeInjury();

        assertThat(operations.proposeInjuryHealed(knee.getId().toString(), null, "il ginocchio va meglio",
                context("il ginocchio va meglio"))).containsEntry("reason", NoteCloseEvidence.STILL_HEALING);
        assertThat(operations.proposeInjuryHealed(knee.getId().toString(), null, "la spalla è guarita",
                context("la spalla è guarita"))).containsEntry("reason", NoteCloseEvidence.ANOTHER_AREA);
        assertThat(operations.proposeInjuryHealed(knee.getId().toString(), null, "segnalo",
                context("segnalo per il ginocchio"))).containsEntry("reason", NoteCloseEvidence.NOT_SAID);
        assertThat(operations.proposeInjuryHealed(knee.getId().toString(), "2026-09-01", "il ginocchio guarito",
                context(KNEE_HEALED))).containsEntry("reason", "day_not_today_or_earlier");
        Map<String, Object> unknown = operations.proposeInjuryHealed(UUID.randomUUID().toString(), null,
                "il ginocchio guarito", context(KNEE_HEALED));
        assertThat(unknown).containsEntry("reason", "injury_not_open");
        assertThat(unknown.get("openInjuries").toString()).contains(knee.getId().toString(), "Ginocchio destro");
        assertThat(conversation.getPendingActionType()).isNull();
    }

    /** La X di «Dolori e infortuni» detta in chat: il dolore se ne va, e le sedute alleggerite per lui tornano. */
    @Test
    @DisplayName("un dolore passato si propone tolto, e il sì lo toglie come la X, rimettendo le sedute")
    void aPainThatPassedIsForgotten() {
        when(pains.openFor(athlete)).thenReturn(List.of(new app.myono.repository.PainReportRepository.PainReport(
                app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY.minusDays(3),
                java.time.Instant.now())));
        when(pains.intensityOf(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(4));

        assertThat(operations.proposePainGone("KNEE", null, "il ginocchio va meglio",
                context("il ginocchio va meglio"))).containsEntry("reason", NoteCloseEvidence.STILL_HEALING);
        Map<String, Object> proposed = operations.proposePainGone("KNEE", null, "il ginocchio non mi fa più male",
                context("Il ginocchio non mi fa più male!"));
        assertThat(proposed.get("summary").toString()).startsWith("Togliere «Ginocchio, lato destro» dai tuoi dolori")
                .endsWith("Hai detto: «il ginocchio non mi fa più male».");
        verify(pains, never()).forget(any(), any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied")
                .containsEntry("action", "pain_forgotten");
        verify(pains).passed(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT);
        verify(rearrangements).restoreAfterPain(eq(athlete), eq(new app.myono.repository.PlannedSessionEaseRepository
                .ForPain(app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT)), eq(0), any(), any());
    }

    private final UUID raceId = UUID.randomUUID();

    private void aRaceRunOn(LocalDate day) {
        app.myono.model.AthleteEvent race = new app.myono.model.AthleteEvent(athlete, day,
                app.myono.model.EventKind.RACE, "Mezza di Verona", null, SportType.RUNNING);
        org.springframework.test.util.ReflectionTestUtils.setField(race, "id", raceId);
        when(events.view(athlete, raceId, LocalDate.of(2026, 8, 26)))
                .thenReturn(java.util.Optional.of(app.myono.dto.AthleteEventView.of(race, LocalDate.of(2026, 8, 26))));
    }

    /**
     * Il risultato di una gara: quello che il coach non passa resta com'era - la frequenza e la nota scritte dalla pagina
     * - perché il servizio riscrive ogni colonna, e un campo non mandato cancellava (S-143).
     */
    @Test
    @DisplayName("il risultato di una gara: si propone, si corregge senza perdere quello che c'era, si scrive al sì")
    void aRaceResultIsRecorded() {
        aRaceRunOn(LocalDate.of(2026, 8, 23));
        app.myono.dto.ResultView before = new app.myono.dto.ResultView("1:45:00", new BigDecimal("21.1"), (short) 150,
                null, "Caldo");
        when(results.byEvent(athlete, List.of(raceId))).thenReturn(Map.of(raceId, before));

        Map<String, Object> proposed = operations.proposeRaceResult(raceId.toString(), "1:42:07", null, null,
                context("Ho sbagliato, la mezza l'ho chiusa in 1:42:07"));
        assertThat(proposed.get("summary")).isEqualTo("Correggere il risultato di «Mezza di Verona» del 23 agosto 2026:"
                + " da 1:45:00 a 1:42:07, 21,1 km.");
        verify(results, never()).record(any(), any(), any());

        when(results.record(eq(athlete), eq(raceId), any())).thenReturn(AthleteResultService.Outcome.WRITTEN);
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "race_result_recorded");
        org.mockito.ArgumentCaptor<app.myono.dto.RaceResultForm> written =
                org.mockito.ArgumentCaptor.forClass(app.myono.dto.RaceResultForm.class);
        verify(results).record(eq(athlete), eq(raceId), written.capture());
        assertThat(written.getValue().durationSeconds()).isEqualTo(6127);
        assertThat(written.getValue().averageHeartRate()).as("la frequenza che c'era").isEqualTo((short) 150);
        assertThat(written.getValue().cleanNote()).as("la nota che c'era").isEqualTo("Caldo");
    }

    @Test
    @DisplayName("un risultato corretto dalla pagina dopo la proposta non si riscrive; una gara futura non si propone")
    void aRaceResultIsCheckedAgain() {
        aRaceRunOn(LocalDate.of(2026, 8, 23));
        when(results.byEvent(athlete, List.of(raceId))).thenReturn(Map.of());
        operations.proposeRaceResult(raceId.toString(), "1:42:07", "21,1", 152, context("chiusa in 1:42:07"));

        when(results.byEvent(athlete, List.of(raceId))).thenReturn(Map.of(raceId,
                new app.myono.dto.ResultView("1:43:00", null, null, null, null)));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "result_changed");
        verify(results, never()).record(any(), any(), any());

        aRaceRunOn(LocalDate.of(2026, 9, 20));
        assertThat(operations.proposeRaceResult(raceId.toString(), "1:42:07", null, null, context("chiusa in 1:42:07")))
                .containsEntry("reason", "not_a_race_they_ran");
    }

    /** La pesata di oggi, come «Pesati»: il numero scritto dall'atleta in questo messaggio, e niente il giorno dopo. */
    @Test
    @DisplayName("una pesata scritta in chat si propone e si segna al sì; un numero che non ha scritto no")
    void aWeighInIsRecorded() {
        assertThat(operations.proposeWeighIn("72,5", context("stamattina ho fatto 73"))
        ).containsEntry("reason", "weight_not_in_their_message");
        assertThat(operations.proposeWeighIn("500", context("peso 500"))).containsEntry("reason", "weight_out_of_range");

        Map<String, Object> proposed = operations.proposeWeighIn("72.5", context("Stamattina peso 72,5"));
        assertThat(proposed.get("summary")).isEqualTo("Segnare la pesata di oggi, 26 agosto 2026: 72,5 kg.");
        verify(weights, never()).record(any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "weight_recorded");
        verify(weights).record(athlete, new BigDecimal("72.5"));
    }

    /**
     * Il difetto b (04/11): quando il dolore di sette giorni diventa infortunio la riga del dolore se ne va e le sedute
     * restano alleggerite, con il suo nome. Quando l'infortunio guarisce tornano, con le regole di un dolore passato.
     */
    @Test
    @DisplayName("un infortunio nato da un dolore che guarisce rimette le sedute alleggerite per quel dolore")
    void anInjuryThatHealsGivesTheSessionsBack() {
        operations.onInjuryHealed(new app.myono.event.InjuryHealed(athlete, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT));

        verify(rearrangements).restoreAfterPain(eq(athlete), eq(new app.myono.repository.PlannedSessionEaseRepository
                .ForPain(app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT)), eq(0),
                eq(LocalDate.of(2026, 8, 26)), any());
    }

    // ---------- il secondo giro (04/11, DA-FARE §54): CoachGestures ----------

    private final PlanCalendar calendar = mock(PlanCalendar.class);

    /**
     * Due test sostituiti con le sedute normali della loro disciplina, con una proposta e un sì (Luca, 07/11: per farlo la chat
     * aveva chiesto cinque messaggi, e il test dei 5 km non lo sapeva cambiare).
     */
    @Test
    @DisplayName("due test in una proposta sola, una riga per test, e al sì li sostituisce tutti insieme")
    void twoTestsBecomeNormalSessionsWithOneYes() {
        UUID strength = UUID.randomUUID();
        UUID run = UUID.randomUUID();
        when(events.view(athlete, strength, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(
                new app.myono.dto.AthleteEventView(strength, LocalDate.of(2026, 8, 31), app.myono.model.EventKind.TEST,
                        "Test di forza", null, SportType.STRENGTH, 5, null, null, null, false)));
        when(events.view(athlete, run, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(
                new app.myono.dto.AthleteEventView(run, LocalDate.of(2026, 9, 1), app.myono.model.EventKind.TEST,
                        "Test dei 5 km", null, SportType.RUNNING, 6, null, null, null, false)));
        when(calendar.replaceTests(eq(athlete), eq(List.of(strength, run)), any())).thenReturn(2);

        Map<String, Object> proposed = gestures.proposeTestReplacement(List.of(strength.toString(), run.toString()),
                context("sostituisci i due test con allenamenti normali della stessa disciplina"));
        assertThat(proposed).containsEntry("status", "confirmation_required");
        assertThat(proposed.get("summary").toString()).contains("Test di forza", "31 agosto 2026", "Test dei 5 km",
                "1 settembre 2026");
        verify(calendar, never()).replaceTests(any(), any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "tests_replaced");
        verify(calendar).replaceTests(eq(athlete), eq(List.of(strength, run)), any());

        assertThat(gestures.proposeTestReplacement(List.of(UUID.randomUUID().toString()), context("e questo")))
                .as("un test che non c'è: tornano quelli veri con il loro id").containsEntry("reason", "unknown_test");
    }

    /**
     * Una data spostata dalla chat tiene tutto quello che il coach non cambia - lo sport, la nota, l'ora, la durata - perché
     * il servizio riscrive ogni colonna (S-147); una data cambiata dalla pagina nel frattempo non si riscrive.
     */
    @Test
    @DisplayName("una data si sposta al sì tenendo sport, nota, ora e durata; cambiata nel frattempo no")
    void aDateMovesKeepingWhatItHad() {
        UUID eventId = UUID.randomUUID();
        app.myono.dto.AthleteEventView race = new app.myono.dto.AthleteEventView(eventId, LocalDate.of(2026, 10, 11),
                app.myono.model.EventKind.RACE, "Mezza di Verona", "con Marco", SportType.RUNNING, 46,
                java.time.LocalTime.of(9, 30), (short) 110, null, false);
        when(events.view(athlete, eventId, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(race));
        when(events.change(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(AthleteEventService.Change.CHANGED);

        assertThat(gestures.proposeEventChange(eventId.toString(), "2026-08-01", null, null, context("spostala")))
                .containsEntry("reason", "day_not_today_or_later");
        Map<String, Object> proposed = gestures.proposeEventChange(eventId.toString(), "2026-10-18", null, null,
                context("la mezza è slittata al 18 ottobre"));
        assertThat(proposed.get("summary").toString()).contains("Mezza di Verona", "11 ottobre 2026", "18 ottobre 2026");
        verify(events, never()).change(any(), any(), any(), any(), any(), any(), any(), any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "event_changed")
                .as("con l'id, per il bottone che apre il foglio della data").containsEntry("eventId", eventId);
        verify(events).change(athlete, eventId, LocalDate.of(2026, 10, 18), app.myono.model.EventKind.RACE,
                "Mezza di Verona", "con Marco", SportType.RUNNING, java.time.LocalTime.of(9, 30), (short) 110);

        gestures.proposeEventChange(eventId.toString(), null, "Mezza di Verona 2026", null, context("chiamala così"));
        when(events.view(athlete, eventId, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(
                new app.myono.dto.AthleteEventView(eventId, LocalDate.of(2026, 10, 25), race.kind(), race.title(),
                        race.note(), race.sport(), 60, race.startsAt(), race.expectedMinutes(), null, false)));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "date_changed");
    }

    /**
     * Togliere una data dalla chat (04/11, Luca: «Coach deve poter togliere una data gara o evento tramite chat idem
     * metterle, sempre chiedendo conferma a utente»): il riepilogo dice che il risultato di una gara corsa se ne va con lei,
     * e al sì la toglie il servizio della pagina, solo se è ancora com'era.
     */
    @Test
    @DisplayName("una data si toglie al sì, e il riepilogo dice che il risultato va con lei; cambiata nel frattempo no")
    void aDateIsRemovedAfterTheYes() {
        UUID eventId = UUID.randomUUID();
        app.myono.dto.AthleteEventView race = new app.myono.dto.AthleteEventView(eventId, LocalDate.of(2026, 8, 26),
                app.myono.model.EventKind.RACE, "Mezza di Verona", null, SportType.RUNNING, 0, null, null, null, false);
        when(events.view(athlete, eventId, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(race));
        when(events.remove(athlete, eventId)).thenReturn(true);

        Map<String, Object> proposed = gestures.proposeEventChange(eventId.toString(), null, null, true,
                context("toglila, non la corro"));
        assertThat(proposed.get("summary").toString()).contains("Togliere Gara «Mezza di Verona»", "26 agosto 2026",
                "Il suo risultato se ne va con lei.");
        verify(events, never()).remove(any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "event_removed");
        verify(events).remove(athlete, eventId);

        gestures.proposeEventChange(eventId.toString(), null, null, true, context("toglila"));
        when(events.view(athlete, eventId, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.empty());
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "date_changed");

        // Del passato solo il risultato (04/11): una gara di tre giorni fa non si toglie, né si sposta, da qui.
        UUID ran = UUID.randomUUID();
        when(events.view(athlete, ran, LocalDate.of(2026, 8, 26))).thenReturn(java.util.Optional.of(
                new app.myono.dto.AthleteEventView(ran, LocalDate.of(2026, 8, 23), app.myono.model.EventKind.RACE,
                        "Dieci di Bra", null, SportType.RUNNING, -3, null, null, null, false)));
        assertThat(gestures.proposeEventChange(ran.toString(), null, null, true, context("toglila")))
                .containsEntry("reason", "date_already_past");
        assertThat(gestures.proposeEventChange(ran.toString(), "2026-09-01", null, null, context("spostala")))
                .containsEntry("reason", "date_already_past");
    }

    /** Una data messa dalla chat torna con il suo id: sotto «Fatto» c'è il bottone che apre il suo foglio. */
    @Test
    @DisplayName("una data segnata al sì porta il suo id")
    void aDateMarkedCarriesItsId() {
        UUID created = UUID.randomUUID();
        when(events.add(any(), any(), any(), any(), any(), any())).thenReturn(java.util.Optional.of(created));
        operations.proposeAthleteEvent("2026-10-11", "RACE", "Mezza di Verona", null, "RUNNING",
                context("segna la mezza di Verona l'11 ottobre"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "event_created")
                .containsEntry("eventId", created);
    }

    private PlannedSessionView aSession(UUID id, LocalDate day, PlannedStatus status) {
        return new PlannedSessionView(id, SportType.RUNNING, day, java.time.LocalTime.of(7, 0), new BigDecimal("8"),
                (short) 45, null, null, "ripetute 6x800", status, null, null, null, null, null);
    }

    /** «Rimetti» e la piega «Modifica»: lo sport e la nota restano, e uno spostamento nelle due settimane è dell'altro strumento. */
    @Test
    @DisplayName("una seduta saltata si rimette, una da fare si cambia tenendo la nota")
    void aSkippedSessionComesBackAndAnOpenOneChanges() {
        UUID skipped = UUID.randomUUID();
        UUID open = UUID.randomUUID();
        // Saltata per giovedì: una di ieri non si rimette (04/11, del passato solo i risultati), e la lettura parte da oggi.
        when(planned.plannedBetween(eq(athlete), eq(LocalDate.of(2026, 8, 26)), any())).thenReturn(List.of(
                aSession(skipped, LocalDate.of(2026, 8, 27), PlannedStatus.SKIPPED),
                aSession(open, LocalDate.of(2026, 9, 20), PlannedStatus.PLANNED)));

        assertThat(gestures.proposeSessionChange(open.toString(), "REOPEN", null, null, null, null, context("rimettila")))
                .containsEntry("reason", "not_a_skipped_session");
        gestures.proposeSessionChange(skipped.toString(), "REOPEN", null, null, null, null, context("rimettila"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "session_reopened");
        verify(planned).reopen(athlete, skipped);

        assertThat(gestures.proposeSessionChange(open.toString(), "UPDATE", "2026-08-29", null, null, null,
                context("sabato"))).containsEntry("reason", "move_within_two_weeks");
        Map<String, Object> proposed = gestures.proposeSessionChange(open.toString(), "UPDATE", null, null, "10", 50,
                context("falla di 10 km"));
        assertThat(proposed.get("summary").toString()).contains("10 km", "50 minuti", "07:00");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "session_updated");
        // Il giorno lo sceglie il coach, non le mani dell'atleta (30/11): una riscrittura del piano lo può rifare.
        verify(planned).update(athlete, open, new app.myono.dto.PlannedSessionForm("2026-09-20", "07:00", "RUNNING",
                "10", "50", null, "ripetute 6x800", null), false);
    }

    private app.myono.dto.PlanCard aPlan(UUID id, boolean ofSchedules, boolean paused) {
        return new app.myono.dto.PlanCard(id, "Forza d'autunno", List.of(), null, null, null, null, true, false,
                ofSchedules, paused, 2, 8, List.of());
    }

    /** I bottoni della pagina del piano: la pausa solo per un piano di schede, la chiusura per tutti. */
    @Test
    @DisplayName("un piano si mette in pausa, riprende o si chiude al sì; un piano generato non va in pausa")
    void aPlanPausesResumesOrCloses() {
        UUID schedules = UUID.randomUUID();
        UUID written = UUID.randomUUID();
        when(book.book(eq(athlete), eq(0), any())).thenReturn(new PlanBookService.Book(
                List.of(aPlan(schedules, true, false), aPlan(written, false, false)), List.of(), 0));
        when(schedulePlans.pause(athlete, schedules)).thenReturn(true);
        when(book.close(athlete, written)).thenReturn(true);

        assertThat(gestures.proposePlanChange(written.toString(), "PAUSE", context("mettilo in pausa")))
                .containsEntry("reason", "only_a_plan_of_schedules_pauses");
        assertThat(gestures.proposePlanChange(schedules.toString(), "RESUME", context("riprendi")))
                .containsEntry("reason", "not_paused");

        gestures.proposePlanChange(schedules.toString(), "PAUSE", context("mettilo in pausa"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "plan_pause");
        verify(schedulePlans).pause(athlete, schedules);

        Map<String, Object> closing = gestures.proposePlanChange(written.toString(), "CLOSE", context("chiudilo"));
        assertThat(closing.get("summary").toString()).contains("Chiudere il piano «Forza d'autunno»", "quelle fatte restano");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "plan_close");
        verify(book).close(athlete, written);
    }

    /** Il foglio «Registra» dalla chat: la durata e i km scritti dall'atleta in questo messaggio; senza giorno, oggi. */
    @Test
    @DisplayName("un allenamento detto in chat si scrive al sì; una durata che non ha scritto no")
    void aWorkoutToldInTheChatIsRecorded() {
        when(manual.record(eq(athlete), any())).thenReturn(new ManualActivityService.Recorded(null, null, null));

        assertThat(gestures.proposeManualWorkout("RUNNING", null, "10", 3000, null, context("ho corso 10 km stamattina")))
                .containsEntry("reason", "duration_not_in_their_message");
        assertThat(gestures.proposeManualWorkout("RUNNING", null, "12", 3000, null, context("10 km in 50 minuti")))
                .containsEntry("reason", "distance_not_in_their_message");
        Map<String, Object> proposed = gestures.proposeManualWorkout("RUNNING", null, "10,5", 3012, null,
                context("oggi 10,5 km in 50:12"));
        assertThat(proposed.get("summary").toString()).contains("di oggi", "Corsa 10.5 km", "50:12");
        verify(manual, never()).record(any(), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "manual_workout_saved");
        verify(manual).record(athlete, new app.myono.dto.ManualActivityForm("RUNNING", "10", "500", "0", "50",
                "12", List.of(), null));
    }

    /**
     * <b>Fino a sette giorni fa, e mai avanti</b> (Luca, 15/11: <i>«Il coach deve poter registrare allenamenti fino a 7
     * giorni passati, e se non può [...] deve dire specificatamente "posso caricare allenamenti solo fino a 7 giorni
     * fa"»</i>). Oggi è il mercoledì 26/08: ieri e il mercoledì prima si propongono sul loro giorno, l'ottavo giorno e
     * domani tornano rifiutati con la frase del server, non con una del modello. E la conferma dice in che settimana è.
     */
    @Test
    @DisplayName("il coach scrive un allenamento fino a sette giorni fa; l'ottavo giorno e domani no, con la frase fissa")
    void aWorkoutToldInTheChatGoesOnItsDay() {
        when(manual.record(eq(athlete), any()))
                .thenReturn(new ManualActivityService.Recorded(null, null, null, false))
                .thenReturn(new ManualActivityService.Recorded(null, null, null, true));

        Map<String, Object> yesterday = gestures.proposeManualWorkout("RUNNING", "2026-08-25", "10", 3000, null,
                context("ieri 10 km in 50 minuti"));
        assertThat(yesterday).containsEntry("status", "confirmation_required");
        assertThat(yesterday.get("summary").toString()).startsWith("Segnare l'allenamento di ieri:");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "manual_workout_saved");
        verify(manual).record(athlete, new app.myono.dto.ManualActivityForm("RUNNING", "10", "0", "0", "50",
                "0", List.of(), null, app.myono.dto.ManualActivityForm.ANOTHER_DAY, "2026-08-25"));

        Map<String, Object> aWeekAgo = gestures.proposeManualWorkout("RUNNING", " 2026-08-19 ", "10", 3000, null,
                context("mercoledì scorso 10 km in 50 minuti"));
        assertThat(aWeekAgo.get("summary").toString()).startsWith("Segnare l'allenamento di mercoledì scorso:");
        assertThat(operations.confirmPendingChange(context("Sì")))
                .containsEntry("action", "manual_workout_saved_last_week");

        assertThat(gestures.proposeManualWorkout("RUNNING", "2026-08-18", "10", 3000, null,
                context("martedì di due settimane fa 10 km in 50 minuti")))
                .containsEntry("status", "rejected").containsEntry("reason", "too_far_back")
                .containsEntry("tellThem", "Posso caricare allenamenti solo fino a 7 giorni fa.");
        assertThat(gestures.proposeManualWorkout("RUNNING", "2026-08-27", "10", 3000, null,
                context("domani 10 km in 50 minuti")))
                .containsEntry("status", "rejected").containsEntry("reason", "day_ahead")
                .containsEntry("tellThem", "Posso caricare solo un allenamento già fatto: di oggi o fino a 7 giorni fa.");
        assertThat(gestures.proposeManualWorkout("RUNNING", "ieri", "10", 3000, null, context("ieri 10 km in 50 minuti")))
                .containsEntry("reason", "day_unreadable");
        verify(manual, org.mockito.Mockito.times(2)).record(any(), any());
    }

    /**
     * <b>Il doppione con l'orologio si dice prima del «sì»</b> (revisione del 15/11): un giorno passato non ha l'ora, e un
     * allenamento scritto a mezzogiorno non si unisce a quello dell'orologio della sera. Il riepilogo dice che quel
     * giorno c'è già un allenamento dello stesso sport, e il modello lo legge nel risultato; non si rifiuta, perché due
     * corse lo stesso giorno possono essere vere.
     */
    @Test
    @DisplayName("quel giorno c'è già una corsa: la proposta lo dice, e resta una proposta")
    void aWorkoutAlreadyThereIsSaidBeforeTheYes() {
        app.myono.model.Activity watch = new app.myono.model.Activity(UUID.randomUUID(), athlete,
                java.time.Instant.parse("2026-08-25T17:30:00Z"), "RUNNING");
        watch.setDistanceMeters(new BigDecimal("10000"));
        watch.setDurationSeconds(3000);
        when(manual.sameSportOn(athlete, app.myono.model.SportType.RUNNING, java.time.LocalDate.of(2026, 8, 25)))
                .thenReturn(java.util.Optional.of(watch));

        Map<String, Object> proposed = gestures.proposeManualWorkout("RUNNING", "2026-08-25", "10", 3000, null,
                context("ieri 10 km in 50 minuti"));

        assertThat(proposed).containsEntry("status", "confirmation_required")
                .containsEntry("alreadyThatDay", "Corsa 10,0 km, 50:00");
        assertThat(proposed.get("summary").toString()).endsWith(
                "Quel giorno c'è già «Corsa 10,0 km, 50:00»: se è lo stesso allenamento, rispondi no.");
        assertThat(gestures.proposeManualWorkout("CYCLING", null, "30", 3600, null, context("oggi 30 km in un'ora")))
                .as("un altro sport, o niente quel giorno: niente frase").doesNotContainKey("alreadyThatDay");
    }

    /** Proposta il 26/08 per sette giorni prima, confermata il 27: l'ottavo giorno non passa dal «sì» del giorno dopo. */
    @Test
    @DisplayName("una proposta di sette giorni fa confermata il giorno dopo non si scrive")
    void aYesTheDayAfterIsTooLate() {
        gestures.proposeManualWorkout("RUNNING", "2026-08-19", "10", 3000, null, context("mercoledì 10 km in 50 minuti"));
        when(clock.today(any(java.util.UUID.class))).thenReturn(java.time.LocalDate.of(2026, 8, 27));

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "day_changed");
        verify(manual, never()).record(any(), any());
    }

    /**
     * <b>La frase dei sette giorni la garantisce il server</b> (Luca l'ha chiesta «specificatamente»): lo strumento che
     * rifiuta la mette nella lista del turno ({@link CoachTools#SAY_KEY}), e la chat la aggiunge se il modello non l'ha
     * scritta ({@code TheCoachSaysTheSevenDaysTest}).
     */
    @Test
    @DisplayName("un giorno troppo vecchio o nel futuro mette la sua frase nella lista del turno")
    void aRefusalLeavesItsSentenceForTheTurn() {
        List<String> toSay = new java.util.ArrayList<>();
        ToolContext turn = new ToolContext(Map.of(CoachTools.USER_ID_KEY, athlete,
                CoachOperations.CONVERSATION_ID_KEY, conversationId,
                CoachTools.USER_MESSAGE_KEY, "10 km in 50 minuti", CoachTools.SAY_KEY, toSay));

        gestures.proposeManualWorkout("RUNNING", "2026-08-18", "10", 3000, null, turn);
        gestures.proposeManualWorkout("RUNNING", "2026-08-27", "10", 3000, null, turn);

        assertThat(toSay).containsExactly("Posso caricare allenamenti solo fino a 7 giorni fa.",
                "Posso caricare solo un allenamento già fatto: di oggi o fino a 7 giorni fa.");
    }

    /** Le durate come le scrive un atleta. */
    @Test
    @DisplayName("la durata detta: 50:12, 1:05:00, 45 minuti, 1h05, un'ora")
    void aDurationIsReadAsWritten() {
        assertThat(CoachGestures.durationSaid(3012, "10 km in 50:12")).isTrue();
        assertThat(CoachGestures.durationSaid(3900, "lungo da 1:05:00")).isTrue();
        assertThat(CoachGestures.durationSaid(2700, "45 minuti di bici")).isTrue();
        assertThat(CoachGestures.durationSaid(3900, "1h05 di corsa")).isTrue();
        assertThat(CoachGestures.durationSaid(3600, "un'ora di nuoto")).isTrue();
        assertThat(CoachGestures.durationSaid(3000, "ho corso 10 km")).isFalse();
    }

    private app.myono.dto.TrainingPlanView aCard(UUID planId, UUID squatId) {
        return new app.myono.dto.TrainingPlanView(planId, "Gambe", null, List.of(
                new app.myono.dto.PlanExerciseView(squatId, "Squat", null, List.of(), null)), 3);
    }

    /** La pagina della scheda dalla chat: aggiungere con le serie, sostituire per sempre, togliere; cambiata nel frattempo no. */
    @Test
    @DisplayName("un esercizio si aggiunge, si sostituisce o si toglie al sì; con la scheda cambiata no")
    void anExerciseOfACardChanges() {
        UUID planId = UUID.randomUUID();
        UUID squatId = UUID.randomUUID();
        when(trainingPlans.find(athlete, planId)).thenReturn(java.util.Optional.of(aCard(planId, squatId)));
        when(trainingPlans.addNamedExercise(athlete, planId, "Affondi", 3, "10")).thenReturn(
                java.util.Optional.of(UUID.randomUUID()));
        when(trainingPlans.replaceForGood(athlete, planId, squatId, "Leg press", null, "it")).thenReturn(true);

        assertThat(gestures.proposeCardExercise(planId.toString(), "ADD", null, "Affondi", 9, "10", context("aggiungi")))
                .containsEntry("reason", "sets_and_reps_required");
        Map<String, Object> added = gestures.proposeCardExercise(planId.toString(), "ADD", null, "Affondi", 3, "10",
                context("aggiungi gli affondi"));
        assertThat(added.get("summary")).isEqualTo("Aggiungere Affondi, 3 serie da 10, alla scheda «Gambe».");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "exercise_added");

        assertThat(gestures.proposeCardExercise(planId.toString(), "REPLACE", "Panca", "Leg press", null, null,
                context("cambia"))).containsEntry("reason", "unknown_exercise");
        gestures.proposeCardExercise(planId.toString(), "REPLACE", "squat", "Leg press", null, null, context("cambia"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("action", "exercise_replaced");

        gestures.proposeCardExercise(planId.toString(), "REMOVE", "Squat", null, null, null, context("toglilo"));
        when(trainingPlans.find(athlete, planId)).thenReturn(java.util.Optional.of(new app.myono.dto.TrainingPlanView(
                planId, "Gambe", null, List.of(new app.myono.dto.PlanExerciseView(squatId, "Squat bulgaro", null,
                        List.of(), null)), 3)));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("reason", "schedule_changed");
        verify(trainingPlans, never()).removeExercise(any(), any(), any());
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): riorganizzare in chat rifiuta con la frase del piano, e niente si calcola")
    void theFreePlanDoesNotRearrangeInTheChat() {
        operations.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));

        Map<String, Object> answer = operations.proposeWeekRearrangement(List.of("2026-08-27"), null, null, null, null,
                context("giovedì non riesco"));

        assertThat(answer).containsEntry("status", "not_in_plan").containsEntry("needs", "PRO");
        assertThat(answer.get("say").toString()).startsWith("Riorganizzare la settimana parlando con il coach è nel piano Pro.");
        verifyNoInteractions(rearrangements);
        assertThat(conversation.getPendingActionType()).isNull();
    }

    @Test
    @DisplayName("Pro, prova e Senza limiti: lo strumento calcola la settimana come sempre")
    void thePaidPlansRearrangeInTheChat() {
        for (app.myono.model.PlanInForce plan : TestPlans.FROM_PRO) {
            operations.setPlanFeatures(TestPlans.on(plan));
            Map<String, Object> answer;
            try {
                answer = operations.proposeWeekRearrangement(List.of("2026-08-27"), null, null, null, null,
                        context("giovedì non riesco"));
            } catch (RuntimeException deeperThanThisTest) {
                answer = Map.of();
            }
            assertThat(answer.get("status")).as("%s", plan).isNotEqualTo("not_in_plan");
        }
    }

    @Test
    @DisplayName("Gratuito (22/11, lotto 6): il numero del dolore si segna, le sedute non si alleggeriscono da sole, e la frase lo dice")
    void theFreePlanNotesThePainWithoutAdapting() {
        operations.setPlanFeatures(TestPlans.on(app.myono.model.PlanInForce.FREE));
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio destro"));

        Map<String, Object> rated = operations.ratePain(athlete, conversationId, 4);

        assertThat(rated).containsEntry("status", "rated");
        assertThat(rated.get("reply").toString()).startsWith("Segnato: polpaccio, lato destro, 4/10.")
                .contains("è nel piano Pro").contains("Riorganizza la settimana");
        verify(pains).save(athlete, app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT, 4, PAIN_DAY);
        verify(rearrangements, never()).forPain(any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
        assertThat(conversation.getPendingActionType()).as("nessuna proposta").isNull();
        assertThat(operations.proposeDoms(athlete, conversationId)).isEmpty();
        verify(rearrangements, never()).forDoms(any(), any(), any());
    }

    /**
     * Un dolore che scende da solo a lieve rimette le sedute tagliate per lui (revisione del 30/11): prima abbassava solo il
     * numero, e il lungo tolto per un 7 al ginocchio restava tolto fino alla chiusura del settimo giorno.
     */
    @Test
    void aQuietPainThatTurnsMildGivesTheSessionsBack() {
        var longRun = new PainAdaptation.Planned(UUID.randomUUID(), app.myono.model.SportType.RUNNING, null,
                java.time.LocalDate.of(2026, 8, 29), new java.math.BigDecimal("16"), null, null, null, null, null);
        when(rearrangements.restoreAfterPain(eq(athlete),
                eq(new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.KNEE,
                        app.myono.model.BodyArea.Side.RIGHT)), eq(2), any(), any()))
                .thenReturn(new WeekRearrangementService.Restored(List.of(), List.of(longRun)));

        var said = operations.easeAQuietPain(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 4);

        verify(pains).lower(athlete, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT, 2);
        assertThat(said).isPresent();
        assertThat(said.get()).contains("lo considero lieve").contains("tornano come erano");
    }

}
