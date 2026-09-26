package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.AthleteIntakeForm;
import app.hybrx.dto.ScannedSchedule;
import app.hybrx.service.GymPlanWriter;
import app.hybrx.view.GymPages;
import app.hybrx.view.TemplatePages;

/**
 * <b>Una scheda nuova ha tre strade, come nel mock 07: la scrivo io, me la scrive Hybrx, la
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
    @DisplayName("tre carte, nell'ordine di prima: la scrivo io (scelta), Hybrx, la foto")
    void threeWays() {
        String page = GymPages.newPage(new GymPages.Server().newPlan(null));
        assertThat(ways(page)).containsExactly("own", "hybrx", "photo");
        assertThat(chosen(page)).as("la scelta di partenza resta quella di oggi").isEqualTo("own");
        assertThat(page).as("il titolo della terza carta").contains("Fotografa una scheda");
    }

    @Test
    @DisplayName("Hybrx c'è solo col modello, la foto solo con la lettura delle foto")
    void aWayThatCannotWorkIsNotOffered() {
        String noModel = GymPages.newPage(new GymPages.Server(false, true).newPlan(null));
        assertThat(ways(noModel)).containsExactly("own", "photo");

        String noVision = GymPages.newPage(new GymPages.Server(true, false).newPlan(null));
        assertThat(ways(noVision)).containsExactly("own", "hybrx");
        assertThat(noVision).as("e nemmeno il pannello della foto").doesNotContain("id=\"foto\"");
    }

    /**
     * {@code ?strada=} arriva dalla riga «Me la scrive Hybrx» di {@code /plans} e dal ritorno di una
     * foto respinta. <b>Nullo, vuoto o sconosciuto è «la scrivo io»</b>, e un valore nullo non è un
     * 500: {@code List.of(...).contains(null)} e uno {@code switch} su una stringa nulla lanciano
     * ({@code src/main/java/CLAUDE.md}). E una strada che non può funzionare non si sceglie: senza
     * modello {@code ?strada=hybrx} lascerebbe un radio scelto che non c'è, cioè nessuno.
     */
    @Test
    @DisplayName("?strada sceglie la carta, e un valore nullo, vuoto o sconosciuto è la scrivo io")
    void theWayInTheAddressPicksTheCard() {
        GymPages.Server server = new GymPages.Server();
        assertThat(server.newPlan("hybrx")).containsEntry("how", "hybrx");
        assertThat(server.newPlan("foto")).containsEntry("how", "photo");
        assertThat(server.newPlan(null)).containsEntry("how", "own");
        assertThat(server.newPlan("")).containsEntry("how", "own");
        assertThat(server.newPlan("abc")).containsEntry("how", "own");
        assertThat(server.newPlan("HYBRX")).containsEntry("how", "own");

        assertThat(chosen(GymPages.newPage(server.newPlan("hybrx")))).isEqualTo("hybrx");
        assertThat(chosen(GymPages.newPage(server.newPlan("foto")))).isEqualTo("photo");

        assertThat(new GymPages.Server(false, true).newPlan("hybrx"))
                .as("senza modello la carta di Hybrx non c'è, e non si sceglie")
                .containsEntry("how", "own");
        assertThat(new GymPages.Server(true, false).newPlan("foto"))
                .as("senza lettura delle foto nemmeno la sua")
                .containsEntry("how", "own");
    }

    @Test
    @DisplayName("scegliere la strada di Hybrx non chiama il modello: lo chiama «Scrivimela»")
    void choosingTheWayCostsNothing() {
        GymPages.Server server = new GymPages.Server();
        server.newPlan("hybrx");
        verify(server.writer, never()).draft(any(), anyInt());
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
                .contains("data-waiting=\"plan-import-wait\"")
                .contains("id=\"plan-import-wait\"")
                .contains("name=\"photo\"");
        assertThat(page.indexOf("id=\"foto\""))
                .as("dopo la fine del modulo della creazione, non dentro")
                .isGreaterThan(wizardAt + wizard.length());
    }

    @Test
    @DisplayName("senza script il pannello di Hybrx si vede: non nasce nascosto nel markup")
    void theHybrxPanelIsNotHiddenInTheMarkup() {
        String page = GymPages.newPage(new GymPages.Server().newPlan(null));
        Matcher open = Pattern.compile("<div[^>]*data-plan-create-hybrx[^>]*>").matcher(page);
        assertThat(open.find()).as("il pannello c'è").isTrue();
        assertThat(open.group()).as("lo nasconde lo script, non il server")
                .doesNotContainPattern("\\shidden(?=[\\s>=])");
    }

    @Test
    @DisplayName("senza script i sei comandi che servono solo allo script non si disegnano")
    void theDeadButtonsAreNotDrawnWithoutAScript() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        String none = scriptingNone(css);
        for (String hook : List.of("[data-plan-create-next]", "[data-plan-create-back]",
                "[data-plan-create-add-exercise]", "[data-plan-create-add-set]",
                "[data-plan-create-remove-exercise]", "[data-plan-create-remove-set]")) {
            assertThat(none).as(hook).contains(hook);
        }
        assertThat(none).containsPattern("\\[data-plan-create-remove-set\\][^{}]*\\{[^{}]*display:\\s*none");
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

        GymPages.Server tooMany = new GymPages.Server();
        when(tooMany.photoLimit.blocks(GymPages.ATHLETE, photos)).thenReturn(true);
        RedirectAttributesModelMap first = new RedirectAttributesModelMap();
        assertThat(tooMany.controller.importPlan(photos, first))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(first)).containsEntry("scanError", "photo.error.tooMany");

        GymPages.Server refused = new GymPages.Server();
        when(refused.intake.from(photos)).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.type"));
        RedirectAttributesModelMap second = new RedirectAttributesModelMap();
        assertThat(refused.controller.importPlan(photos, second))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(second)).containsEntry("scanError", "photo.error.type");

        GymPages.Server notCreated = new GymPages.Server();
        when(notCreated.intake.from(photos)).thenReturn(new PhotoIntake.Taken(
                List.of(new app.hybrx.dto.UploadedImage("image/jpeg", new byte[] {1})), null));
        when(notCreated.vision.read(eq(GymPages.ATHLETE), any())).thenReturn(ScannedSchedule.read(List.of(
                new ScannedSchedule.ScannedExercise("Squat", List.of(), null))));
        when(notCreated.plans.createScanned(eq(GymPages.ATHLETE), any())).thenReturn(Optional.empty());
        RedirectAttributesModelMap third = new RedirectAttributesModelMap();
        assertThat(notCreated.controller.importPlan(photos, third))
                .isEqualTo("redirect:/plans/new?strada=foto#foto");
        assertThat(flash(third)).containsEntry("scanError", "plan.scan.error.couldNotCreate");

        // E la pagina d'arrivo: la carta della foto scelta, la frase nel suo pannello, portata in vista.
        Map<String, Object> model = new GymPages.Server().newPlan("foto");
        model.put("scanError", "photo.error.tooMany");
        String page = GymPages.newPage(model);
        assertThat(chosen(page)).isEqualTo("photo");
        String panel = TemplatePages.element(page, "id=\"foto\"");
        assertThat(panel).containsPattern("<div[^>]*alert-error[^>]*data-arrive-here|<div[^>]*data-arrive-here[^>]*alert-error");
    }

    /** Senza script «Scrivimela» rimanda la pagina intera: con le sue tre strade, e Hybrx scelta. */
    @Test
    @DisplayName("la risposta senza script di «Scrivimela» ha le tre strade, e Hybrx scelta")
    void theDraftWithoutAScriptKeepsTheThreeWays() {
        GymPages.Server server = new GymPages.Server();
        when(server.writer.draft(GymPages.ATHLETE, 1)).thenReturn(new GymPlanWriter.Draft(List.of(), "ai.error"));
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(server.controller.draftPlan(new AthleteIntakeForm(), null, model)).isEqualTo("plan/new");
        assertThat(model).containsEntry("scanAvailable", true).containsEntry("how", "hybrx");
        String page = GymPages.newPage(new java.util.HashMap<>(model));
        assertThat(ways(page)).containsExactly("own", "hybrx", "photo");
        assertThat(chosen(page)).isEqualTo("hybrx");
    }

    /** Il contenuto dei blocchi {@code @media (scripting: none)} del foglio. */
    private static String scriptingNone(String css) {
        StringBuilder all = new StringBuilder();
        int at = 0;
        while ((at = css.indexOf("@media (scripting: none)", at)) >= 0) {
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
            all.append(css, open + 1, i).append('\n');
            at = i;
        }
        return all.toString();
    }

    private static java.util.Map<String, Object> flash(RedirectAttributesModelMap redirect) {
        return new java.util.HashMap<>(redirect.getFlashAttributes());
    }
}
