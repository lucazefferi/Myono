package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.AiLimits;
import app.myono.model.PlanInForce;
import app.myono.service.AiBudgetGuard;
import app.myono.service.MonthlySpend;
import app.myono.service.RenewalMonth;

/**
 * <b>La macchina fotografica del pasto apre la fotocamera, a scanner</b> (Luca, 07/12: <i>«Icona fotocamera se cliccata apre
 * direttamente fotocamera con visuale tipo scanner, pen bottoni di opzione "galleria" e "file" con stile come da
 * cellulare»</i>).
 *
 * <p>Sulla home l'etichetta della foto porta {@code data-scanner} con l'id del foglio {@code dialog.cam}, che sta nella
 * casella del pasto: l'inquadratura dal vivo, gli angoli e la riga dello scanner, Galleria, lo scatto e File. Il foglio del
 * pasto di {@code /diet} resta com'era (la richiesta è sul box della home), e con le foto del piano finite l'etichetta è
 * spenta e non apre niente. Lo script non ha un motore nella suite: qui si tiene quello che il banco con la fotocamera
 * finta ha visto (la skill {@code controllo-ui}) - lo scatto va nel campo accanto alle foto già scelte e passa dal
 * {@code change} di sempre, il foglio chiuso spegne la fotocamera, e senza {@code getUserMedia} il tocco resta al
 * selettore del telefono. <b>E dopo lo scatto la stima parte da sola</b> (Luca, 07/12: <i>«Appena scattata una foto [...] deve
 * automaticamente partire la stima senza richiedere di premere analizza foto»</i>), solo dallo scatto.
 */
class TheMealCameraTest {

    private static final LocalDate ORIGIN = LocalDate.of(2026, 11, 10);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    private static String label(String page) {
        return opening(TemplatePages.element(page, "<label class=\"meal-photo"));
    }

    @Test
    @DisplayName("sulla home la macchina fotografica apre il foglio della fotocamera, che sta nella casella con i suoi tre bottoni")
    void theHomeCameraOpensTheScanner() throws Exception {
        String box = TemplatePages.element(new HomePages().render(Map.of()), "<div class=\"meal-log\" id=\"pasto\"");

        assertThat(label(box)).contains("data-scanner=\"pasto-camera\"");
        String cam = TemplatePages.element(box, "<dialog class=\"cam\" id=\"pasto-camera\"");
        assertThat(cam).as("il foglio nella casella del pasto").isNotEmpty();
        assertThat(opening(TemplatePages.element(cam, "<video"))).as("dal vivo, anche sull'iPhone senza schermo intero")
                .contains("playsinline").contains("muted").contains("data-cam-feed");
        assertThat(cam).contains("class=\"cam-frame\"").contains("class=\"cam-line\"").contains("data-cam-close")
                .contains("data-cam-hint").contains("data-cam-off");
        assertThat(cam.indexOf("data-cam-pick=\"gallery\"")).as("Galleria a sinistra dello scatto").isPositive()
                .isLessThan(cam.indexOf("data-cam-shoot"));
        assertThat(cam.indexOf("data-cam-pick=\"file\"")).as("File a destra").isGreaterThan(cam.indexOf("data-cam-shoot"));
        assertThat(cam).as("Galleria apre le foto, File i due tipi che il server prende (AiPhotoRules)")
                .contains("accept=\"image/*\" data-cam-pick=\"gallery\"")
                .contains("accept=\"image/jpeg,image/png\" data-cam-pick=\"file\"");
        assertThat(opening(TemplatePages.element(cam, "<button type=\"button\" class=\"cam-shutter\"")))
                .contains("data-photo-name=\"Foto del piatto\"");
    }

    /**
     * On Luca's iPhone the two buttons opened nothing (23/12: «Non funzionano più»): a script clicked a field of one pixel. Here
     * each one is the phone's own field over the whole tile, and nothing in the script opens a picker.
     */
    @Test
    @DisplayName("Galleria e File sono il campo del telefono sotto al dito, grande quanto la tessera, e nessuno script lo clicca")
    void theTapLandsOnTheField() throws Exception {
        String box = TemplatePages.element(new HomePages().render(Map.of()), "<div class=\"meal-log\" id=\"pasto\"");
        String cam = TemplatePages.element(box, "<dialog class=\"cam\" id=\"pasto-camera\"");
        assertThat(cam.split("<label class=\"cam-opt\"", -1)).as("due tessere").hasSize(3);
        for (String tile : new String[] {cam.substring(cam.indexOf("<label class=\"cam-opt\""), cam.indexOf("cam-shutter")),
                cam.substring(cam.lastIndexOf("<label class=\"cam-opt\""))}) {
            String field = opening(tile.substring(tile.indexOf("<input")));
            assertThat(field).contains("type=\"file\"").contains("multiple").contains("data-files-most=\"")
                    .doesNotContain("aria-hidden").doesNotContain("sr-only").doesNotContain("tabindex").doesNotContain("disabled");
        }
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        int at = css.indexOf(".cam .cam-opt input {");
        assertThat(at).isPositive();
        assertThat(css.substring(at, css.indexOf('}', at))).contains("position: absolute").contains("inset: 0")
                .contains("width: 100%").contains("height: 100%").contains("opacity: 0").doesNotContain("pointer-events");

        String code = ScriptSource.code(ScriptSource.APP);
        String camera = code.substring(code.indexOf("function cameraField("), code.indexOf("function stopCamera(") + 1)
                + ScriptSource.handler(code, "click", "label[data-scanner]") + ScriptSource.handler(code, "change", "data-cam-pick");
        assertThat(camera).doesNotContain(".click()");
        assertThat(ScriptSource.handler(code, "click", "label[data-scanner]"))
                .as("dove i file di un campo non si scrivono, resta il selettore del telefono").contains("!canWriteFiles()");
        assertThat(ScriptSource.function(code, "slotFor")).as("il rifiuto di troppe foto si legge sull'inquadratura")
                .contains("input.closest('dialog.cam')");
        assertThat(cam).contains("<div class=\"cam-said\" data-photo-lost-here");
    }

