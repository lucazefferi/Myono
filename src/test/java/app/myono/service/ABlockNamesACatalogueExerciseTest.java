package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.dto.PlanBlockView;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Un blocco di CrossFit nomina un esercizio del catalogo</b> (V251, DA-FARE §108, lotto 2).
 *
 * <p>Fino a qui un blocco nominava una stazione di Hyrox o niente, e il movimento di un WOD - «21 thruster» - stava nel
 * campo «Passo» insieme al carico. Ora il campo «Esercizio» porta il nome, il server lo riconosce dal catalogo e scrive
 * l'id: lo stesso degli esercizi della palestra. Le regole che questa prova tiene: un nome che il catalogo non ha rifiuta
 * il salvataggio intero, come un numero che non si legge; fuori dal CrossFit un nome mandato a mano non si scrive;
 * cambiando sport il nome se ne va, come la stazione lasciando l'Hyrox; «Duplica» ed «Esegui» lo copiano.
 */
class ABlockNamesACatalogueExerciseTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final ExerciseCatalog EXERCISES = new ExerciseCatalog(app.myono.TestJson.mapper());

    private TrainingPlanRepository repository;
    private TrainingPlanService service;
    private TrainingPlan plan;
    private TrainingPlanBlock block;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), CatalogLinks.on(EXERCISES),
                CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "WOD", SportType.CROSSFIT);
        block = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private PlanBlocksForm form(String sport, String exercise, String target) {
        PlanBlocksForm.SetRow set = new PlanBlocksForm.SetRow();
        set.setTarget(target);
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(block.getId());
        row.setKind("WORK");
        row.setExercise(exercise);
        row.setSets(new java.util.ArrayList<>(List.of(set)));
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName("WOD");
        form.setSport(sport);
        form.setBlocks(new java.util.ArrayList<>(List.of(row)));
        return form;
    }

    @Test
    @DisplayName("il nome scritto nel campo diventa l'id del catalogo, in italiano, in inglese o con un sinonimo; vuoto lo toglie")
    void theNameBecomesTheCatalogueId() {
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, "Thruster con bilanciere", "21 × 43 kg"), null)).isEmpty();
        assertThat(block.getCatalogId()).isEqualTo("own_thruster");

        String english = EXERCISES.find("Pullups").orElseThrow().nameEn();
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, "  " + english.toUpperCase() + " ", "21 rip."), null))
                .as("nell'altra lingua, con gli spazi e le maiuscole di chi scrive").isEmpty();
        assertThat(block.getCatalogId()).isEqualTo("Pullups");

        TrainingPlanView view = service.find(ATHLETE, PLAN).orElseThrow();
        assertThat(view.blocks()).extracting(PlanBlockView::catalogId).as("la pagina lo rilegge").containsExactly("Pullups");
        assertThat(view.blocks()).extracting(PlanBlockView::exerciseEn).as("e il coach ne legge il nome inglese")
                .containsExactly(english);

        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, " ", "21 rip."), null)).isEmpty();
        assertThat(block.getCatalogId()).as("il campo svuotato toglie il nome").isNull();
    }

    @Test
    @DisplayName("un nome che il catalogo non ha rifiuta il salvataggio intero, e niente è scritto")
    void anUnknownNameRefusesTheSave() {
        service.saveBlocks(ATHLETE, PLAN, form(null, "Thruster con bilanciere", "21 × 43 kg"), null);

        PlanBlocksForm wrong = form(null, "Thruster volante", "9 × 43 kg");
        assertThat(service.saveBlocks(ATHLETE, PLAN, wrong, null)).contains("plan.blocks.error.exercise");
        assertThat(wrong.getRefusedAt()).as("dice quale blocco, e cosa c'era scritto: la scheda si salva da sola a ogni campo")
                .isEqualTo(new app.myono.dto.BlockFields.Where(1, 0, "Thruster volante"));
        assertThat(block.getCatalogId()).as("resta quello di prima").isEqualTo("own_thruster");
        assertThat(block.getSets().get(0).getTarget()).as("tutto o niente: nemmeno il passo").isEqualTo("21 × 43 kg");

        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, "x".repeat(121), null), null))
                .as("più lungo di ogni nome del catalogo").contains("plan.blocks.error.exercise");

        PlanBlocksForm fresh = form(SportType.CROSSFIT.id(), "Thruster volante", "9 × 43 kg");
        fresh.getBlocks().get(0).setId(null);
        assertThat(service.createBlocks(ATHLETE, fresh, null).refusal()).as("anche alla nascita della scheda")
                .isEqualTo("plan.blocks.error.exercise");
    }

    @Test
    @DisplayName("fuori dal CrossFit il nome non si scrive, e cambiando sport se ne va")
    void onlyWhereAnExerciseIsNamed() {
        service.saveBlocks(ATHLETE, PLAN, form(null, "Thruster con bilanciere", "21 × 43 kg"), null);
        assertThat(block.getCatalogId()).isEqualTo("own_thruster");

        // Un secondo blocco, che il modulo qui sotto non manda (una pagina aperta prima che nascesse): cambiando sport
        // il suo nome se ne va lo stesso, perché lo toglie la scheda e non la riga del modulo.
        TrainingPlanBlock unsent = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        unsent.name("Pullups");

        assertThat(service.saveBlocks(ATHLETE, PLAN, form(SportType.RUNNING.id(), "Thruster con bilanciere", "21 × 43 kg"), null))
                .as("la scheda diventa una corsa: il campo arriva ancora, e non conta").isEmpty();
        assertThat(plan.getSport()).isEqualTo(SportType.RUNNING);
        assertThat(block.getCatalogId()).isNull();
        assertThat(unsent.getCatalogId()).as("anche il blocco che il modulo non ha mandato").isNull();

        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, "Un nome qualunque", "facile"), null))
                .as("su una corsa il campo non si legge nemmeno: un valore mandato a mano non rifiuta").isEmpty();
        assertThat(block.getCatalogId()).isNull();
        assertThat(TrainingPlanBlock.NAMES_AN_EXERCISE).as("chi aggiunge uno sport guarda la pagina e il foglio di stile")
                .containsExactlyInAnyOrder(SportType.CROSSFIT, SportType.HYROX, SportType.OCR);
    }

    /**
     * L'Hyrox nomina anche esercizi che non sono stazioni (Luca, 25/11): un affondo con i manubri al posto della slitta di
     * chi non ce l'ha. Un esercizio che è una stazione diventa la stazione - un nome solo per la stessa cosa - e una
     * stazione con un altro esercizio si rifiuta dicendo il blocco.
     */
    @Test
    @DisplayName("nell'Hyrox un esercizio si nomina, una stazione scritta per nome è la stazione, e i due insieme si rifiutano")
    void hyroxNamesAnExerciseToo() {
        TrainingPlan hyrox = new TrainingPlan(PLAN, ATHLETE, "Senza slitta", SportType.HYROX);
        TrainingPlanBlock one = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(hyrox));
        java.util.function.BiFunction<String, String, PlanBlocksForm> typed = (station, exercise) -> {
            PlanBlocksForm form = form(null, exercise, "20 × 12 kg");
            form.getBlocks().get(0).setId(one.getId());
            form.getBlocks().get(0).setStation(station);
            return form;
        };

        assertThat(service.saveBlocks(ATHLETE, PLAN, typed.apply(null, "Affondi con manubri"), null)).isEmpty();
        assertThat(one.getCatalogId()).isEqualTo("Dumbbell_Lunges");
        assertThat(one.getStation()).isNull();

        assertThat(service.saveBlocks(ATHLETE, PLAN, typed.apply(null,
                EXERCISES.find("own_wall_ball").orElseThrow().nameIt()), null)).isEmpty();
        assertThat(one.getStation()).as("un esercizio che è una stazione è la stazione")
                .isEqualTo(app.myono.model.HyroxStation.WALL_BALLS);
        assertThat(one.getCatalogId()).isNull();

        assertThat(service.saveBlocks(ATHLETE, PLAN, typed.apply("WALL_BALLS",
                EXERCISES.find("own_wall_ball").orElseThrow().nameIt()), null))
                .as("la stazione e lo stesso esercizio per nome: un nome solo, e va bene").isEmpty();

        PlanBlocksForm both = typed.apply("SLED_PUSH", "Affondi con manubri");
        assertThat(service.saveBlocks(ATHLETE, PLAN, both, null)).contains("plan.blocks.error.oneName");
        assertThat(both.getRefusedAt()).isEqualTo(new app.myono.dto.BlockFields.Where(1, 0, "Affondi con manubri"));
        assertThat(one.getStation()).as("tutto o niente").isEqualTo(app.myono.model.HyroxStation.WALL_BALLS);
    }

    /**
     * Una scheda di CrossFit che diventa di Hyrox (la revisione del 25/11): un blocco che nomina un esercizio che è una
     * stazione - il vogatore - diventa la stazione anche se il modulo non lo ha mandato, come quando lo si scrive.
     */
    @Test
    @DisplayName("passando all'Hyrox, un blocco che nomina una stazione diventa la stazione")
    void toHyroxAStationExerciseBecomesTheStation() {
        block.name("Rowing_Stationary");
        TrainingPlanBlock other = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        other.name("own_thruster");
        PlanBlocksForm none = form(SportType.HYROX.id(), null, null);
        none.setBlocks(new java.util.ArrayList<>());
        assertThat(service.saveBlocks(ATHLETE, PLAN, none, null)).isEmpty();
        assertThat(plan.getSport()).isEqualTo(SportType.HYROX);
        assertThat(block.getStation()).isEqualTo(app.myono.model.HyroxStation.ROWING);
        assertThat(block.getCatalogId()).isNull();
        assertThat(other.getCatalogId()).as("un esercizio che non è una stazione resta l'esercizio").isEqualTo("own_thruster");
        assertThat(other.getStation()).isNull();
    }

    @Test
    @DisplayName("una stazione e un esercizio non stanno insieme: il blocco ha un nome solo")
    void oneNameOnly() {
        block.name("own_thruster");
        block.update(TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Measure.DISTANCE,
                app.myono.model.HyroxStation.SLED_PUSH, List.of(new TrainingPlanBlock.SetPlan(50, null, null, null)),
                UUID::randomUUID);
        assertThat(block.getCatalogId()).as("la stazione toglie l'esercizio: chk_training_plan_blocks_one_name").isNull();
        block.name("own_thruster");
        assertThat(block.getCatalogId()).as("e con la stazione non si scrive").isNull();
    }

    @Test
    @DisplayName("«Duplica» copia il nome, e «Esegui» lo porta nel blocco della seduta")
    void theCopiesKeepTheName() {
        service.saveBlocks(ATHLETE, PLAN, form(null, "Thruster con bilanciere", "21 × 43 kg"), null);

        PlanBlocksForm again = form(null, "Thruster con bilanciere", "21 × 43 kg");
        again.setPicked(List.of(block.getId()));
        assertThat(service.saveBlocks(ATHLETE, PLAN, again, "duplicate")).isEmpty();
        assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getCatalogId)
                .containsExactly("own_thruster", "own_thruster");

        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), ATHLETE, PLAN, "WOD", SportType.CROSSFIT);
        session.copyBlocksFrom(plan, UUID::randomUUID);
        assertThat(session.getBlocks()).extracting(app.myono.model.WorkoutBlockLog::getCatalogId)
                .containsExactly("own_thruster", "own_thruster");
        assertThat(WorkoutSessionService.toView(session.getBlocks().get(0), SportType.CROSSFIT).catalogId())
                .as("il tracker lo legge").isEqualTo("own_thruster");
    }
}
