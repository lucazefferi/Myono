package app.myono.service;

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

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.WorkoutExerciseLog;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.service.WorkoutSessionService.TodayFigures;
import app.myono.util.IdGenerator;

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
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);

    private static final TodayFigures NONE = TodayFigures.NONE;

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
                .thenReturn(app.myono.dto.GymCoachReply.unavailable("gym.coach.unavailable"));

        service = new WorkoutSessionService(sessions, plans, ids, coach,
                mock(InAppWorkoutHistory.class), TestClocks.utc(), transactions,
                new LoadProgression(), mock(SelfReportNotes.class),
                mock(DailyCheckInService.class), mock(HeavyLegs.class),
                mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(CATALOG),
                mock(GymPain.class), CANDIDATES);

        TrainingPlan plan = new TrainingPlan(planId, athlete, "Gambe A");
        planSquat = plan.addExercise(UUID.randomUUID(), "Squat con bilanciere", null);
        planSquat.linkToCatalog(SQUAT, app.myono.model.CatalogLinkedBy.CHOICE);
        planSquat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);

        session = new WorkoutSession(sessionId, athlete, planId, "Gambe A");
        todaySquat = session.addExercise(UUID.randomUUID(), planSquat.getId(), "Squat con bilanciere");
        todaySquat.linkToCatalog(SQUAT);
        todaySquat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 120);

        when(sessions.findByIdAndUserId(sessionId, athlete)).thenReturn(Optional.of(session));
        when(plans.findByIdAndUserId(planId, athlete)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("le alternative sono i simili del catalogo, e l'esercizio di oggi non si propone a se stesso")
    void theOptionsAreTheCatalogueSimilarOnes() {
        TodaySwapOf first = new TodaySwapOf(service.todaySwapsFor(athlete, sessionId, todaySquat.getId()));

        assertThat(first.options()).extracting(CatalogExercise::id)
                .containsExactlyElementsOf(CANDIDATES.similarTo(SQUAT).stream().map(CatalogExercise::id).toList());

        service.swapToday(athlete, sessionId, todaySquat.getId(), first.options().get(0).id(), "it", NONE);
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

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), chosen.id(), "en", NONE)).isTrue();

        assertThat(todaySquat.getExerciseName()).isEqualTo(chosen.nameEn());
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).as("cento chili di un'altra macchina").isNull();
        assertThat(todaySquat.getSets().get(0).getReps()).as("il ritmo resta").isEqualTo("5");
        assertThat(planSquat.getName()).isEqualTo("Squat con bilanciere");
        assertThat(planSquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
        assertThat(todaySquat.countsForThePlan()).as("quello che si fa non si riscrive sulla scheda").isFalse();

        // Una seconda scelta parte sempre dall'esercizio della scheda, e «rimetti» torna a lui con i suoi carichi.
        CatalogExercise another = CANDIDATES.similarTo(SQUAT).get(2);
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), another.id(), "it", NONE)).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo(another.nameIt());
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it", NONE)).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getReplacedFrom()).isNull();
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("un id contato in un altro modo, un esercizio senza catalogo, o la seduta di un altro non scrivono niente")
    void anythingElseWritesNothing() {
        // Dal 25/11 «O cerca fra tutti» accetta ogni esercizio contato a ripetizioni come lo squat
        // (ReplacingSearchesTheWholeCatalogTest); il plank, contato a secondi, no.
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), "Plank", "it", NONE))
                .as("un radio cambiato a mano, contato a secondi").isFalse();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), SQUAT, "it", NONE))
                .as("lui stesso non è un'alternativa").isFalse();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it", NONE))
                .as("niente da rimettere").isFalse();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getReplacedFrom()).isNull();

        WorkoutExerciseLog mine = session.addExercise(UUID.randomUUID(), null, "Il mio circuito");
        mine.addSet(UUID.randomUUID(), "10", null, (short) 60);
        assertThat(service.swapToday(athlete, sessionId, mine.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(), "it", NONE))
                .as("un nome scritto a mano non ha un movimento noto").isFalse();
        assertThat(service.todaySwapsFor(athlete, sessionId, mine.getId())).get()
                .satisfies(swap -> assertThat(swap.options()).isEmpty());

        UUID someoneElse = UUID.randomUUID();
        assertThat(service.todaySwapsFor(someoneElse, sessionId, todaySquat.getId())).isEmpty();
        assertThat(service.swapToday(someoneElse, sessionId, todaySquat.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(),
                "it", NONE)).isFalse();
    }

    @Test
    @DisplayName("un esercizio scritto a mano, fuori dal catalogo: resta com'è scritto, i carichi no, e si rimette quello di prima")
    void aFreeNameTakesThePlaceToo() {
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "  la mia   macchina  hammer ", null, NONE))
                .isTrue();

        assertThat(todaySquat.getExerciseName()).as("un nome libero, un esercizio a sé: la prima lettera grande")
                .isEqualTo("La mia macchina hammer");
        assertThat(todaySquat.getReplacedFrom()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isNull();
        assertThat(todaySquat.getSets().get(0).getReps()).isEqualTo("5");
        assertThat(todaySquat.countsForThePlan()).isFalse();
        assertThat(planSquat.getName()).isEqualTo("Squat con bilanciere");

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it", NONE)).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
    }

    @Test
    @DisplayName("un nome che il catalogo conosce si salva con il nome standard; vuoto, uguale o di un altro non scrive")
    void aKnownNameIsStandardisedAndNothingElseWrites() {
        CatalogExercise goblet = CANDIDATES.similarTo(SQUAT).stream()
                .filter(option -> option.nameIt().equals("Goblet squat")).findFirst().orElseThrow();

        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "goblet SQUAT", null, NONE)).isTrue();
        assertThat(todaySquat.getExerciseName()).isEqualTo(goblet.nameIt());

        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "goblet squat", null, NONE))
                .as("uguale a quello che c'è").isFalse();
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "   ", null, NONE)).as("vuoto").isFalse();
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), null, null, NONE)).isFalse();
        assertThat(service.swapTodayToName(UUID.randomUUID(), sessionId, todaySquat.getId(), "Altro", null, NONE))
                .as("la seduta di un altro").isFalse();
        assertThat(todaySquat.getExerciseName()).isEqualTo(goblet.nameIt());

        service.finish(athlete, sessionId);
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Altro", null, NONE))
                .as("seduta finita").isFalse();
    }

    @Test
    @DisplayName("i numeri di oggi: quante serie, rip, carico, recupero; non si ricordano né per il trend né per la prossima volta né per la scheda")
    void todaysFiguresAreNotRemembered() {
        assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Hammer strength", null,
                new TodayFigures("3", "12", "42,5", "75"))).isTrue();

        assertThat(todaySquat.getSets()).as("tre serie, come scritto").hasSize(3).allSatisfy(set -> {
            assertThat(set.getReps()).isEqualTo("12");
            assertThat(set.getWeightKg()).isEqualByComparingTo("42.5");
            assertThat(set.getRestSeconds()).isEqualTo((short) 75);
        });
        assertThat(todaySquat.getReplacedFrom()).as("la riga è sostituita: fuori dai trend e dalle prossime volte (query)")
                .isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.countsForThePlan()).isFalse();
        assertThat(todaySquat.offersToKeep()).as("e non offre «Memorizza per prossime sedute»").isFalse();

        // Spuntate e chiusa la seduta: la scheda tiene lo squat com'era, una serie da 5 a 100.
        todaySquat.getSets().forEach(set -> set.toggle());
        service.finish(athlete, sessionId);
        assertThat(planSquat.getName()).isEqualTo("Squat con bilanciere");
        assertThat(planSquat.getSets()).hasSize(1);
        assertThat(planSquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
        assertThat(planSquat.getSets().get(0).getReps()).isEqualTo("5");
    }

    @Test
    @DisplayName("rimettere l'esercizio della scheda cancella i numeri scritti per oggi: le serie in più se ne vanno, le altre tornano al piano")
    void undoingDropsTodaysFigures() {
        service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Hammer strength", null,
                new TodayFigures("4", "12", "42,5", "75"));
        assertThat(todaySquat.getSets()).hasSize(4);

        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it", NONE)).isTrue();

        assertThat(todaySquat.getSets()).as("le serie scritte per l'altro esercizio se ne vanno").hasSize(1);
        assertThat(todaySquat.getSets().get(0).getReps()).isEqualTo("5");
        assertThat(todaySquat.getSets().get(0).getWeightKg()).isEqualByComparingTo("100");
        assertThat(todaySquat.getSets().get(0).getRestSeconds()).isEqualTo((short) 120);
    }

    @Test
    @DisplayName("un numero che il server non prende non scrive niente; le serie già fatte non si toccano")
    void anUnreadableFigureWritesNothing() {
        for (TodayFigures bad : List.of(new TodayFigures("3", "10", "abc", "60"), new TodayFigures("3", "10", "40", "un minuto"),
                new TodayFigures("99", "10", "40", "60"), new TodayFigures("3", "10", "5000", "60"))) {
            assertThat(service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Hammer strength", null, bad))
                    .as(bad.toString()).isFalse();
        }
        assertThat(todaySquat.getExerciseName()).isEqualTo("Squat con bilanciere");
        assertThat(todaySquat.getSets()).hasSize(1);

        todaySquat.getSets().get(0).toggle();
        service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Hammer strength", null,
                new TodayFigures("2", "12", "40", "60"));
        assertThat(todaySquat.getSets()).hasSize(2);
        assertThat(todaySquat.getSets().get(0).getReps()).as("la serie già fatta resta com'era").isEqualTo("5");
        assertThat(todaySquat.getSets().get(0).isCompleted()).isTrue();
        assertThat(todaySquat.getSets().get(1).getReps()).isEqualTo("12");
    }

    @Test
    @DisplayName("il sostituto è un esercizio con la sua identità: va a storico come lui e non come quello che ha sostituito")
    void theSubstituteHasItsOwnIdentity() {
        CatalogExercise chosen = CANDIDATES.similarTo(SQUAT).get(1);
        app.myono.dto.ExerciseKey squat = app.myono.dto.ExerciseKey.ofLine(SQUAT, "Squat con bilanciere", null);

        service.swapToday(athlete, sessionId, todaySquat.getId(), chosen.id(), "it", NONE);

        // Luca, 08/10: «deve metterlo a storico e tenerlo a memoria se in futuro l'utente lo rifacesse, ma non deve
        // considerarlo nello storico e nel trend dell'esercizio sostituito».
        assertThat(todaySquat.getCatalogId()).as("la riga è il sostituto del catalogo").isEqualTo(chosen.id());
        assertThat(app.myono.dto.ExerciseKey.ofLine(todaySquat.getCatalogId(), todaySquat.getExerciseName(), null))
                .isEqualTo(app.myono.dto.ExerciseKey.ofLine(chosen.id(), "qualunque nome", null))
                .isNotEqualTo(squat);

        // Un secondo cambio parte ancora dallo squat, e il sostituto scritto a mano porta il suo nome e nessun id.
        service.swapTodayToName(athlete, sessionId, todaySquat.getId(), "Hammer strength", null, NONE);
        assertThat(todaySquat.getCatalogId()).isNull();
        assertThat(app.myono.dto.ExerciseKey.ofLine(todaySquat.getCatalogId(), todaySquat.getExerciseName(), null))
                .isEqualTo(app.myono.dto.ExerciseKey.ofLine(null, "hammer strength", null)).isNotEqualTo(squat);
        assertThat(service.todaySwapsFor(athlete, sessionId, todaySquat.getId()).orElseThrow().options())
                .as("le alternative sono quelle dello squat, anche se la riga non ne porta più l'id").isNotEmpty();

        // Rimesso lo squat, la riga è di nuovo lui, con il suo id.
        service.swapToday(athlete, sessionId, todaySquat.getId(), null, "it", NONE);
        assertThat(todaySquat.getCatalogId()).isEqualTo(SQUAT);
        assertThat(app.myono.dto.ExerciseKey.ofLine(todaySquat.getCatalogId(), todaySquat.getExerciseName(), null))
                .isEqualTo(squat);
    }

    @Test
    @DisplayName("a seduta finita non si sostituisce più niente")
    void aFinishedWorkoutIsNotChanged() {
        service.finish(athlete, sessionId);

        assertThat(service.todaySwapsFor(athlete, sessionId, todaySquat.getId())).isEmpty();
        assertThat(service.swapToday(athlete, sessionId, todaySquat.getId(), CANDIDATES.similarTo(SQUAT).get(0).id(),
                "it", NONE)).isFalse();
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
