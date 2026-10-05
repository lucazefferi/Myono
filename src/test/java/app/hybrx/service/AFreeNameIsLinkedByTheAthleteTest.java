package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.CatalogLinkedBy;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Un nome libero si collega per scelta dell'atleta, e resta il suo</b> (05/10, lotto 5 del catalogo, §7.4). «Panca
 * personal» non è un nome del catalogo né un sinonimo: il foglio propone i più vicini (Java), l'atleta sceglie, e il
 * collegamento dice quale esercizio è per lo storico e i record. «Scollega» dice «nessuno di questi».
 */
class AFreeNameIsLinkedByTheAthleteTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(new ObjectMapper());

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final TrainingPlanService service = new TrainingPlanService(plans, new IdGenerator(), new RestPeriod(),
            mock(ApplicationEventPublisher.class), new CatalogLink(CATALOG), new GymCandidates(CATALOG));

    private TrainingPlan plan;
    private TrainingPlanExercise mine;

    private void aCardWithAFreeName() {
        plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        mine = plan.addExercise(UUID.randomUUID(), "Panca personal", null);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));
    }

    @Test
    @DisplayName("i più vicini a un nome libero: le panche prima, nessun ritirato, niente per un nome senza parole simili")
    void theNearestAreProposed() {
        List<CatalogExercise> nearest = CATALOG.nearest("Panca personal", 6);

        assertThat(nearest).isNotEmpty().hasSizeLessThanOrEqualTo(6)
                .noneMatch(CatalogExercise::retired)
                .allSatisfy(exercise -> assertThat(exercise.nameIt().toLowerCase()).contains("panca"));
        assertThat(nearest.get(0).id()).isEqualTo(BENCH);
        assertThat(CATALOG.nearest("zzz qqq", 6)).isEmpty();
        assertThat(CATALOG.nearest("ab", 6)).as("le parole da tre lettere in su").isEmpty();
    }

    @Test
    @DisplayName("collegato dall'atleta: il nome resta il suo, e «collegato a» lo dice")
    void theAthleteLinksIt() {
        aCardWithAFreeName();

        assertThat(service.linkChoice(ATHLETE, plan.getId(), mine.getId())).get()
                .satisfies(choice -> assertThat(choice.options()).extracting(CatalogExercise::id).contains(BENCH));
        assertThat(service.linkTo(ATHLETE, plan.getId(), mine.getId(), BENCH)).isTrue();

        assertThat(mine.getName()).isEqualTo("Panca personal");
        assertThat(mine.getCatalogId()).isEqualTo(BENCH);
        assertThat(mine.getCatalogLinkedBy()).isEqualTo(CatalogLinkedBy.ATHLETE);
        assertThat(service.linkLabels(service.find(ATHLETE, plan.getId()).orElseThrow(), "it"))
                .containsEntry(mine.getId(), "Panca piana con bilanciere");
        assertThat(service.linkChoice(ATHLETE, plan.getId(), mine.getId()).orElseThrow().options())
                .as("quello di adesso non si ripropone").extracting(CatalogExercise::id).doesNotContain(BENCH);
    }

    @Test
    @DisplayName("un id che non si può scegliere, o la scheda di un altro, non scrive niente; scollegato resta segnato")
    void anythingElseWritesNothing() {
        aCardWithAFreeName();
        UUID stranger = UUID.randomUUID();

        assertThat(service.linkTo(ATHLETE, plan.getId(), mine.getId(), "Non_Esiste")).isFalse();
        assertThat(service.linkTo(ATHLETE, plan.getId(), mine.getId(), "../../etc")).isFalse();
        assertThat(service.linkTo(ATHLETE, plan.getId(), mine.getId(), null)).isFalse();
        assertThat(service.linkTo(stranger, plan.getId(), mine.getId(), BENCH)).isFalse();
        assertThat(service.unlink(stranger, plan.getId(), mine.getId())).isFalse();
        assertThat(mine.getCatalogLinkedBy()).isNull();

        assertThat(service.unlink(ATHLETE, plan.getId(), mine.getId())).isTrue();
        assertThat(mine.getCatalogId()).isNull();
        assertThat(mine.getCatalogLinkedBy()).as("«nessuno di questi»").isEqualTo(CatalogLinkedBy.ATHLETE);
        assertThat(service.find(ATHLETE, plan.getId()).orElseThrow().exercises().get(0).unlinkedByTheAthlete()).isTrue();
    }

    @Test
    @DisplayName("un esercizio che porta un nome del catalogo non ha «collegato a»: è lui (un sinonimo sì, dice quale variante)")
    void aCatalogueNameNeedsNoLabel() {
        plan = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Spinta");
        TrainingPlanExercise bench = plan.addExercise(UUID.randomUUID(), "Barbell bench press", null);
        bench.linkToCatalog(BENCH, CatalogLinkedBy.CHOICE);
        TrainingPlanExercise synonym = plan.addExercise(UUID.randomUUID(), "Bench press", null);
        synonym.linkToCatalog(BENCH, CatalogLinkedBy.ALIAS);
        when(plans.findByIdAndUserId(plan.getId(), ATHLETE)).thenReturn(Optional.of(plan));

        assertThat(service.linkLabels(service.find(ATHLETE, plan.getId()).orElseThrow(), "it"))
                .containsOnlyKeys(synonym.getId());
    }
}
