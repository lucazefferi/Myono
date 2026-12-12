package app.myono.service;

import static app.myono.service.CatalogLinks.NO_CATALOG;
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
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.repository.TrainingPlanRepository;
import app.myono.util.IdGenerator;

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
                org.mockito.Mockito.mock(app.myono.repository.MacroCycleDayRepository.class));
        plan = new TrainingPlan(PLAN, ATHLETE, "Ripetute", SportType.RUNNING);
        warmup = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WARMUP);
        app.myono.dto.UniformBlocks.write(warmup, TrainingPlanBlock.Kind.WARMUP, 1, 2000, null, "facile", null, null);
        work = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(PLAN, ATHLETE)).thenReturn(Optional.of(plan));
    }

    /** Una serie come e' scritta: la misura, il passo, il recupero. */
    private static PlanBlocksForm.SetRow set(String amount, String target, String recovery) {
        PlanBlocksForm.SetRow set = new PlanBlocksForm.SetRow();
        set.setAmount(amount);
        set.setTarget(target);
        set.setRecovery(recovery);
        return set;
    }

    /** Una serie con la sua riga di recupero intera: il valore e come si fa (V179). */
    private static PlanBlocksForm.SetRow set(String amount, String target, String recovery, String mode) {
        PlanBlocksForm.SetRow set = set(amount, target, recovery);
        set.setRecoveryMode(mode);
        return set;
    }

    /** I modi dei recuperi delle serie di un blocco, in ordine. */
    private static List<TrainingPlanBlock.Recovery> modes(TrainingPlanBlock block) {
        return plans(block).stream().map(TrainingPlanBlock.SetPlan::recoveryMode).toList();
    }

    private static PlanBlocksForm.BlockRow row(UUID id, String kind, String measure, String station,
            PlanBlocksForm.SetRow... sets) {
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(id);
        row.setKind(kind);
        row.setMeasure(measure);
        row.setStation(station);
        row.setSets(new java.util.ArrayList<>(List.of(sets)));
        return row;
    }

    private static List<TrainingPlanBlock.SetPlan> plans(TrainingPlanBlock block) {
        return block.getSets().stream().map(app.myono.model.TrainingPlanBlockSet::plan).toList();
    }

    private static PlanBlocksForm form(String name, PlanBlocksForm.BlockRow... rows) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setBlocks(new java.util.ArrayList<>(List.of(rows)));
        return form;
    }

    @Test
    @DisplayName("i blocchi si scrivono per id, con il nome; le serie una per riga, ognuna con la sua misura e il suo passo")
    void theBlocksAreWritten() {
        Optional<String> refused = service.saveBlocks(ATHLETE, PLAN, form("Ripetute",
                row(work.getId(), "WORK", "DISTANCE", "SLED_PUSH", set("1000", "4:30", "1:30"), set("1000", "4:25", "2:00"),
                        set("", " ", ""), set("2000", "4:40", "")),
                row(warmup.getId(), "WARMUP", "DISTANCE", null, set("2000", "facile", ""))), null);

        assertThat(refused).isEmpty();
        assertThat(plan.getName()).isEqualTo("Ripetute");
        assertThat(plans(work)).as("la riga vuota non e' una serie").containsExactly(
                new TrainingPlanBlock.SetPlan(1000, null, "4:30", 90),
                new TrainingPlanBlock.SetPlan(1000, null, "4:25", 120),
                new TrainingPlanBlock.SetPlan(2000, null, "4:40", null));
        assertThat(work.getSets()).extracting(app.myono.model.TrainingPlanBlockSet::getPosition)
                .containsExactly((short) 1, (short) 2, (short) 3);
        assertThat(work.getStation()).as("la stazione e' solo di Hyrox").isNull();
        assertThat(plan.getBlocks()).as("l'ordine e' quello della scheda, non quello del modulo").containsExactly(warmup, work);

        service.saveBlocks(ATHLETE, PLAN, form(null, row(work.getId(), "WORK", "TIME", null, set("3", "Z3", "60"),
                set("2:00", "", ""))), null);
        assertThat(work.getMeasure()).isEqualTo(TrainingPlanBlock.Measure.TIME);
        assertThat(plans(work)).as("a tempo: «3» sono tre minuti, e la terza serie se ne va").containsExactly(
                new TrainingPlanBlock.SetPlan(null, 180, "Z3", 60), new TrainingPlanBlock.SetPlan(null, 120, null, null));
    }

    private PlanBlocksForm lastForm;

    @Test
    @DisplayName("un numero illeggibile rifiuta tutto, e dice dove: niente del resto si scrive")
    void oneBadFigureRefusesTheWhole() {
        Optional<String> refused = service.saveBlocks(ATHLETE, PLAN, lastForm = form("Nome nuovo",
                row(warmup.getId(), "WARMUP", "DISTANCE", null, set("3000", "nuovo", "")),
                row(work.getId(), "WORK", "DISTANCE", null, set("1000", "", ""), set("4:00", "", ""))), null);

        assertThat(refused).as("un tempo nella colonna dei metri").contains("plan.blocks.error.distance");
        assertThat(lastForm.getRefusedAt()).as("il rifiuto dice dove: il secondo blocco, la seconda sessione")
                .isEqualTo(new app.myono.dto.BlockFields.Where(2, 2, "4:00"));
        assertThat(plan.getName()).isEqualTo("Ripetute");
        assertThat(plans(warmup)).as("il blocco scritto bene accanto non si scrive")
                .containsExactly(new TrainingPlanBlock.SetPlan(2000, null, "facile", null));
    }

    @Test
    @DisplayName("i comandi: aggiungi e togli; spostare e' di «Riordina»; un id di un'altra scheda non si trova")
    void theCommandsComeWithTheFields() {
        UUID stranger = UUID.randomUUID();
        service.saveBlocks(ATHLETE, PLAN, form(null, row(stranger, "WORK", "DISTANCE", null, set("9", "", ""))),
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
                row(warmup.getId(), "WARMUP", "DISTANCE", null, set("x", "", ""))), "removeBlock:" + warmup.getId()))
                .isEmpty();
        assertThat(plan.getBlocks()).hasSize(2).doesNotContain(warmup);
    }

    @Test
    @DisplayName("«+ Aggiungi serie» copia l'ultima, la X toglie la sua e non legge la sua riga; il blocco ne tiene una")
    void theSetCommands() {
        service.saveBlocks(ATHLETE, PLAN, form(null, row(work.getId(), "WORK", "DISTANCE", null,
                set("1000", "4:30", "1:30"), set("400", "4:00", ""))), "addSet:" + work.getId());
        assertThat(plans(work)).containsExactly(new TrainingPlanBlock.SetPlan(1000, null, "4:30", 90),
                new TrainingPlanBlock.SetPlan(400, null, "4:00", null),
                new TrainingPlanBlock.SetPlan(400, null, "4:00", null));

        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, row(work.getId(), "WORK", "DISTANCE", null,
                set("1000", "4:30", "1:30"), set("quattrocento", "", ""), set("400", "4:00", ""))),
                "removeSet:" + work.getId() + ":2")).as("la riga tolta non si legge").isEmpty();
        assertThat(plans(work)).containsExactly(new TrainingPlanBlock.SetPlan(1000, null, "4:30", 90),
                new TrainingPlanBlock.SetPlan(400, null, "4:00", null));

        service.saveBlocks(ATHLETE, PLAN, form(null, row(work.getId(), "WORK", "DISTANCE", null, set("", "", ""))), null);
        assertThat(plans(work)).as("svuotate tutte, resta una serie vuota: a «Esegui» e' una ripetuta")
                .containsExactly(new TrainingPlanBlock.SetPlan(null, null, null, null));
    }

    @Test
    @DisplayName("su una scheda Hyrox la stazione si scrive")
    void aHyroxStationIsKept() {
        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Stazioni", SportType.HYROX);
        TrainingPlanBlock sled = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(hyrox.getId(), ATHLETE)).thenReturn(Optional.of(hyrox));

        service.saveBlocks(ATHLETE, hyrox.getId(), form(null,
                row(sled.getId(), "WORK", "DISTANCE", "SLED_PUSH", set("50", "", "60"), set("50", "", ""))), null);

        assertThat(sled.getStation()).isEqualTo(HyroxStation.SLED_PUSH);
    }

    /**
     * AMRAP ed EMOM (V273): il segno del modulo si scrive nei WOD e nei circuiti, dove il blocco lo può portare - l'AMRAP a
     * tempo senza nome, l'EMOM a tempo con un esercizio -, e altrove no.
     */
    @Test
    @DisplayName("AMRAP ed EMOM si scrivono nei WOD dove il blocco li porta; sulla corsa e su un blocco sbagliato no")
    void theTimingIsKeptWhereItFits() {
        TrainingPlan wod = new TrainingPlan(UUID.randomUUID(), ATHLETE, "WOD", SportType.HYROX);
        TrainingPlanBlock window = wod.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        TrainingPlanBlock minute = wod.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        TrainingPlanBlock wrong = wod.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(wod.getId(), ATHLETE)).thenReturn(Optional.of(wod));
        PlanBlocksForm.BlockRow amrap = row(window.getId(), "WORK", "TIME", null, set("12:00", "", ""));
        amrap.setTiming("AMRAP");
        PlanBlocksForm.BlockRow emom = row(minute.getId(), "WORK", "TIME", "WALL_BALLS", set("1:00", "", ""));
        emom.setTiming("EMOM");
        PlanBlocksForm.BlockRow metres = row(wrong.getId(), "WORK", "DISTANCE", null, set("400", "", ""));
        metres.setTiming("AMRAP");

        assertThat(service.rewriteBlocks(ATHLETE, wod.getId(), form("WOD", amrap, emom, metres))).isEmpty();
        assertThat(window.getTiming()).isEqualTo(TrainingPlanBlock.Timing.AMRAP);
        assertThat(minute.getTiming()).isEqualTo(TrainingPlanBlock.Timing.EMOM);
        assertThat(wrong.getTiming()).as("a metri non è un AMRAP").isNull();

        PlanBlocksForm.BlockRow onARun = row(work.getId(), "WORK", "TIME", null, set("12:00", "", ""));
        onARun.setTiming("AMRAP");
        assertThat(service.rewriteBlocks(ATHLETE, PLAN, form("Ripetute", onARun))).isEmpty();
        assertThat(work.getTiming()).as("una corsa non ha AMRAP").isNull();
    }

    /**
     * Luca, 12/10: <i>«Nei riposi deve dire se sono camminati, fermi o jogging»</i> (V165); il 26/10 <i>«Il recupero si
     * deve sempre poter selezionare se camminata jogging o fermo per le attività di corsa/hyrox/crossfit»</i>; e dalla V179
     * il modo e' di ogni serie, nella sua riga di recupero.
     */
    @Test
    @DisplayName("come si recupera si scrive serie per serie su corsa, trail, Hyrox e CrossFit, e non sul nuoto; fuori elenco e' «non detto»")
    void theRecoveryModeIsKeptForRunning() {
        PlanBlocksForm.BlockRow running = row(work.getId(), "WORK", "DISTANCE", null, set("1000", "4:30", "1:30", "WALKING"),
                set("1000", "4:30", "2:00", "JOGGING"), set("1000", "4:30", "", ""));
        service.saveBlocks(ATHLETE, PLAN, form(null, running), null);
        assertThat(modes(work)).containsExactly(TrainingPlanBlock.Recovery.WALKING, TrainingPlanBlock.Recovery.JOGGING,
                null);
        assertThat(service.find(ATHLETE, PLAN).orElseThrow().blocks().get(1).sets())
                .as("la scheda lo rilegge, serie per serie").extracting(PlanBlockView.SetView::recoveryMode)
                .containsExactly(TrainingPlanBlock.Recovery.WALKING, TrainingPlanBlock.Recovery.JOGGING, null);

        running.getSets().get(0).setRecoveryMode("SWIMMING");
        service.saveBlocks(ATHLETE, PLAN, form(null, running), null);
        assertThat(modes(work).get(0)).isNull();

        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Stazioni", SportType.HYROX);
        TrainingPlanBlock sled = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(hyrox.getId(), ATHLETE)).thenReturn(Optional.of(hyrox));
        service.saveBlocks(ATHLETE, hyrox.getId(), form(null, row(sled.getId(), "WORK", "DISTANCE", "SLED_PUSH",
                set("50", "", "60", "JOGGING"))), null);
        // Dal 03/12 nell'Hyrox il recupero non c'è (Luca: «Recupero non c'è nell'Hyrox e ocr»): né il tempo né il modo, anche
        // mandati a mano.
        assertThat(modes(sled)).as("Hyrox: niente recupero dal 03/12").containsExactly((TrainingPlanBlock.Recovery) null);
        assertThat(sled.getSets().get(0).getRecoveryS()).as("nemmeno i secondi").isNull();

        TrainingPlan crossfit = new TrainingPlan(UUID.randomUUID(), ATHLETE, "WOD", SportType.CROSSFIT);
        TrainingPlanBlock wod = crossfit.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(crossfit.getId(), ATHLETE)).thenReturn(Optional.of(crossfit));
        service.saveBlocks(ATHLETE, crossfit.getId(), form(null, row(wod.getId(), "WORK", "TIME", null,
                set("1:00", "", "1:00", "STANDING"))), null);
        assertThat(modes(wod)).as("CrossFit dal 26/10").containsExactly(TrainingPlanBlock.Recovery.STANDING);

        TrainingPlan swim = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Vasche", SportType.SWIMMING);
        TrainingPlanBlock lengths = swim.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        when(repository.findByIdAndUserId(swim.getId(), ATHLETE)).thenReturn(Optional.of(swim));
        service.saveBlocks(ATHLETE, swim.getId(), form(null, row(lengths.getId(), "WORK", "DISTANCE", null,
                set("100", "", "0:20", "WALKING"))), null);
        assertThat(modes(lengths)).as("il nuoto no").containsExactly((TrainingPlanBlock.Recovery) null);
    }

    /**
     * Luca, 26/10: <i>«Il recupero mettilo in una riga a parte del blocco, così si può scegliere se a secondi o a distanza
     * come per le attività»</i> (mock B). Le pastiglie del recupero decidono come si legge la riga: in metri «200» sono
     * duecento metri e niente secondi; un tempo scritto dove si chiedono metri si rifiuta, con la serie e quello che c'era.
     */
    @Test
    @DisplayName("il recupero si scrive a secondi o a distanza, secondo le pastiglie del blocco")
    void theRecoveryIsTimeOrDistance() {
        PlanBlocksForm.BlockRow metres = row(work.getId(), "WORK", "DISTANCE", null, set("400", "4:00", "200", "JOGGING"),
                set("400", "4:00", "200 m", "WALKING"));
        metres.setRecoveryMeasure("DISTANCE");
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, metres), null)).isEmpty();
        assertThat(work.getRecoveryMeasure()).isEqualTo(TrainingPlanBlock.Measure.DISTANCE);
        assertThat(plans(work)).containsExactly(
                new TrainingPlanBlock.SetPlan(400, null, "4:00", null, 200, TrainingPlanBlock.Recovery.JOGGING),
                new TrainingPlanBlock.SetPlan(400, null, "4:00", null, 200, TrainingPlanBlock.Recovery.WALKING));
        PlanBlockView reread = service.find(ATHLETE, PLAN).orElseThrow().blocks().get(1);
        assertThat(reread.recoveryMeasure()).isEqualTo(TrainingPlanBlock.Measure.DISTANCE);
        assertThat(reread.sets()).extracting(PlanBlockView.SetView::recoveryForInput).as("si riscrive com'era")
                .containsExactly("200", "200");

        metres.getSets().get(1).setRecovery("1:30");
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, metres), null))
                .contains("plan.blocks.error.recoveryMetres");
        assertThat(plans(work).get(1).recoveryM()).as("un rifiuto non scrive niente").isEqualTo(200);

        metres.setRecoveryMeasure("TIME");
        assertThat(service.saveBlocks(ATHLETE, PLAN, form(null, metres), null)).isEmpty();
        assertThat(work.getRecoveryMeasure()).isEqualTo(TrainingPlanBlock.Measure.TIME);
        assertThat(plans(work)).extracting(TrainingPlanBlock.SetPlan::recoveryS).containsExactly(200, 90);
        assertThat(plans(work)).extracting(TrainingPlanBlock.SetPlan::recoveryM).containsOnlyNulls();
    }

    /**
     * «Duplica» (26/10, Luca: «seleziono i primi blocchi lavoro+recupero e duplico 3 volte»): i blocchi spuntati si copiano
     * in fondo, nell'ordine della scheda, con quello che si e' appena scritto - il recupero e il suo modo compresi -; e tutti
     * o nessuno.
     */
    /**
     * «Elimina i blocchi spuntati» (28/10, Luca: «Oltre a duplica blocchi metti anche comando "elimina i blocchi
     * selezionati"»): i blocchi spuntati se ne vanno, e le loro righe non si leggono - un numero sbagliato proprio li' non
     * ferma il comando. Tutti spuntati si rifiuta: una scheda tiene sempre un blocco.
     */
    @Test
    @DisplayName("«Elimina» toglie i blocchi spuntati senza leggerli; tutti spuntati si rifiuta e non toglie niente")
    void theTickedBlocksAreDeleted() {
        PlanBlocksForm typed = form(null, row(warmup.getId(), "WARMUP", "DISTANCE", null, set("2000", "facile", "")),
                row(work.getId(), "WORK", "DISTANCE", null, set("mille", "4:00", "")));
        typed.setPicked(new java.util.ArrayList<>(List.of(work.getId())));
        int before = plan.getBlocks().size();
        assertThat(service.saveBlocks(ATHLETE, PLAN, typed, "deletePicked")).as("la riga che se ne va non si legge")
                .isEmpty();
        assertThat(plan.getBlocks()).hasSize(before - 1).extracting(TrainingPlanBlock::getId).doesNotContain(work.getId());
        assertThat(plans(warmup)).as("gli altri si salvano com'erano scritti")
                .containsExactly(new TrainingPlanBlock.SetPlan(2000, null, "facile", null));

        PlanBlocksForm all = form(null);
        all.setPicked(new java.util.ArrayList<>(plan.getBlocks().stream().map(TrainingPlanBlock::getId).toList()));
        assertThat(service.saveBlocks(ATHLETE, PLAN, all, "deletePicked")).contains("plan.blocks.error.keepOne");
        assertThat(plan.getBlocks()).as("tutti spuntati: nessuno se ne va").hasSize(before - 1);

        PlanBlocksForm plain = form(null);
        plain.setPicked(new java.util.ArrayList<>(List.of(warmup.getId())));
        service.saveBlocks(ATHLETE, PLAN, plain, null);
        assertThat(plan.getBlocks()).as("senza il comando la spunta non fa niente").hasSize(before - 1);
    }

    @Test
    @DisplayName("«Duplica» copia in fondo i blocchi spuntati, nell'ordine della scheda; oltre il tetto rifiuta tutto")
    void theTickedBlocksAreDuplicated() {
        PlanBlocksForm.BlockRow repeats = row(work.getId(), "WORK", "DISTANCE", null, set("800", "4:00", "200", "WALKING"),
                set("800", "4:00", "200", "WALKING"));
        repeats.setRecoveryMeasure("DISTANCE");
        PlanBlocksForm typed = form(null, row(warmup.getId(), "WARMUP", "DISTANCE", null, set("2000", "facile", "")),
                repeats);
        typed.setPicked(new java.util.ArrayList<>(List.of(work.getId(), warmup.getId())));
        assertThat(service.saveBlocks(ATHLETE, PLAN, typed, "duplicate")).isEmpty();
        assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getKind).containsExactly(TrainingPlanBlock.Kind.WARMUP,
                TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.WARMUP, TrainingPlanBlock.Kind.WORK);
        TrainingPlanBlock copy = plan.getBlocks().get(3);
        assertThat(plans(copy)).as("la copia ha quello appena scritto, il recupero e il suo modo compresi").containsExactly(
                new TrainingPlanBlock.SetPlan(800, null, "4:00", null, 200, TrainingPlanBlock.Recovery.WALKING),
                new TrainingPlanBlock.SetPlan(800, null, "4:00", null, 200, TrainingPlanBlock.Recovery.WALKING));
        assertThat(copy.getRecoveryMeasure()).isEqualTo(TrainingPlanBlock.Measure.DISTANCE);
        assertThat(copy.getId()).isNotEqualTo(work.getId());

        PlanBlocksForm plain = form(null);
        plain.setPicked(new java.util.ArrayList<>(List.of(work.getId())));
        service.saveBlocks(ATHLETE, PLAN, plain, null);
        assertThat(plan.getBlocks()).as("senza il comando la spunta non fa niente").hasSize(4);

        while (plan.getBlocks().size() < TrainingPlan.MOST_BLOCKS - 1) {
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        }
        PlanBlocksForm full = form(null);
        full.setPicked(new java.util.ArrayList<>(List.of(work.getId(), warmup.getId())));
        assertThat(service.saveBlocks(ATHLETE, PLAN, full, "duplicate")).contains("plan.blocks.error.duplicateFull");
        assertThat(plan.getBlocks()).as("due non ci stanno: nessuno").hasSize(TrainingPlan.MOST_BLOCKS - 1);
    }

    @Test
    @DisplayName("una scheda si crea dello sport chiesto, con un blocco; uno sport che non e' di una scheda e' palestra")
    void aScheduleIsBornOfItsSport() {
        assertThat(service.create(ATHLETE, "Camminata", SportType.WALKING)).isPresent();
        assertThat(service.create(ATHLETE, "Giro", SportType.CYCLING)).isPresent();
        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository, Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TrainingPlan::getSport)
                .containsExactly(SportType.WALKING, SportType.STRENGTH);
        assertThat(saved.getAllValues().get(0).getBlocks()).hasSize(1);
        assertThat(saved.getAllValues().get(0).getBlocks().get(0).getSets()).as("con una serie da scrivere").hasSize(1);
        assertThat(saved.getAllValues().get(1).getBlocks()).isEmpty();
    }

    @Test
    @DisplayName("una scheda nuova nasce con i blocchi scritti, o non nasce")
    void aNewScheduleIsBornWithItsBlocks() {
        PlanBlocksForm bad = form("Ripetute", row(null, "WORK", "TIME", null, set("1000", "", "")));
        bad.setSport("RUNNING");
        assertThat(service.createBlocks(ATHLETE, bad, null).refusal()).as("mille minuti")
                .isEqualTo("plan.blocks.error.duration");
        assertThat(bad.getRefusedAt()).isEqualTo(new app.myono.dto.BlockFields.Where(1, 1, "1000"));
        Mockito.verify(repository, Mockito.never()).save(Mockito.any());

        PlanBlocksForm gym = form("Spinta", row(null, "WORK", "DISTANCE", null, set("", "", "")));
        gym.setSport("STRENGTH");
        assertThat(service.createBlocks(ATHLETE, gym, null).refusal()).as("la palestra non ha blocchi")
                .isEqualTo("plan.blocks.error.sport");

        PlanBlocksForm good = form("Ripetute", row(null, "WORK", "DISTANCE", "SLED_PUSH", set("1000", "4:38/km", "90"),
                set("1000", "4:38/km", "")));
        good.setSport("RUNNING");
        assertThat(service.createBlocks(ATHLETE, good, "addBlock").planId()).isNotNull();
        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository).save(saved.capture());
        assertThat(saved.getValue().getSport()).isEqualTo(SportType.RUNNING);
        assertThat(saved.getValue().getBlocks()).hasSize(2);
        assertThat(plans(saved.getValue().getBlocks().get(0))).hasSize(2)
                .allMatch(one -> one.distanceM() == 1000);
        assertThat(saved.getValue().getBlocks().get(0).getStation()).isNull();
    }

    @Test
    @DisplayName("lo sport si cambia fra gli sport a blocchi; lasciando Hyrox le stazioni si tolgono")
    void theSportChangesAmongBlockSports() {
        TrainingPlan hyrox = new TrainingPlan(UUID.randomUUID(), ATHLETE, "Stazioni", SportType.HYROX);
        TrainingPlanBlock sled = hyrox.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK);
        app.myono.dto.UniformBlocks.write(sled, TrainingPlanBlock.Kind.WORK, 2, 50, null, null, 60, HyroxStation.SLED_PUSH);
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

    /**
     * «Salva modifiche» → «Applica a questa» (04/12, Luca: «salvando deve chiedere se crearne una nuova con le modifiche o
     * applicare le modifiche a quella»): la pagina manda la scheda intera, nel suo ordine. Un blocco con il suo id si
     * riscrive al suo posto, una riga senza id è un blocco nuovo, uno che il modulo non porta se ne va.
     */
    @Test
    @DisplayName("«Applica a questa»: la scheda intera si riscrive, nell'ordine del modulo, per id")
    void theDraftIsAppliedWhole() {
        TrainingPlanBlock cooldown = plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.COOLDOWN);
        UUID stranger = UUID.randomUUID();
        PlanBlocksForm draft = form("Ripetute nuove",
                row(work.getId(), "WORK", "DISTANCE", null, set("1000", "4:30/km", "90"), set("1000", "4:30/km", "")),
                row(null, "WORK", "DISTANCE", null, set("400", "", "")),
                row(warmup.getId(), "WARMUP", "DISTANCE", null, set("3000", "facile", "")),
                row(warmup.getId(), "WORK", "DISTANCE", null, set("200", "", "")),
                row(stranger, "COOLDOWN", "TIME", null, set("10:00", "", "")));

        assertThat(service.rewriteBlocks(ATHLETE, PLAN, draft)).isEmpty();
        assertThat(plan.getName()).isEqualTo("Ripetute nuove");
        List<TrainingPlanBlock> blocks = plan.getBlocks();
        assertThat(blocks).as("cinque righe, cinque blocchi; il defaticamento che il modulo non porta è tolto").hasSize(5)
                .noneMatch(block -> block.getId().equals(cooldown.getId()));
        assertThat(blocks.get(0).getId()).as("il lavoro primo, con il suo id").isEqualTo(work.getId());
        assertThat(plans(blocks.get(0))).hasSize(2).allMatch(one -> one.distanceM() == 1000);
        assertThat(blocks.get(1).getId()).as("una riga senza id è un blocco nuovo").isNotIn(work.getId(), warmup.getId());
        assertThat(plans(blocks.get(1)).get(0).distanceM()).isEqualTo(400);
        assertThat(blocks.get(2).getId()).as("il riscaldamento terzo, riscritto").isEqualTo(warmup.getId());
        assertThat(plans(blocks.get(2)).get(0).distanceM()).isEqualTo(3000);
        assertThat(blocks.get(3).getId()).as("lo stesso id una seconda volta è un blocco nuovo")
                .isNotEqualTo(warmup.getId());
        assertThat(blocks.get(4).getId()).as("un id che non è della scheda non si trova").isNotEqualTo(stranger);
        assertThat(blocks.get(4).getKind()).isEqualTo(TrainingPlanBlock.Kind.COOLDOWN);
    }

    @Test
    @DisplayName("«Applica a questa» rifiutato non scrive niente, e un blocco almeno resta")
    void aRefusedDraftWritesNothing() {
        PlanBlocksForm draft = form("Nome nuovo", row(work.getId(), "WORK", "DISTANCE", null, set("1000", "", "")),
                row(null, "WORK", "TIME", null, set("1000", "", "")));

        assertThat(service.rewriteBlocks(ATHLETE, PLAN, draft)).contains("plan.blocks.error.duration");
        assertThat(draft.getRefusedAt()).as("la frase dice il blocco").isEqualTo(new app.myono.dto.BlockFields.Where(2, 1, "1000"));
        assertThat(plan.getName()).isEqualTo("Ripetute");
        assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getId).containsExactly(warmup.getId(), work.getId());

        assertThat(service.rewriteBlocks(ATHLETE, PLAN, form("Ripetute"))).contains("plan.blocks.error.keepOne");
        assertThat(plan.getBlocks()).hasSize(2);
        assertThat(service.rewriteBlocks(UUID.randomUUID(), PLAN, form("Altrui", row(null, "WORK", "DISTANCE", null,
                set("1", "", ""))))).as("la scheda di un altro non si trova").isEmpty();
        assertThat(plan.getName()).isEqualTo("Ripetute");
    }

    @Test
    @DisplayName("«Crea una nuova»: la bozza nasce scheda nuova dello stesso sport, e quella aperta resta com'era")
    void theDraftBecomesANewSchedule() {
        PlanBlocksForm draft = form("Ripetute bis", row(work.getId(), "WORK", "DISTANCE", null, set("800", "", "")),
                row(warmup.getId(), "WARMUP", "DISTANCE", null, set("1500", "", "")));

        TrainingPlanService.BlocksCreated created = service.copyBlocks(ATHLETE, PLAN, draft);
        assertThat(created.planId()).isNotNull().isNotEqualTo(PLAN);
        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository).save(saved.capture());
        TrainingPlan copy = saved.getValue();
        assertThat(copy.getSport()).isEqualTo(SportType.RUNNING);
        assertThat(copy.getName()).isEqualTo("Ripetute bis");
        assertThat(copy.getBlocks()).extracting(TrainingPlanBlock::getId).as("blocchi suoi, non quelli di partenza")
                .doesNotContain(work.getId(), warmup.getId());
        assertThat(plans(copy.getBlocks().get(0)).get(0).distanceM()).isEqualTo(800);
        assertThat(plan.getName()).isEqualTo("Ripetute");
        assertThat(plan.getBlocks()).extracting(TrainingPlanBlock::getId).containsExactly(warmup.getId(), work.getId());

        assertThat(service.copyBlocks(UUID.randomUUID(), PLAN, draft).planId()).as("la scheda di un altro non si copia")
                .isNull();
    }

    /** Luca, 06/12: una scheda a blocchi letta da una foto nasce importata (V275); scritta a mano no. */
    @Test
    @DisplayName("una scheda a blocchi letta da una foto nasce importata")
    void aPhotographedScheduleIsImported() {
        PlanBlocksForm photographed = form("Ripetute", row(null, "WORK", "DISTANCE", null, set("1000", "4:38/km", "90")));
        photographed.setSport("RUNNING");
        photographed.setImported(true);
        PlanBlocksForm byHand = form("Ripetute", row(null, "WORK", "DISTANCE", null, set("1000", "4:38/km", "90")));
        byHand.setSport("RUNNING");
        assertThat(service.createBlocks(ATHLETE, photographed, null).planId()).isNotNull();
        assertThat(service.createBlocks(ATHLETE, byHand, null).planId()).isNotNull();

        org.mockito.ArgumentCaptor<TrainingPlan> saved = org.mockito.ArgumentCaptor.forClass(TrainingPlan.class);
        Mockito.verify(repository, Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TrainingPlan::isImported).containsExactly(true, false);
    }
}
