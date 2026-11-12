package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.model.AthleteEvent;
import app.myono.model.AthleteResult;
import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * Il foglio di una gara già fatta ha un salva solo (26/10). Luca, sul foglio con due bottoni verdi uno sotto l'altro -
 * «Salva com'è andata» dentro alla piega e «Salva le modifiche» in fondo - e dai mock la A: «Fai a». Il tempo scritto
 * con il salva in fondo non si salvava, senza una parola. Ora i campi del risultato stanno nel modulo della data, e il
 * salva in fondo manda tutto: dal controller vero, con la gara e il risultato di prima.
 *
 * <p>Dal 04/11 una data passata non si corregge (Luca: <i>«Si deve poter modificare solo cose di oggi e future non cose
 * passate (tranne i risultati delle gare e degli allenamenti e test)»</i>): il foglio di una gara dei giorni scorsi ha solo
 * com'è andata, e «tutto insieme» vale per una gara di oggi già finita.
 */
class ARaceThatIsOverHasOneSaveTest {

    private static String[] edit(AthleteEvent race, String title, boolean withResult, String hours) {
        List<String> form = new java.util.ArrayList<>(List.of("eventOn", race.getEventOn().toString(), "kind", "RACE", "sport", "RUNNING",
                "title", title, "note", "partenza alle 9", "from", "programma",
                "hours", hours, "minutes", "48", "seconds", "00", "distanceKm", "21,1", "heartRate", "150",
                "elevation", "", "resultNote", " caldo "));
        if (withResult) {
            form.addAll(List.of("withResult", "1"));
        }
        return form.toArray(String[]::new);
    }

