package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlanBlockView;
import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * <b>Le schede per ogni sport, rese davvero</b> (V149, DA-FARE §37 L1, mock dell'08/10): la pagina di una scheda a
 * blocchi, la libreria con il filtro, «Nuova scheda» con lo sport. Il modello lo scrive il controller vero
 * ({@link GymPages.Server}).
 */
class AScheduleOfEverySportTest {

    private static final UUID RUN = UUID.randomUUID();

    private static TrainingPlanView intervals() {
        return new TrainingPlanView(RUN, "Ripetute 6×1000", null, List.of(), 0, SportType.RUNNING, List.of(
                new PlanBlockView(UUID.randomUUID(), Kind.WARMUP, 1, 2000, null, "6:00/km", null, null),
                new PlanBlockView(UUID.randomUUID(), Kind.WORK, 6, 1000, null, "4:38/km", 90, null),
                new PlanBlockView(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 600, null, null, null)));
    }

    private static String blocksPage(GymPages.Server server, TrainingPlanView plan, Map<String, Object> flash) {
        return TemplatePages.main("plan/blocks", server.openBlocks(plan, flash));
    }

    @Test
    @DisplayName("la scheda a blocchi e' un modulo: un campo per numero, per id, il salva nascosto per primo")
    void theBlocksAreOneForm() {
        TrainingPlanView plan = intervals();
        String page = blocksPage(new GymPages.Server(), plan, Map.of());

        String form = TemplatePages.element(page, "id=\"blocchi\"");
        assertThat(form).contains("action=\"/plans/" + RUN + "/blocks\"");
        assertThat(form.indexOf("type=\"submit\"")).as("l'Invio preme il salva, non la freccia del primo blocco")
                .isEqualTo(form.indexOf("<button class=\"sr-only\" type=\"submit\"") + "<button class=\"sr-only\" ".length());
        for (int at = 0; at < 3; at++) {
            assertThat(form).contains("name=\"blocks[" + at + "].id\" value=\"" + plan.blocks().get(at).id() + "\"");
        }
        assertThat(form).as("i numeri come si leggono").contains("value=\"2\"").contains("value=\"4:38/km\"")
                .contains("value=\"1:30\"").contains("value=\"10:00\"");
        assertThat(form).as("le frecce e la X sono comandi dello stesso modulo, senza la validazione del browser")
                .contains("value=\"up:" + plan.blocks().get(1).id() + "\"")
                .contains("value=\"removeBlock:" + plan.blocks().get(2).id() + "\"")
                .doesNotContain("value=\"up:" + plan.blocks().get(0).id() + "\"")
                .contains("value=\"addBlock\"");
        assertThat(form).as("lo sport scelto, fra gli sport a blocchi; una scheda salvata non diventa una palestra")
                .containsPattern("name=\"sport\" value=\"RUNNING\"\\s+checked")
                .doesNotContain("value=\"STRENGTH\"").doesNotContain("sport=STRENGTH");
        assertThat(page).as("il totale lo fa Java, come nel mock").contains("<b>8 km</b> · ~57 min");
        assertThat(TemplatePages.element(form, "id=\"blocco-1\"")).as("ogni blocco dice i suoi minuti")
                .contains("~35 min").contains("6 × 1 km").contains("rec 1:30");
        assertThat(page).as("niente «Esegui»: il tracker e' della palestra").doesNotContain("/execute");
    }

    @Test
    @DisplayName("un rifiuto torna com'era scritto, con la frase")
    void aRefusalComesBackAsTyped() {
        TrainingPlanView plan = intervals();
        PlanBlocksForm typed = new PlanBlocksForm();
        typed.setName("Ripetute");
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setId(plan.blocks().get(1).id());
        row.setKind("WORK");
        row.setDistance("1000");
        row.setUnit("m");
        row.setDuration("4:00");
        typed.getBlocks().add(row);
        Map<String, Object> flash = new HashMap<>();
        flash.put("blocksTyped", typed);
        flash.put("builderError", "plan.blocks.error.oneMeasure");

        String page = blocksPage(new GymPages.Server(), plan, flash);

        assertThat(page).contains("data-arrive-here").contains("Un blocco ha una distanza o un tempo")
                .contains("value=\"4:00\"").contains("value=\"1000\"");
    }

    @Test
    @DisplayName("Hyrox ha la stazione")
    void hyroxHasTheStation() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Stazioni", null, List.of(), 0,
                SportType.HYROX, List.of(new PlanBlockView(UUID.randomUUID(), Kind.WORK, 2, 50, null, null, 60,
                        app.hybrx.model.HyroxStation.SLED_PUSH)));
        String page = blocksPage(new GymPages.Server(), hyrox, Map.of());
        assertThat(page).contains("blocks[0].station").containsPattern("value=\"SLED_PUSH\"\\s+selected");
    }

    @Test
    @DisplayName("la libreria: il filtro con gli sport che ha, la riga di una scheda a blocchi, «Esegui» solo in palestra")
    void theLibraryFiltersBySport() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView gym = GymPages.forzaA();
        List<TrainingPlanView> library = List.of(gym, intervals());

        String all = TemplatePages.main("plan/list", server.list(library));
        String filter = TemplatePages.element(all, "class=\"plan-filter\"");
        assertThat(filter).contains(">Tutte<").contains(">Palestra<").contains(">Corsa<").doesNotContain(">Nuoto<")
                .contains("href=\"/plans?sport=RUNNING\"");
        assertThat(all).contains("Corsa · 8 km · ~57 min").contains("Palestra · 5 esercizi");
        assertThat(all).contains("/plans/" + gym.id() + "/execute")
                .doesNotContain("/plans/" + RUN + "/execute")
                .as("«Esegui» su ogni riga: su una scheda a blocchi apre la scheda")
                .containsPattern("class=\"btn btn-primary plan-row-go\" href=\"/plans/" + RUN + "\"");
        assertThat(all).contains("record-ico plan-sport-ico plan-grip");

        String running = TemplatePages.main("plan/list", server.list(library, "RUNNING"));
        assertThat(running).contains("Ripetute 6×1000").doesNotContain(gym.name());
        assertThat(running).as("filtrata non si riordina").doesNotContain("plan-grip").doesNotContain("plan-order");
        assertThat(TemplatePages.main("plan/list", server.list(List.of(GymPages.forzaA()))))
                .as("uno sport solo: niente filtro").doesNotContain("plan-filter");
    }

    /**
     * Luca, 09/10: <i>«quando clicco nuova scheda, la selezione dello sport deve essere lo step 1»</i>. Il primo passo e'
     * un modulo che manda lo sport al passo «Come»; «Indietro» da li' ci torna con lo sport scelto.
     */
    @Test
    @DisplayName("«Nuova scheda»: il passo 1 e' lo sport, un modulo che lo manda al passo «Come»")
    void aNewScheduleStartsFromTheSport() {
        GymPages.Server server = new GymPages.Server();
        Map<String, Object> first = new HashMap<>();
        assertThat(server.sportStep(null, first)).isEqualTo("plan/new");
        String page = TemplatePages.main("plan/new", first);
        String step = TemplatePages.element(page, "class=\"plan-create-sport-step\"");
        assertThat(step).contains("action=\"/plans/new\"").contains("method=\"get\"").contains("Passo 1 di 3 · Sport")
                .contains("Che sport è?").containsPattern("value=\"STRENGTH\"\\s+checked")
                .contains("value=\"RUNNING\"").doesNotContain("CYCLING").contains("type=\"submit\"");
        assertThat(page).as("il passo dello sport non ha ancora le strade").doesNotContain("plan-create-choice-card")
                .doesNotContain("id=\"foto\"");

        Map<String, Object> back = new HashMap<>();
        server.sportStep("RUNNING", back);
        assertThat(TemplatePages.main("plan/new", back)).as("«Indietro» ritrova lo sport scelto")
                .containsPattern("value=\"RUNNING\"\\s+checked");
        assertThat(server.newPlan("CYCLING", new HashMap<>())).as("la bici non ha schede: e' la palestra")
                .isEqualTo("plan/new");
    }

    @Test
    @DisplayName("il passo «Come» della palestra e' quello di sempre, con le tre strade e «Indietro» allo sport")
    void theGymKeepsItsThreeWays() {
        Map<String, Object> gymModel = new HashMap<>();
        assertThat(new GymPages.Server().newPlan("STRENGTH", gymModel)).isEqualTo("plan/new");
        String gym = TemplatePages.main("plan/new", gymModel);
        assertThat(gym).contains("value=\"own\"").contains("value=\"hybrx\"").contains("value=\"photo\"")
                .doesNotContain("is-soon").contains("href=\"/plans/new?scelto=STRENGTH\"")
                .contains("data-plan-create-progress-before").contains("action=\"/plans/import\"")
                .doesNotContain("plan-create-sport-step");
    }

    /**
     * Luca, 09/10: <i>«se scelgo qualsiasi altro sport devo avere solo due opzioni abilitate, la scrivo io, e fotografa
     * una scheda, me la scrive Hybrx a breve»</i>.
     */
    @Test
    @DisplayName("il passo «Come» della corsa: la scrivo io e la foto, Hybrx «A breve» e senza radio")
    void aBlockSportHasTwoWaysAndOneSoon() {
        Map<String, Object> runModel = new HashMap<>();
        assertThat(new GymPages.Server().newPlan("RUNNING", runModel)).isEqualTo("plan/new");
        String run = TemplatePages.main("plan/new", runModel);
        String form = TemplatePages.element(run, "class=\"plan-create-wizard\"");
        assertThat(form).contains("action=\"/plans/new/blocks\"").contains("method=\"get\"")
                .contains("<input type=\"hidden\" name=\"sport\" value=\"RUNNING\">")
                .contains("value=\"own\"").contains("value=\"photo\"").doesNotContain("value=\"hybrx\"")
                .contains("Me la scrive Hybrx").contains("A breve").contains("aria-disabled=\"true\"")
                .contains("href=\"/plans/new?scelto=RUNNING\"");
        assertThat(TemplatePages.element(run, "id=\"foto\"")).contains("action=\"/plans/import/blocks\"")
                .contains("<input type=\"hidden\" name=\"sport\" value=\"RUNNING\">");
        assertThat(run).as("niente creazione guidata della palestra").doesNotContain("data-plan-create-exercise-list");

        Map<String, Object> noScan = new HashMap<>();
        new GymPages.Server(true, false).newPlan("RUNNING", noScan);
        assertThat(TemplatePages.main("plan/new", noScan)).as("senza la lettura delle foto, la carta non c'e'")
                .doesNotContain("value=\"photo\"").doesNotContain("id=\"foto\"").contains("A breve");
    }

    @Test
    @DisplayName("«La scrivo io» della corsa: la pagina della scheda senza id, lo sport nell'occhiello, «Indietro» al passo «Come»")
    void theBlocksPageIsTheLastStep() {
        Map<String, Object> runModel = new HashMap<>();
        assertThat(new GymPages.Server().newBlocks("RUNNING", null, runModel)).isEqualTo("plan/blocks");
        String run = TemplatePages.main("plan/blocks", runModel);
        assertThat(run).contains("action=\"/plans/new/blocks\"").contains("Nuova scheda · Corsa")
                .contains("<input type=\"hidden\" name=\"sport\" value=\"RUNNING\">")
                .contains("href=\"/plans/new?sport=RUNNING\"").doesNotContain("plan-sport-tiles")
                .as("un blocco da riempire, aperto, senza id").contains("blocks[0].kind").doesNotContain("blocks[0].id")
                .doesNotContain("/delete");
        assertThat(new GymPages.Server().newBlocks("STRENGTH", null, new HashMap<>()))
                .as("la palestra non ha questa pagina").isEqualTo("redirect:/plans/new?sport=STRENGTH");
    }

    @Test
    @DisplayName("«Nuova scheda» di corsa offre i modelli di Hybrx, e uno scelto riempie la pagina senza salvare")
    void aTemplateFillsThePage() {
        GymPages.Server server = new GymPages.Server();
        Map<String, Object> plain = new HashMap<>();
        server.newBlocks("RUNNING", null, plain);
        String page = TemplatePages.main("plan/blocks", plain);
        assertThat(TemplatePages.element(page, "class=\"plan-filter plan-templates\""))
                .contains("href=\"/plans/new/blocks?sport=RUNNING&amp;modello=run_intervals\"").contains(">Ripetute 6×1000<")
                .doesNotContain("swim_");

        PlanBlocksForm intervals = new PlanBlocksForm();
        intervals.setName("Ripetute 6×1000");
        intervals.setSport("RUNNING");
        PlanBlocksForm.BlockRow work = new PlanBlocksForm.BlockRow();
        work.setKind("WORK");
        work.setRepeats("6");
        work.setDistance("1000");
        work.setUnit("m");
        work.setTarget("4:40/km");
        intervals.getBlocks().add(work);
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.hybrx.service.ScheduleTemplates.Template.RUN_INTERVALS),
                org.mockito.ArgumentMatchers.any())).thenReturn(intervals);
        Map<String, Object> chosen = new HashMap<>();
        server.newBlocks("RUNNING", "run_intervals", chosen);
        String filled = TemplatePages.main("plan/blocks", chosen);
        assertThat(filled).contains("value=\"4:40/km\"").contains(">Ripetute 6×1000</textarea>")
                .contains("action=\"/plans/new/blocks\"").containsPattern("modello=run_intervals\"[^>]*aria-current");
    }
}
