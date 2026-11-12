package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;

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
        assertThat(TemplatePages.element(sheet, "class=\"event-drop\"")).contains(">Elimina la gara<").doesNotContain("Togli")
                // e dal mock A dello stesso giorno una riga rossa, con «Non si può annullare»
                .contains("event-drop-row").contains(">Non si può annullare<");
        // «Altri dettagli» e «Com'e' andata?» sono tessere a forma di riga: il segno, il nome e la riga piccola (25/10, mock A).
        assertThat(TemplatePages.element(sheet, "data-event-more")).contains("class=\"record-ico\"")
                .contains(">Altri dettagli<").contains(">Disciplina, ora, durata, nota<");
        assertThat(page).as("niente piu' piega della correzione dentro alla riga")
                .doesNotContainPattern("class=\"[^\"]*(?<![-\\w])event-edit(?![-\\w])");
    }

    /**
     * <b>Una data passata nel foglio non ha i suoi campi</b> (04/11, Luca: <i>«Si deve poter modificare solo cose di oggi
     * e future non cose passate (tranne i risultati delle gare e degli allenamenti e test)»</i>): una gara corsa ha solo
     * «Com'è andata?» e la frase che lo dice; un evento passato, che un risultato non lo chiede, la frase e «Elimina» -
     * e nessun salva, perché non c'è niente da salvare. Il confine resta il server ({@code APastDateIsNotChangedTest}).
     */
    @Test
    @DisplayName("il foglio di una data passata: niente giorno né nome; il risultato su una gara, solo la frase su un evento")
    void aPastDateShowsOnlyItsResult() {
        AthleteEventView run = new AthleteEventView(UUID.randomUUID(), java.time.LocalDate.of(2026, 10, 20),
                EventKind.RACE, "Mezza di Verona", null, SportType.RUNNING, -15, null, null, null, false);
        String sheet = TemplatePages.element(TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(run),
                "eventEditing", run.id())), "id=\"event-edit-" + run.id() + "\"");
        assertThat(sheet).doesNotContainPattern("name=\"(eventOn|title|kind|sport)\"")
                .contains("si scrive solo com").contains("data-event-more").contains("name=\"withResult\"")
                .contains("data-sheet-save");

        AthleteEventView wedding = new AthleteEventView(UUID.randomUUID(), java.time.LocalDate.of(2026, 10, 20),
                EventKind.OTHER, "Matrimonio", null, null, -15, null, null, null, false);
        String itsSheet = TemplatePages.element(TheProgrammePageRendersTest.renderWith(Map.of("races", List.of(wedding),
                "eventEditing", wedding.id())), "id=\"event-edit-" + wedding.id() + "\"");
        assertThat(itsSheet).doesNotContainPattern("name=\"(eventOn|title|kind|sport)\"")
                .contains("una data passata non si corregge").doesNotContain("data-sheet-save")
                .contains("action=\"/events/" + wedding.id() + "/delete\"");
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

    /**
     * Il comando che cancella non ha la faccia dei bottoni: chiesto alla cascata. Nel foglio e' una riga con il nome rosso
     * (25/10, mock A); nella piega della correzione dello storico resta la scritta rossa.
     */
    @Test
    @DisplayName("«Elimina la gara»: nel foglio una riga col nome rosso, nello storico una scritta rossa, mai la faccia dei bottoni")
    void theDropIsRedText() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> row = Cascade.chain("html", "body", "main.app-shell", "section#gare.card", "ul.record-list",
                "li.record-tile.event-row", "dialog.checkin-dialog.event-edit-sheet", "div.checkin-form",
                "div.record-sheet-body", "form.event-drop", "button.event-drop-button.event-drop-row");
        assertThat(css.winner(row, "background", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(row, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(row, "min-height", Cascade.Context.PHONE).value()).isEqualTo("66px");
        List<Cascade.El> name = new java.util.ArrayList<>(row);
        name.addAll(Cascade.chain("span.record-head", "span.record-what"));
        assertThat(css.winner(name, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--danger-ink)");

        List<Cascade.El> text = Cascade.chain("html", "body", "main.app-shell", "section.card", "ul.record-list",
                "li.record-tile.event-row", "details.event-edit.card-fold", "form.event-drop", "button.event-drop-button");
        assertThat(css.winner(text, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--danger)");
        assertThat(css.winner(text, "background", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(text, "text-transform", Cascade.Context.PHONE).value()).isEqualTo("none");
    }
}
