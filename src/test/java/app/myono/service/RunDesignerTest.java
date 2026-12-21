package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import app.myono.TestJson;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.RunBrief;
import app.myono.dto.RunDraft;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.model.TrainingPlanBlock.Recovery;
import app.myono.service.RunDesigner.Written;
import app.myono.service.RunDesigner.Zone;
import app.myono.service.RunDesigner.Zones;

/**
 * The run and trail cards the model writes (12/12): Java works out the zones and checks every block, the model only picks
 * the shape and names a zone. Zone 2 is the athlete's heart rate (Luca: «sedute di corsa zona 2 in base a dati dell'utente»).
 */
class RunDesignerTest {

    /** A 5:00 flat kilometre and a maximum of 190. */
    private static final Zones ZONES = Zones.of(300, 190);

    private static RunBrief brief(RunBrief.Kind kind, Integer minutes, Integer km) {
        return new RunBrief(SportType.RUNNING, kind, minutes, km, "");
    }

    private static Written block(Kind kind, int repeats, Integer metres, Integer seconds, Zone zone, Integer rest) {
        return new Written(kind, repeats, metres, seconds, zone, rest, rest == null ? null : Recovery.JOGGING);
    }

    private static RunDesigner designer() {
        return new RunDesigner(null, null, null, null, null, null, null, null, TestJson.mapper(), null);
    }

