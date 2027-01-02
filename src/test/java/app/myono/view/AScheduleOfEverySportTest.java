package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.PlanBlockView;
import app.myono.dto.PlanBlocksForm;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * <b>Le schede per ogni sport, rese davvero</b> (V149, DA-FARE §37 L1, mock dell'08/10): la pagina di una scheda a
 * blocchi, la libreria con il filtro, «Nuova scheda» con lo sport. Il modello lo scrive il controller vero
 * ({@link GymPages.Server}).
 */
class AScheduleOfEverySportTest {

    private static final UUID RUN = UUID.randomUUID();

    private static TrainingPlanView intervals() {
        return new TrainingPlanView(RUN, "Ripetute 6×1000", null, List.of(), 0, SportType.RUNNING, List.of(
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WARMUP, 1, 2000, null, "6:00/km", null, null),
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 6, 1000, null, "4:38/km", 90, null),
                app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 600, null, null, null)));
    }

    static String blocksPage(GymPages.Server server, TrainingPlanView plan, Map<String, Object> flash) {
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
        // 04/12, Luca: «il blocco si può modificare [...] e un bottone "salva modifiche" che appare solo quando si modifica
        // qualcosa». La scheda è una bozza: ogni comando di un blocco lo fa lo script, e nessun bottone del modulo la salva a
        // metà. Il 04/12 la X di una serie e «+ Aggiungi sessione» erano ancora comandi del server.
        assertThat(form).as("nessun comando del server: salverebbe la bozza a metà").doesNotContain("name=\"command\"")
                .as("i comandi dello script, come nella creazione").contains("data-plan-create-remove-set")
                .contains("data-plan-create-add-set").contains("data-plan-create-remove-block")
                .contains("data-plan-create-add-block")
                .as("si salva solo da «Salva modifiche»").contains("data-draft").doesNotContain("data-autosave")
                .doesNotContain("hx-post");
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
                .as("la testata della lista come la palestra").contains("plan-exercise-list-head").contains(">Blocchi<");
        // Luca, 26/10: «Tocca un tipo o un numero per cambiarlo» nel «?» accanto a «Blocchi», come la palestra (la A dei
        // mock della parte alta della scheda), e non piu' una riga sua con la matita.
        String title = TemplatePages.element(page, "class=\"plan-exercise-list-title\"");
        assertThat(title).contains(">Blocchi<").contains("<details class=\"explain\"")
                .contains("Tocca un blocco per aprirlo e cambiarlo");
        assertThat(page).doesNotContain("plan-edit-hint");
        // Luca, 04/12: «metti una piccola leggenda in alto con i colori rispettivi riscaldamenti lavoro defaticamento».
        assertThat(TemplatePages.element(page, "class=\"plan-blocks-legend\"")).as("la leggenda dei colori, sopra i blocchi")
                .containsSubsequence("data-block-kind=\"WARMUP\"", ">Riscaldamento<", "data-block-kind=\"WORK\"", ">Lavoro<",
                        "data-block-kind=\"COOLDOWN\"", ">Defaticamento<");
        assertThat(page).containsSubsequence("class=\"plan-blocks-legend\"", "data-plan-create-block-list");
        String card = TemplatePages.element(page, "id=\"blocco-1\"");
        assertThat(card).as("la riga della creazione, con il nome e la misura (04/12)").contains("data-block-summary-name")
                .contains("data-block-summary-what").contains("name=\"blocks[1].sets[0].amount\"")
                .as("l'id del blocco, che «Applica» riscrive al suo posto").contains("data-block-field=\"id\"")
                .as("«Fatto» e «Annulla» per il blocco aperto").contains("data-block-done").contains("data-block-undo")
                .as("le pastiglie «Distanza | Tempo» e la griglia delle serie della palestra (V157)")
                .contains("plan-block-measure").contains(">Distanza<").contains(">Tempo<").contains(">Metri<")
                .contains(">Passo<").contains("session-grid session-grid-two plan-set-grid").contains("session-add-set")
                .as("il recupero in una riga sotto ogni serie (V179, mock B): la sua misura, il valore e come si fa")
                .contains("name=\"blocks[1].recoveryMeasure\"").contains(">Il recupero si misura a<")
                .containsSubsequence("name=\"blocks[1].sets[0].target\"", "class=\"plan-rec-n plan-rec-cell\"",
                        "name=\"blocks[1].sets[0].recovery\"", "name=\"blocks[1].sets[0].recoveryMode\"",
                        "name=\"blocks[1].sets[1].amount\"")
                .doesNotContain("name=\"blocks[1].recovery\"")
                .as("come si recupera, nell'ordine di Luca (26/10: «Camminata, corsa lenta, da fermo»)")
                .containsSubsequence(">Camminata<", ">Corsa lenta<", ">Da fermo<")
                .as("il tipo sulla carta, per il colore (26/10)").contains("data-block-kind=\"WORK\"")
                .as("la spunta di «Duplica», nella riga del blocco dal 03/12").containsPattern("data-block-pick[^>]*name=\"picked\"")
                .as("il Recupero non si sceglie piu'").doesNotContain("value=\"RECOVERY\"");
        assertThat(TemplatePages.element(page, "id=\"blocchi\"")).as("«Duplica» ed «Elimina», nello script come nella creazione")
                .contains("data-block-duplicate").contains(">Duplica i blocchi spuntati<")
                .as("senza la conferma: niente è salvato prima di «Salva modifiche»")
                .contains("data-block-delete-picked").contains(">Elimina i blocchi spuntati<").doesNotContain("data-confirm=")
                .contains("id=\"plan-blocks-error\"").contains("plan-new plan-create-add-exercise");
        assertThat(page).as("«Salva modifiche» in sovraimpressione, per questo modulo").contains("class=\"save-float\" hidden data-watch=\"blocchi\"")
                .as("e il foglio della scelta, i cui due bottoni mandano la scheda").contains("id=\"blocks-save-choice\"")
                .contains("form=\"blocchi\" name=\"saveAs\" value=\"this\"").contains(">Applica a questa attività<")
                .contains("form=\"blocchi\" name=\"saveAs\" value=\"new\"").contains(">Crea una nuova attività<");
    }

    /**
     * Luca, 04/12: <i>«salvando deve chiedere se crearne una nuova con le modifiche o applicare le modifiche a quella»</i>. Il
     * foglio della scelta manda la scheda con {@code saveAs}: «this» la riscrive e torna lì, «new» ne crea una e porta a
     * quella. Un rifiuto torna alla scheda com'era scritta, con la frase e «Salva modifiche» già fuori.
     */
    @Test
    @DisplayName("«Salva modifiche»: «Applica» riscrive questa, «Crea» porta alla nuova, un rifiuto torna com'era scritto")
    void theDraftIsSavedWhereItWasChosen() {
        GymPages.Server server = new GymPages.Server();
        PlanBlocksForm typed = new PlanBlocksForm();
        org.springframework.ui.ExtendedModelMap model = new org.springframework.ui.ExtendedModelMap();
        org.mockito.Mockito.when(server.plans.rewriteBlocks(GymPages.ATHLETE, RUN, typed)).thenReturn(java.util.Optional.empty());
        var applied = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        assertThat(server.controller.saveBlocks(RUN, typed, null, "this", null, model, applied,
                new org.springframework.mock.web.MockHttpServletResponse())).isEqualTo("redirect:/plans/" + RUN + "#blocchi");
        assertThat(new HashMap<String, Object>(applied.getFlashAttributes())).containsEntry("blocksSaved", true);
        org.mockito.Mockito.verify(server.plans, org.mockito.Mockito.never()).saveBlocks(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        UUID born = UUID.randomUUID();
        org.mockito.Mockito.when(server.plans.copyBlocks(GymPages.ATHLETE, RUN, typed))
                .thenReturn(new app.myono.service.TrainingPlanService.BlocksCreated(born, null));
        var copied = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        assertThat(server.controller.saveBlocks(RUN, typed, null, "new", null, model, copied,
                new org.springframework.mock.web.MockHttpServletResponse())).isEqualTo("redirect:/plans/" + born + "#blocchi");

        org.mockito.Mockito.when(server.plans.copyBlocks(GymPages.ATHLETE, RUN, typed))
                .thenReturn(new app.myono.service.TrainingPlanService.BlocksCreated(null, null));
        var full = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        assertThat(server.controller.saveBlocks(RUN, typed, null, "new", null, model, full,
                new org.springframework.mock.web.MockHttpServletResponse())).isEqualTo("redirect:/plans/" + RUN + "#blocchi");
        assertThat(new HashMap<String, Object>(full.getFlashAttributes())).as("al tetto delle schede").containsEntry("builderError", "plan.copy.full")
                .containsEntry("blocksTyped", typed);

        org.mockito.Mockito.when(server.plans.rewriteBlocks(GymPages.ATHLETE, RUN, typed))
                .thenReturn(java.util.Optional.of("plan.blocks.error.duration"));
        var refused = new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap();
        server.controller.saveBlocks(RUN, typed, null, "this", null, model, refused,
                new org.springframework.mock.web.MockHttpServletResponse());
        assertThat(new HashMap<String, Object>(refused.getFlashAttributes())).containsEntry("builderError", "plan.blocks.error.duration")
                .doesNotContainKey("blocksSaved");
        assertThat(blocksPage(server, intervals(), Map.of("builderError", "plan.copy.full")))
                .as("la scheda torna con «Salva modifiche» già fuori").contains("data-draft-dirty=\"true\"")
                .contains("Hai già il numero massimo di schede");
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
        assertThat(server.controller.saveBlocks(RUN, typed, null, null, "true", model,
                new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap(), response))
                .isEqualTo("fragments/plan-blocks :: savedCount");
        assertThat(TemplatePages.view("fragments/plan-blocks :: savedCount", model))
                .contains("hx-swap-oob=\"true\"").contains("id=\"plan-count\"").contains("3 blocchi · 8 km · ~57 min");

        org.mockito.Mockito.when(server.plans.saveBlocks(GymPages.ATHLETE, RUN, typed, null)).thenAnswer(call -> {
            typed.refuse(new app.myono.dto.BlockFields.Where(3, 4, "90"));
            return java.util.Optional.of("plan.blocks.error.recovery");
        });
        org.springframework.mock.web.MockHttpServletResponse refused = new org.springframework.mock.web.MockHttpServletResponse();
        org.springframework.ui.ExtendedModelMap refusedModel = new org.springframework.ui.ExtendedModelMap();
        String view = server.controller.saveBlocks(RUN, typed, null, null, "true", refusedModel,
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
        PlanBlocksForm.BlockRow row = PlanBlocksForm.BlockRow.uniform(app.myono.model.TrainingPlanBlock.Kind.WORK, 2,
                1000, null, null, null, null);
        row.setId(plan.blocks().get(1).id());
        row.getSets().get(1).setAmount("4:00");
        typed.getBlocks().add(row);
        Map<String, Object> flash = new HashMap<>();
        flash.put("blocksTyped", typed);
        flash.put("builderError", "plan.blocks.error.distance");
        flash.put("builderErrorWhere", new app.myono.dto.BlockFields.Where(2, 2, "4:00"));

        String page = blocksPage(new GymPages.Server(), plan, flash);

        assertThat(page).contains("data-arrive-here").contains("nella scheda i metri interi")
                .contains("Blocco 2, sessione 2").contains("«4:00»")
                .contains("value=\"4:00\"").contains("value=\"1000\"");
    }

    @Test
    @DisplayName("Hyrox ha la stazione")
    void hyroxHasTheStation() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Stazioni", null, List.of(), 0,
                SportType.HYROX, List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 2, 50, null, null, 60,
                        app.myono.model.HyroxStation.SLED_PUSH)));
        String page = blocksPage(new GymPages.Server(), hyrox, Map.of());
        assertThat(page).contains("blocks[0].station").containsPattern("value=\"SLED_PUSH\"[^>]*selected");
    }

    /**
     * Le schede di uno sport ({@code /plans?sport=}) erano un passaggio di «Che allenamento fai?», ed e' andato con lei il
     * 23/10 (Luca: «le pagine intermedie [...] devono sparire»): si scelgono in «Scegli la scheda». Un indirizzo di prima - una
     * pagina aperta prima del rilascio, un segnalibro - porta li', sullo sport se e' uno degli sport delle schede; un valore
     * qualunque non viene ricopiato nell'indirizzo. E dal 24/10 nemmeno la libreria e' una pagina (Luca: «Toglierla, senza
     * riordino»): {@code /plans} da solo porta a «Scegli la scheda».
     */
    @Test
    @DisplayName("/plans non e' piu' una pagina: «Scegli la scheda», sullo sport se ce n'e' uno, mai un valore ricopiato")
    void theScheduleOfASportIsTheChoice() {
        GymPages.Server server = new GymPages.Server();

        assertThat(server.controller.list("HYROX")).isEqualTo("redirect:/allenamento?sport=HYROX");
        assertThat(server.controller.list("STRENGTH")).isEqualTo("redirect:/allenamento?sport=STRENGTH");
        assertThat(server.controller.list("FOO&x=https://evil.example")).isEqualTo("redirect:/allenamento");
        assertThat(server.controller.list(null)).as("la libreria, che non c'e' piu'").isEqualTo("redirect:/allenamento");
    }

    /**
     * Senza la libreria (24/10, Luca: «Toglierla, senza riordino») una scheda torna a «Scegli la scheda» sul suo sport:
     * «Indietro» dalla scheda di palestra e da quella a blocchi, e la scheda appena cancellata.
     */
    @Test
    @DisplayName("una scheda torna a «Scegli la scheda» sul suo sport: «Indietro», e dopo averla cancellata")
    void aScheduleGoesBackToTheChoice() {
        GymPages.Server server = new GymPages.Server();
        assertThat(GymPages.planPage(server.open(GymPages.forzaA(), null)))
                .contains("class=\"back-link\" href=\"/allenamento?sport=STRENGTH\"");
        assertThat(blocksPage(server, intervals(), Map.of()))
                .contains("class=\"back-link\" href=\"/allenamento?sport=RUNNING\"");

        when(server.plans.find(GymPages.ATHLETE, RUN)).thenReturn(java.util.Optional.of(intervals()));
        when(server.trash.throwAwayCard(GymPages.ATHLETE, RUN)).thenReturn(java.util.Optional.of(UUID.randomUUID()));
        assertThat(server.controller.delete(RUN, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap()))
                .isEqualTo("redirect:/allenamento?sport=RUNNING");
        UUID gone = UUID.randomUUID();
        when(server.trash.throwAwayCard(GymPages.ATHLETE, gone)).thenReturn(java.util.Optional.of(UUID.randomUUID()));
        assertThat(server.controller.delete(gone, new org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap()))
                .as("senza lo sport, la scelta e basta").isEqualTo("redirect:/allenamento");
    }

    /**
     * Il passo «Che sport è?» c'e' stato dal 09/10 al 24/10 (Luca: «Deve sparire anche questo», «Si centralizza tutto su
     * schede»): lo sport lo sceglie «Scegli la scheda», con la «+ Nuova scheda» di ogni disciplina, e {@code /plans/new}
     * senza sport - un collegamento rimasto vecchio - porta li'.
     */
    @Test
    @DisplayName("«Nuovo allenamento» senza sport porta a «Scegli la scheda»: il passo dello sport non c'e' piu'")
    void aNewScheduleStartsFromTheChoice() {
        GymPages.Server server = new GymPages.Server();
        assertThat(server.withoutSport(new HashMap<>())).isEqualTo("redirect:/allenamento");
        assertThat(server.newPlan("CYCLING", new HashMap<>())).as("la bici non ha schede: e' la palestra")
                .isEqualTo("plan/new");
    }

    @Test
    @DisplayName("il passo «Come» della palestra e' quello di sempre, con le tre strade e «Indietro» alla scelta")
    void theGymKeepsItsThreeWays() {
        Map<String, Object> gymModel = new HashMap<>();
        assertThat(new GymPages.Server().newPlan("STRENGTH", gymModel)).isEqualTo("plan/new");
        assertThat(gymModel).as("a schermo intero, come «Nuovo piano» (02/01)").containsEntry("barHidden", true);
        String gym = TemplatePages.main("plan/new", gymModel);
        assertThat(gym).contains("value=\"own\"").contains("value=\"coach\"").contains("value=\"photo\"")
                .doesNotContain("is-soon").contains("action=\"/plans/import\"")
                .as("«Indietro», in cima e in fondo al passo, torna alla scelta sulla palestra (24/10)")
                .contains("class=\"back-link\" href=\"/allenamento?sport=STRENGTH\"")
                .contains("href=\"/allenamento?sport=STRENGTH\">Indietro<");
    }

    /**
     * Luca, 09/10: <i>«se scelgo qualsiasi altro sport devo avere solo due opzioni abilitate, la scrivo io, e fotografa
     * una scheda, me la scrive Myono a breve»</i>.
     */
    @Test
    @DisplayName("il passo «Come» della corsa: la scrivo io e la foto, Myono «A breve» e senza radio")
    void aBlockSportHasTwoWaysAndOneSoon() {
        Map<String, Object> runModel = new HashMap<>();
        assertThat(new GymPages.Server().newPlan("RUNNING", runModel)).isEqualTo("plan/new");
        String run = TemplatePages.main("plan/new", runModel);
        String form = TemplatePages.element(run, "class=\"plan-create-wizard\"");
        assertThat(form).contains("action=\"/plans/new/blocks\"").contains("method=\"post\"")
                .contains("<input type=\"hidden\" name=\"sport\" value=\"RUNNING\">")
                .contains("value=\"own\"").contains("value=\"photo\"").doesNotContain("value=\"coach\"")
                .contains("Me la scrive Myono").contains("A breve").contains("aria-disabled=\"true\"")
                .contains("href=\"/allenamento?sport=RUNNING\"");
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
                .contains("name=\"name\"").contains("Parti da un modello di Myono")
                .as("una carta della palestra per blocco; l'unico blocco di una scheda nuova è aperto")
                .containsPattern("<details class=\"plan-create-exercise-card\" data-plan-create-block-row\\s+id=\"blocco-0\"\\s+open")
                .contains("name=\"blocks[0].kind\"").contains("name=\"blocks[0].sets[0].amount\"")
                .contains("name=\"blocks[0].measure\"").contains("data-plan-create-add-set")
                .contains("plan-create-add-exercise").contains("Aggiungi blocco").contains("data-plan-create-block-template")
                .contains("data-plan-create-back").contains(">Crea l&#39;attività<")
                .as("un blocco solo non si toglie").containsPattern("data-plan-create-remove-block\\s+hidden");
        assertThat(form).as("vuota si apre sul passo «Come»").doesNotContain("data-plan-create-start")
                .as("e le righe strette anche lei, come ogni scheda (04/12)").contains("is-glance")
                .as("con la leggenda dei colori sopra (04/12)").containsSubsequence("class=\"plan-blocks-legend\"",
                        "data-plan-create-block-list");
        assertThat(TemplatePages.element(step, "data-plan-create-block-template"))
                .as("lo stampo non ha nomi: li scrive lo script").doesNotContain("name=\"blocks[")
                .as("e nasce lavoro, con il suo colore").contains("data-block-kind=\"WORK\"")
                .as("con la riga di recupero sotto la serie e le pastiglie della sua misura (V179)")
                .containsSubsequence("data-set-field=\"target\"", "class=\"plan-rec-n plan-rec-cell\"", "data-set-field=\"recovery\"",
                        "data-set-field=\"recoveryMode\"")
                .contains("data-block-field=\"recoveryMeasure\"");
        // Le spunte e «Duplica» (26/10): la spunta e' nel sommario della carta, senza nome (nella creazione copia lo
        // script); «Duplica» e la frase del tetto ci sono, e il foglio di stile li mostra.
        assertThat(step).containsPattern("<summary class=\"plan-create-exercise-summary\">[\\s\\S]*?"
                + "<label class=\"plan-block-pick\">\\s*<input type=\"checkbox\" data-block-pick")
                .doesNotContain("name=\"picked\"").contains("data-block-duplicate").contains(">Duplica i blocchi spuntati<")
                .containsPattern("data-block-duplicate-full\\s+hidden")
                .as("ed «Elimina» (28/10), con la frase di quando sono tutti spuntati")
                .contains("data-block-delete-picked").contains(">Elimina i blocchi spuntati<")
                .containsPattern("data-block-keep-one\\s+hidden")
                .as("il Recupero non si sceglie piu'").doesNotContain("value=\"RECOVERY\"");
        assertThat(new GymPages.Server().newBlocks("RUNNING", "run_intervals"))
                .as("l'indirizzo della mattina rimanda al passo, con il modello")
                .isEqualTo("redirect:/plans/new?sport=RUNNING&modello=run_intervals");
        assertThat(new GymPages.Server().newBlocks("STRENGTH", null)).isEqualTo("redirect:/plans/new?sport=STRENGTH");
    }

    /**
     * «Me lo scrive Myono» per Hyrox e CrossFit (25/11, Luca: «Abbiamo messo apposta nuovi esercizi per creare WOD e Hyrox e
     * CrossFit, perché è ancora così?», poi «Sì, fallo»): la carta si sceglie, chiede che allenamento, e la scelta riapre la
     * pagina sul passo «Scheda» con l'allenamento del catalogo, il perché e «Un altro».
     */
    @Test
    @DisplayName("«Me lo scrive Myono» dell'Hyrox: la carta si sceglie, le scelte, e l'allenamento scelto nel passo «Scheda»")
    void myonoWritesAHyroxCircuit() {
        GymPages.Server server = new GymPages.Server();
        List<app.myono.service.ScheduleTemplates.Pick> picks = List.of(app.myono.service.ScheduleTemplates.Pick.RACE_PACE,
                app.myono.service.ScheduleTemplates.Pick.SIMULATION);
        org.mockito.Mockito.when(server.templates.picksFor(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(SportType.HYROX))).thenReturn(picks);

        Map<String, Object> plain = new HashMap<>();
        server.newPlan("HYROX", plain);
        String page = TemplatePages.main("plan/new", plain);
        String form = TemplatePages.element(page, "class=\"plan-create-wizard\"");
        assertThat(form).contains("value=\"catalog\"").doesNotContain("A breve").doesNotContain("aria-disabled=\"true\"")
                .contains("Lo sceglie dal suo catalogo");
        assertThat(TemplatePages.element(form, "data-plan-create-catalog")).contains("Che allenamento vuoi?")
                .contains("href=\"/plans/new?sport=HYROX&amp;scrive=race_pace\"").contains(">Ritmo gara<")
                .contains("href=\"/plans/new?sport=HYROX&amp;scrive=simulation\"").contains(">Simulazione<");
        assertThat(form).as("si apre sul passo «Come»").doesNotContain("data-plan-create-start");

        app.myono.dto.CatalogWorkout simulation = new app.myono.service.WorkoutCatalog(app.myono.TestJson.mapper(),
                new app.myono.service.ExerciseCatalog(app.myono.TestJson.mapper())).find("hyrox_full_simulation")
                .orElseThrow();
        PlanBlocksForm written = new PlanBlocksForm();
        written.setName(simulation.nameIt());
        written.setSport("HYROX");
        written.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WORK, 1, 1000, null, "5:00/km", null, null));
        org.mockito.Mockito.when(server.templates.pickFor(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(SportType.HYROX),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Pick.SIMULATION),
                org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(java.util.Optional.of(new app.myono.service.ScheduleTemplates.Picked(simulation, true)));
        org.mockito.Mockito.when(server.templates.writtenFor(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(SportType.HYROX), org.mockito.ArgumentMatchers.eq(simulation),
                org.mockito.ArgumentMatchers.any())).thenReturn(written);
        Map<String, Object> chosen = new HashMap<>();
        server.newPlanPicked("HYROX", "simulation", null, chosen);
        String picked = TemplatePages.main("plan/new", chosen);
        String pickedForm = TemplatePages.element(picked, "class=\"plan-create-wizard\"");
        assertThat(pickedForm).as("si apre sul passo «Scheda»").contains("data-plan-create-start=\"2\"")
                .containsPattern("value=\"catalog\"\\s+data-plan-create-how\\s+checked");
        assertThat(TemplatePages.element(pickedForm, "class=\"plan-create-catalog-picked\""))
                .contains("Myono ha scelto «" + simulation.nameIt() + "»")
                .contains("href=\"/plans/new?sport=HYROX&amp;scrive=simulation&amp;dopo=hyrox_full_simulation\"")
                .contains(">Un altro<");
        assertThat(TemplatePages.element(pickedForm, "id=\"blocchi\"")).contains("value=\"" + simulation.nameIt() + "\"");

        // Luca, 04/12, nel CrossFit: «Se premi uno di questi tre il bottone un altro sparisce». Il modello toccato porta con
        // sé la scelta di Myono: i blocchi sono quelli del modello, e «Un altro» resta, per uno diverso da quello del modello.
        assertThat(TemplatePages.element(pickedForm, "class=\"plan-filter plan-templates\""))
                .as("i modelli portano la scelta").contains("scrive=simulation");
        org.mockito.Mockito.when(server.templates.pickFor(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(SportType.HYROX),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Pick.SIMULATION),
                org.mockito.ArgumentMatchers.eq("hyrox_full_simulation")))
                .thenReturn(java.util.Optional.of(new app.myono.service.ScheduleTemplates.Picked(simulation, true)));
        PlanBlocksForm fromTheTemplate = new PlanBlocksForm();
        fromTheTemplate.setName("Simulazione dal modello");
        fromTheTemplate.setSport("HYROX");
        fromTheTemplate.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WORK, 1, 1000, null, null, null, null));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Template.HYROX_SIMULATION),
                org.mockito.ArgumentMatchers.any())).thenReturn(fromTheTemplate);
        Map<String, Object> templated = new HashMap<>();
        server.newPlanPicked("HYROX", "hyrox_simulation", "simulation", null, templated);
        String templatedForm = TemplatePages.element(TemplatePages.main("plan/new", templated), "class=\"plan-create-wizard\"");
        assertThat(TemplatePages.element(templatedForm, "id=\"blocchi\"")).as("i blocchi del modello")
                .contains("value=\"Simulazione dal modello\"")
                .contains("href=\"/plans/new?sport=HYROX&amp;scrive=simulation&amp;dopo=hyrox_full_simulation\"")
                .contains(">Un altro<");

        Map<String, Object> unknown = new HashMap<>();
        server.newPlanPicked("HYROX", "niente", null, unknown);
        assertThat(unknown).as("una parola sconosciuta non sceglie niente").doesNotContainKey("catalogPicked");
        assertThat(TemplatePages.main("plan/new", unknown)).doesNotContain("data-plan-create-start");
    }

    @Test
    @DisplayName("«Nuova scheda» di corsa offre i modelli di Myono, e uno scelto riempie la pagina senza salvare")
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
        intervals.getBlocks().add(PlanBlocksForm.BlockRow.uniform(app.myono.model.TrainingPlanBlock.Kind.WORK, 6, 1000,
                null, "4:40/km", null, null));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Template.RUN_INTERVALS),
                org.mockito.ArgumentMatchers.any())).thenReturn(intervals);
        Map<String, Object> chosen = new HashMap<>();
        assertThat(server.newPlan("RUNNING", "run_intervals", chosen)).isEqualTo("plan/new");
        String filled = TemplatePages.main("plan/new", chosen);
        assertThat(filled).contains("value=\"4:40/km\"").contains("value=\"Ripetute 6×1000\"")
                .contains("action=\"/plans/new/blocks\"").containsPattern("modello=run_intervals\"[^>]*aria-current")
                .as("si apre sul passo «Scheda»").contains("data-plan-create-start=\"2\"")
                .as("il sommario dice la misura").contains("6 × 1000 m · 4:40/km");
    }

    /**
     * Luca, 03/12, sulla creazione di un circuito di Hyrox: <i>«Dobbiamo abbattere al massimo le frizioni e le azioni che deve
     * compiere utente, schede devono uscire pronte fatte viste così senza blocchi aperti dopodiché l'utente può aprire e
     * modificare i blocchi»</i>. Fino ad allora la scheda salvata aveva ogni blocco aperto, coi suoi campi, e la creazione
     * apriva il primo. Ora una riga per blocco, chiusa; si apre l'unico di una scheda nuova, e dopo un comando il blocco su cui
     * si lavorava (il controller lo dice, la pagina ci va).
     */
    @Test
    @DisplayName("una scheda arriva con i blocchi chiusi, una riga per blocco; dopo un comando si riapre il suo")
    void theBlocksArriveClosed() {
        TrainingPlanView plan = intervals();
        String page = blocksPage(new GymPages.Server(), plan, Map.of());
        assertThat(java.util.regex.Pattern.compile("<details [^>]*data-plan-create-block-row\\s+id=").matcher(page).results()
                .count()).as("una piega per blocco, lo stampo a parte").isEqualTo(3);
        assertThat(page).as("tutte chiuse").doesNotContainPattern("<details [^>]*data-plan-create-block-row[^>]*open=")
                .as("con la riga della creazione").contains("data-block-summary-name")
                .as("e strette (04/12)").contains("plan-create-exercise-list is-glance");

        String reopened = blocksPage(new GymPages.Server(), plan, Map.of("blockOpen", 1));
        assertThat(TemplatePages.element(reopened, "id=\"blocco-1\"")).containsPattern("^<details[^>]*open=\"open\"");
        assertThat(TemplatePages.element(reopened, "id=\"blocco-0\"")).doesNotContain("open=\"open\"");

        PlanBlocksForm form = new PlanBlocksForm();
        for (var block : plan.blocks()) {
            PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
            row.setId(block.id());
            form.getBlocks().add(row);
        }
        UUID second = plan.blocks().get(1).id();
        assertThat(app.myono.controller.TrainingPlanController.openAfter("addSet:" + second, form)).isEqualTo(1);
        assertThat(app.myono.controller.TrainingPlanController.openAfter("removeSet:" + second + ":2", form)).isEqualTo(1);
        assertThat(app.myono.controller.TrainingPlanController.openAfter("addBlock", form)).as("quello nuovo, in fondo")
                .isEqualTo(3);
        assertThat(app.myono.controller.TrainingPlanController.openAfter("duplicate", form)).isNull();
        assertThat(app.myono.controller.TrainingPlanController.openAfter(null, form)).isNull();
    }

    /**
     * Davide, 24/11, con «Nuovo circuito» di Hyrox davanti: <i>«Il titolo lavoro deve prendere il nome dell'esercizio e sotto
     * la misura (esempio, titolo corsa e sotto 1000 metri col target di passo. Altro esempio, wall balls e sotto 25 per 6
     * kg)»</i>. Ogni carta diceva «Lavoro», e l'esercizio stava nella riga piccola. Ora il nome è la stazione, o «Corsa»
     * per un lavoro di Hyrox senza stazione; la riga sotto è la misura con il passo, e non ripete la stazione. Il
     * riscaldamento resta «Riscaldamento», come nel tracker ({@code BlockFields.titleKey}).
     */
    @Test
    @DisplayName("il titolo di un blocco di Hyrox è l'esercizio - Corsa, Wall balls - e sotto c'è la misura")
    void theTitleIsTheExercise() {
        GymPages.Server server = new GymPages.Server();
        PlanBlocksForm circuit = new PlanBlocksForm();
        circuit.setName("Corsa e wall ball");
        circuit.setSport("HYROX");
        Kind work = Kind.WORK;
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WARMUP, 1, 1500, null, "6:04/km", null, null));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 1, 1000, null, "5:19/km", null, null));
        // Ripetizioni e chili nei loro campi (V272), e niente recupero nell'Hyrox (03/12).
        java.math.BigDecimal six = java.math.BigDecimal.valueOf(6);
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 1, null, null, null, null, "WALL_BALLS").loaded(25, six));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 4, null, null, null, null, "WALL_BALLS").loaded(20, six));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 6, 25, null, null, null, "SLED_PUSH")
                .loaded(null, java.math.BigDecimal.valueOf(152)));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 6, 1000, null, "4:40/km", 90, null));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 1, null, null, " ", null, "SKI_ERG"));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Template.HYROX_STATIONS),
                org.mockito.ArgumentMatchers.any())).thenReturn(circuit);
        Map<String, Object> chosen = new HashMap<>();
        assertThat(server.newPlan("HYROX", "hyrox_stations", chosen)).isEqualTo("plan/new");
        String page = TemplatePages.main("plan/new", chosen);
        // Lo stampo che lo script clona e' l'ultima carta: un lavoro vuoto, che per Hyrox nasce «Corsa».
        assertThat(texts(page, "data-block-summary-name")).containsExactly("Riscaldamento", "Corsa", "Wall balls",
                "Wall balls", "Sled push", "Corsa", "SkiErg", "Corsa");
        // Dal 03/12 nell'Hyrox la riga dice i metri o il tempo, e il passo no (Luca: «solo le righe di ogni blocco che dicono
        // [...] m o tempo»).
        assertThat(texts(page, "data-block-summary-what")).as("la misura senza il passo, senza ripetere la stazione; più "
                + "serie senza metri dicono quante sono; niente punto davanti e niente «4 ×» a vuoto")
                .containsExactly("1500 m", "1000 m", "25 × 6 kg", "4 sessioni · 20 × 6 kg",
                        "6 × 25 m · 152 kg", "6 × 1000 m", "da scrivere", "da scrivere");
        assertThat(page).as("lo script riscrive il nome con la stessa regola: gli serve la parola «Corsa»")
                .contains("data-run-label=\"Corsa\"");
        // 03/12: la scheda scritta da Myono arriva chiusa (prima si apriva il primo blocco), e nella riga di una stazione c'è
        // la sua immagine dal catalogo, in quella di una corsa la sagoma della corsa.
        assertThat(page).as("i blocchi chiusi").doesNotContainPattern("data-plan-create-block-row\\s+open=");
        // 04/12, Luca: «subito dopo la creazione voglio un modo per vedere tutto in una singola schermata di cell»: la scheda
        // scritta arriva con le righe strette, e un blocco toccato si apre da solo (dal 04/12 non c'è più «Modifica i blocchi»).
        assertThat(TemplatePages.element(page, "data-plan-create-block-list")).as("la vista stretta")
                .startsWith("<div class=\"plan-create-exercise-list is-glance");
        // E «Nascondi blocchi di corsa» (04/12, Luca: «così utente può vedere solo le stazioni»): i blocchi di corsa hanno il
        // loro segno, le stazioni no.
        assertThat(page).contains(">Nascondi blocchi di corsa<").contains("data-show-label=\"Rimetti blocchi di corsa\"");
        assertThat(java.util.regex.Pattern.compile("data-plan-create-block-row[^>]*data-run-block").matcher(page).results()
                .count()).as("riscaldamento e due corse; non le stazioni, non lo stampo").isEqualTo(3);
        assertThat(page).doesNotContain("data-plan-glance");
        assertThat(TemplatePages.element(page, "summary class=\"plan-create-exercise-summary has-thumb\""))
                .as("la prima riga è il riscaldamento: la sagoma della corsa").contains("exercise-thumb is-run");
        assertThat(page).as("i wall ball con la loro immagine").containsPattern(
                "data-block-thumb-id=\"own_wall_ball\"[\\s\\S]*?exercise-thumb has-photos");

        // Un altro sport non ha stazioni: il titolo resta il tipo, e lo script non riceve «Corsa».
        PlanBlocksForm intervals = new PlanBlocksForm();
        intervals.setName("Ripetute 6×1000");
        intervals.setSport("RUNNING");
        intervals.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WARMUP, 1, 2000, null, "6:05/km", null, null));
        intervals.getBlocks().add(PlanBlocksForm.BlockRow.uniform(work, 6, 1000, null, "4:40/km", 90, null));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Template.RUN_INTERVALS),
                org.mockito.ArgumentMatchers.any())).thenReturn(intervals);
        Map<String, Object> runs = new HashMap<>();
        server.newPlan("RUNNING", "run_intervals", runs);
        String running = TemplatePages.main("plan/new", runs);
        assertThat(texts(running, "data-block-summary-name")).containsExactly("Riscaldamento", "Ripetute", "Lavoro");
        assertThat(running).doesNotContain("data-run-label");
    }

    /**
     * Sulla scheda salvata il titolo di un blocco è la riga della creazione (04/12, Luca: «Voglio questa stessa
     * visualizzazione per tutte le schede in app»): per Hyrox la stazione, o «Corsa» per nessuna, e sotto la misura. Il tipo
     * e la stazione sono campi del blocco aperto, una volta sola: una seconda {@code blocks[n].kind} manderebbe due valori.
     * Fino al 04/12 il titolo era una tendina, con il nome scritto sopra per i 360 punti.
     */
    @Test
    @DisplayName("sulla scheda salvata di Hyrox il titolo del blocco è l'esercizio, e tipo e stazione sono fra i campi")
    void theSavedTitleIsTheExercise() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Corsa e wall ball", null, List.of(), 0,
                SportType.HYROX, List.of(
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, 1000, null, "5:19/km", null, null),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 1, null, null, "25 × 6 kg", 60,
                                app.myono.model.HyroxStation.WALL_BALLS)));
        String page = blocksPage(new GymPages.Server(), hyrox, Map.of());
        assertThat(texts(page, "data-block-summary-name")).as("i due blocchi, poi lo stampo")
                .startsWith("Corsa", "Wall balls");
        String run = TemplatePages.element(page, "id=\"blocco-0\"");
        assertThat(run).as("il tipo e la stazione fra i campi, una volta sola").containsOnlyOnce("name=\"blocks[0].kind\"")
                .containsOnlyOnce("name=\"blocks[0].station\"").contains(">Tipo di blocco<")
                .containsPattern("value=\"WORK\"\\s+selected").doesNotContain("data-block-title");
        String wallBalls = TemplatePages.element(page, "id=\"blocco-1\"");
        assertThat(wallBalls).containsPattern("value=\"WALL_BALLS\"[^>]*selected").contains("value=\"25 × 6 kg\"");

        String running = blocksPage(new GymPages.Server(), intervals(), Map.of());
        assertThat(texts(running, "data-block-summary-name")).as("gli altri sport: il titolo è il tipo, «Ripetute» per un lavoro di più serie")
                .startsWith("Riscaldamento", "Ripetute", "Defaticamento");
        assertThat(TemplatePages.element(running, "id=\"blocco-1\"")).containsOnlyOnce("name=\"blocks[1].kind\"");
    }

    /**
     * Un blocco di CrossFit nomina un esercizio del catalogo (V251, DA-FARE §108 lotto 2): il campo «Esercizio» della
     * carta lo porta col suo nome, i suggerimenti sono l'elenco del catalogo una volta per pagina, e il titolo della carta
     * e la riga di «Riordina» dicono il movimento. Un blocco che non ne nomina resta com'era, e così gli altri sport,
     * dove il campo c'è ma non si vede (il foglio di stile) e l'elenco non si scarica nemmeno.
     */
    @Test
    @DisplayName("sulla scheda di CrossFit un blocco ha il campo «Esercizio», e il suo titolo è il movimento")
    void aCrossfitBlockNamesItsExercise() {
        UUID thruster = UUID.randomUUID();
        TrainingPlanView wod = new TrainingPlanView(UUID.randomUUID(), "21-15-9", null, List.of(), 0, SportType.CROSSFIT,
                List.of(new app.myono.dto.PlanBlockView(thruster, Kind.WORK, app.myono.model.TrainingPlanBlock.Measure.DISTANCE,
                                null, List.of(new app.myono.dto.PlanBlockView.SetView(null, null, "21 × 43 kg", null)),
                                app.myono.model.TrainingPlanBlock.Measure.TIME, "own_thruster", "Barbell thruster"),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 300, "facile", null,
                                null)));
        GymPages.Server server = new GymPages.Server();
        org.mockito.Mockito.when(server.templates.exerciseName(org.mockito.ArgumentMatchers.eq("own_thruster"),
                org.mockito.ArgumentMatchers.any())).thenReturn("Thruster con bilanciere");
        String page = blocksPage(server, wod, Map.of());

        String named = TemplatePages.element(page, "id=\"blocco-0\"");
        assertThat(TemplatePages.element(named, "data-block-field=\"exercise\""))
                .contains("name=\"blocks[0].exercise\"").contains("value=\"Thruster con bilanciere\"")
                .contains("list=\"exercise-names\"");
        assertThat(named).contains(">Esercizio<");
        assertThat(texts(page, "data-block-summary-name")).as("il titolo dice il movimento; un blocco che non nomina niente "
                + "dice il tipo").startsWith("Thruster con bilanciere", "Defaticamento");
        assertThat(named).as("la tendina del tipo resta fra i campi").contains("name=\"blocks[0].kind\"");
        String plain = TemplatePages.element(page, "id=\"blocco-1\"");
        assertThat(plain).containsOnlyOnce("name=\"blocks[1].exercise\"");
        String names = TemplatePages.element(page, "id=\"exercise-names\"");
        assertThat(names).as("i suggerimenti: i nomi del catalogo, nella lingua della pagina")
                .contains("value=\"Thruster con bilanciere\"").contains("value=\"Trazioni alla sbarra\"");
        assertThat(page).containsOnlyOnce("id=\"exercise-names\"");

        assertThat(TemplatePages.main("plan/blocks", server.openBlocks(wod, Map.of(), "1")))
                .as("«Riordina» chiama il blocco col suo movimento").contains(">Thruster con bilanciere<");

        // Un nome che il catalogo non ha: la frase dice il blocco e quello che c'era scritto, senza una «sessione».
        Map<String, Object> flash = new HashMap<>();
        flash.put("builderError", "plan.blocks.error.exercise");
        flash.put("builderErrorWhere", new app.myono.dto.BlockFields.Where(1, 0, "Thruster volante"));
        assertThat(blocksPage(server, wod, flash)).contains("Quell&#39;esercizio non è nell&#39;elenco")
                .contains("Blocco 1: c&#39;è scritto «Thruster volante».").doesNotContain("sessione 0");

        String running = blocksPage(new GymPages.Server(), intervals(), Map.of());
        assertThat(running).as("una corsa non scarica l'elenco degli esercizi").doesNotContain("id=\"exercise-names\"");

        // Nella creazione, da un modello del catalogo: il sommario della carta dice il movimento, sotto il carico.
        PlanBlocksForm circuit = new PlanBlocksForm();
        circuit.setName("21-15-9");
        circuit.setSport("CROSSFIT");
        // Ripetizioni e chili nei loro campi (V272): dal 03/12 la riga di un esercizio non dice il passo.
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WORK, 1, null, null, null, null, null)
                .naming("Thruster con bilanciere").loaded(21, java.math.BigDecimal.valueOf(43)));
        circuit.getBlocks().add(PlanBlocksForm.BlockRow.uniform(Kind.WORK, 1, null, 720, "più giri possibile", null, null));
        org.mockito.Mockito.when(server.templates.fill(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(app.myono.service.ScheduleTemplates.Template.CROSSFIT_FOR_TIME),
                org.mockito.ArgumentMatchers.any())).thenReturn(circuit);
        Map<String, Object> chosen = new HashMap<>();
        assertThat(server.newPlan("CROSSFIT", "crossfit_for_time", chosen)).isEqualTo("plan/new");
        String wizard = TemplatePages.main("plan/new", chosen);
        assertThat(texts(wizard, "data-block-summary-name")).containsExactly("Thruster con bilanciere", "Lavoro", "Lavoro");
        assertThat(texts(wizard, "data-block-summary-what")).startsWith("21 × 43 kg", "12:00 · più giri possibile");
        // 04/12, Luca: «Riscaldamento deve avere icona corrispondente, se è corsa»: nel CrossFit un blocco senza esercizio a
        // metri è una corsa, e ha la sagoma della corsa; uno a tempo (un AMRAP) quella del CrossFit.
        circuit.getBlocks().add(0, PlanBlocksForm.BlockRow.uniform(Kind.WARMUP, 1, 800, null, "6:35/km", null, null));
        Map<String, Object> warmed = new HashMap<>();
        server.newPlan("CROSSFIT", "crossfit_for_time", warmed);
        String withRun = TemplatePages.main("plan/new", warmed);
        // Il disegno della corsa (04/12, «Prendi una di queste per la corsa»), che c'è davvero fra i file serviti.
        assertThat(TemplatePages.element(withRun, "data-block-thumb-run")).as("il riscaldamento di corsa")
                .contains("src=\"/img/blocchi/corsa.webp\"");
        assertThat(java.nio.file.Path.of("src/main/resources/static/img/blocchi/corsa.webp")).exists();
        assertThat(wizard).containsOnlyOnce("id=\"exercise-names\"");
        assertThat(TemplatePages.element(wizard, "data-block-field=\"exercise\""))
                .contains("name=\"blocks[0].exercise\"").contains("value=\"Thruster con bilanciere\"");
    }

    /**
     * L'Hyrox nomina anche esercizi che non sono stazioni (25/11): la carta ha il campo «Esercizio» accanto alla tendina
     * della stazione, e il titolo dice il movimento al posto di «Corsa».
     */
    @Test
    @DisplayName("sulla scheda di Hyrox un blocco con un esercizio che non è una stazione lo dice nel titolo")
    void aHyroxBlockNamesItsExercise() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Senza slitta", null, List.of(), 0,
                SportType.HYROX, List.of(new app.myono.dto.PlanBlockView(UUID.randomUUID(), Kind.WORK,
                        app.myono.model.TrainingPlanBlock.Measure.DISTANCE, null,
                        List.of(new app.myono.dto.PlanBlockView.SetView(null, null, "20 × 12 kg", null)),
                        app.myono.model.TrainingPlanBlock.Measure.TIME, "Dumbbell_Lunges", "Dumbbell lunges")));
        GymPages.Server server = new GymPages.Server();
        org.mockito.Mockito.when(server.templates.exerciseName(org.mockito.ArgumentMatchers.eq("Dumbbell_Lunges"),
                org.mockito.ArgumentMatchers.any())).thenReturn("Affondi con manubri");
        String page = blocksPage(server, hyrox, Map.of());
        String card = TemplatePages.element(page, "id=\"blocco-0\"");
        assertThat(texts(page, "data-block-summary-name")).startsWith("Affondi con manubri");
        assertThat(card).contains("name=\"blocks[0].station\"");
        assertThat(TemplatePages.element(card, "data-block-field=\"exercise\""))
                .contains("value=\"Affondi con manubri\"").contains("list=\"exercise-names\"");
        assertThat(page).containsOnlyOnce("id=\"exercise-names\"");
    }

    /** Il testo di ogni elemento della pagina che porta {@code attribute}, nell'ordine. */
    private static java.util.List<String> texts(String page, String attribute) {
        java.util.List<String> texts = new java.util.ArrayList<>();
        java.util.regex.Matcher found = java.util.regex.Pattern.compile(attribute + "[^>]*>([^<]*)<").matcher(page);
        while (found.find()) {
            texts.add(found.group(1).strip());
        }
        return texts;
    }
}
