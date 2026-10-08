package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.HyroxStation;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanBlock;

/**
 * <b>Una scheda a blocchi si salva, si rilegge in ordine, e porta l'atleta della sua scheda</b> (V149, DA-FARE §37 L1).
 *
 * <p>Il blocco porta lo {@code user_id} e la chiave esterna e' composta, {@code (user_id, plan_id)}, come i lap di
 * un'attivita': un blocco scritto con un atleta diverso da quello della scheda il database lo rifiuta, anche se una
 * strada del codice un giorno lo scrivesse. E se ne va con la scheda.
 */
@SpringBootTest
@RequiresDocker
class ABlockScheduleIsKeptIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrainingPlanRepository plans;
    @Autowired private TransactionTemplate transactions;
    @Autowired private app.hybrx.service.TrainingPlanService service;

    private UUID aRunningSchedule(UUID athlete) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            TrainingPlan plan = new TrainingPlan(id, athlete, "Ripetute", SportType.RUNNING);
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WARMUP)
                    .update(TrainingPlanBlock.Kind.WARMUP, (short) 1, 2000, null, "facile", null, null);
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK)
                    .update(TrainingPlanBlock.Kind.WORK, (short) 6, 1000, null, "4:38/km", 90, null);
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.COOLDOWN)
                    .update(TrainingPlanBlock.Kind.COOLDOWN, (short) 1, null, 600, null, null, null);
            plans.save(plan);
        });
        return id;
    }

    @Test
    @DisplayName("lo sport e i blocchi si rileggono come sono stati scritti, in ordine")
    void theBlocksComeBackInOrder() {
        UUID athlete = ItUsers.insert(jdbc, "block-schedule");
        UUID id = aRunningSchedule(athlete);

        transactions.executeWithoutResult(status -> {
            TrainingPlan plan = plans.findByIdAndUserId(id, athlete).orElseThrow();
            assertThat(plan.getSport()).isEqualTo(SportType.RUNNING);
            assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getKind).containsExactly(
                    TrainingPlanBlock.Kind.WARMUP, TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.COOLDOWN);
            TrainingPlanBlock work = plan.getBlocks().get(1);
            assertThat(List.of(work.getRepeats(), work.getDistanceM(), work.getRecoveryS(), work.getTarget()))
                    .containsExactly((short) 6, 1000, 90, "4:38/km");
            assertThat(plan.getExercises()).isEmpty();
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plan_blocks WHERE user_id = ?", Long.class,
                athlete)).as("ogni blocco porta l'atleta della scheda").isEqualTo(3L);
    }

    @Test
    @DisplayName("una scheda che c'era e' palestra; una stazione si salva")
    void anOldScheduleIsAGymOne() {
        UUID athlete = ItUsers.insert(jdbc, "block-schedule-gym");
        UUID gym = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", gym, athlete);
        assertThat(jdbc.queryForObject("SELECT sport FROM training_plans WHERE id = ?", String.class, gym))
                .isEqualTo("STRENGTH");

        UUID hyrox = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            TrainingPlan plan = new TrainingPlan(hyrox, athlete, "Stazioni", SportType.HYROX);
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK).update(TrainingPlanBlock.Kind.WORK,
                    (short) 2, 50, null, null, 60, HyroxStation.SLED_PUSH);
            plans.save(plan);
        });
        assertThat(jdbc.queryForObject("SELECT station FROM training_plan_blocks WHERE plan_id = ?", String.class,
                hyrox)).isEqualTo("SLED_PUSH");
    }

    @Test
    @DisplayName("il database rifiuta un blocco con un atleta diverso da quello della scheda")
    void aBlockCannotChangeAthlete() {
        UUID owner = ItUsers.insert(jdbc, "block-owner");
        UUID other = ItUsers.insert(jdbc, "block-other");
        UUID id = aRunningSchedule(owner);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, distance_m)
                VALUES (gen_random_uuid(), ?, ?, 4, 'WORK', 400)
                """, other, id)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, distance_m, duration_s)
                VALUES (gen_random_uuid(), ?, ?, 4, 'WORK', 400, 90)
                """, owner, id)).as("una distanza o un tempo, non tutti e due")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("i blocchi se ne vanno con la scheda")
    void theBlocksGoWithTheSchedule() {
        UUID athlete = ItUsers.insert(jdbc, "block-cascade");
        UUID id = aRunningSchedule(athlete);

        jdbc.update("DELETE FROM training_plans WHERE id = ?", id);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plan_blocks WHERE plan_id = ?", Long.class, id))
                .isZero();
    }

    @Test
    @DisplayName("il servizio crea, salva e rilegge i blocchi pigri, fuori da una transazione di chi chiama")
    void theServiceReadsTheLazyBlocks() {
        UUID athlete = ItUsers.insert(jdbc, "block-service");
        UUID id = service.create(athlete, "Vasche", SportType.SWIMMING).orElseThrow();
        UUID first = service.find(athlete, id).orElseThrow().blocks().get(0).id();

        app.hybrx.dto.PlanBlocksForm form = new app.hybrx.dto.PlanBlocksForm();
        app.hybrx.dto.PlanBlocksForm.BlockRow row = new app.hybrx.dto.PlanBlocksForm.BlockRow();
        row.setId(first);
        row.setKind("WORK");
        row.setRepeats("10");
        row.setDistance("100");
        row.setUnit("m");
        row.setTarget("1:45/100m");
        row.setRecovery("20");
        form.getBlocks().add(row);
        assertThat(service.saveBlocks(athlete, id, form, "addBlock")).isEmpty();

        var library = service.library(athlete);
        assertThat(library).singleElement().satisfies(plan -> {
            assertThat(plan.blocks()).hasSize(2);
            assertThat(plan.blockSummary().metres()).isEqualTo(1000);
        });
        assertThat(service.all(athlete).get(0).blocks()).as("all() non legge i blocchi").isEmpty();
        assertThat(service.gym(athlete)).as("una scheda di nuoto non e' di palestra").isEmpty();
        assertThat(jdbc.queryForObject("SELECT target FROM training_plan_blocks WHERE id = ?", String.class, first))
                .isEqualTo("1:45/100m");

        // «Nuova scheda» di corsa: nasce al primo invio, con il blocco scritto e quello aggiunto dal comando.
        app.hybrx.dto.PlanBlocksForm fresh = new app.hybrx.dto.PlanBlocksForm();
        fresh.setName("Ripetute");
        fresh.setSport("RUNNING");
        app.hybrx.dto.PlanBlocksForm.BlockRow work = new app.hybrx.dto.PlanBlocksForm.BlockRow();
        work.setKind("WORK");
        work.setRepeats("6");
        work.setDistance("1");
        work.setUnit("km");
        fresh.getBlocks().add(work);
        UUID born = service.createBlocks(athlete, fresh, "addBlock").planId();
        assertThat(jdbc.queryForObject("SELECT sport FROM training_plans WHERE id = ?", String.class, born))
                .isEqualTo("RUNNING");
        assertThat(jdbc.queryForList("SELECT distance_m FROM training_plan_blocks WHERE plan_id = ? ORDER BY position",
                Integer.class, born)).containsExactly(1000, null);
    }
}
