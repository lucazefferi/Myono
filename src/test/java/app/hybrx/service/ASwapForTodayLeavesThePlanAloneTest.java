package app.hybrx.service;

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

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>«Sostituisci per oggi con un altro esercizio»</b> (Luca, 08/10): un'altra macchina o un altro esercizio, con carichi
 * e profili di resistenza diversi ma lo stesso bersaglio muscolare, <i>solo per quella volta</i>.
 *
 * <p>Le alternative sono quelle di «Sostituisci» sulla scheda ({@link GymCandidates#similarTo}, Java, nessun modello).
 * Quello che si rompe senza far rumore è «solo per quella volta»: la scheda non cambia, i carichi della macchina di prima
 * non restano sulla nuova, e il server non crede all'id del modulo.
 */
class ASwapForTodayLeavesThePlanAloneTest {

    private static final String SQUAT = "Barbell_Squat";
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(new ObjectMapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);

    private final UUID athlete = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkoutSessionService service;
    private WorkoutSession session;
    private TrainingPlanExercise planSquat;
    private WorkoutExerciseLog todaySquat;

    @BeforeEach
    void aSquatDay() {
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
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), CANDIDATES);

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Gambe A");
        planSquat = plan.addExercise(UUID.randomUUID(), "Squat con bilanciere", null);
        planSquat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);

        session = new WorkoutSession(sessionId, athlete, planId, "Gambe A");
        todaySquat = session.addExercise(UUID.randomUUID(), planSquat.getId(), "Squat con bilanciere");
        todaySquat.linkToCatalog(SQUAT);
        todaySquat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
        when(sessions.findByUserIdAndPlanIdAndFinishedAtIsNotNullOrderByStartedAtDesc(
                any(), any(), any())).thenReturn(List.of());
    }

    @Test
    @DisplayName("le alternative sono i simili del catalogo, e l'esercizio di oggi non si propone a se stesso")
    void theOptionsAreTheCatalogueSimilarOnes() {
        TodaySwapOf first = new TodaySwapOf(service.todaySwapsFor(athlete, sessionId, todaySquat.getId()));

        assertThat(first.options()).extracting(CatalogExercise::id)
                .containsExactlyElementsOf(CANDIDATES.similarTo(SQUAT).stream().map(CatalogExercise::id).toList());

        service.swapToday(athlete, sessionId, todaySquat.getId(), first.options().get(0).id(), "it");
        TodaySwapOf second = new TodaySwapOf(service.todaySwapsFor(athlete, sessionId, todaySquat.getId()));

        assertThat(second.swap().replacedFrom()).isEqualTo("Squat con bilanciere");
        assertThat(second.options()).as("le alternative restano quelle dell'esercizio della scheda, tranne quella già scelta")
                .extracting(CatalogExercise::id).doesNotContain(first.options().get(0).id())
                .hasSize(first.options().size() - 1);
    }

    @Test
    @DisplayName("sostituito: il nome nella lingua, i carichi della macchina di prima no, la scheda non cambia")
    void theSwapIsForTodayOnly() {
        CatalogExercise chosen = CANDIDATES.similarTo(SQUAT).get(1);

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), chosen.id(), "en")).isTrue();

        assertThat(todaySquat.getExerciseName()).isEqualTo(chosen.nameEn());
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).as("cento chili di un'altra macchina").isNull();
        assertThat(todaySquat.getSets().get(0).getReps()).as("il ritmo resta").isEqualTo("5");
        assertThat(planSquat.getName()).isEqualTo("Squat con bilanciere");
        assertThat(planSquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
        assertThat(todaySquat.countsForThePlan()).as("quello che si fa non si riscrive sulla scheda").isFalse();

        // Una seconda scelta parte sempre dall'esercizio della scheda, e «rimetti» torna a lui con i suoi carichi.
        CatalogExercise another = CANDIDATES.similarTo(SQUAT).get(2);
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), another.id(), "it")).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo(another.nameIt());
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it")).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getReplacedFrom()).isNull();
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("un id che non è fra le alternative, un esercizio senza catalogo, o la seduta di un altro non scrivono niente")
    void anythingElseWritesNothing() {
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), "Barbell_Bench_Press_-_Medium_Grip", "it"))
                .as("un radio cambiato a mano").isFalse();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), SQUAT, "it"))
                .as("lui stesso non è un'alternativa").isFalse();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it"))
                .as("niente da rimettere").isFalse();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getReplacedFrom()).isNull();

        WorkoutExerciseLog mine = session.addExercise(UUID.randomUUID(), null, "Il mio circuito");
        mine.addSet(UUID.randomUUID(), "10", null, (short) 60);
        assertThat(service.swapToday(athlete, sessionId, mine.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(), "it"))
                .as("un nome scritto a mano non ha un movimento noto").isFalse();
        assertThat(service.todaySwapsFor(athlete, sessionId, mine.getId())).get()
                .satisfies(swap -> assertThat(swap.options()).isEmpty());

        UUID someoneElse = UUID.randomUUID();
        assertThat(service.todaySwapsFor(someoneElse, sessionId, todaySquat.getId())).isEmpty();
        assertThat(service.swapToday(someoneElse, sessionId, todaySquat.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(),
                "it")).isFalse();
    }

    @Test
    @DisplayName("un esercizio scritto a mano, fuori dal catalogo: resta com'è scritto, i carichi no, e si rimette quello di prima")
    void aFreeNameTakesThePlaceToo() {
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "  la mia   macchina  hammer ", null))
                .isTrue();

        assertThat(todaySquat.getExerciseName()).as("un nome libero, un esercizio a sé: la prima lettera grande")
                .isEqualTo("La mia macchina hammer");
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isNull();
        assertThat(todaySquat.getSets().get(0).getReps()).isEqualTo("5");
        assertThat(todaySquat.countsForThePlan()).isFalse();
        assertThat(planSquat.getName()).isEqualTo("Squat con bilanciere");

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it")).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("un nome che il catalogo conosce si salva con il nome standard; vuoto, uguale o di un altro non scrive")
    void aKnownNameIsStandardisedAndNothingElseWrites() {
        CatalogExercise goblet = CANDIDATES.similarTo(SQUAT).stream()
                .filter(option -> option.nameIt().equals("Goblet squat")).findFirst().orElseThrow();

        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "goblet SQUAT", null)).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo(goblet.nameIt());

        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "goblet squat", null))
                .as("uguale a quello che c'è").isFalse();
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "   ", null)).as("vuoto").isFalse();
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), null, null)).isFalse();
        assertThat(service.swapTodayToName(UUID.randomUUID(), sessionId, todaySquat.getId(), "Altro", null))
                .as("la seduta di un altro").isFalse();
        assertThat(todaySquat.getExerciseName()).isEqualTo(goblet.nameIt());

        service.finish(athlete, sessionId);
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Altro", null))
                .as("seduta finita").isFalse();
    }

    @Test
    @DisplayName("a seduta finita non si sostituisce più niente")
    void aFinishedWorkoutIsNotChanged() {
        service.finish(athlete, sessionId);

        assertThat(service.todaySwapsFor(athlete, sessionId, todaySquat.getId())).isEmpty();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(),
                "it")).isFalse();
        assertThat(todaySquat.getReplacedFrom()).isNull();
    }

    /** Il foglio e le sue alternative, per leggere meno ripetendo l'Optional. */
    private record TodaySwapOf(WorkoutSessionService.TodaySwap swap) {

        TodaySwapOf(Optional<WorkoutSessionService.TodaySwap> found) {
            this(found.orElseThrow());
        }

        List<CatalogExercise> options() {
            return swap.options();
        }
    }
}
