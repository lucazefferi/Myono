package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;

/**
 * Correggere una data su «Gare, eventi e obiettivi» si fa nel foglio dal basso (24/10, Luca sul modulo aperto dentro
 * alla riga: <i>«Fammi mock anche per questo»</i>, e dai mock la B): lo stesso foglio di «Fissa una gara o un evento»,
 * con i valori della data, e dentro anche «Togli». Una correzione respinta torna in quel foglio con la frase: prima la
 * frase andava nel foglio d'aggiunta, che non parlava di quella gara.
 */
class TheCorrectionIsASheetTest {

    private static final AthleteEventView MILANO = new AthleteEventView(UUID.randomUUID(),
            java.time.LocalDate.of(2026, 11, 15), EventKind.RACE, "10k Milano", "partenza in piazza",
            SportType.RUNNING, 22, null, null, null, false);

    @Test
    @DisplayName("«Modifica» apre il foglio della data, con le tessere, i valori e «Togli»; il foglio d'aggiunta resta chiuso")
    void theCorrectionOpensASheet() {
        String page = TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(MILANO),
                "eventEditing", MILANO.id()));
        String sheet = TemplatePages.element(page, "id=\"event-edit-" + MILANO.id() + "\"");

        assertThat(sheet).as("il foglio, aperto dal server").startsWith("<dialog").contains(" open=\"open\"")
                .contains("class=\"programme-kinds event-kinds\"")
                .containsPattern("value=\"RACE\"[^>]*checked=\"checked\"")
                .contains("value=\"2026-11-15\"").contains("value=\"10k Milano\"").contains("partenza in piazza")
                .contains("action=\"/events/" + MILANO.id() + "\"")
                .contains("action=\"/events/" + MILANO.id() + "/delete\"")
                .contains("form=\"event-edit-form-" + MILANO.id() + "\"");
        assertThat(TemplatePages.element(page, "id=\"event-sheet\"")).doesNotContain(" open=\"open\"");
        // «Elimina la gara», rosso, e non «Togli» (25/10, Luca: «"Togli" non mi piace»; dai tre proposti, quello del mock B).
        assertThat(TemplatePages.element(sheet, "class=\"event-drop\"")).contains(">Elimina la gara<").doesNotContain("Togli");
        assertThat(page).as("niente piu' piega della correzione dentro alla riga")
                .doesNotContainPattern("class=\"[^\"]*(?<![-\\w])event-edit(?![-\\w])");
    }

    @Test
    @DisplayName("una correzione respinta da «Gare, eventi e obiettivi» torna nel foglio della data, con la frase")
    void aRefusalComesBackToItsSheet() {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        AthleteEvent verona = storico.race("Mezza di Verona", -20);

        BodyPages.Answer sent = storico.post("/events/" + verona.getId(),
                "eventOn", HistoryPages.TODAY.plusDays(20).toString(), "kind", "RACE", "title", "   ", "from", "programma");

        assertThat(sent.redirect()).isEqualTo("/programma#gare");
        assertThat(sent.flash()).containsEntry("raceError", "event.error.incomplete")
                .containsEntry("eventEditing", verona.getId()).doesNotContainKey("eventError");
        assertThat(verona.getTitle()).isEqualTo("Mezza di Verona");

        AthleteEventView race = new AthleteEventView(verona.getId(), HistoryPages.TODAY.plusDays(20), EventKind.RACE,
                "Mezza di Verona", null, null, 20, null, null, null, false);
        String page = TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(race),
                "eventEditing", race.id(), "raceError", "event.error.incomplete"));
        assertThat(TemplatePages.element(page, "id=\"event-edit-" + race.id() + "\""))
                .contains(" open=\"open\"").contains("Servono il giorno e il nome");
        assertThat(TemplatePages.element(page, "id=\"event-sheet\"")).doesNotContain(" open=\"open\"")
                .doesNotContain("Servono il giorno e il nome");
    }

    /** Il comando che cancella e' una scritta rossa, non la pastiglia grigia in maiuscolo: chiesto alla cascata. */
    @Test
    @DisplayName("«Elimina la gara» e' una scritta rossa, senza la faccia dei bottoni")
    void theDropIsRedText() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> drop = Cascade.chain("html", "body", "main.app-shell", "section#gare.card", "ul.record-list",
                "li.record-tile.event-row", "dialog.checkin-dialog.event-edit-sheet", "div.checkin-form",
                "div.record-sheet-body", "form.event-drop", "button.event-drop-button");
        assertThat(css.winner(drop, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--danger)");
        assertThat(css.winner(drop, "background", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(drop, "text-transform", Cascade.Context.PHONE).value()).isEqualTo("none");
    }
}
