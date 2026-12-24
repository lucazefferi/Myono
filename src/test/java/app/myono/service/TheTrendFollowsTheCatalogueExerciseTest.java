package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.ExerciseLoadPoint;
import app.myono.dto.LoadTrendView;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Il trend segue l'esercizio, non la voce della scheda</b> (05/10). Un esercizio del catalogo porta le sue sedute da
 * ogni scheda; uno scritto a mano le sue, per il nome; e una voce che è diventata un altro esercizio - «Sostituisci», o
 * un nome riscritto - non porta con sé le sedute di prima (Luca, sulla panca piana sostituita con l'inclinata: restano
 * della piana). Fino a quel giorno, per il lotto 6, una voce collegata prendeva anche le sedute della voce di prima del
 * collegamento, e una libera tutte quelle della voce. Le query le prova {@code AnExerciseIsItsCatalogueIdOrItsNameIT};
 * qui a chi va ogni punto, e che due righe della stessa seduta sono un punto.
 */
class TheTrendFollowsTheCatalogueExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Barbell_Incline_Bench_Press_-_Medium_Grip";

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutSessionService service = new WorkoutSessionService(sessions, plans, mock(IdGenerator.class),
            mock(GymCoachService.class), mock(InAppWorkoutHistory.class), TestClocks.utc(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), new LoadProgression(),
            mock(SelfReportNotes.class), mock(DailyCheckInService.class), mock(HeavyLegs.class),
            mock(ApplicationEventPublisher.class), NO_CATALOG, org.mockito.Mockito.mock(GymPain.class), mock(app.myono.service.GymCandidates.class));

    /** La scheda come la passa chi chiama: già letta, con l'atleta dentro la query. */
    private static app.myono.dto.TrainingPlanView viewOf(TrainingPlan plan) {
        return new app.myono.dto.TrainingPlanView(plan.getId(), plan.getName(), null, plan.getExercises().stream()
                .map(line -> new app.myono.dto.PlanExerciseView(line.getId(), line.getName(), null, List.of(),
                        line.getCatalogId()))
                .toList(), 0);
    }

    private static ExerciseLoadPoint point(UUID line, String catalogId, String name, String day, String kg) {
        return new ExerciseLoadPoint(line, catalogId, name, null, Instant.parse(day + "T17:00:00Z"), new BigDecimal(kg));
    }

    @Test
    @DisplayName("la panca prende le sue sedute da ogni scheda, il nome libero le sue per nome; non quelle della voce")
    void eachLineGetsItsExercise() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Panca piana con bilanciere", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Il mio circuito", null);
        UUID otherCardLine = UUID.randomUUID();
        when(sessions.loadTrendOfExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                point(otherCardLine, BENCH, "Bench press", "2026-09-20", "75"),
                point(bench.getId(), BENCH, "Panca piana con bilanciere", "2026-09-10", "70"),
                point(otherCardLine, BENCH, "Bench press", "2026-09-10", "72"),
                point(bench.getId(), null, "Panca", "2026-09-01", "60"),
                point(UUID.randomUUID(), null, "il MIO circuito ", "2026-09-01", "20"),
                point(mine.getId(), null, "Il mio circuito", "2026-09-08", "25"),
                point(mine.getId(), "Barbell_Squat", "Squat", "2026-09-15", "100")));

        Map<UUID, LoadTrendView> trends = service.loadTrendsOfPlan(ATHLETE, viewOf(plan));

        assertThat(trends.get(bench.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .as("due sedute: il 10/09 due righe sono un punto, il più alto; «Panca» scritta a mano no")
                .containsExactly("75", "72");
        assertThat(trends.get(mine.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .as("il nome, da qualunque voce, con le maiuscole e gli spazi che vuole; lo squat della voce no")
                .containsExactly("25", "20");
        verify(sessions).loadTrendOfExercises(eq(ATHLETE), eq(List.of(BENCH)), eq(List.of("il mio circuito")), any());
        // La scheda la passa chi chiama, già letta con l'atleta: rileggerla era una query in più (scan, 05/10).
        org.mockito.Mockito.verify(plans, org.mockito.Mockito.never()).findByIdAndUserId(any(), any());
    }

    /**
     * La domanda di Luca: dopo «Sostituisci» la voce della panca è la panca inclinata, e le sedute fatte con la piana
     * restano della piana - nel trend dell'inclinata non ci sono.
     */
    @Test
    @DisplayName("una voce diventata un altro esercizio non porta con sé le sedute di prima")
    void aReplacedLineStartsAfresh() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise line = plan.addExercise(UUID.randomUUID(), "Panca inclinata con bilanciere", null);
        line.linkToCatalog(INCLINE, CatalogLinkedBy.CHOICE);
        when(sessions.loadTrendOfExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                point(line.getId(), BENCH, "Panca piana con bilanciere", "2026-09-10", "80"),
                point(line.getId(), BENCH, "Panca piana con bilanciere", "2026-09-17", "85")));

        assertThat(service.loadTrendsOfPlan(ATHLETE, viewOf(plan))).doesNotContainKey(line.getId());
    }

    /**
     * Un'alternativa scelta per oggi è l'esercizio che ha preso il posto: porta il suo id o il suo nome (qui scritto a mano),
     * non quelli dell'esercizio di prima. Entra nello storico del goblet squat e mai in quello dello squat.
     */
    @Test
    @DisplayName("una riga sostituita per oggi è del sostituto, non dell'esercizio della scheda")
    void aRowReplacedForTodayIsItsName() {
        TrainingPlan plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
        TrainingPlanExercise squat = plan.addExercise(UUID.randomUUID(), "Squat con bilanciere", null);
        squat.linkToCatalog("Barbell_Squat", CatalogLinkedBy.CHOICE);
        TrainingPlanExercise goblet = plan.addExercise(UUID.randomUUID(), "Goblet squat", null);
        when(sessions.loadTrendOfExercises(eq(ATHLETE), any(), any(), any())).thenReturn(List.of(
                new ExerciseLoadPoint(squat.getId(), null, "Goblet squat", null,
                        Instant.parse("2026-09-10T17:00:00Z"), new BigDecimal("16")),
                point(squat.getId(), "Barbell_Squat", "Squat con bilanciere", "2026-09-03", "100"),
                point(squat.getId(), "Barbell_Squat", "Squat con bilanciere", "2026-09-17", "105"),
                point(UUID.randomUUID(), null, "Goblet squat", "2026-09-01", "14")));

        Map<UUID, LoadTrendView> trends = service.loadTrendsOfPlan(ATHLETE, viewOf(plan));

        assertThat(trends.get(squat.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .as("sedici chili di goblet squat non sono uno squat").containsExactly("105", "100");
        assertThat(trends.get(goblet.getId()).newestFirst()).extracting(moment -> moment.kg().toPlainString())
                .containsExactly("16", "14");
    }

    /**
     * Una seduta con soli nomi segnaposto non ha niente da chiedere: la query scorreva tutta la storia dell'atleta a ogni
     * spunta (scan del ramo, 05/10). Un nome scritto a mano invece ha il suo storico, anche aggiunto in palestra.
     */
    @Test
    @DisplayName("una seduta con soli segnaposto non legge niente; un nome libero aggiunto in palestra sì")
    void aPlaceholderReadsNothingAFreeNameDoes() {
        app.myono.model.WorkoutSession free = new app.myono.model.WorkoutSession(UUID.randomUUID(), ATHLETE, null,
                "Libera");
        free.addExercise(UUID.randomUUID(), null, TrainingPlanService.NEW_EXERCISE_NAME);
        when(sessions.findByIdAndUserId(free.getId(), ATHLETE)).thenReturn(Optional.of(free));

        assertThat(service.loadTrends(ATHLETE, free.getId())).isEmpty();
        org.mockito.Mockito.verify(sessions, org.mockito.Mockito.never())
                .loadTrendOfExercises(any(), any(), any(), any());

        free.addExercise(UUID.randomUUID(), null, "Il mio circuito");
        service.loadTrends(ATHLETE, free.getId());
        verify(sessions).loadTrendOfExercises(eq(ATHLETE), eq(List.of("")), eq(List.of("il mio circuito")), any());
    }
}
