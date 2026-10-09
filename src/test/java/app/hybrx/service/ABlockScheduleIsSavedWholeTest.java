package app.hybrx.service;

import static app.hybrx.service.CatalogLinks.NO_CATALOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.model.HyroxStation;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanBlock;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Una scheda a blocchi si salva tutta o niente, per id, e i comandi arrivano con i campi</b> (V149, DA-FARE §37 L1).
 *
 * <p>La regola della palestra ({@code ARefusedSaveWritesNothingTest}) sui blocchi: un numero che il server non legge
 * rifiuta il salvataggio intero, e niente di quello che era scritto bene accanto si scrive. Un id che la scheda non ha
 * non si trova; la stazione e' solo di Hyrox.
 */
class ABlockScheduleIsSavedWholeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();

    private TrainingPlanRepository repository;
    private TrainingPlanService service;
    private TrainingPlan plan;
    private TrainingPlanBlock warmup;
    private TrainingPlanBlock work;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(TrainingPlanRepository.class);
        service = new TrainingPlanService(repository, new IdGenerator(), new RestPeriod(),
                Mockito.mock(org.springframework.context.ApplicationEventPublisher.class), NO_CATALOG,
                CatalogLinks.NO_SWAPS, CatalogLinks.NO_HISTORY,
                org.mockito.Mockito.mock(app.hybrx.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Ripetute", SportType.RUNNING);
        warmup = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WARMUP);
        warmup.update(TrainingPlanBlock.Kind.WARMUP, (short) 1, 2000, null, "facile", null, null);
        work = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    private static PlanBlocksForm.BlockRow row(UUID id, String kind, String repeats, String distance, String unit,
            String duration, String target, String recovery, String station) {
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(id);
        row.setKind(kind);
        row.setRepeats(repeats);
        row.setDistance(distance);
        row.setUnit(unit);
        row.setDuration(duration);
        row.setTarget(target);
        row.setRecovery(recovery);
        row.setStation(station);
        return row;
    }

    private static PlanBlocksForm form(String name, PlanBlocksForm.BlockRow... rows) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setBlocks(new java.util.ArrayList<>(List.of(rows)));
        return form;
    }

    @Test
    @DisplayName("i blocchi si scrivono per id, con il nome")
    void theBlocksAreWritten() {
        Optional<String> refused = service.saveBlocks(ATHLETE, PLAN, form("Ripetute 6×1000",
                row(work.getId(), "WORK", "6", "1", "km", "", "4:38/km", "1:30", "SLED_PUSH"),
                row(warmup.getId(), "WARMUP", "", "2", "km", "", "facile", "", null)), null);

        assertThat(refused).isEmpty();
        assertThat(plan.getName()).isEqualTo("Ripetute 6×1000");
        assertThat(List.of(work.getRepeats(), work.getDistanceM(), work.getRecoveryS(), work.getTarget()))
                .containsExactly((short) 6, 1000, 90, "4:38/km");
        assertThat(work.getStation()).as("la stazione e' solo di Hyrox").isNull();
        assertThat(plan.getBlocks()).as("l'ordine e' quello della scheda, non quello del modulo").containsExactly(warmup, work);
    }

    @Test
    @DisplayName("un numero illeggibile rifiuta tutto: niente del resto si scrive")
    void oneBadFigureRefusesTheWhole() {
        Optional<String> refused = service.saveBlocks(ATHLETE, PLAN, form("Nome nuovo",
                row(warmup.getId(), "WARMUP", "", "3", "km", "", "nuovo", "", null),
                row(work.getId(), "WORK", "6", "1000", "m", "4:00", "", "", null)), null);

        assertThat(refused).contains("plan.blocks.error.oneMeasure");
        assertThat(plan.getName()).isEqualTo("Ripetute");
        assertThat(warmup.getDistanceM()).as("il blocco scritto bene accanto non si scrive").isEqualTo(2000);
        assertThat(warmup.getTarget()).isEqualTo("facile");
    }

    @Test
    @DisplayName("i comandi: aggiungi e togli; spostare e' di «Riordina»; un id di un'altra scheda non si trova")
    void theCommandsComeWithTheFields() {
        UUID stranger = UUID.randomUUID();
        service.saveBlocks(ATHLETE, PLAN, form(null, row(stranger, "WORK", "9", "9", "km", "", "", "", null)),
                "addBlock");
        assertThat(plan.getBlocks()).hasSize(3);
        assertThat(plan.getBlocks()).noneMatch(block -> block.getId().equals(stranger));

        // Le frecce stanno in «Riordina» dal 09/10: un comando suo, non piu' un comando del salva.
        service.moveBlock(ATHLETE, PLAN, work.getId(), true);
        assertThat(plan.getBlocks().get(0)).isEqualTo(work);
        assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getPosition).containsExactly((short) 1, (short) 2,
                (short) 3);

        // La riga del blocco che si toglie non si legge: un numero sbagliato proprio li' non ferma la X.
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null,
                row(warmup.getId(), "WARMUP", "x", "", "km", "", "", "", null)), "removeBlock:" + warmup.getId()))
                .isEmpty();
        assertThat(plan.getBlocks()).hasSize(2).doesNotContain(warmup);
    }

    @Test
    @DisplayName("su una scheda Hyrox la stazione si scrive")
    void aHyroxStationIsKept() {
        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Stazioni", SportType.HYROX);
        TrainingPlanBlock sled = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(hyrox.getId(), ATHLETE)).thenReturn(Optional.of(hyrox));

        service.saveBlocks(ATHLETE, hyrox.getId(), form(null,
                row(sled.getId(), "WORK", "2", "50", "m", "", "", "60", "SLED_PUSH")), null);

        assertThat(sled.getStation()).isEqualTo(HyroxStation.SLED_PUSH);
    }

    @Test
    @DisplayName("una scheda si crea dello sport chiesto, con un blocco; uno sport che non e' di una scheda e' palestra")
    void aScheduleIsBornOfItsSport() {
        assertThat(service.create(ATHLETE, "Vasche", SportType.SWIMMING)).isPresent();
        assertThat(service.create(ATHLETE, "Giro", SportType.CYCLING)).isPresent();
        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository, Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TrainingPlan::getSport)
                .containsExactly(SportType.SWIMMING, SportType.STRENGTH);
        assertThat(saved.getAllValues().get(0).getBlocks()).hasSize(1);
        assertThat(saved.getAllValues().get(1).getBlocks()).isEmpty();
    }

    @Test
    @DisplayName("una scheda nuova nasce con i blocchi scritti, o non nasce")
    void aNewScheduleIsBornWithItsBlocks() {
        PlanBlocksForm bad = form("Ripetute", row(null, "WORK", "6", "1", "km", "4:00", "", "", null));
        bad.setSport("RUNNING");
        assertThat(service.createBlocks(ATHLETE, bad, null).refusal()).isEqualTo("plan.blocks.error.oneMeasure");
        Mockito.verify(repository, Mockito.never()).save(Mockito.any());

        PlanBlocksForm gym = form("Spinta", row(null, "WORK", "", "", "km", "", "", "", null));
        gym.setSport("STRENGTH");
        assertThat(service.createBlocks(ATHLETE, gym, null).refusal()).as("la palestra non ha blocchi")
                .isEqualTo("plan.blocks.error.sport");

        PlanBlocksForm good = form("Ripetute", row(null, "WORK", "6", "1", "km", "", "4:38/km", "90", "SLED_PUSH"));
        good.setSport("RUNNING");
        assertThat(service.createBlocks(ATHLETE, good, "addBlock").planId()).isNotNull();
        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository).save(saved.capture());
        assertThat(saved.getValue().getSport()).isEqualTo(SportType.RUNNING);
        assertThat(saved.getValue().getBlocks()).hasSize(2);
        assertThat(saved.getValue().getBlocks().get(0).getDistanceM()).isEqualTo(1000);
        assertThat(saved.getValue().getBlocks().get(0).getStation()).isNull();
    }

    @Test
    @DisplayName("lo sport si cambia fra gli sport a blocchi; lasciando Hyrox le stazioni si tolgono")
    void theSportChangesAmongBlockSports() {
        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Stazioni", SportType.HYROX);
        TrainingPlanBlock sled = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        sled.update(TrainingPlanBlock.Kind.WORK, (short) 2, 50, null, null, 60, HyroxStation.SLED_PUSH);
        when(repository.findByIdAndUserId(hyrox.getId(), ATHLETE)).thenReturn(Optional.of(hyrox));

        PlanBlocksForm toGym = form(null);
        toGym.setSport("STRENGTH");
        assertThat(service.saveBlocks(ATHLETE, hyrox.getId(), toGym, null)).contains("plan.blocks.error.sport");
        assertThat(hyrox.getSport()).isEqualTo(SportType.HYROX);

        PlanBlocksForm toRun = form(null);
        toRun.setSport("RUNNING");
        assertThat(service.saveBlocks(ATHLETE, hyrox.getId(), toRun, null)).isEmpty();
        assertThat(hyrox.getSport()).isEqualTo(SportType.RUNNING);
        assertThat(sled.getStation()).isNull();
    }
}
