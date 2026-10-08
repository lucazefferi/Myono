package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.model.WorkoutSetLog;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.service.WorkoutSessionService.ExerciseSave;
import app.hybrx.util.IdGenerator;

/**
 * Un numero che il server non prende non scrive niente, sul servizio vero (26/09).
 *
 * <p>Riprodotto nel browser prima della correzione, sull'app di prova: 62,5 kg nella prima serie,
 * «1025» nel campo (un 102,5 senza virgola), l'uscita da quel campo si fermava in silenzio; poi un 7
 * nelle ripetizioni e l'uscita da lì - un campo senza {@code hx-validate} - mandava il modulo intero,
 * e {@code weight_kg} diventava {@code NULL}. Lo stesso con «abc», e con 5000 in una richiesta fatta
 * a mano. La regola del foglio della scheda ({@code TrainingPlanService.refusalOf}) vale anche qui: un
 * rifiuto non scrive niente, né i numeri giusti accanto, né la spunta, né il nome. Vuoto resta
 * permesso: è una serie a corpo libero. E la seduta chiusa sotto la pagina non è un rifiuto
 * dell'input (critica del server, E3): è {@code NOT_OPEN}, e la pagina lo dice in un altro modo.
 */
class AFigureTheServerCannotTakeWritesNothingTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final WorkoutSession session = new WorkoutSession(sessionId, athlete, UUID.randomUUID(), "Forza B");
    private final WorkoutExerciseLog added =
            session.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME);
    private final WorkoutSetLog first = added.addSet(UUID.randomUUID(), "8", new BigDecimal("62.5"), (short) 90);
    private final WorkoutSetLog second = added.addSet(UUID.randomUUID(), "8", new BigDecimal("62.5"), (short) 90);
    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final GymCoachService coach = mock(GymCoachService.class);

    private WorkoutSessionService service() {
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        return new WorkoutSessionService(sessions, mock(TrainingPlanRepository.class),
                mock(IdGenerator.class), coach, mock(InAppWorkoutHistory.class),
                TestClocks.utc(), new TransactionTemplate(mock(PlatformTransactionManager.class)),
                new LoadProgression(), mock(SelfReportNotes.class), mock(DailyCheckInService.class),
                mock(HeavyLegs.class), mock(ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.hybrx.service.GymCandidates.class));
    }

    /** Il modulo come lo manda il browser: le tre caselle di ogni serie, con un valore cambiato. */
    private Map<String, String> form(String weightOfFirst, String restOfFirst) {
        Map<String, String> fields = new HashMap<>();
        fields.put("_csrf", "x");
        fields.put("reps-" + first.getId(), "7");
        fields.put("weight-" + first.getId(), weightOfFirst);
        fields.put("rest-" + first.getId(), restOfFirst);
        fields.put("reps-" + second.getId(), "6");
        fields.put("weight-" + second.getId(), "65");
        fields.put("rest-" + second.getId(), "120");
        return fields;
    }

    @ParameterizedTest(name = "«{0}» nel carico")
    @ValueSource(strings = {"1025", "abc", "-1", "5000", "62,5,1", "62,555", "1000,5", "1e2"})
    @DisplayName("un carico che il server non prende: niente scritto, né la spunta né il nome")
    void anUnreadableLoadWritesNothing(String typed) {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form(typed, "90"),
                first.getId(), "Farmer walk", null);

        assertThat(saved).isEqualTo(ExerciseSave.REFUSED);
        assertThat(first.getWeightKg()).as("il carico di prima resta").isEqualByComparingTo("62.5");
        assertThat(first.getReps()).as("e le ripetizioni accanto non si scrivono").isEqualTo("8");
        assertThat(second.getWeightKg()).as("né l'altra serie").isEqualByComparingTo("62.5");
        assertThat(first.isCompleted()).as("né la spunta").isFalse();
        assertThat(added.getExerciseName()).as("né il nome").isEqualTo(TrainingPlanService.NEW_EXERCISE_NAME);
    }

    /**
     * Il difetto P4 alla lettera: nessuna spunta e nessun nome, solo l'uscita da un campo - le
     * ripetizioni - che manda il modulo intero con «1025» nel carico accanto. Le prove sopra
     * passavano tutte una spunta, e un servizio che rifiutava solo con la spunta era verde
     * (verifica delle prove, V1).
     */
    @ParameterizedTest(name = "«{0}» nel carico, uscendo da un campo")
    @ValueSource(strings = {"1025", "abc", "62,5,1"})
    @DisplayName("l'uscita da un campo con un carico che il server non prende: niente scritto")
    void leavingAFieldWithAnUnreadableLoadWritesNothing(String typed) {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form(typed, "90"),
                null, null, null);

        assertThat(saved).isEqualTo(ExerciseSave.REFUSED);
        assertThat(first.getWeightKg()).as("il 62,5 non diventa NULL").isEqualByComparingTo("62.5");
        assertThat(first.getReps()).as("e il 7 delle ripetizioni non si scrive").isEqualTo("8");
        assertThat(second.getWeightKg()).isEqualByComparingTo("62.5");
    }

    @ParameterizedTest(name = "«{0}» nel recupero, uscendo da un campo")
    @ValueSource(strings = {"1,5", "60.0", "6e1", "3601"})
    @DisplayName("l'uscita da un campo con un recupero che il server non prende: niente scritto")
    void leavingAFieldWithAnUnreadableRestWritesNothing(String typed) {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form("62.5", typed),
                null, null, null);

        assertThat(saved).isEqualTo(ExerciseSave.REFUSED);
        assertThat(first.getRestSeconds()).as("«1,5» non diventa 15, «60.0» non diventa niente")
                .isEqualTo((short) 90);
        assertThat(first.getReps()).isEqualTo("8");
    }

    /**
     * Un modulo che porta di una serie solo il carico non azzera le ripetizioni e il recupero
     * (verifica del server, D4): la pagina manda sempre i tre campi, una richiesta scritta a mano no.
     */
    @Test
    @DisplayName("un campo che il modulo non manda resta com'era")
    void aFieldNotSentKeepsItsValue() {
        Map<String, String> onlyTheLoad = Map.of("weight-" + first.getId(), "70");

        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), onlyTheLoad, null, null, null);

        assertThat(saved).isEqualTo(ExerciseSave.SAVED);
        assertThat(first.getWeightKg()).isEqualByComparingTo("70");
        assertThat(first.getReps()).as("le ripetizioni che non sono arrivate").isEqualTo("8");
        assertThat(first.getRestSeconds()).as("e il recupero").isEqualTo((short) 90);
        assertThat(second.getWeightKg()).as("e la serie che non c'era").isEqualByComparingTo("62.5");
    }

    @ParameterizedTest(name = "«{0}» nel recupero")
    @ValueSource(strings = {"abc", "-1", "3601", "90.5", "60.0", "6e1", "1,5", "+60"})
    @DisplayName("un recupero che il server non prende: niente scritto")
    void anUnreadableRestWritesNothing(String typed) {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form("62.5", typed),
                first.getId(), null, null);

        assertThat(saved).isEqualTo(ExerciseSave.REFUSED);
        assertThat(first.getRestSeconds()).isEqualTo((short) 90);
        assertThat(first.getReps()).isEqualTo("8");
        assertThat(first.isCompleted()).isFalse();
    }

    @ParameterizedTest(name = "«{0}»")
    @ValueSource(strings = {"62,5", "62.5", " 62,50 "})
    @DisplayName("62,5 con la virgola o con il punto si salva come 62,5, e con lui tutto il resto")
    void theCommaAndThePointBothRead(String typed) {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form(typed, "90"),
                first.getId(), null, null);

        assertThat(saved).isEqualTo(ExerciseSave.SAVED);
        assertThat(first.getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(first.getReps()).isEqualTo("7");
        assertThat(second.getWeightKg()).isEqualByComparingTo("65");
        assertThat(first.isCompleted()).isTrue();
    }

    @Test
    @DisplayName("un carico vuoto resta permesso: una serie a corpo libero")
    void anEmptyLoadIsBodyweight() {
        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form("", ""),
                null, null, null);

        assertThat(saved).isEqualTo(ExerciseSave.SAVED);
        assertThat(first.getWeightKg()).isNull();
        assertThat(first.getRestSeconds()).isNull();
    }

    @Test
    @DisplayName("su una seduta chiusa non è un rifiuto dell'input: NOT_OPEN, e niente scritto")
    void aClosedWorkoutIsNotARefusal() {
        session.finish();

        ExerciseSave saved = service().saveExercise(athlete, sessionId, added.getId(), form("70", "90"),
                first.getId(), null, null);

        assertThat(saved).as("anche con i numeri giusti: la pagina dice «già chiuso», non «numero sbagliato»")
                .isEqualTo(ExerciseSave.NOT_OPEN);
        assertThat(first.getWeightKg()).isEqualByComparingTo("62.5");
        assertThat(first.isCompleted()).isFalse();
    }

    @Test
    @DisplayName("una seduta che non è dell'atleta, o non c'è più: NOT_OPEN")
    void somebodyElsesIsNotOpen() {
        WorkoutSessionService service = service();
        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.empty());

        assertThat(service.saveExercise(athlete, sessionId, added.getId(), form("1025", "90"), null, null, null))
                .isEqualTo(ExerciseSave.NOT_OPEN);
    }

    /**
     * «Chiedi al coach», la conferma e il rifiuto del carico alzato su una seduta chiusa sotto la
     * pagina (critica del server, E2): il coach si pagava e scriveva il commento, e «tieni il
     * precedente» riportava giù i carichi di serie già riscritte nella scheda da «Termina».
     */
    @Test
    @DisplayName("su una seduta chiusa il coach non si chiama, e il carico alzato non si tocca")
    void aClosedWorkoutSpendsNothingAndLowersNothing() {
        added.suggestRaise(new BigDecimal("2.5"));
        session.finish();
        WorkoutSessionService service = service();

        assertThat(service.requestExerciseFeedback(athlete, sessionId, added.getId())).isEmpty();
        verify(coach, never()).exerciseFeedback(any(), any());
        verify(coach, never()).exerciseContext(any());

        service.declineRaise(athlete, sessionId, added.getId());
        assertThat(first.getWeightKg()).as("il carico alzato resta").isEqualByComparingTo("65");
        assertThat(added.wasRaisedByCoach()).isTrue();

        service.confirmRaise(athlete, sessionId, added.getId());
        assertThat(added.isRaisePending()).as("e la conferma non si scrive").isTrue();
    }
}
