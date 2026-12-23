package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.PastSwapOffer;
import app.myono.dto.PastSwapSet;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutExerciseLog.PastSwapAnswer;
import app.myono.model.WorkoutExerciseLog.SetFigures;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>La sostituzione dell'ultima volta si ricorda</b> (Luca, 19/10, con «Alzate laterali ai cavi» al posto di «Alzate
 * laterali - braccio singolo»: <i>«la volta successiva [...] deve ricordarmi che lo avevo sostituito, e con quale esercizio
 * [...] (se più di uno mostrarli tutti) [...] se accetto precaricarlo coi carichi che avevo usato [...] Se accetto chiedere
 * anche se voglio sostituirlo definitivamente e per sempre nella scheda»</i>).
 *
 * <p>Quello che si rompe senza rumore: proporre una sostituzione su una riga già cominciata o già risposta, i chili di una
 * volta più vecchia, una chiave che il server non ha proposto, e una riga «per sempre» che resta fuori dalla scheda.
 */
class ASwapIsRememberedTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSessionRepository sessions;
    private WorkoutSession session;
    private TrainingPlanExercise planLateral;
    private WorkoutExerciseLog todayLateral;

    private static final String CABLES = "Alzate laterali ai cavi";
    private static final String DUMBBELLS = "Alzate laterali con manubri";

    @BeforeEach
    void aShoulderDay() {
        sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        TransactionTemplate transactions = mock(TransactionTemplate.class);
        when(transactions.execute(any())).thenAnswer(call ->
                ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
        service = new WorkoutSessionService(sessions, plans, ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions, new LoadProgression(),
                mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), new GymCandidates(CATALOG));

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spalle");
        planLateral = plan.addExercise(UUID.randomUUID(), "Alzate laterali - braccio singolo", null);
        planLateral.addSet(UUID.randomUUID(), "10-15", null, (short) 90);

        session = new WorkoutSession(sessionId, athlete, planId, "Spalle");
        todayLateral = session.addExercise(UUID.randomUUID(), planLateral.getId(), "Alzate laterali - braccio singolo");
        for (int n = 0; n < 4; n++) {
            todayLateral.addSet(UUID.randomUUID(), "10-15", null, (short) 90);
        }
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));

        // Dal più recente: i cavi il 12/10 (due serie spuntate e una no), i manubri il 05/10, i cavi il 01/10.
        UUID cablesLast = UUID.randomUUID();
        UUID dumbbells = UUID.randomUUID();
        UUID cablesBefore = UUID.randomUUID();
        List<PastSwapSet> past = new ArrayList<>();
        past.add(set(cablesLast, CABLES, "2026-10-12", 1, "12", "7.5", true));
        past.add(set(cablesLast, CABLES, "2026-10-12", 2, "10", "10", true));
        past.add(set(cablesLast, CABLES, "2026-10-12", 3, "10", "10", false));
        past.add(set(dumbbells, DUMBBELLS, "2026-10-05", 1, "12", "6", true));
        past.add(set(cablesBefore, CABLES, "2026-10-01", 1, "15", "5", true));
        when(sessions.pastSwapsOfPlan(eq(athlete), eq(planId), any(), any())).thenReturn(past);
    }

    private PastSwapSet set(UUID row, String name, String day, int position, String reps, String kg, boolean done) {
        return new PastSwapSet(planLateral.getId(), name, null, UUID.randomUUID(),
                Instant.parse(day + "T17:00:00Z"), row, (short) position, reps, new BigDecimal(kg), (short) 60, done);
    }

    @Test
    @DisplayName("propone ogni esercizio fatto al suo posto, il più recente prima, con le serie spuntate dell'ultima volta")
    void everyPastSwapIsOffered() {
        PastSwapOffer offer = service.pastSwaps(athlete, sessionId).get(todayLateral.getId());

        assertThat(offer.isAsking()).isTrue();
        assertThat(offer.planName()).isEqualTo("Alzate laterali - braccio singolo");
        assertThat(offer.options()).extracting(PastSwapOffer.Option::name).containsExactly(CABLES, DUMBBELLS);
        PastSwapOffer.Option cables = offer.options().get(0);
        assertThat(cables.when()).as("l'ultima volta, non la prima").isEqualTo(LocalDate.of(2026, 10, 12));
        assertThat(cables.sets()).as("le spuntate di quella volta").containsExactly(
                new SetFigures("12", new BigDecimal("7.5"), (short) 60), new SetFigures("10", new BigDecimal("10"), (short) 60));
        assertThat(cables.topWeightText(java.util.Locale.ITALIAN)).isEqualTo("10");
    }

    @Test
    @DisplayName("non chiede su una riga cominciata, tolta, già sostituita o già risposta")
    void itDoesNotAskTwice() {
        todayLateral.getSets().get(0).toggle();
        assertThat(service.pastSwaps(athlete, sessionId)).as("una serie spuntata").isEmpty();
        todayLateral.getSets().get(0).toggle();

        service.declinePastSwap(athlete, sessionId, todayLateral.getId());
        assertThat(todayLateral.getPastSwapAnswer()).isEqualTo(PastSwapAnswer.NO);
        assertThat(service.pastSwaps(athlete, sessionId)).as("ha detto no").isEmpty();
        assertThat(service.takePastSwap(athlete, sessionId, todayLateral.getId(), offerKey(CABLES)))
                .as("e dopo il no, un vecchio bottone non scrive").isFalse();
    }

    @Test
    @DisplayName("ripreso: il nome, i chili e le serie di allora, e la domanda passa a «per sempre?»; una chiave non proposta no")
    void takenWithTheLoadsOfThen() {
        String cables = offerKey(CABLES);
        assertThat(service.takePastSwap(athlete, sessionId, todayLateral.getId(), "name:panca")).isFalse();
        assertThat(todayLateral.getReplacedFrom()).isNull();

        assertThat(service.takePastSwap(athlete, sessionId, todayLateral.getId(), cables)).isTrue();

        assertThat(todayLateral.getExerciseName()).isEqualTo(CABLES);
        assertThat(todayLateral.getReplacedFrom()).isEqualTo("Alzate laterali - braccio singolo");
        assertThat(todayLateral.getSets()).as("due serie, come allora").hasSize(2);
        assertThat(todayLateral.getSets()).extracting(set -> set.getWeightKg().stripTrailingZeros().toPlainString())
                .containsExactly("7.5", "10");
        assertThat(todayLateral.countsForThePlan()).as("per ora solo oggi").isFalse();
        Map<UUID, PastSwapOffer> after = service.pastSwaps(athlete, sessionId);
        assertThat(after.get(todayLateral.getId()).isKeeping()).isTrue();
        assertThat(after.get(todayLateral.getId()).taken()).isEqualTo(CABLES);
    }

    @Test
    @DisplayName("«solo oggi» chiude la domanda; «per sempre» fa contare la riga per la scheda")
    void todayOrForever() {
        service.takePastSwap(athlete, sessionId, todayLateral.getId(), offerKey(CABLES));
        service.keepPastSwapToday(athlete, sessionId, todayLateral.getId());
        assertThat(todayLateral.getPastSwapAnswer()).isEqualTo(PastSwapAnswer.TODAY);
        assertThat(service.pastSwaps(athlete, sessionId)).isEmpty();
        assertThat(service.pastSwapForGood(athlete, sessionId, todayLateral.getId())).as("dopo «solo oggi»").isEmpty();

        todayLateral.answerPastSwap(PastSwapAnswer.TAKEN);
        WorkoutSessionService.ForGood good = service.pastSwapForGood(athlete, sessionId, todayLateral.getId()).orElseThrow();
        assertThat(good.planExerciseId()).isEqualTo(planLateral.getId());
        assertThat(good.name()).isEqualTo(CABLES);
        service.keptInThePlan(athlete, sessionId, todayLateral.getId());
        assertThat(todayLateral.getReplacedFrom()).isNull();
        assertThat(todayLateral.countsForThePlan()).as("a «Termina» i suoi chili vanno nella scheda").isTrue();
        assertThat(todayLateral.getPastSwapAnswer()).isEqualTo(PastSwapAnswer.FOREVER);
    }

    @Test
    @DisplayName("l'esercizio che la voce è già oggi non si propone")
    void theVoiceItselfIsNotOffered() {
        // Dopo «per sempre» la voce è i cavi: i cavi non si propongono più al loro posto.
        session = new WorkoutSession(sessionId, athlete, planId, "Spalle");
        WorkoutExerciseLog cables = session.addExercise(UUID.randomUUID(), planLateral.getId(), CABLES);
        cables.addSet(UUID.randomUUID(), "10", null, (short) 60);
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));

        assertThat(service.pastSwaps(athlete, sessionId).get(cables.getId()).options())
                .extracting(PastSwapOffer.Option::name).containsExactly(DUMBBELLS);
    }

    @Test
    @DisplayName("«per sempre nella scheda»: la voce prende il nome di oggi, e i carichi di prima della voce se ne vanno")
    void theScheduleTakesItForGood() {
        TrainingPlan plan = new TrainingPlan(planId, athlete, "Spalle");
        TrainingPlanExercise voice = plan.addExercise(UUID.randomUUID(), "Alzate laterali - braccio singolo", null);
        voice.addSet(UUID.randomUUID(), "10-15", new BigDecimal("8"), (short) 90);
        voice.setCoachRaiseStep(new BigDecimal("1"));
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        TrainingPlanService schedules = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                new GymCandidates(CATALOG), CatalogLinks.NO_HISTORY,
                mock(app.myono.repository.MacroCycleDayRepository.class));

        assertThat(schedules.replaceForGood(athlete, planId, UUID.randomUUID(), CABLES, null, "it"))
                .as("una voce che non c'è").isFalse();
        assertThat(schedules.replaceForGood(athlete, planId, voice.getId(), CABLES, null, "it")).isTrue();

        assertThat(voice.getName()).isEqualTo(CABLES);
        assertThat(voice.getSets().get(0).getWeightKg()).as("gli otto chili erano dell'altro esercizio").isNull();
        assertThat(voice.getSets().get(0).getReps()).as("il ritmo resta").isEqualTo("10-15");
        assertThat(voice.getCoachRaiseStepKg()).isNull();
    }

    private String offerKey(String name) {
        return app.myono.dto.ExerciseKey.ofLine(null, name, null).value();
    }
}
