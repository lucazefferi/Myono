package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.dto.SetFields;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * Un esercizio aggiunto in palestra: con le sue serie, e con la scelta di tenerlo o no.
 *
 * <p><b>Chiesto così:</b> <i>"quando aggiungo un nuovo esercizio in scheda già in corso non mi
 * permette di aggiungere le serie, il meccanismo deve essere lo stesso dello step 3 del builder
 * schede, devo poter decidere se aggiungerlo alla scheda o solo per questa volta, ovviamente nello
 * storico devo vedere che era un esercizio aggiunto durante l'allenamento"</i>.
 *
 * <p>Tre cose in una frase, e la terza è la meno ovvia: <b>«aggiunto durante l'allenamento» e
 * «collegato alla scheda» sono due domande diverse</b>. Si leggevano dalla stessa colonna — nessun
 * {@code planExerciseId} voleva dire tutte e due — e finché l'unico modo di tenere un esercizio era
 * la domanda di fine seduta nessuno se ne accorgeva: rispondendo «sì» la riga veniva collegata e da
 * quel momento lo storico la rileggeva come un esercizio previsto. Cioè il segno che si voleva
 * vedere spariva proprio rispondendo di sì.
 */
class AnExerciseAddedAtTheGymTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSession session;
    private TrainingPlan plan;

    @BeforeEach
    void setUp() {
        WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
        TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(org.mockito.ArgumentMatchers.any(UUID.class)))
                .thenReturn(java.time.ZoneId.of("Europe/Rome"));

        service = new WorkoutSessionService(sessions, plans, ids, mock(GymCoachService.class),
                mock(InAppWorkoutHistory.class), clock, mock(TransactionTemplate.class),
                new LoadProgression(), mock(SelfReportNotes.class));

        plan = new TrainingPlan(planId, athlete, "Push Day");
        plan.addExercise(UUID.randomUUID(), "Panca piana", null)
                .addSet(UUID.randomUUID(), "8", null, (short) 90);
        session = new WorkoutSession(sessionId, athlete, planId, "Push Day");

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    private static List<SetFields> sets(String... reps) {
        return java.util.Arrays.stream(reps)
                .map(r -> new SetFields(r, new BigDecimal("20"), (short) 60))
                .toList();
    }

    private WorkoutExerciseLog added() {
        assertThat(session.getExercises()).hasSize(1);
        return session.getExercises().get(0);
    }

    /**
     * Le serie arrivano con l'esercizio, e arrivano <b>non spuntate</b>: i numeri scritti nel modulo
     * sono quello che si sta per fare, e la spunta la mette l'atleta quando la serie è andata — come
     * per ogni altra riga di quella schermata.
     */
    @Test
    @DisplayName("nasce con le serie scritte nel modulo, non spuntate")
    void itIsBornWithTheSetsThatWereTypedIn() {
        service.addExercise(athlete, sessionId, "Lat machine", sets("10", "8"), false);

        WorkoutExerciseLog exercise = added();
        assertThat(exercise.getExerciseName()).isEqualTo("Lat machine");
        assertThat(exercise.getSets()).hasSize(2);
        assertThat(exercise.getSets().get(0).getReps()).isEqualTo("10");
        assertThat(exercise.getSets().get(0).isCompleted()).isFalse();
        assertThat(exercise.getSets().get(1).getReps()).isEqualTo("8");
    }

    /**
     * Le colonne del piano restano vuote: un esercizio che la scheda non nomina non ha un piano da
     * cui discostarsi, e seminarle con quello che è stato appena fatto lo farebbe leggere come
     * «eseguito alla lettera» — che è l'opposto di vero.
     */
    @Test
    @DisplayName("e senza un piano da cui discostarsi")
    void itHasNoPlannedFiguresToDeviateFrom() {
        service.addExercise(athlete, sessionId, "Lat machine", sets("10"), false);

        assertThat(added().getSets().get(0).getPlannedReps()).isNull();
        assertThat(added().getSets().get(0).getPlannedWeightKg()).isNull();
        assertThat(added().getSets().get(0).getPlannedRestSeconds()).isNull();
    }

    /** Un modulo mandato senza righe non lascia una carta su cui non si può segnare niente. */
    @Test
    @DisplayName("senza nessuna riga scritta, una serie vuota")
    void withoutRowsItStillGetsOne() {
        service.addExercise(athlete, sessionId, "Lat machine", List.of(), false);

        assertThat(added().getSets()).hasSize(1);
        assertThat(added().getSets().get(0).getReps()).isNull();
    }

    /**
     * «Solo per questa volta»: nella scheda non finisce niente, e la domanda di fine allenamento lo
     * offrirà comunque — è la strada per chi decide dopo.
     */
    @Test
    @DisplayName("solo per oggi: la scheda non cambia, e la domanda alla fine resta")
    void onlyForTodayLeavesTheScheduleAlone() {
        service.addExercise(athlete, sessionId, "Lat machine", sets("10"), false);

        assertThat(plan.getExercises()).hasSize(1);
        assertThat(added().getPlanExerciseId())
                .as("non collegato: e' cio' che lo fa offrire alla fine")
                .isNull();
    }

    /**
     * «Aggiungilo anche alla scheda»: la voce nasce nel piano con le stesse serie, e la riga di oggi
     * le viene collegata — che è anche ciò che impedisce alla domanda di fine allenamento di
     * richiederlo una seconda volta.
     */
    @Test
    @DisplayName("anche nella scheda: la voce nasce li', con le stesse serie, e non viene richiesto")
    void keepingItWritesItIntoTheSchedule() {
        service.addExercise(athlete, sessionId, "Lat machine", sets("10", "8"), true);

        assertThat(plan.getExercises()).hasSize(2);
        var nuovo = plan.getExercises().get(1);
        assertThat(nuovo.getName()).isEqualTo("Lat machine");
        assertThat(nuovo.getSets()).hasSize(2);
        assertThat(nuovo.getSets().get(0).getReps()).isEqualTo("10");
        assertThat(added().getPlanExerciseId())
                .as("collegato, quindi la domanda di fine allenamento non lo offre")
                .isEqualTo(nuovo.getId());
    }

    /**
     * <b>E nello storico resta scritto che era un esercizio aggiunto in palestra</b>, anche quando è
     * stato tenuto: è come è nato, e non cambia più.
     */
    @Test
    @DisplayName("nello storico resta \"aggiunto durante l'allenamento\", anche se e' stato tenuto")
    void theHistoryKeepsSayingItWasAddedAtTheGym() {
        service.addExercise(athlete, sessionId, "Lat machine", sets("10"), true);

        assertThat(added().isAddedDuringSession())
                .as("collegato alla scheda, e comunque nato in palestra")
                .isTrue();
        assertThat(added().getPlanExerciseId()).isNotNull();
    }

    /** Un esercizio copiato dalla scheda all'avvio non lo è, e non deve diventarlo. */
    @Test
    @DisplayName("un esercizio venuto dalla scheda non e' \"aggiunto\"")
    void aPlannedExerciseIsNotMarked() {
        WorkoutExerciseLog planned =
                session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");

        assertThat(planned.isAddedDuringSession()).isFalse();
    }
}