    @Test
    @DisplayName("il foglio di /diet resta al selettore del telefono, e con le foto finite la macchina fotografica non apre niente")
    void onlyTheHomeAndOnlyWhenPhotosAreOn() throws Exception {
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(
                BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()), "pasto");
        assertThat(label(sheet)).doesNotContain("data-scanner");
        assertThat(sheet).doesNotContain("dialog class=\"cam\"");

        MonthlySpend.Standing finished = new MonthlySpend.Standing(RenewalMonth.containing(ORIGIN, TODAY), TODAY, null, null,
                MonthlySpend.Stop.PHOTOS_WEEK_REACHED, false, 0, 0, 0);
        AiBudgetGuard.Allowance off = new AiBudgetGuard.Allowance(3, 15, 10, 16, false, finished, PlanInForce.FREE, true);
        String home = new HomePages().render(Map.of("aiLimits", new AiLimits(() -> off)));
        assertThat(label(home)).contains("aria-disabled=\"true\"").doesNotContain("data-scanner");
    }

    @Test
    @DisplayName("lo script: lo scatto va nel campo accanto alle foto scelte, il foglio chiuso spegne la fotocamera, senza fotocamera il selettore")
    void theScriptKeepsWhatTheBenchSaw() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);

        String shoot = ScriptSource.function(code, "takePhoto");
        assertThat(shoot).as("le foto già scelte restano").contains("field.files").contains("new DataTransfer()");
        assertThat(shoot.indexOf("field.files = chosen.files")).as("poi il change di sempre: nome, X, tetto dei file")
                .isPositive().isLessThan(shoot.indexOf("dispatchEvent(new Event('change'"));

        assertThat(shoot.indexOf("estimateNow(field)")).as("e la stima parte da sola, dopo il change (Luca, 07/12)")
                .isGreaterThan(shoot.indexOf("dispatchEvent(new Event('change'"));
        String now = ScriptSource.function(code, "estimateNow");
        assertThat(now).as("per la strada di «Analizza foto»: la foto che si rimpicciolisce, la validazione, htmx")
                .contains("querySelector('.meal-analyse')").contains("requestSubmit(analyse)");
        assertThat(now.indexOf("field.files.length")).as("una scelta svuotata dal tetto dei file non parte").isPositive()
                .isLessThan(now.indexOf("requestSubmit(analyse)"));
        assertThat(now.indexOf("analyse.disabled")).as("né sopra una stima in corso: la seconda andava in coda, pagata")
                .isPositive().isLessThan(now.indexOf("requestSubmit(analyse)"));
        // lo scatto, e dal 10/12 anche Galleria e File dentro al foglio (Davide: «una volta selezionate le foto e premuto la
        // spunta [...] partire in automatico la stima come per la foto scattata»): la funzione e le sue due chiamate
        assertThat(code.split("estimateNow\\(", -1)).as("lo scatto e la scelta dentro al foglio fanno partire la stima")
                .hasSize(4);
        assertThat(ScriptSource.handler(code, "change", "data-cam-pick")).contains("estimateNow(field)");
        assertThat(shoot.indexOf("if (shooting ||")).as("uno scatto alla volta: un doppio tocco mandava due foto uguali")
                .isPositive().isLessThan(shoot.indexOf("shooting = true"));
        assertThat(shoot.indexOf("shooting = true")).isLessThan(shoot.indexOf("toBlob"));

        String close = ScriptSource.handler(code, "close", "contains('cam')");
        assertThat(close).as("chiuso da qualunque parte, la luce della fotocamera si spegne").contains("stopCamera(");
        assertThat(ScriptSource.function(code, "stopCamera")).contains("track.stop()");

        String click = ScriptSource.handler(code, "click", "label[data-scanner]");
        assertThat(click.indexOf("getUserMedia")).as("senza fotocamera il tocco resta all'etichetta").isPositive()
                .isLessThan(click.indexOf("event.preventDefault()"));
        assertThat(click).as("il click sul campo, da tastiera, passa").contains("event.target === field")
                .contains("field.disabled");
        assertThat(ScriptSource.function(code, "openCamera")).as("la fotocamera di dietro").contains("'environment'")
                .contains("withoutCamera(");
    }
}