    @Test
    @DisplayName("il foglio: i campi del risultato dentro al modulo della data, un bottone solo, «Salva»")
    void theSheetHasOneSave() {
        AthleteEventView verona = new AthleteEventView(UUID.randomUUID(), HistoryPages.TODAY.minusDays(2),
                EventKind.RACE, "Mezza di Verona", "partenza alle 9", SportType.RUNNING, -2, null, null, null, false);
        String page = TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(verona),
                "eventEditing", verona.id()));
        String sheet = TemplatePages.element(page, "id=\"event-edit-" + verona.id() + "\"");
        String form = TemplatePages.element(sheet, "id=\"event-edit-form-" + verona.id() + "\"");

        assertThat(sheet.split("type=\"submit\"", -1).length - 1)
                .as("il salva in fondo e «Elimina la gara», nessun altro").isEqualTo(2);
        assertThat(sheet).doesNotContain("Salva com&#39;è andata").doesNotContain("/result\"");
        assertThat(TemplatePages.element(sheet, "data-sheet-save")).contains(">Salva<");
        assertThat(form).contains("name=\"hours\"").contains("name=\"distanceKm\"").contains("name=\"resultNote\"")
                .contains("name=\"withResult\" value=\"1\" data-result-asked");
        assertThat(form).as("una gara di due giorni fa: niente giorno, nome o nota della data (04/11)")
                .doesNotContainPattern("name=\"(eventOn|title|note)\"");
        assertThat(TemplatePages.element(form, "class=\"card-fold result-entry event-fold\""))
                .as("aperta per chi non ha lo script, come «Altri dettagli»: la chiude app.js").contains("data-event-more")
                .contains("open=\"open\"").contains(">Com&#39;è andata?<");
    }

    @Test
    @DisplayName("una gara di oggi: con la piega aperta, il salva in fondo scrive la data e com'è andata")
    void oneSaveWritesBoth() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 0);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(), edit(verona, "Mezza di Verona 2026", true, "1"));

        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona 2026");
        verify(before).record(6480, new BigDecimal("21100.0"), (short) 150, null, "caldo");
        assertThat(sent.redirect()).isEqualTo("/programma#gare");
    }

    @Test
    @DisplayName("senza aprire «Com'è andata?» si salva la data, e il risultato non si tocca")
    void aClosedFoldLeavesTheResult() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 0);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));

        storico.post("/events/" + verona.getId(), edit(verona, "Mezza di Verona 2026", false, "1"));

        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona 2026");
        verify(before, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("un tempo che non si legge: niente scritto, nemmeno la data, e il foglio torna con la piega e i valori")
    void anUnreadableResultWritesNothing() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 2);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(), edit(verona, "Mezza di Verona 2026", true, "5.0"));

        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona");
        verify(before, never()).record(any(), any(), any(), any(), any());
        verify(storico.resultRows, never()).save(any());
        assertThat(sent.redirect()).isEqualTo("/programma#gare");
        assertThat(sent.flash()).containsKey("resultTyped").containsEntry("eventEditing", verona.getId());
    }

    @Test
    @DisplayName("app.js spegne il segno del risultato con la piega chiusa, e lo riaccende quando si apre")
    void theMarkFollowsTheFold() throws java.io.IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int at = js.indexOf("modulo.querySelectorAll('[data-result-asked]')");
        assertThat(at).isNotNegative();
        assertThat(js.substring(at, at + 200)).contains("if (piega && !piega.open) segno.disabled = true;");
        int toggle = js.indexOf("document.addEventListener('toggle', function (event) {", at);
        assertThat(toggle).isNotNegative();
        assertThat(js.substring(toggle, js.indexOf("}, true);", toggle)))
                .contains("[data-result-asked]").contains("segno.disabled = false;");
    }

    /**
     * Lo storico come «Gare, eventi e obiettivi» (26/10, Luca: «Fallo»): il foglio di una gara corsa aveva due moduli, il
     * risultato con il salva in fondo e la correzione nella piega con «Salva» suo. Ora un modulo solo verso la correzione,
     * con il risultato aperto (lo storico chiede quello) e la data nella piega; «Elimina la gara» resta un modulo suo,
     * fratello e non dentro.
     */
    @Test
    @DisplayName("lo storico: un modulo solo e un «Salva» nel foglio di una gara, «Elimina» fuori dal modulo")
    void theStoricoSheetHasOneSave() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 2);
        String page = storico.render(storico.get("/storico/gare", Map.of()));
        String sheet = TemplatePages.element(page, "id=\"race-" + verona.getId() + "\"");
        String form = TemplatePages.element(sheet, "id=\"race-" + verona.getId() + "-res\"");

        assertThat(form).contains("action=\"/events/" + verona.getId() + "\"").contains("name=\"withResult\" value=\"1\"")
                .contains("name=\"hours\"").contains("name=\"resultNote\"").contains("name=\"from\" value=\"storico\"")
                .as("una gara corsa non si corregge (04/11): niente giorno, niente nome")
                .doesNotContain("name=\"eventOn\"").doesNotContain("name=\"title\"")
                .as("niente modulo dentro al modulo").doesNotContain("/delete");
        assertThat(form.split("<form", -1).length - 1).isEqualTo(1);
        assertThat(sheet.split("<form", -1).length - 1).as("il modulo e «Elimina la gara»").isEqualTo(2);
        assertThat(sheet.split("type=\"submit\"", -1).length - 1).as("«Salva» ed «Elimina la gara»").isEqualTo(2);
        assertThat(TemplatePages.element(sheet, "data-sheet-save")).contains(">Salva<")
                .contains("form=\"race-" + verona.getId() + "-res\"");
    }

    @Test
    @DisplayName("lo storico: il salva scrive com'è andata e la gara resta com'era; un tempo illeggibile torna al foglio")
    void theStoricoSaveWritesBoth() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", 2);
        AthleteResult before = storico.resultOf(verona, 6420, new BigDecimal("21100.0"));
        List<String> form = new java.util.ArrayList<>(List.of(edit(verona, "Mezza di Verona 2026", true, "1")));
        form.addAll(List.of("p", "0"));
        form.set(form.indexOf("programma"), "storico");

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(), form.toArray(String[]::new));
        assertThat(verona.getTitle()).as("passata: il nome non cambia, anche se il modulo lo mandasse")
                .isEqualTo("Mezza di Verona");
        verify(before).record(6480, new BigDecimal("21100.0"), (short) 150, null, "caldo");
        assertThat(sent.redirect()).startsWith("/storico/gare");

        AthleteEvent ferrara = storico.race("Mezza di Ferrara", 3);
        List<String> bad = new java.util.ArrayList<>(List.of(edit(ferrara, "Mezza di Ferrara", true, "5.0")));
        bad.set(bad.indexOf("programma"), "storico");
        BodyPages.Answer refused = storico.post("/events/" + ferrara.getId(), bad.toArray(String[]::new));
        assertThat(refused.redirect()).as("riapre il foglio di quella gara").startsWith("/storico/gare?risultato=" + ferrara.getId());
        assertThat(refused.flash()).containsKey("resultTyped");
    }
}
