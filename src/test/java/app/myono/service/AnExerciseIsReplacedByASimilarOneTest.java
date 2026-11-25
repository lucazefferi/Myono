package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.event.PlanExercisesWritten;
import app.myono.model.CatalogLinkedBy;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanExercise;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>«Sostituisci»: un esercizio della scheda prende il posto di uno simile</b> (05/10, lotto 4 del catalogo, §8). Luca:
 * <i>«al massimo lo user poi può sostituirli con dei consigliati mostrati sotto, ovviamente simili»</i>. I simili li
 * calcola Java, lo stesso movimento; la sostituzione tiene serie, ripetizioni e recuperi e toglie i carichi; il server
 * accetta solo un id fra i simili, su una scheda dell'atleta.
 */
class AnExerciseIsReplacedByASimilarOneTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String SQUAT = "Barbell_Squat";
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());
    private static final GymCandidates CANDIDATES = new GymCandidates(CATALOG);

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            events, CatalogLinks.on(CATALOG), CANDIDATES, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));

    private TrainingPlan plan;
    private TrainingPlanExercise squat;

    private void aCardWithASquat() {
        plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Gambe");
        squat = plan.addExercise(UUID.randomUUID(), "Squat con bilanciere", "Come si fa lo squat.");
        squat.linkToCatalog(SQUAT, CatalogLinkedBy.CHOICE);
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 150);
        squat.addSet(UUID.randomUUID(), "5", new BigDecimal("100"), (short) 150);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("i simili: lo stesso movimento, non lui, al più quattro, prima quelli che si fanno dove si fa lui")
    void theSimilarOnesAreTheSameMovement() {
        CatalogExercise original = CATALOG.find(SQUAT).orElseThrow();
        List<CatalogExercise> similar = CANDIDATES.similarTo(SQUAT);

        assertThat(similar).hasSizeBetween(3, GymCandidates.HOW_MANY)
                .allSatisfy(exercise -> assertThat(exercise.pattern()).isEqualTo(original.pattern()))
                .noneMatch(exercise -> exercise.id().equals(SQUAT) || exercise.retired());
        assertThat(similar.get(0).technique()).isLessThanOrEqualTo(original.technique());
        // Su ogni esercizio, non solo sullo squat: gli squat stanno in cima al file, e i primi quattro di qualunque
        // ricerca sarebbero squat anche senza il filtro dello schema.
        for (CatalogExercise any : CATALOG.all()) {
            assertThat(CANDIDATES.similarTo(any.id())).as(any.id())
                    .allSatisfy(exercise -> assertThat(exercise.pattern()).isEqualTo(any.pattern()))
                    .as("contato allo stesso modo: le ripetizioni restano, e «30-45\"» sotto un dead bug non si legge")
                    .allSatisfy(exercise -> assertThat(exercise.dose()).isEqualTo(any.dose()));
        }
        assertThat(CANDIDATES.similarTo("Non_Esiste")).isEmpty();
        assertThat(CANDIDATES.similarTo(null)).isEmpty();
    }

    @Test
    @DisplayName("sostituito: il nome e come si esegue nella lingua, collegato per scelta, serie e recuperi restano, i carichi e il consiglio no")
    void theExerciseIsReplaced() {
        aCardWithASquat();
        squat.setCoachRaiseStep(new java.math.BigDecimal("2.5"));
        CatalogExercise chosen = CANDIDATES.similarTo(SQUAT).get(1);

        assertThat(service.swapsFor(ATHLETE, plan.getId(), squat.getId())).get()
                .satisfies(swap -> assertThat(swap.exerciseName()).isEqualTo("Squat con bilanciere"));
        assertThat(service.replace(ATHLETE, plan.getId(), squat.getId(), chosen.id(), "en")).isTrue();

        assertThat(squat.getName()).isEqualTo(chosen.nameEn());
        assertThat(squat.getNotes()).isEqualTo(chosen.cueEn());
        assertThat(squat.getCatalogId()).isEqualTo(chosen.id());
        assertThat(squat.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.CHOICE);
        assertThat(squat.getSets()).hasSize(2).allSatisfy(set -> {
            assertThat(set.getReps()).isEqualTo("5");
            assertThat(set.getRestSeconds()).isEqualTo((short) 150);
            assertThat(set.getWeightKg()).as("il carico era dello squat con il bilanciere").isNull();
        });
        assertThat(squat.getCoachRaiseStepKg()).as("e il consiglio di salire anche: alla prossima «Esegui» "
                + "sarebbe salito sull'esercizio nuovo").isNull();
        verify(events).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("un id contato in un altro modo, o la scheda di un altro, non scrive niente")
    void anythingElseWritesNothing() {
        aCardWithASquat();

        // Dal 25/11 «O cerca fra tutti»: la panca, contata a ripetizioni come lo squat, può prenderne il posto
        // (ReplacingSearchesTheWholeCatalogTest). Il plank no: si conta a secondi, e le serie della carta sarebbero sbagliate.
        assertThat(service.replace(ATHLETE, plan.getId(), squat.getId(), "Plank", "it"))
                .as("il plank si conta a secondi").isFalse();
        assertThat(service.replace(ATHLETE, plan.getId(), squat.getId(), null, "it")).isFalse();
        UUID stranger = UUID.randomUUID();
        assertThat(service.replace(stranger, plan.getId(), squat.getId(),
                CANDIDATES.similarTo(SQUAT).get(0).id(), "it")).isFalse();
        assertThat(service.swapsFor(stranger, plan.getId(), squat.getId())).isEmpty();

        assertThat(squat.getName()).isEqualTo("Squat con bilanciere");
        assertThat(squat.getSets()).allSatisfy(set -> assertThat(set.getWeightKg()).isEqualByComparingTo("100"));
        verify(events, never()).publishEvent(new PlanExercisesWritten(ATHLETE));
    }

    @Test
    @DisplayName("collegato e senza simili contati allo stesso modo: il foglio c'è, vuoto, e lo dice")
    void aCarryHasAnEmptySheet() {
        aCardWithASquat();
        // Il sollevamento del sandbag è il solo trasporto contato a ripetizioni. Fino al 24/11 la prova usava il farmer's
        // walk, il solo a metri: da quel giorno ha accanto quello con i kettlebell e i trasporti sopra la testa.
        TrainingPlanExercise carry = plan.addExercise(UUID.randomUUID(), "Sollevamento del sandbag", null);
        carry.linkToCatalog("Sandbag_Load", CatalogLinkedBy.CHOICE);

        assertThat(service.swapsFor(ATHLETE, plan.getId(), carry.getId())).get()
                .extracting(TrainingPlanService.Swap::options).asList().isEmpty();
    }

    @Test
    @DisplayName("un nome libero non ha simili: niente foglio")
    void aFreeNameHasNoSwaps() {
        aCardWithASquat();
        TrainingPlanExercise mine = plan.addExercise(UUID.randomUUID(), "Il mio circuito", null);

        assertThat(service.swapsFor(ATHLETE, plan.getId(), mine.getId())).isEmpty();
    }
}
