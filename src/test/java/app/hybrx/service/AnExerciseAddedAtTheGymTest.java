package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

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
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class),
                mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class));

        plan = new TrainingPlan(planId, athlete, "Push Day");
        plan.addExercise(UUID.randomUUID(), "Panca piana", null)
                .addSet(UUID.randomUUID(), "8", null, (short) 90);
        session = new WorkoutSession(sessionId, athlete, planId, "Push Day");

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    private WorkoutExerciseLog added() {
        assertThat(session.getExercises()).hasSize(1);
        return session.getExercises().get(0);
    }

    /**
     * <b>Nasce come nasce sulla scheda</b>: «Nuovo esercizio», una serie vuota, non spuntata.
     *
     * <p><i>"La funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio
     * quando stai creando la scheda, identico."</i> Qui si passava per un modulo — nome, le serie
     * riga per riga, un invio — e il nome è lo stesso di là perché è la stessa costante: due
     * costanti con lo stesso testo restano uguali solo finché nessuno tocca la prima.
     *
     * <p>Non spuntata: la serie è quello che si sta per fare, e la spunta la mette l'atleta quando
     * è andata. Una serie e non zero: una carta senza righe è una carta su cui il primo gesto è
     * sempre lo stesso.
     */
    @Test
    @DisplayName("nasce \"Nuovo esercizio\" con una serie vuota, come sulla scheda")
    void itIsBornTheWayTheBuilderMakesOne() {
        service.addExercise(athlete, sessionId);

        WorkoutExerciseLog exercise = added();
        assertThat(exercise.getExerciseName())
                .as("lo stesso nome del costruttore, dalla stessa costante")
                .isEqualTo(TrainingPlanService.NEW_EXERCISE_NAME);
        assertThat(exercise.getSets()).hasSize(1);
        assertThat(exercise.getSets().get(0).getReps()).isNull();
        assertThat(exercise.getSets().get(0).isCompleted()).isFalse();
    }

    /**
     * Le colonne del piano restano vuote: un esercizio che la scheda non nomina non ha un piano da
     * cui discostarsi, e seminarle con quello che è stato appena fatto lo farebbe leggere come
     * «eseguito alla lettera» — che è l'opposto di vero.
     */
    @Test
    @DisplayName("e senza un piano da cui discostarsi")
    void itHasNoPlannedFiguresToDeviateFrom() {
        service.addExercise(athlete, sessionId);

        assertThat(added().getSets().get(0).getPlannedReps()).isNull();
        assertThat(added().getSets().get(0).getPlannedWeightKg()).isNull();
        assertThat(added().getSets().get(0).getPlannedRestSeconds()).isNull();
    }

    /**
     * <b>Aggiungerlo non tocca la scheda</b>, e non c'è nessuna casella che lo faccia: se tenerlo o
     * no lo chiede il cartello di fine allenamento, per tutti insieme. C'è stata una casella
     * «aggiungilo anche alla scheda» su quel modulo, e chiedeva la stessa identica cosa —
     * <i>"alla fine ti chiederemo quali di questi tenere nella scheda, che senso ha avere la
     * checkbox se tanto lo scelgo dopo?"</i>.
     *
     * <p>Prima di essere inutile era sbagliata: la voce spuntata nasceva già collegata al piano, e
     * una riga collegata spariva dall'elenco di fine allenamento senza spegnere la domanda — il
     * cartello «tieni questi?» compariva sopra un elenco vuoto.
     */
    @Test
    @DisplayName("aggiungerlo non scrive niente nella scheda: quello lo chiede la fine")
    void addingItLeavesTheScheduleAlone() {
        service.addExercise(athlete, sessionId);

        assertThat(plan.getExercises()).hasSize(1);
        assertThat(added().getPlanExerciseId())
                .as("non collegato: e' cio' che lo fa offrire alla fine")
                .isNull();
    }

    /**
     * <b>E nello storico resta scritto che era un esercizio aggiunto in palestra</b>, anche dopo che
     * l'atleta ha risposto di sì alla domanda di fine allenamento: è come è nato, e non cambia più.
     */
    @Test
    @DisplayName("nello storico resta \"aggiunto durante l'allenamento\", anche se e' stato tenuto")
    void theHistoryKeepsSayingItWasAddedAtTheGym() {
        service.addExercise(athlete, sessionId);
        session.finish();
        service.adoptIntoPlan(athlete, sessionId, List.of(added().getId()));

        assertThat(added().isAddedDuringSession())
                .as("collegato alla scheda, e comunque nato in palestra")
                .isTrue();
        assertThat(added().getPlanExerciseId())
                .as("tenuto: adesso la scheda ce l'ha")
                .isNotNull();
    }

    /**
     * <b>Il cartello e il suo elenco vengono dallo stesso conto</b>, e devono restare lo stesso.
     *
     * <p>Se comparire lo decide {@code WorkoutSession.awaitingAdoption()} e cosa elencare lo decide
     * {@code WorkoutSessionView.addedExercises()}, basta un filtro in più da una parte sola per
     * avere la domanda «tieni questi nella scheda?» sopra a un elenco vuoto. È successo: la
     * casella «aggiungilo anche alla scheda» collegava subito la riga al piano, e una riga
     * collegata spariva dall'elenco senza spegnere la domanda.
     */
    @Test
    @DisplayName("il cartello di fine allenamento non compare mai sopra a un elenco vuoto")
    void theQuestionAndItsListAgree() {
        service.addExercise(athlete, sessionId);
        session.finish();

        assertThat(session.awaitingAdoption())
                .as("lo stesso conto di quello che l'elenco disegna")
                .isEqualTo(!service.find(athlete, sessionId).orElseThrow()
                        .addedExercises().isEmpty());
    }

    /**
     * <b>Senza la scheda la domanda non si fa</b> (26/09). Eliminata a seduta aperta, la seduta la
     * perde ({@code plan_id ON DELETE SET NULL}), e «Terrai questi nella scheda?» compariva lo
     * stesso: «Tieni quelli spuntati» non teneva niente ({@code adoptIntoPlan} filtra le sedute
     * senza scheda) e non lo diceva. Riprodotto nel browser prima della correzione. È la prova che il
     * piano chiamava {@code AQuestionNeedsItsSchedule}: qui, accanto alle altre condizioni della
     * domanda, perché con quel nome surefire non l'avrebbe mai eseguita.
     */
    @Test
    @DisplayName("una seduta la cui scheda non c'e' piu' non chiede quali esercizi tenere")
    void noScheduleNoQuestion() {
        WorkoutSession orphan = new WorkoutSession(UUID.randomUUID(), athlete, null, "Push Day");
        orphan.addExercise(UUID.randomUUID(), null, "Croci ai cavi");
        orphan.finish();

        assertThat(orphan.awaitingAdoption()).isFalse();
        session.addExercise(UUID.randomUUID(), null, "Croci ai cavi");
        session.finish();
        assertThat(session.awaitingAdoption()).as("con la scheda, si'").isTrue();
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
