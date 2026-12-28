package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.AthleteIntakeForm;
import app.myono.dto.GymBriefForm;
import app.myono.dto.ScannedSchedule;
import app.myono.view.GymPages;
import app.myono.view.TemplatePages;

/**
 * <b>Una scheda nuova ha tre strade, come nel mock 07: la scrivo io, me la scrive Myono, la
 * fotografo.</b>
 *
 * <p>Prima la foto stava in una piega di {@code /plans} («Importa una scheda»), sotto a «Crea una
 * nuova scheda», e chi non la conosceva non la trovava; la creazione guidata aveva due carte. Dal
 * taglio 4a (26/09) è la terza carta del primo passo di {@code /plans/new}, e il suo modulo sta nel
 * pannello {@code #foto}, <b>fratello</b> del modulo della creazione: un {@code <form>} dentro a un
 * {@code <form>} il browser lo butta.
 *
 * <p>Il modello lo scrive il controller vero ({@link GymPages.Server}): se {@code newPlan} si
 * dimentica {@code scanAvailable}, la carta della foto sparisce e una prova con il modello scritto a
 * mano resterebbe verde (critica del server al piano, E11).
 */
class ANewPlanHasThreeWaysTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static List<String> ways(String page) {
        List<String> found = new ArrayList<>();
        Matcher radio = Pattern.compile("<input type=\"radio\" name=\"how\" value=\"(\\w+)\"")
                .matcher(page);
        while (radio.find()) {
            found.add(radio.group(1));
        }
        return found;
    }

    private static String chosen(String page) {
        Matcher radio = Pattern.compile("<input type=\"radio\" name=\"how\" value=\"(\\w+)\"[^>]*\\bchecked\\b")
                .matcher(page);
        return radio.find() ? radio.group(1) : null;
    }

    @Test
    @DisplayName("tre carte, nell'ordine di prima: la scrivo io (scelta), Myono, la foto")
    void threeWays() {
        String page = GymPages.newPage(new GymPages.Server().newPlan(null));
        assertThat(ways(page)).containsExactly("own", "coach", "photo");
        assertThat(chosen(page)).as("la scelta di partenza resta quella di oggi").isEqualTo("own");
        assertThat(page).as("il titolo della terza carta").contains("Fotografa una scheda");
    }

    @Test
    @DisplayName("Myono c'è solo col modello, la foto solo con la lettura delle foto")
    void aWayThatCannotWorkIsNotOffered() {
        String noModel = GymPages.newPage(new GymPages.Server(false, true).newPlan(null));
        assertThat(ways(noModel)).containsExactly("own", "photo");

        assertThat(noModel).as("e nemmeno il pannello di Myono, con «Scrivimela» che chiamerebbe il modello")
                .doesNotContain("data-plan-create-myono");

        String noVision = GymPages.newPage(new GymPages.Server(true, false).newPlan(null));
        assertThat(ways(noVision)).containsExactly("own", "coach");
        assertThat(noVision).as("e nemmeno il pannello della foto").doesNotContain("id=\"foto\"");
    }

    /**
     * <b>La frase del primo passo nomina le strade che ci sono</b> (verifiche del taglio 4a, 26/09:
     * contava due strade sopra a tre carte, e senza il modello parlava della proposta).
     */
    @Test
    @DisplayName("la frase del primo passo nomina le carte disegnate, e nessun'altra")
    void theFirstStepSaysTheWaysThatAreThere() {
        assertThat(copy(new GymPages.Server(true, true))).contains("Myono").contains("fotografa");
        assertThat(copy(new GymPages.Server(true, false))).contains("Myono").doesNotContain("fotograf");
        assertThat(copy(new GymPages.Server(false, true))).contains("fotograf").doesNotContain("Myono")
                .doesNotContain("propo");
        assertThat(copy(new GymPages.Server(false, false))).doesNotContain("Myono").doesNotContain("fotograf")
                .doesNotContain("propo");
    }

    private static String copy(GymPages.Server server) {
        String copy = TemplatePages.element(GymPages.newPage(server.newPlan(null)), "plan-create-step-copy");
        assertThat(copy).isNotEmpty();
        return copy;
    }

    /**
     * {@code ?strada=} arriva dalla riga «Me la scrive Myono» di {@code /plans} e dal ritorno di una
     * foto respinta. <b>Nullo, vuoto o sconosciuto è «la scrivo io»</b>, e un valore nullo non è un
     * 500: {@code List.of(...).contains(null)} e uno {@code switch} su una stringa nulla lanciano
     * ({@code src/main/java/CLAUDE.md}). E una strada che non può funzionare non si sceglie: senza
     * modello {@code ?strada=coach} lascerebbe un radio scelto che non c'è, cioè nessuno.
     */
    @Test
    @DisplayName("?strada sceglie la carta, e un valore nullo, vuoto o sconosciuto è la scrivo io")
    void theWayInTheAddressPicksTheCard() {
        GymPages.Server server = new GymPages.Server();
        assertThat(server.newPlan("coach")).containsEntry("how", "coach");
        assertThat(server.newPlan("foto")).containsEntry("how", "photo");
        assertThat(server.newPlan(null)).containsEntry("how", "own");
        assertThat(server.newPlan("")).containsEntry("how", "own");
        assertThat(server.newPlan("abc")).containsEntry("how", "own");
        assertThat(server.newPlan("MYONO")).containsEntry("how", "own");

        assertThat(chosen(GymPages.newPage(server.newPlan("coach")))).isEqualTo("coach");
        assertThat(chosen(GymPages.newPage(server.newPlan("foto")))).isEqualTo("photo");

        assertThat(new GymPages.Server(false, true).newPlan("coach"))
                .as("senza modello la carta di Myono non c'è, e non si sceglie")
                .containsEntry("how", "own");
        assertThat(new GymPages.Server(true, false).newPlan("foto"))
                .as("senza lettura delle foto nemmeno la sua")
                .containsEntry("how", "own");
    }

    @Test
    @DisplayName("scegliere la strada di Myono non chiama il modello: lo chiama «Scrivimela»")
    void choosingTheWayCostsNothing() {
        GymPages.Server server = new GymPages.Server();
        server.newPlan("coach");
        verify(server.builder, never()).propose(any(), any());
    }

    @Test
    @DisplayName("il modulo della foto è fuori da quello della creazione, e resta quello di prima")
    void thePhotoFormIsASibling() {
        String page = GymPages.newPage(new GymPages.Server().newPlan("foto"));
        int wizardAt = page.indexOf("<form class=\"plan-create-wizard\"");
        String wizard = TemplatePages.whole(page, wizardAt);
        assertThat(wizard).as("il modulo della creazione").isNotEmpty()
                .doesNotContain("/plans/import")
                .doesNotContain("id=\"foto\"");

        String photo = TemplatePages.element(page, "id=\"foto\"");
        assertThat(photo).as("il pannello della terza strada")
                .contains("data-plan-create-photo")
                .contains("action=\"/plans/import\"")
                .contains("enctype=\"multipart/form-data\"")
                .as("l'attesa della lettura, che HTMX scopre all'invio (DA-FARE §35, 06/10)")
                .contains("hx-indicator=\"#plan-import-wait\"")
                .contains("id=\"plan-import-wait\"")
                .contains("name=\"photo\"");
        assertThat(page.indexOf("id=\"foto\""))
                .as("dopo la fine del modulo della creazione, non dentro")
                .isGreaterThan(wizardAt + wizard.length());
    }

    @Test
    @DisplayName("senza script il pannello di Myono si vede: non nasce nascosto nel markup")
    void theMyonoPanelIsNotHiddenInTheMarkup() {
        String page = GymPages.newPage(new GymPages.Server().newPlan(null));
        Matcher open = Pattern.compile("<fieldset[^>]*data-plan-create-myono[^>]*>").matcher(page);
        assertThat(open.find()).as("il pannello c'è").isTrue();
        assertThat(open.group()).as("lo nasconde lo script, non il server")
                .doesNotContainPattern("\\shidden(?=[\\s>=])")
                .doesNotContain("style=");
        // E i due passi del builder (04/10), che sono della strada di Myono soltanto: senza script si
        // compilano di seguito, come tutto il resto.
        Matcher only = Pattern.compile("<fieldset[^>]*data-plan-create-only=\"coach\"[^>]*>").matcher(page);
        int builderSteps = 0;
        while (only.find()) {
            builderSteps++;
            assertThat(only.group()).as("un passo del builder")
                    .doesNotContainPattern("\\shidden(?=[\\s>=])")
                    .doesNotContain("style=");
        }
        assertThat(builderSteps).as("i giorni e le quattro schermate dello scopo (05/12)").isEqualTo(5);
        Matcher photo = Pattern.compile("<section[^>]*data-plan-create-photo[^>]*>").matcher(page);
        assertThat(photo.find()).as("il pannello della foto c'è").isTrue();
        assertThat(photo.group()).as("e nemmeno lui nasce nascosto")
                .doesNotContainPattern("\\shidden(?=[\\s>=])")
                .doesNotContain("style=");
    }

    /**
     * <b>La regola che nasconde Myono e la foto finché lo script non ha scelto la strada vale solo con
     * lo script</b>: fuori da {@code @media (scripting: enabled)} nasconderebbe i due pannelli per
     * sempre a chi non ce l'ha, perché la classe che la spegne la mette lo script (verifica delle
     * prove, V3).
     */
    @Test
    @DisplayName("senza script nessuna regola nasconde i pannelli di Myono e della foto")
    void theAntiFlickerRuleIsForScriptsOnly() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        String enabled = blocks(css, "@media (scripting: enabled)");
        assertThat(hiders(enabled)).as("la regola anti-sfarfallio c'è, con lo script")
                .anyMatch(selector -> selector.contains(".plan-create-myono"))
                .anyMatch(selector -> selector.contains("[data-plan-create-only]"))
                .anyMatch(selector -> selector.contains(".plan-create-photo"));
        String rest = css;
        for (String block : blocksWhole(css, "@media (scripting: enabled)")) {
            rest = rest.replace(block, "");
        }
        assertThat(hiders(rest)).as("e fuori da lì nessuna").noneMatch(selector ->
                selector.contains(".plan-create-myono") || selector.contains(".plan-create-photo")
                        || selector.contains("[data-plan-create-myono]") || selector.contains("[data-plan-create-photo]")
                        || selector.contains("[data-plan-create-only"));
    }

    /** I selettori delle regole che dicono {@code display: none}. */
    private static List<String> hiders(String css) {
        List<String> found = new ArrayList<>();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(2).matches("(?s).*\\bdisplay:\\s*none.*")) {
                found.add(rule.group(1).replaceAll("^\\s*@media[^{]*", "").strip());
            }
        }
        return found;
    }

    @Test
    @DisplayName("senza script i sei comandi che servono solo allo script non si disegnano")
    void theDeadButtonsAreNotDrawnWithoutAScript() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        String none = scriptingNone(css);
        List<String> hidden = new ArrayList<>();
        for (String selector : hiders(none)) {
            for (String one : selector.split(",")) {
                hidden.add(one.strip());
            }
        }
        // Ogni gancio nel selettore di una regola che lo nasconde, non solo nominato nel blocco:
        // spostato in un'altra regola senza display: none restava verde (verifica delle prove, V35).
        // E «Trend carichi», nuovo nello stesso blocco (V36).
        for (String hook : List.of("[data-plan-create-next]", "[data-plan-create-back]",
                "[data-plan-create-add-exercise]", "[data-plan-create-add-set]",
                "[data-plan-create-remove-exercise]", "[data-plan-create-remove-set]",
                ".session-trend-entry")) {
            assertThat(hidden).as(hook).contains(hook);
        }
    }

    /**
     * <b>Una foto letta apre l'editor, e non crea niente</b> (Luca, 19/10, con una scheda appena letta da uno screenshot:
     * <i>«deve sempre chiedermi di fargli un titolo e scegliere alla fine se salvarla o modificarla come quando la scrivo
     * io»</i>). Creava subito una scheda «Scheda» e apriva la sua pagina: ora il passo «Nome ed esercizi» di «La scrivo io»,
     * pieno, con il nome vuoto e obbligatorio, e «Crea scheda» in fondo.
     */
    @Test
    @DisplayName("una foto letta apre il passo «Nome ed esercizi» pieno, con il nome da scrivere, e non salva niente")
    void aReadPhotoOpensTheEditor() {
        List<MultipartFile> photos = List.of(new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[] {1}));
        GymPages.Server server = new GymPages.Server();
        when(server.intake.from(org.mockito.ArgumentMatchers.eq(photos), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(
                List.of(new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1})), null));
        List<ScannedSchedule.ScannedExercise> read = List.of(new ScannedSchedule.ScannedExercise("Calf raise in piedi",
                List.of(new ScannedSchedule.ScannedSet("15", new java.math.BigDecimal("60"), (short) 60)), null));
        when(server.vision.read(eq(GymPages.ATHLETE), any())).thenReturn(ScannedSchedule.read(read));
        app.myono.dto.PlanDraftView draft = new app.myono.dto.PlanDraftView("", null, read);
        when(server.plans.scannedDraft(GymPages.ATHLETE, read)).thenReturn(Optional.of(draft));

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.importPlan(photos, null, null, redirect, new MockHttpServletRequest(),
                new MockHttpServletResponse())).isEqualTo("redirect:/plans/new?sport=STRENGTH#plan-create-steps");
        assertThat(flash(redirect)).containsEntry("scannedDraft", draft);

        String page = GymPages.newPage(new GymPages.Server().gymStepWith(flash(redirect)));
        String wizard = TemplatePages.element(page, "data-plan-create-wizard");
        assertThat(wizard).as("si apre sul passo «Nome ed esercizi»").contains("data-plan-create-start=\"2\"");
        String step = TemplatePages.element(wizard, "data-plan-create-step=\"2\"");
        assertThat(step).contains("Letta dalla foto").contains("value=\"Calf raise in piedi\"")
                .as("il nome si chiede: vuoto e obbligatorio").containsPattern("<input type=\"text\" name=\"name\"[^>]*required")
                .doesNotContainPattern("name=\"name\"[^>]*value=\"[^\"]+\"")
                .contains("Crea scheda");
        assertThat(wizard).as("letta da una foto: la scheda nasce fra le importate (06/12)")
                .contains("<input type=\"hidden\" name=\"imported\" value=\"true\">");
        String blank = TemplatePages.element(GymPages.newPage(new GymPages.Server().newPlan(null)), "data-plan-create-wizard");
        assertThat(blank).as("senza foto si parte dal primo passo").doesNotContain("data-plan-create-start");
        assertThat(blank).as("e la scheda è dell'atleta").doesNotContain("name=\"imported\"");
    }

    /**
     * <b>Una foto respinta torna sulla carta della foto, con la frase in vista.</b> Tornava a
     * {@code /plans#nuova}, dentro a una piega: con la foto spostata in {@code /plans/new}, lì non ci
     * sarebbe stata. Il rifiuto torna dove è stato scritto ({@code src/main/resources/CLAUDE.md}).
     */
    @Test
    @DisplayName("i tre rifiuti dell'importazione tornano a /plans/new?strada=foto#foto, con la frase")
    void aRefusedPhotoComesBackToItsCard() {
        List<MultipartFile> photos = List.of(new MockMultipartFile("photo", "a.jpg", "image/jpeg",
                new byte[] {1}));

        // Un invio normale, senza HTMX: la vista di sempre (con HTMX, APhotoFormAnswersHtmxTest).
        MockHttpServletRequest plain = new MockHttpServletRequest();
        GymPages.Server tooMany = new GymPages.Server();
        when(tooMany.photoLimit.blocks(GymPages.ATHLETE, photos)).thenReturn(true);
        RedirectAttributesModelMap first = new RedirectAttributesModelMap();
        assertThat(tooMany.controller.importPlan(photos, null, null, first, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(first)).containsEntry("scanError", "photo.error.tooMany");

        GymPages.Server refused = new GymPages.Server();
        when(refused.intake.from(org.mockito.ArgumentMatchers.eq(photos), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.type"));
        RedirectAttributesModelMap second = new RedirectAttributesModelMap();
        assertThat(refused.controller.importPlan(photos, null, null, second, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(second)).containsEntry("scanError", "photo.error.type");

        GymPages.Server notCreated = new GymPages.Server();
        when(notCreated.intake.from(org.mockito.ArgumentMatchers.eq(photos), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(
                List.of(new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1})), null));
        when(notCreated.vision.read(eq(GymPages.ATHLETE), any())).thenReturn(ScannedSchedule.read(List.of(
                new ScannedSchedule.ScannedExercise("Squat", List.of(), null))));
        when(notCreated.plans.scannedDraft(eq(GymPages.ATHLETE), any())).thenReturn(Optional.empty());
        RedirectAttributesModelMap third = new RedirectAttributesModelMap();
        assertThat(notCreated.controller.importPlan(photos, null, null, third, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(third)).containsEntry("scanError", "plan.scan.error.noExercises");

        // Al tetto delle schede la foto non si legge: la lettura e' una chiamata al modello per una scheda che non nasce.
        GymPages.Server full = new GymPages.Server();
        when(full.plans.isFull(GymPages.ATHLETE)).thenReturn(true);
        RedirectAttributesModelMap fourth = new RedirectAttributesModelMap();
        assertThat(full.controller.importPlan(photos, null, null, fourth, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(fourth)).containsEntry("scanError", "plan.scan.error.full");
        verify(full.vision, never()).read(any(), any());

        // E la pagina d'arrivo: la carta della foto scelta, la frase nel suo pannello, portata in vista.
        Map<String, Object> model = new GymPages.Server().newPlan("foto");
        model.put("scanError", "photo.error.tooMany");
        String page = GymPages.newPage(model);
        assertThat(chosen(page)).isEqualTo("photo");
        String panel = TemplatePages.element(page, "id=\"foto\"");
        assertThat(panel).containsPattern("<div[^>]*alert-error[^>]*data-arrive-here|<div[^>]*data-arrive-here[^>]*alert-error");
    }

    /** Senza script «Scrivimela» rimanda la pagina intera: con le sue tre strade, e Myono scelta. */
    @Test
    @DisplayName("la risposta senza script di «Scrivimela» ha le tre strade, e Myono scelta")
    void theDraftWithoutAScriptKeepsTheThreeWays() {
        GymPages.Server server = new GymPages.Server();
        when(server.builder.propose(eq(GymPages.ATHLETE),
                any())).thenReturn(app.myono.dto.GymDraft.problem("ai.error"));
        GymBriefForm brief = new GymBriefForm();
        brief.setGymTimes("1");
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.draftPlan(new AthleteIntakeForm(), brief, null, model,
                new MockHttpSession(), new MockHttpServletResponse())).isEqualTo("plan/new");
        assertThat(model).containsEntry("scanAvailable", true).containsEntry("how", "coach");
        String page = GymPages.newPage(new java.util.HashMap<>(model));
        assertThat(ways(page)).containsExactly("own", "coach", "photo");
        assertThat(chosen(page)).isEqualTo("coach");
    }

    /** Il contenuto dei blocchi {@code @media (scripting: none)} del foglio. */
    private static String scriptingNone(String css) {
        return blocks(css, "@media (scripting: none)");
    }

    /** Il contenuto dei blocchi che si aprono con {@code head}, uno dopo l'altro. */
    private static String blocks(String css, String head) {
        StringBuilder all = new StringBuilder();
        for (String block : blocksWhole(css, head)) {
            all.append(block, block.indexOf('{') + 1, block.length() - 1).append('\n');
        }
        return all.toString();
    }

    /** I blocchi interi, testa e graffe comprese. */
    private static List<String> blocksWhole(String css, String head) {
        List<String> all = new ArrayList<>();
        int at = 0;
        while ((at = css.indexOf(head, at)) >= 0) {
            int open = css.indexOf('{', at);
            int depth = 0;
            int i = open;
            for (; i < css.length(); i++) {
                if (css.charAt(i) == '{') {
                    depth++;
                } else if (css.charAt(i) == '}' && --depth == 0) {
                    break;
                }
            }
            all.add(css.substring(at, i + 1));
            at = i;
        }
        return all;
    }

    /**
     * La foto di una scheda a blocchi (09/10) riempie la pagina dei blocchi e non crea niente: i blocchi viaggiano nel
     * flash verso il passo «Scheda» ({@code /plans/new?sport=}), e la scheda nasce con «Crea scheda». Un rifiuto torna al pannello della foto del
     * suo sport, scelto, con la frase.
     */
    @Test
    @DisplayName("una foto di blocchi riempie la pagina senza creare niente; un rifiuto torna alla foto del suo sport")
    void aPhotoOfBlocksFillsThePage() {
        List<MultipartFile> photos = List.of(new MockMultipartFile("photo", "a.jpg", "image/jpeg", new byte[] {1}));
        MockHttpServletRequest plain = new MockHttpServletRequest();
        app.myono.dto.UploadedImage image = new app.myono.dto.UploadedImage("image/jpeg", new byte[] {1});

        GymPages.Server read = new GymPages.Server();
        when(read.intake.from(org.mockito.ArgumentMatchers.eq(photos), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(List.of(image), null));
        app.myono.dto.PlanBlocksForm form = new app.myono.dto.PlanBlocksForm();
        form.setSport("WALKING");
        form.getBlocks().add(new app.myono.dto.PlanBlocksForm.BlockRow());
        when(read.vision.readBlocks(eq(GymPages.ATHLETE), eq(app.myono.model.SportType.WALKING), any()))
                .thenReturn(app.myono.dto.ScannedBlocks.read(form));
        RedirectAttributesModelMap ok = new RedirectAttributesModelMap();
        assertThat(read.controller.importBlocks("WALKING", photos, ok, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?sport=WALKING#blocchi");
        assertThat(flash(ok)).containsEntry("blocksTyped", form).containsEntry("blocksScanned", true);
        assertThat(form.isImported()).as("letta da una foto: la scheda nasce fra le importate (06/12)").isTrue();
        org.mockito.Mockito.verifyNoInteractions(read.plans);

        GymPages.Server unreadable = new GymPages.Server();
        when(unreadable.intake.from(org.mockito.ArgumentMatchers.eq(photos), org.mockito.ArgumentMatchers.any())).thenReturn(new PhotoIntake.Taken(List.of(image), null));
        when(unreadable.vision.readBlocks(eq(GymPages.ATHLETE), any(), any()))
                .thenReturn(app.myono.dto.ScannedBlocks.unavailable("plan.scan.error.unreadable"));
        RedirectAttributesModelMap no = new RedirectAttributesModelMap();
        assertThat(unreadable.controller.importBlocks("RUNNING", photos, no, plain, new MockHttpServletResponse()))
                .isEqualTo("redirect:/plans/new?sport=RUNNING&strada=foto#foto");
        assertThat(flash(no)).containsEntry("scanError", "plan.scan.error.unreadable");

        GymPages.Server gym = new GymPages.Server();
        assertThat(gym.controller.importBlocks("STRENGTH", photos, new RedirectAttributesModelMap(), plain,
                new MockHttpServletResponse())).as("la palestra ha la sua foto").isEqualTo("redirect:/plans/new?strada=foto#foto");
        org.mockito.Mockito.verify(gym.vision, org.mockito.Mockito.never()).readBlocks(any(), any(), any());

        Map<String, Object> back = new java.util.HashMap<>();
        back.put("blocksTyped", form);
        back.put("blocksScanned", true);
        new GymPages.Server().newPlan("WALKING", null, back);
        assertThat(TemplatePages.main("plan/new", back)).contains("Letta dalla foto")
                .contains("action=\"/plans/new/blocks\"").contains("data-plan-create-start=\"2\"")
                .contains("<input type=\"hidden\" name=\"imported\" value=\"true\">");
    }

    /** Un «Crea scheda» rifiutato torna al passo «Scheda» del suo sport, com'era scritto e con la frase (09/10). */
    @Test
    @DisplayName("un «Crea scheda» di blocchi rifiutato torna al passo «Scheda», com'era scritto")
    void aRefusedBlockScheduleComesBackToItsStep() {
        GymPages.Server server = new GymPages.Server();
        app.myono.dto.PlanBlocksForm typed = new app.myono.dto.PlanBlocksForm();
        typed.setSport("WALKING");
        typed.setName("Camminata");
        app.myono.dto.PlanBlocksForm.BlockRow row = app.myono.dto.PlanBlocksForm.BlockRow.uniform(
                app.myono.model.TrainingPlanBlock.Kind.WORK, 1, null, null, null, null, null);
        row.getSets().get(0).setAmount("cento");
        typed.getBlocks().add(row);
        when(server.plans.createBlocks(GymPages.ATHLETE, typed, null))
                .thenReturn(new app.myono.service.TrainingPlanService.BlocksCreated(null, "plan.blocks.error.distance"));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();
        assertThat(server.controller.createBlocks(typed, null, null, redirect)).isEqualTo("redirect:/plans/new?sport=WALKING#blocchi");
        assertThat(server.controller.createBlocks(typed, null, "1", new RedirectAttributesModelMap()))
                .as("a card Myono wrote goes back to its own page, not to the questions")
                .isEqualTo("redirect:/plans/new?sport=WALKING&scritta=1#blocchi");
        assertThat(flash(redirect)).containsEntry("blocksTyped", typed)
                .containsEntry("builderError", "plan.blocks.error.distance");

        Map<String, Object> back = new java.util.HashMap<>(flash(redirect));
        new GymPages.Server().newPlan("WALKING", null, back);
        assertThat(TemplatePages.element(TemplatePages.main("plan/new", back), "id=\"blocchi\""))
                .contains("nella scheda i metri interi").contains("value=\"Camminata\"")
                .contains("value=\"cento\"");
    }

    private static java.util.Map<String, Object> flash(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }
}
