package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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

import app.myono.model.ChatConversation;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SkipReason;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatRepository;
import app.myono.repository.PainReportRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * La settimana riorganizzata dalla chat: proposta, conferma e ritorno indietro, sulle righe vere.
 *
 * <p>Riportato con tre schermate il 23/09: <i>«Oggi non riuscirò ad andare a correre»</i>, poi
 * <i>«Domani ho già palestra in programma, puoi rimescolare la mia settimana spostando corsa a
 * domani?»</i>, e il coach ha messo le ripetute sopra la palestra. Qui la stessa settimana passa da
 * {@link CoachOperations} a {@link WeekRearrangementService} a {@link WeekRearranger} senza nessun
 * mock in mezzo: solo il repository e il profilo sono finti, e le righe che il repository restituisce
 * sono entità vere che la conferma modifica davvero.
 */
class TheWeekIsRearrangedAsAWholeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final LocalDate MON = LocalDate.of(2026, 9, 21);
    private static final LocalDate WED = MON.plusDays(2);
    private static final LocalDate THU = MON.plusDays(3);

    private PlannedSessionRepository repository;
    private ChatConversation conversation;
    private CoachOperations operations;
    private PlannedSession quality;
    private PlannedSession gymThu;
    private List<PlannedSession> rows;
    private AthleteClock clock;
    private final app.myono.repository.TrainingPlanExerciseRepository planExercises =
            mock(app.myono.repository.TrainingPlanExerciseRepository.class);
    private final app.myono.repository.AthleteEventRepository events =
            mock(app.myono.repository.AthleteEventRepository.class);
    private final app.myono.repository.DomsRepository checkIns =
            mock(app.myono.repository.DomsRepository.class);
    /** Com'era una seduta prima del primo alleggerimento (V146): vuota finché una prova non la riempie. */
    private final app.myono.repository.PlannedSessionEaseRepository eases =
            mock(app.myono.repository.PlannedSessionEaseRepository.class);
    private final app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
    /** I sette giorni di «Stile di vita e orari»: mai impostati, finché una prova non li scrive (29/10). */
    private final app.myono.repository.WeekAvailabilityRepository availability =
            mock(app.myono.repository.WeekAvailabilityRepository.class);
    private WeekRearrangementService rearrangements;
    private UserService users;

    private static PlannedSession row(SportType sport, SessionKind kind, LocalDate day, String km,
            String note) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : new BigDecimal(km), null, null, note);
        session.classify(kind);
        return session;
    }

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        PlannedSession gymTue = row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(1), null, null);
        gymTue.fulfilledBy(UUID.randomUUID());
        quality = row(SportType.RUNNING, null, WED, "8", "Ripetute · 4×1.000 m @ 4:38 · rec 90\"");
        gymThu = row(SportType.STRENGTH, SessionKind.STRENGTH, THU, null, null);
        PlannedSession easyFri = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(4), "6", null);
        PlannedSession gymSat = row(SportType.STRENGTH, SessionKind.STRENGTH, MON.plusDays(5), null, null);
        PlannedSession longSun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(6), "14", null);
        rows = List.of(gymTue, quality, gymThu, easyFri, gymSat, longSun);

        repository = mock(PlannedSessionRepository.class);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(rows);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(ask -> {
            java.util.Collection<UUID> ids = ask.getArgument(1);
            return rows.stream().filter(r -> ids.contains(r.getId())).toList();
        });
        users = mock(UserService.class);
        // Corsa e palestra separate, detto da lui: la regola che il coach non conosceva.
        when(users.getWeekPreferences(ATHLETE))
                .thenReturn(new UserService.WeekPreferences(true, null));
        clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(WED);
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        rearrangements = new WeekRearrangementService(repository, users,
                clock, mock(PlannedSessionService.class), mock(HeavyLegs.class), mock(MemoryService.class),
                new GymPain(planExercises, new ExerciseCatalog(app.myono.TestJson.mapper()),
                        mock(org.springframework.context.ApplicationEventPublisher.class),
                        mock(app.myono.repository.PainReportRepository.class), messages,
                        mock(app.myono.repository.DomsRepository.class),
                        mock(app.myono.repository.AthleteInjuryRepository.class), mock(RecentlyTrained.class),
                        mock(DashboardService.class), clock), events, checkIns, eases,
                new WeekAvailabilityService(availability));

        ChatRepository conversations = mock(ChatRepository.class);
        conversation = new ChatConversation(CONVERSATION, ATHLETE, "oggi non riesco");
        when(conversations.lockByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        when(conversations.findByIdAndUserId(CONVERSATION, ATHLETE))
                .thenReturn(java.util.Optional.of(conversation));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);

        this.conversations = conversations;
        this.language = language;
        this.messages = messages;
        operations = operationsWith(adapted(rearrangements, new WeekAvailabilityService(availability), messages));
    }

    private ChatRepository conversations;
    private AthleteLanguage language;
    private ResourceBundleMessageSource messages;

    @SuppressWarnings("unchecked")
    private CoachOperations operationsWith(ObjectProvider<AdaptedWeekService> adaptedWeeks) {
        return new CoachOperations(conversations, new CoachPendingActions(conversations, org.mockito.Mockito.mock(app.myono.repository.ChatMessageRepository.class)), users,
                mock(ObjectProvider.class), mock(DietPlanStore.class), mock(PlannedSessionService.class),
                mock(TrainingPlanService.class), mock(ObjectProvider.class),
                app.myono.TestJson.mapper(), language, messages, clock, mock(AthleteEventService.class),
                rearrangements, new CoachTopicPolicy(), mock(HistoryAndRecordsService.class),
                mock(MemoryService.class), pains, mock(WorkoutFromPhoto.class), adaptedWeeks,
                mock(org.springframework.beans.factory.ObjectProvider.class), mock(WeightLogService.class),
                mock(AthleteResultService.class), mock(org.springframework.beans.factory.ObjectProvider.class));
    }

    /**
     * «Quando approvo io» anche in chat (05/11, Luca: «La domanda, sì, di fila deve arrivare anche dal controllo del mattino
     * della chat»): quando tenerle separate farebbe saltare una seduta il coach chiede prima di proporre, e la risposta torna
     * nella richiesta - sì, e la settimana le mette di fila; no, e resta come con «Mai».
     */
    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("«Quando approvo io»: la chat chiede prima, e la risposta arriva al calcolo")
    void theChatAsksBeforeTwoInARow() {
        AdaptedWeekService weeks = mock(AdaptedWeekService.class);
        ObjectProvider<AdaptedWeekService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(weeks);
        WeekRearranger.Plan found = rearrangements.propose(ATHLETE, java.util.Set.of(WED), null, null).plan();
        List<WeekRearrangementService.Step> steps = List.of(new WeekRearrangementService.Step("MOVE", quality.getId(),
                WED.toString(), new BigDecimal("8"), THU.toString(), null));
        when(weeks.forChat(eq(ATHLETE), any(), any())).thenAnswer(ask -> {
            app.myono.dto.WeekRequest request = ask.getArgument(2);
            return request.alike() == null ? new AdaptedWeekService.ForChat(found, steps, List.of(), false, false, 1)
                    : new AdaptedWeekService.ForChat(found, steps, List.of(), false, false, 0);
        });
        CoachOperations asking = operationsWith(provider);

        Map<String, Object> first = asking.proposeWeekRearrangement(List.of(WED.toString()), null, null, null,
                context("oggi non riesco"));
        assertThat(first).containsEntry("status", "asks_first").containsEntry("sessions_it_would_keep", 1L);
        assertThat(first.get("tell them").toString()).contains("alikeInARow").contains("Propose nothing yet");
        assertThat(conversation.getPendingActionType()).as("niente in attesa finché non risponde").isNull();

        Map<String, Object> yes = asking.proposeWeekRearrangement(List.of(WED.toString()), null, null, true,
                context("sì, di fila va bene"));
        assertThat(yes).containsEntry("status", "confirmation_required");
        org.mockito.ArgumentCaptor<app.myono.dto.WeekRequest> sent =
                org.mockito.ArgumentCaptor.forClass(app.myono.dto.WeekRequest.class);
        org.mockito.Mockito.verify(weeks, org.mockito.Mockito.times(2)).forChat(eq(ATHLETE), any(), sent.capture());
        assertThat(sent.getAllValues().get(0).alike()).isNull();
        assertThat(sent.getAllValues().get(1).allowsAlike()).as("il sì arriva al calcolo").isTrue();
    }

    /** Il calcolo di «Riorganizza», che la chat usa dal 30/10 (F1), sullo stesso servizio della settimana della prova. */
    @SuppressWarnings("unchecked")
    static ObjectProvider<AdaptedWeekService> adapted(WeekRearrangementService rearrangements,
            WeekAvailabilityService availability, org.springframework.context.MessageSource messages) {
        ObjectProvider<AdaptedWeekService> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(new AdaptedWeekService(rearrangements,
                mock(PlanCalendar.class), messages, mock(app.myono.repository.PlannedSessionRepository.class)));
        return provider;
    }

    private static ToolContext context(String message) {
        return new ToolContext(Map.of(
                CoachTools.USER_ID_KEY, ATHLETE,
                CoachOperations.CONVERSATION_ID_KEY, CONVERSATION,
                CoachTools.USER_MESSAGE_KEY, message));
    }

    @Test
    @DisplayName("oggi non riesco, la corsa a domani: una proposta sola, e la palestra non resta sotto le ripetute")
    void theWholeWeekIsProposedAndConfirmedOnce() {
        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(WED.toString()),
                quality.getId().toString(), THU.toString(),
                context("oggi non riesco, sposta la corsa a domani"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        String summary = proposed.get("summary").toString();
        assertThat(summary).contains("Riorganizzo il resto della settimana")
                .contains("Ripetute 8 km: da mercoledì 23/09 a giovedì 24/09")
                .contains("corsa e palestra in giorni diversi, come hai scelto");
        assertThat(quality.getPlannedOn()).as("niente è scritto prima del sì").isEqualTo(WED);

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "applied").containsEntry("action", "week_rearranged");
        assertThat(quality.getPlannedOn()).isEqualTo(THU);
        boolean gymStillThursday = gymThu.getStatus() == PlannedStatus.PLANNED
                && gymThu.getPlannedOn().equals(THU);
        assertThat(gymStillThursday).as("la palestra non resta sotto le ripetute").isFalse();
        if (gymThu.getStatus() == PlannedStatus.SKIPPED) {
            assertThat(gymThu.getSkipReason())
                    .as("saltata per scelta confermata, non un giorno difficile")
                    .isEqualTo(SkipReason.CHOSE_NOT_TO);
        }
        assertThat(conversation.getRearrangementUndo()).as("si può tornare indietro").isNotNull();
    }

    /**
     * <b>La seduta che l'atleta ha fissato non si toglie in silenzio</b> (09/11, Luca in chat: «Sposta la palestra di oggi a
     * domani e annulla la corsa di domani», con domani il test della corsa). Il riorganizzatore non mette una seduta sul giorno
     * di un test di un'altra disciplina, né dove l'atleta non vuole quella disciplina: il fissaggio restava fuori, e fra le scelte
     * che restavano vinceva toglierla - «Forza di lunedì 09/11: la tolgo». Qui il giorno chiuso alla palestra fa la stessa
     * strada del giorno del test.
     */
    @Test
    @DisplayName("una seduta fissata su un giorno dove non può andare: non la toglie, dice che lì non va")
    void aPinnedSessionIsNotDroppedInSilence() {
        LocalDate fri = MON.plusDays(4);
        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(), gymThu.getId().toString(),
                fri.toString(), null, List.of(fri + ":strength"), context("sposta la palestra di giovedì a venerdì"));

        assertThat(proposed).containsEntry("status", "pin_not_possible");
        assertThat(proposed.get("tell them").toString()).contains("CANCEL").contains("Propose nothing now");
        assertThat(conversation.getPendingActionType()).as("nessuna proposta").isNull();
        assertThat(gymThu.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    @Test
    @DisplayName("«Mai due attività uguali di fila» scelto in «Organizza»: la proposta lo dice, e il coach lo sa (M4)")
    void theAlikeChoiceIsSaid() {
        // Il calcolo la teneva dal 30/10; la proposta diceva solo corsa e palestra, e il coach non la sapeva.
        assertThat(operations.howTheyOrganiseTheirWeek(ATHLETE))
                .containsEntry("sameActivityOnConsecutiveDays", "allowed - a week can hold seven");
        when(users.getWeekPreferences(ATHLETE)).thenReturn(new UserService.WeekPreferences(true, true));

        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(WED.toString()),
                quality.getId().toString(), THU.toString(), context("oggi non riesco, sposta la corsa a domani"));
        assertThat(proposed.get("summary").toString()).contains("mai due attività uguali di fila, come hai scelto");
        assertThat(operations.howTheyOrganiseTheirWeek(ATHLETE))
                .containsEntry("sameActivityOnConsecutiveDays", "never - they said so in Organise");
    }

    @Test
    @DisplayName("oggi resta: la seduta di oggi non si sposta né salta, se l'atleta non dice che oggi non può")
    void todayStays() {
        // Luca, 02/11, con «Riorganizza» che toglieva la palestra di oggi: «oggi non ho detto che non posso allenarmi e
        // doveva lasciarlo». Oggi (mercoledì) la palestra; giovedì le ripetute, e giovedì-domenica no: l'unico posto per le
        // ripetute sarebbe oggi, al posto della palestra.
        PlannedSession gymToday = row(SportType.STRENGTH, SessionKind.STRENGTH, WED, null, null);
        PlannedSession intervals = row(SportType.RUNNING, SessionKind.QUALITY, THU, "8", null);
        UUID cycle = UUID.randomUUID();
        gymToday.writtenBy(cycle);
        intervals.writtenBy(cycle);
        List<PlannedSession> week = List.of(gymToday, intervals);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(week);
        var request = new app.myono.dto.WeekRequest(java.util.Set.of(THU, THU.plusDays(1), THU.plusDays(2), THU.plusDays(3)),
                Map.of(), Map.of());

        assertThat(rearrangements.forTheRequest(ATHLETE, MON, request).plan().changes())
                .as("la palestra di oggi resta").noneMatch(c -> c.session().id().equals(gymToday.getId()));
        var saidToday = new app.myono.dto.WeekRequest(java.util.Set.of(WED, THU), Map.of(), Map.of());
        assertThat(rearrangements.forTheRequest(ATHLETE, MON, saidToday).plan().changes())
                .as("«oggi non posso»: oggi si sposta o salta").anyMatch(c -> c.session().id().equals(gymToday.getId()));
    }

    @Test
    @DisplayName("il segno dei km ripresi torna indietro con l'annulla: RECOVERED e UNRECOVER sono l'uno l'inverso dell'altro")
    void theRecoveredMarkHasItsInverse() {
        UUID skipped = UUID.randomUUID();
        var forth = List.of(new WeekRearrangementService.Step("RECOVERED", skipped, MON.toString(), null, null, null));

        var back = WeekRearrangementService.inverseOf(forth, Map.of(), Map.of());

        assertThat(back).singleElement().satisfies(step -> {
            assertThat(step.op()).isEqualTo("UNRECOVER");
            assertThat(step.sessionId()).isEqualTo(skipped);
        });
        assertThat(WeekRearrangementService.inverseOf(back, Map.of(), Map.of()).get(0).op()).isEqualTo("RECOVERED");

        // Una seduta chiave saltata lunedì e rifatta giovedì (M1b, 02/11): l'annulla la rimette a lunedì, saltata.
        var redone = List.of(new WeekRearrangementService.Step("REOPEN", skipped, MON.toString(), null, THU.toString(), null));
        assertThat(WeekRearrangementService.inverseOf(redone, Map.of(), Map.of())).singleElement().satisfies(step -> {
            assertThat(step.op()).isEqualTo("DROP");
            assertThat(step.expectedDay()).isEqualTo(THU.toString());
            assertThat(step.toDay()).isEqualTo(MON.toString());
        });
    }

    @Test
    @DisplayName("la chat calcola come «Riorganizza»: il lungo di un piano che non sta non sparisce, si manda all'anteprima")
    void theChatReconcilesWithThePlanLikeTheSheet() {
        // F1, 30/10 (DA-FARE §49, «un motore, una porta»): la chat aveva un calcolo suo, che toglieva il lungo del piano in
        // silenzio. Ora la stessa richiesta dà la stessa settimana del foglio, e la seduta chiave che non sta si dice.
        PlannedSession longRun = rows.stream().filter(r -> r.getSessionKind() == SessionKind.LONG_RUN).findFirst()
                .orElseThrow();
        longRun.writtenBy(UUID.randomUUID());
        List<String> restOfTheWeek = java.util.stream.IntStream.range(0, 5).mapToObj(i -> WED.plusDays(i).toString())
                .toList();

        Map<String, Object> proposed = operations.proposeWeekRearrangement(restOfTheWeek, null, null,
                context("fino a domenica sono via"));

        assertThat(proposed).containsEntry("status", "plan_does_not_fit");
        assertThat(proposed.get("tell them").toString()).contains("Riorganizza la settimana");
        assertThat(conversation.getPendingActionType()).as("niente da confermare in chat").isNull();
    }

    @Test
    @DisplayName("e si torna indietro: tutto com'era, con una conferma sola")
    void itCanBeUndone() {
        LocalDate gymDay = gymThu.getPlannedOn();
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        operations.confirmPendingChange(context("Sì"));

        Map<String, Object> undo = operations.proposeUndoRearrangement(context("rimetti com'era"));
        assertThat(undo).containsEntry("status", "confirmation_required");
        Map<String, Object> restored = operations.confirmPendingChange(context("Sì"));

        assertThat(restored).containsEntry("status", "applied").containsEntry("action", "week_restored");
        assertThat(quality.getPlannedOn()).isEqualTo(WED);
        assertThat(gymThu.getPlannedOn()).isEqualTo(gymDay);
        assertThat(gymThu.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(conversation.getRearrangementUndo()).as("l'inverso si usa una volta").isNull();
    }

    /**
     * Revisione del 22/10: l'annulla rimetteva la seduta al suo giorno con un altro spostamento, e il segno «spostata»,
     * acceso una volta, restava. Tre annullamenti in un mese scrivevano «sposta spesso le sedute» a chi non aveva spostato
     * niente (HabitEvidence).
     */
    @Test
    @DisplayName("l'annulla rimette anche il segno «spostata»: chi non aveva spostato niente non ha spostato niente")
    void undoGivesBackTheMovedMark() {
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        operations.confirmPendingChange(context("Sì"));
        assertThat(quality.isMoved()).as("spostata dal coach, con il sì").isTrue();

        operations.proposeUndoRearrangement(context("rimetti com'era"));
        operations.confirmPendingChange(context("Sì"));

        assertThat(quality.getPlannedOn()).isEqualTo(WED);
        assertThat(quality.isMoved()).as("tornata com'era, anche nel segno").isFalse();
    }

    @Test
    @DisplayName("e una seduta che l'atleta aveva già spostato resta spostata dopo l'annulla")
    void aSessionMovedBeforeStaysMoved() {
        quality.moveTo(MON.plusDays(1));
        quality.moveTo(WED);
        assertThat(quality.isMoved()).isTrue();
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        operations.confirmPendingChange(context("Sì"));

        operations.proposeUndoRearrangement(context("rimetti com'era"));
        operations.confirmPendingChange(context("Sì"));

        assertThat(quality.getPlannedOn()).isEqualTo(WED);
        assertThat(quality.isMoved()).as("lo spostamento suo, di prima, resta").isTrue();
    }

    @Test
    @DisplayName("se la settimana è cambiata fra la proposta e il sì, non si scrive niente")
    void aWeekThatChangedMeanwhileIsNotTouched() {
        operations.proposeWeekRearrangement(List.of(WED.toString()), quality.getId().toString(),
                THU.toString(), context("sposta la corsa a domani"));
        // Trascinata a mano nel frattempo.
        gymThu.moveTo(MON.plusDays(6));

        Map<String, Object> applied = operations.confirmPendingChange(context("Sì"));

        assertThat(applied).containsEntry("status", "not_applied");
        assertThat(quality.getPlannedOn()).as("nemmeno le ripetute si muovono").isEqualTo(WED);
    }

    /**
     * Un dolore (05/10) passa dalla stessa strada: la proposta sono passi della settimana riorganizzata, il «sì» li
     * applica tutti, e l'inverso li rimette.
     */
    @Test
    @DisplayName("polpaccio 4/10 di mercoledì: le corse dei sette giorni il 20% in meno, la palestra no, e si torna indietro")
    void aPainShortensTheRunsAndCanBeUndone() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio destro"));
        Map<String, Object> rated = operations.ratePain(ATHLETE, CONVERSATION, 4);

        String reply = rated.get("reply").toString();
        String proposal = reply.substring(0, reply.indexOf("\n\n"));
        assertThat(proposal).contains("di oggi a 6 km").contains("di venerdì a 4,5 km")
                .contains("di domenica a 11 km").as("la palestra non si riduce dalla chat").doesNotContain("Forza");
        assertThat(reply).as("una palestra senza scheda: mancano i dati, e si dice (06/10)")
                .contains("Forza di domani: non ha una scheda.");
        assertThat(quality.getDistanceKm()).as("niente prima del sì").isEqualByComparingTo("8");

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(quality.getDistanceKm()).isEqualByComparingTo("6");
        assertThat(rows.get(3).getDistanceKm()).isEqualByComparingTo("4.5");
        assertThat(rows.get(5).getDistanceKm()).isEqualByComparingTo("11");

        operations.proposeUndoRearrangement(context("rimetti com'era"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(quality.getDistanceKm()).isEqualByComparingTo("8");
        assertThat(rows.get(5).getDistanceKm()).isEqualByComparingTo("14");
    }

    /**
     * Uno dei due difetti già noti dello scan dell'adattività (DA-FARE §49, punto 10): un lento accorciato cambiava i km e
     * teneva i minuti di prima, «6 km · 60′», e un giorno da 45 minuti lo rifiutava ancora. I minuti scendono con i km, allo
     * stesso passo, e l'annulla rimette quelli di prima, non un conto all'indietro che arrotonda.
     */
    @Test
    @DisplayName("un lento di 10 km in 50 minuti accorciato a 7 km dura 35 minuti, e l'annulla lo rimette a 10 km e 50")
    void aShortenedRunTakesLessTime() {
        PlannedSession easy = new PlannedSession(ATHLETE);
        easy.describe(SportType.RUNNING, THU, null, new BigDecimal("10"), (short) 50, null, null);
        easy.classify(SessionKind.EASY_RUN);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(List.of(easy));

        var applied = rearrangements.apply(ATHLETE, List.of(new WeekRearrangementService.Step("SHORTEN", easy.getId(),
                THU.toString(), new BigDecimal("10"), null, new BigDecimal("7"))));

        assertThat(applied.problem()).isNull();
        assertThat(easy.getDistanceKm()).isEqualByComparingTo("7");
        assertThat(easy.getDurationMin()).isEqualTo((short) 35);
        assertThat(rearrangements.apply(ATHLETE, applied.inverse()).problem()).isNull();
        assertThat(easy.getDistanceKm()).isEqualByComparingTo("10");
        assertThat(easy.getDurationMin()).isEqualTo((short) 50);
    }

    @Test
    @DisplayName("una spalla e un Hyrox di 60 minuti: 45 minuti con il sì, 60 con l'annulla")
    void aPainShortensMinutesAndBack() {
        PlannedSession hyrox = new PlannedSession(ATHLETE);
        hyrox.describe(SportType.HYROX, THU, null, null, (short) 60, null, null);
        List<PlannedSession> week = List.of(hyrox);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(week);

        operations.reportPain("SHOULDER", "LEFT", false, null, context("mi fa male la spalla sinistra"));
        assertThat(operations.ratePain(ATHLETE, CONVERSATION, 5).get("reply").toString())
                .contains("di domani a 45 minuti");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(hyrox.getDurationMin()).isEqualTo((short) 45);
        // Com'era prima del primo alleggerimento, e com'è dopo (V146): il prossimo dolore conta da 60.
        // E per quale dolore (V194, 03/11): passato, o sceso a 1 o 2, la seduta torna a 60.
        org.mockito.Mockito.verify(eases).remember(ATHLETE, hyrox.getId(), null, (short) 60, null, (short) 45,
                new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.SHOULDER,
                        app.myono.model.BodyArea.Side.LEFT));

        when(eases.of(eq(ATHLETE), anyCollection())).thenReturn(java.util.Map.of(hyrox.getId(),
                new app.myono.repository.PlannedSessionEaseRepository.Ease(null, (short) 60, null, (short) 45)));
        operations.proposeUndoRearrangement(context("rimetti com'era"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(hyrox.getDurationMin()).isEqualTo((short) 60);
        // Tornata com'era prima: la riga se ne va.
        org.mockito.Mockito.verify(eases).forget(ATHLETE, hyrox.getId());
    }

    /**
     * Le sedute aggiunte dopo un dolore (06/10, Luca: «la home propone le sedute nuove»): il ginocchio è a 5 da prima, e
     * dopo l'atleta aggiunge un lento di sabato. La home conta quello solo, e «Proponimelo in chat» propone quello solo:
     * le corse che c'erano già le ha guardate la risposta al numero, e un No lì resta un No.
     */
    @Test
    @DisplayName("ginocchio a 5, poi un lento di sabato aggiunto: la proposta è il sabato, e il lungo resta com'è")
    void aSessionAddedAfterThePainIsProposedAlone() {
        java.time.Instant rated = java.time.Instant.now().plusSeconds(1);
        PainReportRepository.PainReport knee = new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 5, MON, rated);
        PlannedSession added = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(5), "10", null);
        org.springframework.test.util.ReflectionTestUtils.setField(added, "createdAt", rated.plusSeconds(3600));
        List<PlannedSession> week = new java.util.ArrayList<>(rows);
        week.add(added);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenAnswer(ask -> {
            java.util.Collection<UUID> ids = ask.getArgument(1);
            return week.stream().filter(r -> ids.contains(r.getId())).toList();
        });
        when(pains.openFor(ATHLETE)).thenReturn(List.of(knee));

        // Il polpaccio è stato segnato dopo il sabato: per lui il sabato non è una seduta aggiunta.
        PainReportRepository.PainReport calf = new PainReportRepository.PainReport(app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.RIGHT, 5, MON, rated.plusSeconds(7200));
        assertThat(rearrangements.addedAfter(ATHLETE, List.of(knee, calf), WED))
                .containsExactly(new WeekRearrangementService.Added(knee, 1));
        String answered = operations.proposeAddedSessions(ATHLETE, CONVERSATION, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow().answered();
        assertThat(answered).contains("Le sedute che hai aggiunto da quando hai segnato il dolore")
                .contains("di sabato a 8 km").doesNotContain("domenica").doesNotContain("venerdì");
        // Proposta: la riga della home non la ripropone, nemmeno dopo un No (V147).
        org.mockito.Mockito.verify(pains).addedProposed(eq(ATHLETE), eq(app.myono.model.BodyArea.KNEE),
                eq(app.myono.model.BodyArea.Side.RIGHT), any());

        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(added.getDistanceKm()).isEqualByComparingTo("8");
        assertThat(rows.get(5).getDistanceKm()).as("il lungo c'era già").isEqualByComparingTo("14");
    }

    /**
     * Una proposta ancora aperta non si sostituisce ({@link CoachPendingActions}): la risposta la ripete e chiede di
     * chiuderla, invece di scrivere «Confermi?» sopra i bottoni di un'altra.
     */
    @Test
    @DisplayName("con la domanda del numero ancora aperta, «Proponimelo in chat» chiede di chiuderla prima")
    void anOpenProposalIsNotReplaced() {
        java.time.Instant rated = java.time.Instant.now().plusSeconds(1);
        PainReportRepository.PainReport knee = new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 5, MON, rated);
        PlannedSession added = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(5), "10", null);
        org.springframework.test.util.ReflectionTestUtils.setField(added, "createdAt", rated.plusSeconds(3600));
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(List.of(added));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(knee));
        operations.reportPain("SHOULDER", "LEFT", false, null, context("mi fa male la spalla"));

        String answered = operations.proposeAddedSessions(ATHLETE, CONVERSATION, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow().answered();

        assertThat(answered).startsWith("Prima c'è da chiudere la proposta ancora aperta")
                .contains("Spalla, lato sinistro");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_RATE);
        // Non proposta: la riga della home resta.
        org.mockito.Mockito.verify(pains, org.mockito.Mockito.never()).addedProposed(any(), any(), any(), any());
    }

    /**
     * Dopo la proposta della home, un No resta un No (06/10, V147; Luca: «risolvi»): il sabato proposto non è più
     * «aggiunto». Una seduta aggiunta dopo la proposta sì.
     */
    @Test
    @DisplayName("proposto il sabato e detto No: la riga non torna; una domenica aggiunta dopo, sì")
    void aRefusedProposalDoesNotComeBack() {
        java.time.Instant rated = java.time.Instant.now().plusSeconds(1);
        PlannedSession added = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(5), "10", null);
        org.springframework.test.util.ReflectionTestUtils.setField(added, "createdAt", rated.plusSeconds(3600));
        PainReportRepository.PainReport proposed = new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 5, MON, rated, rated.plusSeconds(7200));
        List<PlannedSession> week = new java.util.ArrayList<>(List.of(added));
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);

        assertThat(rearrangements.addedAfter(ATHLETE, List.of(proposed), WED)).isEmpty();

        PlannedSession later = row(SportType.RUNNING, SessionKind.EASY_RUN, MON.plusDays(6), "12", null);
        org.springframework.test.util.ReflectionTestUtils.setField(later, "createdAt", rated.plusSeconds(10800));
        week.add(later);
        assertThat(rearrangements.addedAfter(ATHLETE, List.of(proposed), WED))
                .containsExactly(new WeekRearrangementService.Added(proposed, 1));
    }

    /**
     * Il secondo taglio tiene il «prima» del primo (V146, 06/10): l'Hyrox è già a 48 da 60 e il dolore sale a 7. La metà
     * si conta da 60, e la riga ricorda ancora 60 - non 48, o un terzo dolore conterebbe dalla seduta già tagliata.
     */
    @Test
    @DisplayName("Hyrox già a 48 da 60, dolore a 7: la metà è 30, e la riga tiene 60")
    void aSecondEaseKeepsTheFirstBefore() {
        PlannedSession hyrox = new PlannedSession(ATHLETE);
        hyrox.describe(SportType.HYROX, THU, null, null, (short) 48, null, null);
        List<PlannedSession> week = List.of(hyrox);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(week);
        when(eases.of(eq(ATHLETE), anyCollection())).thenReturn(java.util.Map.of(hyrox.getId(),
                new app.myono.repository.PlannedSessionEaseRepository.Ease(null, (short) 60, null, (short) 48)));

        operations.reportPain("SHOULDER", "LEFT", false, null, context("mi fa male la spalla sinistra"));
        operations.ratePain(ATHLETE, CONVERSATION, 7);
        assertThat(operations.choosePain(ATHLETE, CONVERSATION, false)).containsEntry("status", "applied");

        assertThat(hyrox.getDurationMin()).isEqualTo((short) 30);
        org.mockito.Mockito.verify(eases).remember(ATHLETE, hyrox.getId(), null, (short) 60, null, (short) 30,
                new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.SHOULDER,
                        app.myono.model.BodyArea.Side.LEFT));
    }

    /**
     * «Annulla» due giorni dopo non riapre una seduta di un giorno passato (lotto 3, debito del lotto 1): il giorno è
     * storia. Prima l'inverso riapriva le ripetute di mercoledì il venerdì, o non applicava niente.
     */
    @Test
    @DisplayName("annulla di venerdì, dopo «Toglile» di mercoledì: riapre solo da venerdì in avanti")
    void anUndoDoesNotReopenAPastDay() {
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio"));
        operations.ratePain(ATHLETE, CONVERSATION, 6);
        assertThat(operations.choosePain(ATHLETE, CONVERSATION, true)).containsEntry("status", "applied");
        assertThat(quality.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
        assertThat(rows.get(3).getStatus()).as("il lento di venerdì, nei tre giorni").isEqualTo(PlannedStatus.SKIPPED);

        when(clock.today(ATHLETE)).thenReturn(MON.plusDays(4));
        operations.proposeUndoRearrangement(context("rimetti com'era"));
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");

        assertThat(quality.getStatus()).as("mercoledì è passato: resta com'era").isEqualTo(PlannedStatus.SKIPPED);
        assertThat(rows.get(3).getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(rows.get(5).getDistanceKm()).isEqualByComparingTo("14");
        // Riaperta con «annulla», non è più tolta per il polpaccio (V196): il suo «passato» non la riaprirebbe due volte.
        org.mockito.Mockito.verify(eases).forgetDrop(ATHLETE, rows.get(3).getId());
    }

    /**
     * Lotto 2, primo passo (06/10): la proposta guarda dentro la scheda. Un ginocchio e un giorno di petto non nominano
     * più la palestra; prima diceva «Palestra di giovedì: non la cambio io» per ogni giorno di palestra.
     */
    @Test
    @DisplayName("ginocchio 4/10 e un giorno di panca: la palestra non è nominata; con lo squat sì")
    void theProposalLooksInsideThePlan() {
        app.myono.model.TrainingPlan chest = new app.myono.model.TrainingPlan(UUID.randomUUID(), ATHLETE, "Petto");
        chest.addExercise(UUID.randomUUID(), "Panca piana", null)
                .linkToCatalog("Barbell_Bench_Press_-_Medium_Grip", app.myono.model.CatalogLinkedBy.CHOICE);
        PlannedSession chestDay = new PlannedSession(ATHLETE);
        chestDay.describe(SportType.STRENGTH, THU, null, null, null, chest.getId(), null);
        List<PlannedSession> week = List.of(chestDay);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(planExercises.inPlans(eq(ATHLETE), anyCollection())).thenAnswer(ask -> chest.getExercises());

        operations.reportPain("KNEE", "LEFT", false, null, context("mi fa male il ginocchio"));
        String reply = operations.ratePain(ATHLETE, CONVERSATION, 4).get("reply").toString();

        assertThat(reply).doesNotContain("Palestra").contains("nessuna seduta in programma carica questa zona");

        chest.addExercise(UUID.randomUUID(), "Squat", null)
                .linkToCatalog("Barbell_Squat", app.myono.model.CatalogLinkedBy.CHOICE);
        conversation.clearPendingAction();
        operations.reportPain("KNEE", "RIGHT", false, null, context("anche l'altro ginocchio"));
        assertThat(operations.ratePain(ATHLETE, CONVERSATION, 4).get("reply").toString())
                .contains("La palestra di domani resta com'è");
    }

    /**
     * Luca, 06/10: <i>«semplicemente dire non ho dati a sufficienza»</i>. Da capo a fondo: le gare e i test si leggono
     * dal calendario, un «altro allenamento» è detto, e un rientro, che non è una gara, no.
     */
    @Test
    @DisplayName("ginocchio 4/10: la gara di sabato è nominata, il metcon del programma si accorcia, l'altro allenamento di venerdì è fra quelli senza dati, il rientro no")
    void theRacesAndTheUnknownAreReadFromTheCalendar() {
        PlannedSession course = new PlannedSession(ATHLETE);
        course.describe(SportType.TRAINING, MON.plusDays(4), null, null, (short) 50, null, null);
        // Il metcon di un programma: lo stesso «altro allenamento», ma con il tipo salvato (Luca, 06/10: «come un Hyrox»).
        PlannedSession metcon = row(SportType.TRAINING, SessionKind.METCON, THU, null, null);
        metcon.describe(SportType.TRAINING, THU, null, null, (short) 45, null, null);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(List.of(course, metcon));
        app.myono.model.AthleteEvent race = new app.myono.model.AthleteEvent(ATHLETE, MON.plusDays(5),
                app.myono.model.EventKind.RACE, "10 km del parco", null, SportType.RUNNING);
        app.myono.model.AthleteEvent comeback = new app.myono.model.AthleteEvent(ATHLETE, MON.plusDays(6),
                app.myono.model.EventKind.RETURN, "Rientro", null, SportType.RUNNING);
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, WED, WED.plusDays(6)))
                .thenReturn(List.of(race, comeback));

        operations.reportPain("KNEE", "LEFT", false, null, context("mi fa male il ginocchio"));
        String reply = operations.ratePain(ATHLETE, CONVERSATION, 4).get("reply").toString();

        assertThat(reply).contains("10 km del parco di sabato resta com'è")
                .contains("Metcon di domani a 35 minuti")
                .as("scritto a mano, con il suo nome: non è un metcon")
                .contains("Altro allenamento di venerdì: non so cosa carica.")
                .doesNotContain("Rientro").doesNotContain("nessuna seduta in programma carica questa zona");
    }

    /**
     * I DOMS sulle altre discipline, da capo a fondo (lotto 3, 06/10): gambe 4/5 nel check-up di mercoledì, le ripetute
     * di mercoledì 8 km diventano 6 al Sì in chat; la palestra di giovedì no (la dice l'allenamento), il venerdì è fuori
     * dalle 48 ore.
     */
    @Test
    @DisplayName("gambe 4/5 dette mercoledì: la proposta in chat accorcia le ripetute di mercoledì del 5%, e basta")
    void theDomsShortenTheRunsOfTheTwoDays() {
        when(checkIns.openFor(ATHLETE)).thenReturn(List.of(new app.myono.repository.DomsRepository.Doms(
                app.myono.model.SorenessArea.LEGS, 4, WED)));
        // E mezzo chilometro di sciolta giovedì: troppo corto per alleggerirlo, si dice e resta (Luca, 06/10: «dirlo»).
        PlannedSession shakeout = row(SportType.RUNNING, SessionKind.EASY_RUN, THU, "0.5", null);
        when(repository.between(eq(ATHLETE), eq(WED), eq(THU))).thenReturn(List.of(quality, gymThu, shakeout));

        CoachOperations.HomeTurn turn = operations.proposeDoms(ATHLETE, CONVERSATION).orElseThrow();

        assertThat(turn.said()).isEqualTo("DOMS (gambe): proponimi le sedute più leggere.");
        assertThat(turn.answered()).contains("Mi hai detto oggi che hai i muscoli indolenziti (gambe)")
                .contains("di oggi a 7,5 km.").doesNotContain("Perché").doesNotContain("48 ore")
                .contains("di domani: la seduta è già corta e resta così. Se fa male, valuta di saltarla.")
                .doesNotContain("Forza").endsWith("Confermi?");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(quality.getDistanceKm()).as("il 5% in meno (30/11; era il 20%)").isEqualByComparingTo("7.5");
    }

    /**
     * I DOMS dalla home con un'altra proposta aperta (06/10): prima «Confermi?» sotto i DOMS, e il Sì confermava
     * l'altra. Ora la risposta la ripete e chiede di chiuderla; i DOMS non sostituiscono niente.
     */
    @Test
    @DisplayName("i DOMS dalla home con la domanda del numero aperta: la ripete e chiede di chiuderla")
    void anOpenProposalStopsTheDoms() {
        when(checkIns.openFor(ATHLETE)).thenReturn(List.of(new app.myono.repository.DomsRepository.Doms(
                app.myono.model.SorenessArea.LEGS, 4, WED)));
        when(repository.between(eq(ATHLETE), eq(WED), eq(THU))).thenReturn(List.of(quality, gymThu));
        operations.reportPain("SHOULDER", "LEFT", false, null, context("mi fa male la spalla"));

        CoachOperations.HomeTurn turn = operations.proposeDoms(ATHLETE, CONVERSATION).orElseThrow();

        assertThat(turn.answered()).startsWith("Prima c'è da chiudere la proposta ancora aperta")
                .contains("Spalla, lato sinistro").doesNotContain("Confermi?");
        assertThat(conversation.getPendingActionType()).isEqualTo(CoachOperations.PAIN_RATE);
    }

    // ---------- un dolore che passa (03/11) ----------

    /** Il ginocchio destro, il dolore di Luca del 03/11. */
    private static final app.myono.repository.PlannedSessionEaseRepository.ForPain KNEE =
            new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.KNEE,
                    app.myono.model.BodyArea.Side.RIGHT);

    /** Le ripetute di venerdì e il lungo di domenica, 9 km l'uno: la settimana di Luca del 03/11, qui in settembre. */
    private List<PlannedSession> kneeWeek() {
        PlannedSession intervals = row(SportType.RUNNING, SessionKind.QUALITY, MON.plusDays(4), "9", null);
        PlannedSession longRun = row(SportType.RUNNING, SessionKind.LONG_RUN, MON.plusDays(6), "9", null);
        List<PlannedSession> week = List.of(intervals, longRun);
        when(repository.between(eq(ATHLETE), any(), any())).thenReturn(week);
        when(repository.findByUserIdAndIdIn(eq(ATHLETE), anyCollection())).thenReturn(week);
        return week;
    }

    /** Le righe di V146 e V194 come le scrive la proposta confermata: da 9 a quanto c'è adesso, per il ginocchio. */
    private void easedForTheKnee(List<PlannedSession> week) {
        Map<UUID, app.myono.repository.PlannedSessionEaseRepository.Ease> rows = new java.util.HashMap<>();
        week.forEach(session -> rows.put(session.getId(), new app.myono.repository.PlannedSessionEaseRepository.Ease(
                new BigDecimal("9"), null, new BigDecimal("7"), null, KNEE)));
        when(eases.easedFor(ATHLETE, KNEE, WED)).thenReturn(rows);
        when(eases.of(eq(ATHLETE), anyCollection())).thenReturn(rows);
    }

    @Test
    @DisplayName("ginocchio 3/10, le corse da 9 a 7 km; «è passato» in chat: tornano a 9, e la risposta lo dice")
    void aPainThatHasGoneGivesTheRunsBack() {
        List<PlannedSession> week = kneeWeek();
        operations.reportPain("KNEE", "RIGHT", false, null, context("mi fa male il ginocchio destro"));
        assertThat(operations.ratePain(ATHLETE, CONVERSATION, 3).get("reply").toString())
                .contains("di venerdì a 7 km").contains("di domenica a 7 km");
        assertThat(operations.confirmPendingChange(context("Sì"))).containsEntry("status", "applied");
        assertThat(week).extracting(PlannedSession::getDistanceKm).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("7"), new BigDecimal("7"));
        // Ogni seduta accorciata ricorda per quale dolore (V194).
        week.forEach(session -> org.mockito.Mockito.verify(eases).remember(ATHLETE, session.getId(),
                new BigDecimal("9"), null, session.getDistanceKm(), null, KNEE));

        easedForTheKnee(week);
        operations.reportPain("KNEE", "RIGHT", false, true, context("il ginocchio non fa più male"));
        String reply = operations.ratePain(ATHLETE, CONVERSATION, 0).get("reply").toString();

        assertThat(week).extracting(PlannedSession::getDistanceKm).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("9"), new BigDecimal("9"));
        assertThat(reply).contains("Ginocchio, lato destro: sta meglio, quindi queste sedute tornano come erano:")
                .contains("- Ripetute, venerdì 25/09: 9 km").contains("- Lungo, domenica 27/09: 9 km")
                .as("la regola resta dentro").doesNotContain("%").doesNotContain("su 10");
        week.forEach(session -> org.mockito.Mockito.verify(eases).forget(ATHLETE, session.getId()));
    }

    @Test
    @DisplayName("2/10: le sedute tornano; 3/10: restano alleggerite, e non si guarda nemmeno")
    void twoGivesThemBackAndThreeKeepsThem() {
        List<PlannedSession> week = kneeWeek();
        week.forEach(session -> session.resize(new BigDecimal("7"), java.util.Locale.ITALIAN));
        easedForTheKnee(week);
        when(pains.intensityOf(ATHLETE, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(4));

        operations.reportPain("KNEE", "RIGHT", false, true, context("il ginocchio va meglio"));
        assertThat(operations.ratePain(ATHLETE, CONVERSATION, 3).get("reply").toString()).doesNotContain("sta meglio");
        assertThat(week).extracting(PlannedSession::getDistanceKm).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("7"), new BigDecimal("7"));
        org.mockito.Mockito.verify(eases, org.mockito.Mockito.never()).easedFor(any(), any(), any());

        operations.reportPain("KNEE", "RIGHT", false, true, context("il ginocchio va meglio ancora"));
        assertThat(operations.ratePain(ATHLETE, CONVERSATION, 2).get("reply").toString())
                .startsWith("Segnato: ginocchio, lato destro, 2/10.").contains("tornano come erano");
        assertThat(week).extracting(PlannedSession::getDistanceKm).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("9"), new BigDecimal("9"));
    }

    @Test
    @DisplayName("una seduta cambiata a mano dopo resta com'è; una che il polpaccio carica ancora resta, e passa a lui")
    void byHandOrAnotherPainKeepsIt() {
        List<PlannedSession> week = kneeWeek();
        PlannedSession intervals = week.get(0);
        PlannedSession longRun = week.get(1);
        intervals.resize(new BigDecimal("8"), java.util.Locale.ITALIAN);
        longRun.resize(new BigDecimal("7"), java.util.Locale.ITALIAN);
        easedForTheKnee(week);
        PainReportRepository.PainReport calf = new PainReportRepository.PainReport(app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.LEFT, 4, WED.minusDays(1), java.time.Instant.now());
        when(pains.openFor(ATHLETE)).thenReturn(List.of(calf));

        WeekRearrangementService.Restored back = rearrangements.restoreAfterPain(ATHLETE, KNEE, 0, WED, List.of(calf));

        assertThat(back.isEmpty()).isTrue();
        assertThat(intervals.getDistanceKm()).as("8 l'ha scritto lui").isEqualByComparingTo("8");
        assertThat(longRun.getDistanceKm()).as("il polpaccio la carica ancora").isEqualByComparingTo("7");
        org.mockito.Mockito.verify(eases).blame(ATHLETE, longRun.getId(),
                new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.CALF,
                        app.myono.model.BodyArea.Side.LEFT));
        org.mockito.Mockito.verify(eases, org.mockito.Mockito.never()).forget(any(), any());
    }

    @Test
    @DisplayName("sulla home, «è passato» rimette le sedute al tocco, e il quadro della fine lo dice")
    void theHomeGivesThemBackAtTheTap() {
        List<PlannedSession> week = kneeWeek();
        week.forEach(session -> session.resize(new BigDecimal("7"), java.util.Locale.ITALIAN));
        easedForTheKnee(week);
        when(pains.intensityOf(ATHLETE, app.myono.model.BodyArea.KNEE, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(3));

        CoachOperations.PainNumber said = operations.recordPainNumber(ATHLETE, app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 0).orElseThrow();

        assertThat(week).extracting(PlannedSession::getDistanceKm).usingElementComparator(BigDecimal::compareTo)
                .as("al tocco, senza aspettare il quadro").containsExactly(new BigDecimal("9"), new BigDecimal("9"));
        CoachOperations.HomeTurn turn = operations.painRound(ATHLETE, CONVERSATION, List.of(said));
        assertThat(turn.answered()).contains("Bene: ho tolto il dolore (ginocchio, lato destro).")
                .contains("tornano come erano:").contains("- Ripetute, venerdì 25/09: 9 km");
    }

    // ---------- una seduta tolta che torna (03/11, V196) ----------

    /** Il polpaccio destro, il dolore forte delle prove di «Toglile». */
    private static final app.myono.repository.PlannedSessionEaseRepository.ForPain CALF =
            new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.CALF,
                    app.myono.model.BodyArea.Side.RIGHT);

    /**
     * <b>Una seduta tolta per un dolore torna quando il dolore passa</b> (Luca, 03/11: «Seduta tolta riappare se dolore
     * passa», e «La X di un dolore rimette le sedute»). «Toglile» ricorda per quale dolore; la X, il giorno dopo, rimette in
     * programma il lento di venerdì e lo dice, e lascia le ripetute di mercoledì, che è passato.
     */
    @Test
    @DisplayName("«Toglile» con il polpaccio a 6, poi la X giovedì: il lento di venerdì torna in programma, mercoledì no")
    void aDroppedSessionComesBackWithTheX() {
        PlannedSession easyFri = rows.get(3);
        operations.reportPain("CALF", "RIGHT", false, null, context("mi fa male il polpaccio"));
        operations.ratePain(ATHLETE, CONVERSATION, 6);
        assertThat(operations.choosePain(ATHLETE, CONVERSATION, true)).containsEntry("status", "applied");
        assertThat(easyFri.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
        // Ogni seduta tolta ricorda per quale dolore (V196).
        org.mockito.Mockito.verify(eases).rememberDrop(ATHLETE, quality.getId(), CALF);
        org.mockito.Mockito.verify(eases).rememberDrop(ATHLETE, easyFri.getId(), CALF);

        when(clock.today(ATHLETE)).thenReturn(THU);
        when(eases.droppedFor(ATHLETE, CALF, THU)).thenReturn(java.util.Set.of(quality.getId(), easyFri.getId()));
        when(pains.intensityOf(ATHLETE, app.myono.model.BodyArea.CALF, app.myono.model.BodyArea.Side.RIGHT))
                .thenReturn(java.util.Optional.of(6));

        CoachOperations.SessionsBack said = operations.forgetPain(ATHLETE, app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.RIGHT).orElseThrow();

        org.mockito.Mockito.verify(pains).passed(ATHLETE, app.myono.model.BodyArea.CALF,
                app.myono.model.BodyArea.Side.RIGHT);
        assertThat(easyFri.getStatus()).isEqualTo(PlannedStatus.PLANNED);
        assertThat(quality.getStatus()).as("mercoledì è passato: resta com'era").isEqualTo(PlannedStatus.SKIPPED);
        assertThat(said.head()).isEqualTo("Polpaccio, lato destro: l'hai tolto dai dolori, quindi le sedute che avevo"
                + " cambiato per lui tornano come erano:");
        assertThat(said.rows()).singleElement().asString().contains("venerdì 25/09: di nuovo in programma")
                .doesNotContain("su 10");
        org.mockito.Mockito.verify(eases).forgetDrop(ATHLETE, easyFri.getId());
        org.mockito.Mockito.verify(eases, org.mockito.Mockito.never()).forgetDrop(ATHLETE, quality.getId());
    }

    @Test
    @DisplayName("una seduta tolta che il ginocchio carica ancora resta tolta, e passa a lui; da 3 non si guarda")
    void aDroppedSessionAnotherPainLoadsStaysOff() {
        PlannedSession easyFri = rows.get(3);
        easyFri.skip(app.myono.model.SkipReason.CHOSE_NOT_TO);
        when(eases.droppedFor(ATHLETE, CALF, WED)).thenReturn(java.util.Set.of(easyFri.getId()));
        PainReportRepository.PainReport knee = new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.LEFT, 5, WED.minusDays(1), java.time.Instant.now());

        assertThat(rearrangements.restoreAfterPain(ATHLETE, CALF, 3, WED, List.of()).isEmpty()).isTrue();
        org.mockito.Mockito.verify(eases, org.mockito.Mockito.never()).droppedFor(any(), any(), any());

        WeekRearrangementService.Restored kept = rearrangements.restoreAfterPain(ATHLETE, CALF, 0, WED, List.of(knee));
        assertThat(kept.isEmpty()).isTrue();
        assertThat(easyFri.getStatus()).isEqualTo(PlannedStatus.SKIPPED);
        org.mockito.Mockito.verify(eases).blameDrop(ATHLETE, easyFri.getId(),
                new app.myono.repository.PlannedSessionEaseRepository.ForPain(app.myono.model.BodyArea.KNEE,
                        app.myono.model.BodyArea.Side.LEFT));

        WeekRearrangementService.Restored back = rearrangements.restoreAfterPain(ATHLETE, CALF, 1, WED, List.of());
        assertThat(back.reopened()).extracting(PainAdaptation.Planned::id).containsExactly(easyFri.getId());
        assertThat(easyFri.getStatus()).isEqualTo(PlannedStatus.PLANNED);
    }

    /**
     * «Domenica niente palestra» scritto al coach in chat (08/11): lo strumento lo dice con disciplineOffDays, come la casella di
     * «Riorganizza» (DECISIONI 2026-11-08 (2)). Qui «giovedì niente palestra»: la palestra lascia giovedì, e il resto resta.
     */
    @Test
    @DisplayName("in chat «giovedì niente palestra»: la palestra lascia il giovedì, e uno sport che non c'è si rifiuta")
    void aDayWithoutTheGymInTheChat() {
        Map<String, Object> proposed = operations.proposeWeekRearrangement(List.of(), null, null, null,
                List.of(THU + ":strength"), context("giovedì niente palestra"));

        assertThat(proposed).containsEntry("status", "confirmation_required");
        operations.confirmPendingChange(context("Sì"));
        boolean gymStillThursday = gymThu.getStatus() == PlannedStatus.PLANNED && gymThu.getPlannedOn().equals(THU);
        assertThat(gymStillThursday).as("la palestra non resta il giovedì").isFalse();
        assertThat(quality.getPlannedOn()).as("le ripetute restano").isEqualTo(WED);

        assertThat(operations.proposeWeekRearrangement(List.of(), null, null, null, List.of(THU + ":palestra"),
                context("giovedì niente palestra"))).containsEntry("reason", "invalid_discipline_off_day");
    }

    /**
     * Luca, 29/11: <i>«Domani donerò 500ml di sangue»</i>, <i>«annulla una seduta della settimana»</i> - e la pagina rispondeva
     * «Non ho capito cosa cambiare». Ora il lettore dice anche quali sedute togliere e quali giorni tenere leggeri: le sedute
     * tolte saltano, anche quella di oggi, e su un giorno leggero non va niente di duro.
     */
    @Test
    @DisplayName("togli le ripetute di oggi, giovedì leggero: saltano, e giovedì non arriva una seduta dura")
    void aRequestDropsAndLightens() {
        app.myono.dto.WeekRequest request = new app.myono.dto.WeekRequest(java.util.Set.of(), Map.of(), Map.of())
                .dropping(java.util.Set.of(quality.getId()), java.util.Set.of(THU), "Domani doni il sangue.");

        WeekRearrangementService.ForTheWeek week = rearrangements.forTheRequest(ATHLETE, MON, request);

        assertThat(week.plan().changes()).as("le ripetute di oggi si tolgono, anche se oggi resta")
                .anyMatch(change -> change.op() == WeekRearranger.Op.DROP && change.session().id().equals(quality.getId()));
        assertThat(week.plan().changes()).as("e non si spostano altrove")
                .noneMatch(change -> change.op() != WeekRearranger.Op.DROP && change.session().id().equals(quality.getId()));
        assertThat(week.doublesWouldKeep()).as("una seduta tolta a richiesta non fa chiedere «due nello stesso giorno»")
                .isZero();
        assertThat(week.sessions()).as("le sedute della settimana ci sono tutte, per i codici del lettore")
                .anyMatch(session -> session.id().equals(quality.getId()));

        WeekRearranger.Session hard = new WeekRearranger.Session(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.QUALITY, WED, new BigDecimal("8"), true);
        WeekRearranger.Ask easyThursday = new WeekRearranger.Ask(WED, MON.plusDays(6), java.util.Set.of(), Map.of(),
                Map.of(), Map.of()).withEasy(java.util.Set.of(THU));
        assertThat(easyThursday.keepsHardOff(THU, hard)).isTrue();
        assertThat(easyThursday.keepsHardOff(MON.plusDays(4), hard)).isFalse();
        assertThat(easyThursday.keepsHardOff(THU, new WeekRearranger.Session(UUID.randomUUID(), SportType.STRENGTH,
                SessionKind.STRENGTH, WED, null, true))).as("una palestra nemmeno").isTrue();
        assertThat(easyThursday.keepsHardOff(THU, new WeekRearranger.Session(UUID.randomUUID(), SportType.RUNNING,
                SessionKind.EASY_RUN, WED, new BigDecimal("5"), true))).as("un lento sì").isFalse();
    }

    /**
     * I DOMS detti in chat (30/11, DA-FARE §115 E). Roberto, trainer della prova: per un DOMS al petto il coach diceva «riprendi
     * quando stai meglio». Ora sono una voce loro: la zona e il numero detto, da oggi; niente dolore, niente scala da 1 a 10.
     */
    @Test
    @DisplayName("«ho i DOMS al petto, 4»: si scrive il DOMS di oggi, non un dolore; senza numero si chiede; una zona che non c'è no")
    void domsFromTheChat() {
        @SuppressWarnings("unchecked")
        ObjectProvider<app.myono.repository.DomsRepository> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(checkIns);
        operations.setDoms(provider);

        assertThat(operations.reportDoms("chest", null, context("ho i DOMS al petto"))).containsEntry("status", "needs_level");
        assertThat(operations.reportDoms("PETTO", 4, context("petto 4"))).containsEntry("status", "rejected");
        org.mockito.Mockito.verifyNoInteractions(checkIns);

        assertThat(operations.reportDoms("CHEST", 4, context("ho i DOMS al petto, 4"))).containsEntry("status", "recorded")
                .hasEntrySatisfying("say", said -> assertThat(said.toString()).contains("never tell them to stop"));
        org.mockito.Mockito.verify(checkIns).set(ATHLETE, app.myono.model.SorenessArea.CHEST, 4, WED);
        assertThat(conversation.getPendingActionType()).as("nessuna scala del dolore").isNull();
    }

    /** «Ci convivo» lo dice l'atleta (dalla revisione del 30/11): senza le sue parole nel messaggio non si scrive. */
    @Test
    @DisplayName("ci convivo: senza le parole dell'atleta niente; un infortunio che non è aperto, gli aperti")
    void livesWithNeedsTheirWords() {
        assertThat(operations.markLivesWithInjury(UUID.randomUUID().toString(), "ci convivo", context("ho mal di schiena")))
                .containsEntry("reason", "their_words_required");
        assertThat(operations.markLivesWithInjury(UUID.randomUUID().toString(), "ci convivo",
                context("con l'ernia ci convivo, mi alleno normalmente"))).containsEntry("reason", "injury_not_open");
    }
}
