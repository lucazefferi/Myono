package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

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
                app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WARMUP, 1, 2000, null, "6:00/km", null, null),
                app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 6, 1000, null, "4:38/km", 90, null),
                app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 600, null, null, null)));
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
        assertThat(form).as("i numeri come si leggono, una riga per serie (V157)").contains("value=\"2000\"")
                .contains("value=\"4:38/km\"").contains("value=\"1:30\"").contains("value=\"10:00\"")
                .containsPattern("value=\"1000\"\\s+maxlength=\"9\" name=\"blocks\\[1]\\.sets\\[5]\\.amount\"")
                .containsPattern("value=\"TIME\" data-block-field=\"measure\"\\s+name=\"blocks\\[2]\\.measure\" checked");
        assertThat(form).as("la X di una serie e «+ Aggiungi serie» sono comandi del modulo, come per la palestra")
                .contains("value=\"removeSet:" + plan.blocks().get(1).id() + ":6\"")
                .contains("value=\"addSet:" + plan.blocks().get(1).id() + "\"");
        assertThat(form).as("la X e «+ Aggiungi blocco» sono comandi dello stesso modulo; le frecce stanno in «Riordina»")
                .contains("value=\"removeBlock:" + plan.blocks().get(2).id() + "\"")
                .contains("value=\"addBlock\"");
        assertThat(form).as("lo sport non si cambia qui, come la palestra: il salva non lo manda")
                .doesNotContain("name=\"sport\"").contains("data-sport=\"RUNNING\"");
        assertThat(page).as("«Esegui scheda» come la palestra (dal 09/10, V154): un modulo suo dopo quello della scheda")
                .contains("<form id=\"plan-blocks-execute\" action=\"/plans/" + plan.id() + "/execute\"")
                .contains("form=\"plan-blocks-execute\"");
    }

    /**
     * Luca, 09/10, con la scheda della palestra salvata accanto a quella della corsa: <i>«la visualizzazione è diversa
     * rispetto a quando salvo la scheda di qualsiasi altro sport, devi adattarle tutte alla visualizzazione attuale di
     * palestra»</i>.
     */
    @Test
    @DisplayName("la scheda a blocchi salvata si legge come quella della palestra: testata, conto, carte, cestino")
    void theSavedBlocksLookLikeTheGym() {
        String page = blocksPage(new GymPages.Server(), intervals(), Map.of());
        assertThat(page).as("l'occhiello dice lo sport, col nome dei suoi (12/10)").contains(">Attività di corsa<")
                .as("il conto sotto al nome, da Java").contains("3 blocchi · 8 km · ~57 min")
                .as("il cestino della palestra, con il suo modulo dopo").contains("form=\"plan-blocks-delete\"")
                .contains("id=\"plan-blocks-delete\"").contains("plan-delete-button")
                .as("la testata della lista come la palestra").contains("plan-exercise-list-head").contains(">Blocchi<")
                .contains("plan-edit-hint");
        String card = TemplatePages.element(page, "id=\"blocco-1\"");
        assertThat(card).contains("card plan-read-item").contains("session-exercise-n")
                .contains("class=\"plan-block-kind-name\"").contains("name=\"blocks[1].sets[0].amount\"")
                .as("le pastiglie «Distanza | Tempo» e la griglia delle serie della palestra (V157)")
                .contains("plan-block-measure").contains(">Distanza<").contains(">Tempo<").contains(">Metri<")
                .contains(">Passo<").contains("session-grid session-grid-kg plan-set-grid").contains("session-add-set")
                .as("come si recupera (V165)").contains("name=\"blocks[1].recovery\"").contains(">Camminando<");
        String form = TemplatePages.element(page, "id=\"blocchi\"");
        assertThat(form).as("si salva da solo uscendo da un campo, come la carta della palestra")
                .contains("hx-trigger=\"change\"").contains("hx-swap=\"none\"").contains("data-plan-blocks")
                .contains("data-autosave-fallback").contains("id=\"plan-blocks-error\"")
                .as("«+ Aggiungi blocco» pieno, come «+ Aggiungi esercizio»").contains("plan-new plan-add-open");
        assertThat(page).contains("data-plan-saved");
    }

    @Test
    @DisplayName("il salvataggio da solo risponde il conto fuori banda, o la frase sotto al nome con un 422")
    void anAutosaveAnswersTheCountOrTheSentence() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView plan = intervals();
        PlanBlocksForm typed = new PlanBlocksForm();
        org.mockito.Mockito.when(server.plans.saveBlocks(GymPages.ATHLETE, RUN, typed, null))
                .thenReturn(java.util.Optional.empty());
        org.mockito.Mockito.when(server.plans.find(GymPages.ATHLETE, RUN)).thenReturn(java.util.Optional.of(plan));
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        org.springframework.mock.web.MockHttpServletResponse response = new org.springframework.mock.web.MockHttpServletResponse();
        assertThat(server.controller.saveBlocks(RUN, typed, null, "true", model,
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(), response))
                .isEqualTo("fragments/plan-blocks :: savedCount");
        assertThat(TemplatePages.view("fragments/plan-blocks :: savedCount", model))
                .contains("hx-swap-oob=\"true\"").contains("id=\"plan-count\"").contains("3 blocchi · 8 km · ~57 min");

        org.mockito.Mockito.when(server.plans.saveBlocks(GymPages.ATHLETE, RUN, typed, null)).thenAnswer(call -> {
            typed.refuse(new app.hybrx.dto.BlockFields.Where(3, 4, "90"));
            return java.util.Optional.of("plan.blocks.error.recovery");
        });
        org.springframework.mock.web.MockHttpServletResponse refused = new org.springframework.mock.web.MockHttpServletResponse();
        org.springframework.ui.ExtendedModelMap refusedModel = new org.springframework.ui.ExtendedModelMap();
        String view = server.controller.saveBlocks(RUN, typed, null, "true", refusedModel,
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(), refused);
        assertThat(refused.getStatus()).isEqualTo(422);
        assertThat(refused.getHeader("HX-Retarget")).isEqualTo("#plan-blocks-error");
        assertThat(TemplatePages.view(view, refusedModel)).as("la frase dice dove, con quello che c'era scritto (19/10)")
                .contains("Blocco 3, sessione 4").contains("«90»");
    }

    @Test
    @DisplayName("un rifiuto torna com'era scritto, con la frase")
    void aRefusalComesBackAsTyped() {
        TrainingPlanView plan = intervals();
        PlanBlocksForm typed = new PlanBlocksForm();
        typed.setName("Ripetute");
        PlanBlocksForm.BlockRow row = PlanBlocksForm.BlockRow.uniform(app.hybrx.model.TrainingPlanBlock.Kind.WORK, 2,
                1000, null, null, null, null);
        row.setId(plan.blocks().get(1).id());
        row.getSets().get(1).setAmount("4:00");
        typed.getBlocks().add(row);
        Map<String, Object> flash = new HashMap<>();
        flash.put("blocksTyped", typed);
        flash.put("builderError", "plan.blocks.error.distance");
        flash.put("builderErrorWhere", new app.hybrx.dto.BlockFields.Where(2, 2, "4:00"));

        String page = blocksPage(new GymPages.Server(), plan, flash);

        assertThat(page).contains("data-arrive-here").contains("nella scheda i metri interi")
                .contains("Blocco 2, sessione 2").contains("«4:00»")
                .contains("value=\"4:00\"").contains("value=\"1000\"");
    }

    @Test
    @DisplayName("Hyrox ha la stazione")
    void hyroxHasTheStation() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Stazioni", null, List.of(), 0,
                SportType.HYROX, List.of(app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 2, 50, null, null, 60,
                        app.hybrx.model.HyroxStation.SLED_PUSH)));
        String page = blocksPage(new GymPages.Server(), hyrox, Map.of());
        assertThat(page).contains("blocks[0].station").containsPattern("value=\"SLED_PUSH\"\\s+selected");
    }

    @Test
    @DisplayName("la libreria: una carta per disciplina, palestra, corsa e Hyrox in cima, «Nuova …» in ognuna, «Esegui» su ogni scheda")
    void theLibraryFiltersBySport() {
        GymPages.Server server = new GymPages.Server();
        TrainingPlanView gym = GymPages.forzaA();
        List<TrainingPlanView> library = List.of(gym, intervals());

        String all = TemplatePages.main("plan/list", server.list(library));
        // Luca, 12/10: «crea card con tutte le discipline (palestra, corsa, Hyrox e poi tutte le altre sotto)», ognuna con le
        // sue schede e la voce per crearne una nuova, come quando si avvia un'attivita' non programmata. Il filtro non c'e' piu'.
        assertThat(all).doesNotContain("plan-filter");
        int gymCard = all.indexOf("id=\"sport-STRENGTH\""), runCard = all.indexOf("id=\"sport-RUNNING\""),
                hyroxCard = all.indexOf("id=\"sport-HYROX\""), swimCard = all.indexOf("id=\"sport-SWIMMING\"");
        assertThat(gymCard).isPositive().isLessThan(runCard);
        assertThat(runCard).isLessThan(hyroxCard);
        assertThat(hyroxCard).as("il nuoto dopo Hyrox, con le altre").isLessThan(swimCard);
        String gymSection = TemplatePages.element(all, "id=\"sport-STRENGTH\"");
        String runSection = TemplatePages.element(all, "id=\"sport-RUNNING\"");
        String swimSection = TemplatePages.element(all, "id=\"sport-SWIMMING\"");
        assertThat(gymSection).contains(">Palestra<").contains(gym.name()).doesNotContain("Ripetute 6×1000")
                .contains("href=\"/plans/new?sport=STRENGTH\"").contains("Aggiungi scheda").contains("1 scheda");
        assertThat(runSection).contains(">Corsa<").contains("Ripetute 6×1000").doesNotContain(gym.name())
                .contains("href=\"/plans/new?sport=RUNNING\"").contains("Aggiungi attività").contains("1 attività");
        assertThat(swimSection).as("una disciplina senza schede ha la sua carta, con la voce per crearne una")
                .contains(">Nuoto<").contains("href=\"/plans/new?sport=SWIMMING\"").doesNotContain("plan-card-row");
        assertThat(TemplatePages.element(all, "id=\"sport-HYROX\"")).contains("Aggiungi circuito");
        assertThat(all).contains("Corsa · 8 km · ~57 min").contains("Palestra · 5 esercizi");
        assertThat(all).contains("/plans/" + gym.id() + "/execute")
                .as("«Esegui» su ogni riga, dal 09/10 anche su una scheda a blocchi: il tracker suo (V154)")
                .contains("/plans/" + RUN + "/execute")
                .doesNotContainPattern("class=\"btn btn-primary plan-row-go\" href=");
        assertThat(all).contains("record-ico plan-sport-ico plan-grip");

        String running = TemplatePages.main("plan/list", server.list(library, "RUNNING"));
        assertThat(running).contains("Ripetute 6×1000").doesNotContain(gym.name());
        assertThat(running).as("filtrata non si riordina").doesNotContain("plan-grip").doesNotContain("plan-order");
    }

    /**
     * «Che allenamento fai?» porta Ripetute, Hyrox e CrossFit alle schede di quello sport ({@code /plans?sport=}). Senza
     * nessuna, la libreria ripiegava su «Tutte» senza dirlo, e si vedeva la palestra (scan del lotto 1 dei moduli in
     * esecuzione): si apre la scheda nuova di quello sport. Uno sport che non e' di una scheda resta «Tutte».
     */
    @Test
    @DisplayName("le schede di uno sport che la libreria non ha: la scheda nuova di quello sport, non «Tutte»")
    void aSportWithoutSchedulesOpensANewOne() {
        GymPages.Server server = new GymPages.Server();
        when(server.plans.library(GymPages.ATHLETE)).thenReturn(List.of(GymPages.forzaA()));

        assertThat(server.controller.list("HYROX", new ExtendedModelMap())).isEqualTo("redirect:/plans/new?sport=HYROX");
        assertThat(server.controller.list("RUNNING", new ExtendedModelMap()))
                .isEqualTo("redirect:/plans/new?sport=RUNNING");
        assertThat(server.controller.list("STRENGTH", new ExtendedModelMap())).isEqualTo("plan/list");
        assertThat(server.controller.list("FOO", new ExtendedModelMap())).isEqualTo("plan/list");
        assertThat(server.controller.list(null, new ExtendedModelMap())).isEqualTo("plan/list");
    }

    /**
     * Luca, 09/10: <i>«quando clicco nuova scheda, la selezione dello sport deve essere lo step 1»</i>; e dal 12/10 il passo 1
     * e' l'elenco delle discipline come le carte della libreria (Luca: «idem su azioni rapide > crea un allenamento»): Palestra,
     * Corsa, Hyrox e poi le altre, ognuna una riga con la sua sagoma che porta al passo «Come» di quello sport. «Indietro» da li'
     * ci torna con lo sport scelto segnato.
     */
    @Test
    @DisplayName("«Nuovo allenamento»: il passo 1 e' l'elenco delle discipline, palestra, corsa e Hyrox in cima, ognuna verso il suo «Come»")
    void aNewScheduleStartsFromTheSport() {
        GymPages.Server server = new GymPages.Server();
        Map<String, Object> first = new HashMap<>();
        assertThat(server.sportStep(null, first)).isEqualTo("plan/new");
        String page = TemplatePages.main("plan/new", first);
        String step = TemplatePages.element(page, "class=\"plan-create-sport-step\"");
        assertThat(step).contains("Passo 1 di 3 · Sport").contains("Che sport è?").doesNotContain("CYCLING")
                .as("righe che portano, non radio con «Avanti»").doesNotContain("type=\"radio\"").doesNotContain("type=\"submit\"");
        int gym = step.indexOf("href=\"/plans/new?sport=STRENGTH\""), run = step.indexOf("href=\"/plans/new?sport=RUNNING\""),
                hyrox = step.indexOf("href=\"/plans/new?sport=HYROX\""), swim = step.indexOf("href=\"/plans/new?sport=SWIMMING\"");
        assertThat(gym).isPositive().isLessThan(run);
        assertThat(run).isLessThan(hyrox);
        assertThat(hyrox).isLessThan(swim);
        assertThat(step).contains("Nuova scheda").contains("Nuovo circuito").contains("Nuovo WOD").contains("Nuova attività");
        assertThat(TemplatePages.element(step, "href=\"/plans/new?sport=STRENGTH\"")).as("la sagoma della disciplina")
                .contains("<svg").contains(">Palestra<");
        assertThat(page).as("il passo dello sport non ha ancora le strade").doesNotContain("plan-create-choice-card")
                .doesNotContain("id=\"foto\"");

        Map<String, Object> back = new HashMap<>();
        server.sportStep("RUNNING", back);
        assertThat(TemplatePages.element(TemplatePages.main("plan/new", back), "href=\"/plans/new?sport=RUNNING\""))
                .as("«Indietro» ritrova lo sport scelto").contains("aria-current=\"true\"");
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
        assertThat(form).contains("action=\"/plans/new/blocks\"").contains("method=\"post\"")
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

    /**
     * Luca, 09/10, con la cattura del passo «Scheda» della palestra: <i>«la creazione degli esercizi anche per tutti gli
     * sport deve essere con la stessa grafica di quando inserisco esercizi palestra»</i>. Il passo 3 della corsa e' nella
     * stessa carta dei passi, con le carte che si aprono, «+ Aggiungi blocco» e «Crea scheda».
     */
    @Test
    @DisplayName("«La scrivo io» della corsa: il passo «Scheda» con le carte della palestra, un blocco per carta")
    void theBlocksStepLooksLikeTheGym() {
        Map<String, Object> runModel = new HashMap<>();
        new GymPages.Server().newPlan("RUNNING", runModel);
        String run = TemplatePages.main("plan/new", runModel);
        String form = TemplatePages.element(run, "class=\"plan-create-wizard\"");
        String step = TemplatePages.element(form, "id=\"blocchi\"");
        assertThat(step).contains("data-plan-create-step=\"2\"").contains("Nome e blocchi")
                .contains("name=\"name\"").contains("Parti da un modello di Hybrx")
                .as("una carta della palestra per blocco, aperta la prima")
                .containsPattern("<details class=\"plan-create-exercise-card\" data-plan-create-block-row\\s+open")
                .contains("name=\"blocks[0].kind\"").contains("name=\"blocks[0].sets[0].amount\"")
                .contains("name=\"blocks[0].measure\"").contains("data-plan-create-add-set")
                .contains("plan-create-add-exercise").contains("Aggiungi blocco").contains("data-plan-create-block-template")
                .contains("data-plan-create-back").contains(">Crea l&#39;attività<")
                .as("un blocco solo non si toglie").containsPattern("data-plan-create-remove-block\\s+hidden");
        assertThat(form).as("vuota si apre sul passo «Come»").doesNotContain("data-plan-create-start");
        assertThat(TemplatePages.element(step, "data-plan-create-block-template"))
                .as("lo stampo non ha nomi: li scrive lo script").doesNotContain("name=\"blocks[");
        assertThat(new GymPages.Server().newBlocks("RUNNING", "run_intervals"))
                .as("l'indirizzo della mattina rimanda al passo, con il modello")
                .isEqualTo("redirect:/plans/new?sport=RUNNING&modello=run_intervals");
        assertThat(new GymPages.Server().newBlocks("STRENGTH", null)).isEqualTo("redirect:/plans/new?sport=STRENGTH");
    }

    @Test
    @DisplayName("«Nuova scheda» di corsa offre i modelli di Hybrx, e uno scelto riempie la pagina senza salvare")
    void aTemplateFillsThePage() {
        GymPages.Server server = new GymPages.Server();
        Map<String, Object> plain = new HashMap<>();
        server.newPlan("RUNNING", plain);
        String page = TemplatePages.main("plan/new", plain);
        assertThat(TemplatePages.element(page, "class=\"plan-filter plan-templates\""))
                .contains("href=\"/plans/new?sport=RUNNING&amp;modello=run_intervals\"").contains(">Ripetute 6×1000<")
                .doesNotContain("swim_");

        PlanBlocksForm intervals = new PlanBlocksForm();
        intervals.setName("Ripetute 6×1000");
        intervals.setSport("RUNNING");
        intervals.getBlocks().add(PlanBlocksForm.BlockRow.uniform(app.hybrx.model.TrainingPlanBlock.Kind.WORK, 6, 1000,
                null, "4:40/km", null, null));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.hybrx.service.ScheduleTemplates.Template.RUN_INTERVALS),
                org.mockito.ArgumentMatchers.any())).thenReturn(intervals);
        Map<String, Object> chosen = new HashMap<>();
        assertThat(server.newPlan("RUNNING", "run_intervals", chosen)).isEqualTo("plan/new");
        String filled = TemplatePages.main("plan/new", chosen);
        assertThat(filled).contains("value=\"4:40/km\"").contains("value=\"Ripetute 6×1000\"")
                .contains("action=\"/plans/new/blocks\"").containsPattern("modello=run_intervals\"[^>]*aria-current")
                .as("si apre sul passo «Scheda»").contains("data-plan-create-start=\"2\"")
                .as("il sommario dice la misura").contains("6 × 1000 m · 4:40/km");
    }
}