    @Test
    @DisplayName("la zona 2 è il 60-70% della massima, scritta nel blocco con i battiti; i passi dal chilometro secco")
    void theZonesAreTheAthletes() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("run.write.zone.UPHILL", Locale.ITALIAN, "salita forte");
        assertThat(ZONES.z2Low()).isEqualTo(114);
        assertThat(ZONES.z2High()).isEqualTo(133);
        assertThat(ZONES.target(Zone.Z2, messages, Locale.ITALIAN)).isEqualTo("Z2 · 114–133 bpm");
        assertThat(ZONES.target(Zone.EASY, messages, Locale.ITALIAN)).isEqualTo("6:35/km");
        assertThat(ZONES.target(Zone.INTERVALS, messages, Locale.ITALIAN)).isEqualTo("5:10/km");
        assertThat(ZONES.target(Zone.UPHILL, messages, Locale.ITALIAN)).isEqualTo("salita forte");
        assertThat(ZONES.promptBlock()).contains("114-133 bpm").contains("THRESHOLD: 5:25/km");
        assertThat(Zones.of(null, 190).flatKm()).as("senza un chilometro detto, il ripiego dei piani")
                .isEqualTo(ScheduleTemplates.PACE_IF_UNSAID);
    }

    @Test
    @DisplayName("una scheda giusta passa: riscaldamento, ripetute con il recupero, defaticamento, un'ora")
    void aGoodCardPasses() {
        List<Written> card = List.of(block(Kind.WARMUP, 1, null, 900, Zone.EASY, null),
                block(Kind.WORK, 6, 1000, null, Zone.INTERVALS, 90),
                block(Kind.COOLDOWN, 1, null, 600, Zone.EASY, null));
        assertThat(RunDesigner.faults(card, brief(RunBrief.Kind.INTERVALS, 60, null), ZONES)).isEmpty();
    }

    @Test
    @DisplayName("Java rifiuta quello che non va, con le parole per il modello")
    void javaRefuses() {
        assertThat(RunDesigner.faults(List.of(), brief(RunBrief.Kind.ANY, 45, null), ZONES)).hasSize(1);
        assertThat(RunDesigner.faults(List.of(block(Kind.WORK, 1, 5000, 1500, Zone.EASY, null)),
                brief(RunBrief.Kind.ANY, 30, null), ZONES)).anyMatch(fault -> fault.contains("either metres or seconds"));
        assertThat(RunDesigner.faults(List.of(block(Kind.WARMUP, 1, null, 2700, Zone.EASY, null)),
                brief(RunBrief.Kind.ANY, 45, null), ZONES)).contains("there is no WORK block");
        assertThat(RunDesigner.faults(List.of(block(Kind.WORK, 1, null, 2700, null, null)),
                brief(RunBrief.Kind.ANY, 45, null), ZONES)).anyMatch(fault -> fault.contains("zone must be"));
        assertThat(RunDesigner.faults(List.of(block(Kind.WORK, 1, null, 2700, Zone.EASY, null)),
                brief(RunBrief.Kind.ZONE2, 45, null), ZONES)).as("una zona 2 corre in zona 2")
                .anyMatch(fault -> fault.contains("ZONE2"));
        assertThat(RunDesigner.faults(List.of(block(Kind.WORK, 1, null, 1200, Zone.Z2, null)),
                brief(RunBrief.Kind.ZONE2, 60, null), ZONES)).as("venti minuti per un'ora")
                .anyMatch(fault -> fault.contains("must last about 60"));
        assertThat(RunDesigner.faults(List.of(block(Kind.WORK, 31, 400, null, Zone.INTERVALS, 60)),
                brief(RunBrief.Kind.INTERVALS, 60, null), ZONES)).anyMatch(fault -> fault.contains("repeats"));
    }

    @Test
    @DisplayName("a km: la distanza conta, anche quella dei blocchi a tempo al passo della loro zona")
    void byDistance() {
        // 50 minuti in zona 2 a 6:35/km sono 7,6 km.
        List<Written> card = List.of(block(Kind.WORK, 1, null, 3000, Zone.Z2, null));
        assertThat(RunDesigner.faults(card, brief(RunBrief.Kind.ZONE2, null, 8), ZONES)).isEmpty();
        assertThat(RunDesigner.faults(card, brief(RunBrief.Kind.ZONE2, null, 12), ZONES))
                .anyMatch(fault -> fault.contains("must cover about 12 km"));
    }

    @Test
    @DisplayName("la lunghezza la mette Java: chiesti 10 km, il modello ne scrive 3, e il lavoro si allunga fino a 10")
    void javaFitsTheLength() {
        // Production, 12/12: «the session covers about 3 km; it must cover about 10 km», twice, and the card was refused.
        List<Written> written = List.of(block(Kind.WARMUP, 1, null, 300, Zone.EASY, null),
                block(Kind.WORK, 1, null, 900, Zone.Z2, null));
        RunBrief tenKm = brief(RunBrief.Kind.ZONE2, null, 10);
        assertThat(RunDesigner.faults(written, tenKm, ZONES)).anyMatch(fault -> fault.contains("must cover about 10 km"));
        List<Written> fitted = RunDesigner.fitted(written, tenKm, ZONES);
        assertThat(RunDesigner.faults(fitted, tenKm, ZONES)).isEmpty();
        assertThat(fitted.get(0)).as("il riscaldamento resta com'è: si allunga il lavoro").isEqualTo(written.get(0));
        assertThat(fitted.get(1).seconds() % 60).as("minuti interi").isZero();

        // An hour asked, twenty minutes written: the work grows, the intervals never change.
        List<Written> intervals = List.of(block(Kind.WARMUP, 1, null, 300, Zone.EASY, null),
                block(Kind.WORK, 6, 1000, null, Zone.INTERVALS, 90), block(Kind.COOLDOWN, 1, null, 300, Zone.EASY, null));
        RunBrief anHour = brief(RunBrief.Kind.INTERVALS, 60, null);
        List<Written> stretched = RunDesigner.fitted(intervals, anHour, ZONES);
        assertThat(stretched.get(1)).isEqualTo(intervals.get(1));
        assertThat(RunDesigner.faults(stretched, anHour, ZONES)).isEmpty();

        // Ten 1000 m repeats are already more than 5 km: nothing to stretch, the model is asked again.
        List<Written> tooMuch = List.of(block(Kind.WORK, 10, 1000, null, Zone.INTERVALS, 90));
        assertThat(RunDesigner.fitted(tooMuch, brief(RunBrief.Kind.INTERVALS, null, 5), ZONES)).isEqualTo(tooMuch);
    }

    @Test
    @DisplayName("i blocchi si leggono anche da un elenco senza la chiave «blocks»")
    void aBareListIsRead() {
        assertThat(designer().read("[{\"kind\":\"WORK\",\"repeats\":1,\"metres\":10000,\"zone\":\"Z2\"}]")).hasSize(1);
        assertThat(designer().read("{\"card\":{\"blocks\":[{\"kind\":\"WORK\",\"repeats\":1,\"seconds\":600,"
                + "\"zone\":\"Z2\"}]}}")).hasSize(1);
    }

    @Test
    @DisplayName("la risposta del modello si legge in valori chiusi: un valore sconosciuto è null, e i controlli lo dicono")
    void theAnswerIsRead() {
        List<Written> read = designer().read("```json\n{\"blocks\":[{\"kind\":\"work\",\"repeats\":6,\"metres\":1000,"
                + "\"seconds\":null,\"zone\":\"INTERVALS\",\"recoverySeconds\":90,\"recovery\":\"JOGGING\"},"
                + "{\"kind\":\"SPRINT\",\"repeats\":1,\"metres\":null,\"seconds\":600,\"zone\":\"4:30/km\"}]}\n```");
        assertThat(read).hasSize(2);
        assertThat(read.get(0)).isEqualTo(new Written(Kind.WORK, 6, 1000, null, Zone.INTERVALS, 90, Recovery.JOGGING));
        assertThat(read.get(1).kind()).isNull();
        assertThat(read.get(1).zone()).as("un passo scritto dal modello non è una zona").isNull();
        assertThat(designer().read("non è JSON")).isEmpty();
    }

    @Test
    @DisplayName("la proposta diventa il passo «Scheda»: i blocchi, il passo o la zona, il recupero e come si fa")
    void theDraftFillsTheStep() {
        RunDraft draft = RunDraft.of("Ripetute · 60′", List.of(
                new RunDraft.Block(Kind.WARMUP, 1, null, 900, "6:35/km", null, null),
                new RunDraft.Block(Kind.WORK, 6, 1000, null, "5:10/km", 90, Recovery.JOGGING)));
        PlanBlocksForm form = draft.toForm(SportType.RUNNING);
        assertThat(form.getName()).isEqualTo("Ripetute · 60′");
        assertThat(form.getSport()).isEqualTo("RUNNING");
        assertThat(form.getBlocks()).hasSize(2);
        assertThat(form.getBlocks().get(1).getSets()).hasSize(6);
        assertThat(form.getBlocks().get(1).getSets().get(0).getAmount()).isEqualTo("1000");
        assertThat(form.getBlocks().get(1).getSets().get(0).getTarget()).isEqualTo("5:10/km");
        assertThat(form.getBlocks().get(1).getSets().get(0).getRecoveryMode()).isEqualTo("JOGGING");
        assertThat(RunDraft.problem("plan.write.error.notUsable").failed()).isTrue();
    }

    @Test
    @DisplayName("il nome lo scrive Java: la seduta e quanto dura, o quanti km")
    void theNameIsJavas() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("run.write.kind.ZONE2", Locale.ITALIAN, "Zona 2");
        messages.addMessage("run.write.name.TRAIL", Locale.ITALIAN, "Trail");
        RunDesigner designer = new RunDesigner(null, null, null, null, null, null, null, null, TestJson.mapper(), messages);
        assertThat(designer.nameOf(brief(RunBrief.Kind.ZONE2, null, 10), Locale.ITALIAN)).isEqualTo("Zona 2 · 10 km");
        assertThat(designer.nameOf(new RunBrief(SportType.TRAIL, RunBrief.Kind.ANY, 90, null, ""), Locale.ITALIAN))
                .isEqualTo("Trail · 90′");
        assertThat(RunDesigner.requestBlock(brief(RunBrief.Kind.ZONE2, null, 10))).contains("about 10 km in all")
                .contains("session: ZONE2");
    }

    /** Luca, 21/12: «Guida nella scheda di corsa». */
    @Test
    @DisplayName("the run card is written with the core and the running module, after its own answer and rules")
    void theCardReadsTheRunningGuide() throws java.io.IOException {
        String prompt = RunDesigner.systemPrompt("");
        String core = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/allenamento/CORE.md")).strip();
        String running = java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/allenamento/MODULO-CORSA.md"))
                .strip();
        assertThat(prompt).contains(core).contains(running);
        assertThat(prompt.indexOf(running)).as("the guide after the answer asked").isGreaterThan(prompt.indexOf("blocks"));
    }
}
