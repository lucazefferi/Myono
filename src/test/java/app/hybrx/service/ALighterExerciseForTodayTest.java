package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.model.WorkoutSetLog;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.service.WorkoutSessionService.HeavyLegsAction;
import app.hybrx.util.IdGenerator;

/**
 * Togliere o alleggerire un esercizio vale per questa seduta, e la scheda non se ne accorge.
 *
 * <p>Chiesto così: <i>«proporre di eliminare esercizi di gambe pesanti da quella scheda solo per
 * quella seduta e proporre nel caso delle alternative più leggere»</i>. «Solo per quella seduta» è
 * la parte che si rompe senza far rumore: a fine seduta i pesi fatti si riscrivono nella scheda, e
 * sedici chili di goblet squat riscritti sulla voce «Squat» dimezzerebbero la scheda la volta dopo.
 */
class ALighterExerciseForTodayTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private HeavyLegs heavyLegs;
    private WorkoutSession session;
    private TrainingPlanExercise squat;
    private WorkoutExerciseLog todaySquat;

    @BeforeEach
    void aSquatDayBeforeTheIntervals() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        GymCoachService coach = mock(GymCoachService.class);
        when(coach.sessionContext(any(WorkoutSession.class))).thenReturn("context");
        when(coach.sessionSummary(any(UUID.class), any(String.class)))
                .thenReturn(app.hybrx.dto.GymCoachReply.unavailable("gym.coach.unavailable"));

        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), heavyLegs = mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Gambe A");
        squat = plan.addExercise(UUID.randomUUID(), "Squat", null);
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);
        squat.read("Squat", ExerciseLoad.HEAVY_LEGS, "Goblet squat");

        session = new WorkoutSession(sessionId, athlete, planId, "Gambe A");
        todaySquat = session.addExercise(UUID.randomUUID(), squat.getId(), "Squat");
        todaySquat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        when(sessions.findByUserIdAndPlanIdAndFinishedAtIsNotNullOrderByStartedAtDesc(
                any(), any(), any())).thenReturn(List.of());
    }

    private void act(HeavyLegsAction action) {
        service.heavyLegs(athlete, sessionId, todaySquat.getId(), action);
    }

    @Test
    @DisplayName("l'alternativa prende il posto per oggi, senza i pesi dello squat")
    void theLighterOneTakesThePlace() {
        act(HeavyLegsAction.LIGHTEN);

        assertThat(todaySquat.getExerciseName()).isEqualTo("Goblet squat");
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat");
        assertThat(todaySquat.getSets().get(0).getWeightKg())
                .as("cento chili di squat non sono cento chili di goblet squat").isNull();
        assertThat(todaySquat.getSets().get(0).getReps()).as("il ritmo resta").isEqualTo("5");

        var onScreen = service.find(athlete, sessionId).orElseThrow().exercises().get(0);
        assertThat(onScreen.replacedFrom()).isEqualTo("Squat");
        assertThat(onScreen.sets().get(0).plannedWeightKg())
                .as("il peso previsto era dello squat: sopra al campo del goblet squat non si scrive")
                .isNull();
        assertThat(onScreen.hasDeviation()).as("e non è «modificato» rispetto a un piano non suo")
                .isFalse();

        act(HeavyLegsAction.UNDO_LIGHTEN);
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat");
        assertThat(todaySquat.getReplacedFrom()).isNull();
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("a fine seduta la scheda tiene i pesi dello squat, non quelli dell'alternativa")
    void theScheduleIsNotRewrittenByTheLighterOne() {
        act(HeavyLegsAction.LIGHTEN);
        WorkoutSetLog set = todaySquat.getSets().get(0);
        set.update("10", new BigDecimal("16"), (short) 90);
        set.toggle();

        service.finish(athlete, sessionId);

        assertThat(squat.getName()).isEqualTo("Squat");
        assertThat(squat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
        assertThat(squat.getSets().get(0).getReps()).isEqualTo("5");
    }

    @Test
    @DisplayName("togli per oggi e rimetti: la riga resta nella seduta, la scheda non cambia")
    void leftOutAndPutBack() {
        act(HeavyLegsAction.LEAVE_OUT);
        assertThat(todaySquat.isLeftOut()).isTrue();
        assertThat(session.getExercises()).as("«previsto e non fatto» si legge").hasSize(1);

        act(HeavyLegsAction.PUT_BACK);
        assertThat(todaySquat.isLeftOut()).isFalse();
        assertThat(squat.getMuscleLoad()).isEqualTo(ExerciseLoad.HEAVY_LEGS);
    }

    @Test
    @DisplayName("«non carica le gambe» corregge la scheda, e rimette l'esercizio com'era")
    void theAthleteCorrectsTheReading() {
        act(HeavyLegsAction.LEAVE_OUT);
        act(HeavyLegsAction.NOT_HEAVY);

        assertThat(squat.getMuscleLoad()).isEqualTo(ExerciseLoad.OTHER);
        assertThat(squat.needsReading()).as("e una rilettura non la cambia").isFalse();
        assertThat(todaySquat.isLeftOut()).isFalse();
    }

    /**
     * «Come si esegue» della scheda arriva nell'esecuzione, uguale (Luca, 12/10: <i>«durante la creazione di una scheda
     * di allenamento c'è la spiegazione di come eseguire l'allenamento. Inserisci un comando rapido per ottenere la
     * stessa identica spiegazione anche nella sezione per l'esecuzione»</i>). Non su un esercizio sostituito per oggi:
     * la spiegazione è dell'esercizio della scheda, non di quello che si fa al suo posto.
     */
    @Test
    @DisplayName("la spiegazione della scheda arriva nell'esecuzione, e non su un esercizio sostituito")
    void theHowToComesFromThePlan() {
        squat.update("Squat", "Piedi alla larghezza delle spalle.\nScendi sotto il parallelo.");
        WorkoutExerciseLog added = session.addExercise(UUID.randomUUID(), null, "Crunch");

        assertThat(service.howTo(athlete, sessionId))
                .containsExactly(java.util.Map.entry(todaySquat.getId(),
                        "Piedi alla larghezza delle spalle.\nScendi sotto il parallelo."))
                .doesNotContainKey(added.getId());

        act(HeavyLegsAction.LIGHTEN);
        assertThat(service.howTo(athlete, sessionId)).as("il goblet squat non si esegue come lo squat").isEmpty();
        assertThat(service.howTo(UUID.randomUUID(), sessionId)).as("la seduta di un altro").isEmpty();
    }

    /**
     * Le gambe pesanti hanno solo gli esercizi che l'avviso di oggi dice pesanti; un esercizio cambiato dall'atleta con
     * «Sostituisci per oggi» sta nella sua sezione (Luca, 12/10: «Pec fly al posto di Chest» sotto «Tolti o alleggeriti
     * per oggi» sembrava un alleggerimento di Hybrx, e con le gambe non c'entrava niente).
     */
    @Test
    @DisplayName("il riquadro: le gambe pesanti dall'avviso, i cambi dell'atleta a parte")
    void theAthletesOwnChangesStandApart() {
        WorkoutExerciseLog chest = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Chest");
        chest.replaceWith("Pec fly");
        when(heavyLegs.forSession(any(), any(), any())).thenReturn(Optional.empty());

        var alone = service.heavyLegsBrief(athlete, sessionId).orElseThrow();
        assertThat(alone.keySuffix()).as("senza corsa non ci sono gambe pesanti").isNull();
        assertThat(alone.rows()).isEmpty();
        assertThat(alone.own()).extracting(WorkoutSessionService.HeavyLegsBrief.Row::name).containsExactly("Pec fly");

        when(heavyLegs.forSession(any(), any(), any())).thenReturn(Optional.of(new HeavyLegs.Warning(planId, "Gambe A",
                app.hybrx.model.SessionKind.QUALITY, false,
                List.of(new HeavyLegs.Exercise(squat.getId(), "Squat", "Goblet squat")))));
        var both = service.heavyLegsBrief(athlete, sessionId).orElseThrow();
        assertThat(both.rows()).extracting(WorkoutSessionService.HeavyLegsBrief.Row::name).containsExactly("Squat");
        assertThat(both.own()).extracting(WorkoutSessionService.HeavyLegsBrief.Row::name).containsExactly("Pec fly");

        act(HeavyLegsAction.LIGHTEN);
        assertThat(service.heavyLegsBrief(athlete, sessionId).orElseThrow().rows())
                .as("alleggerito per le gambe, resta fra le gambe").extracting(WorkoutSessionService.HeavyLegsBrief.Row::name)
                .containsExactly("Goblet squat");
    }

    @Test
    @DisplayName("a seduta chiusa non si cambia più niente")
    void aFinishedSessionIsNotTouched() {
        service.finish(athlete, sessionId);
        act(HeavyLegsAction.LIGHTEN);

        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat");
    }

    @Test
    @DisplayName("il coach della palestra legge che è stato tolto di proposito, non saltato")
    void theGymCoachKnowsWhy() {
        WorkoutExerciseLog bench = session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca");
        bench.addSet(UUID.randomUUID(), "8", new BigDecimal("60"), (short) 90).toggle();
        act(HeavyLegsAction.LEAVE_OUT);

        String context = new GymCoachPrompt().sessionContext(session);

        assertThat(context).contains("LEFT OUT ON PURPOSE")
                .as("una serie tolta non è una seduta lasciata a metà")
                .doesNotContain("LEFT UNFINISHED")
                .contains("1 more sets were left out on purpose");

        act(HeavyLegsAction.LIGHTEN);
        assertThat(new GymCoachPrompt().sessionContext(session))
                .contains("REPLACED ON PURPOSE").contains("instead of the plan's Squat");
    }
}
