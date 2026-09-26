package app.hybrx.view;

import static app.hybrx.view.AgendaPages.LUNEDI;
import static app.hybrx.view.AgendaPages.OGGI;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;

/**
 * <b>La scheda di una seduta è il foglio del mock 03b, ma resta un pannello nella pagina.</b>
 *
 * <p>Il mock la apre come un foglio modale dal basso. Due richieste scritte non reggono sotto a un
 * velo: <i>«la icona della seduta che sto modificando si deve evidenziare nella settimana»</i> — sotto
 * il velo il cerchio acceso non si legge — e <i>«sposta l'icona o scegli in che giorno spostarla»</i>
 * — con un foglio modale aperto la settimana è inerte. E il cerchio che diventa un collegamento
 * portava tre rischi sul trascinamento, già costato tre giri. Quindi (decisioni del 26/09): il cerchio
 * resta l'etichetta di un radio, lo stesso gruppo, lo stesso trascinamento; il pannello sotto la
 * griglia si <b>ridisegna</b> come il foglio: la testata con il giorno e la X, i numeri come tessere,
 * la nota, i comandi.
 *
 * <p>Le richieste che il pannello tiene, con le loro parole:
 * <ul>
 *   <li><i>«Sposta, salta ed elimina sulla stessa riga»</i> (Luca, 14/09), e «Modifica» fuori e sotto,
 *       perché non è un'azione ma un modulo che si apre;</li>
 *   <li><i>«comandi salta, elimina e chiudi editor»</i>: chiudere è la X della testata, fuori dalla
 *       fila dei comandi che agiscono;</li>
 *   <li><i>«quando apro un'attività deve dirmi cosa è previsto nell'allenamento»</i>: la nota subito
 *       sotto i numeri;</li>
 *   <li><i>«messaggio che dice che puoi modificare solo una seduta alla volta»</i>: la frase resta, con
 *       un valore vero;</li>
 *   <li>S-168: una seduta fatta non si sposta — niente tendina e niente «Sposta».</li>
 * </ul>
 */
class TheSessionPanelIsTheSheetTest {

    private static final PlannedSessionView GIOVEDI = AgendaPages.alle(AgendaPages.seduta(
            LUNEDI.plusDays(3), SportType.RUNNING, new BigDecimal("8.0"), (short) 45,
            "Ripetute 6x1000", PlannedStatus.PLANNED), LocalTime.of(18, 30));
    private static final PlannedSessionView OGGI_FATTA = new PlannedSessionView(
            java.util.UUID.randomUUID(), SportType.RUNNING, OGGI, null, new BigDecimal("8.0"),
            (short) 45, null, null, null, PlannedStatus.DONE, new BigDecimal("7.2"), 52);
    private static final PlannedSessionView VENERDI_SALTATA = AgendaPages.seduta(
            LUNEDI.plusDays(4), SportType.STRENGTH, null, (short) 60, null, PlannedStatus.SKIPPED);
    private static final PlannedSessionView LUNEDI_PASSATA = AgendaPages.corsa(LUNEDI);

    private static String page() {
        return AgendaPages.planned(model -> model.put("agendaWeek", AgendaPages.settimana(
                GIOVEDI, OGGI_FATTA, VENERDI_SALTATA, LUNEDI_PASSATA)));
    }

    private static String panel(String page, PlannedSessionView session) {
        return AgendaPages.element(page, "id=\"seduta-" + session.id() + "\"");
    }

    @Test
    @DisplayName("il cerchio resta l'etichetta del radio, e il pannello è nella pagina, non un foglio modale")
    void theCircleStaysTheLabelOfItsPanel() {
        String page = page();

        assertThat(page)
                .as("il cerchio: lo stesso elemento di prima, che il trascinamento conosce")
                .containsPattern("<label class=\"agenda-disc[^\"]*\" for=\"manage-" + GIOVEDI.id() + "\"")
                .containsPattern("<input type=\"radio\" name=\"agenda-open\" class=\"agenda-manage-toggle\""
                        + "\\s+id=\"manage-" + GIOVEDI.id() + "\"");
        String panel = panel(page, GIOVEDI);
        assertThat(panel).as("il pannello di giovedì c'è").isNotEmpty().startsWith("<div");
        assertThat(page).as("nessun <dialog> per una seduta: il velo coprirebbe il cerchio acceso")
                .doesNotContainPattern("<dialog[^>]*id=\"seduta-");
        assertThat(page).as("i giorni passati non hanno cerchio né pannello")
                .doesNotContain("id=\"seduta-" + LUNEDI_PASSATA.id() + "\"");
    }

    @Test
    @DisplayName("la testata dice il giorno e l'ora, il titolo dice cos'è, e la X chiude")
    void theHeadNamesTheDayAndCloses() {
        String panel = panel(page(), GIOVEDI);

        assertThat(panel).contains("giovedì 08/10 · 18:30").containsPattern("<h3[^>]*>Corsa</h3>");
        int x = panel.indexOf("for=\"agenda-open-none\"");
        assertThat(x).as("la X è l'etichetta del radio «nessuno»: chiude anche senza script")
                .isPositive();
        assertThat(panel.substring(panel.lastIndexOf('<', x), x)).contains("orb-x");
        assertThat(x).as("e sta in testata, fuori dalla fila dei comandi che agiscono")
                .isLessThan(panel.indexOf("agenda-panel-controls"));
        assertThat(panel.indexOf("for=\"agenda-open-none\"", x + 1))
                .as("una sola: in mezzo ai comandi sarebbe quella che si preme credendo di chiudere")
                .isNegative();
        assertThat(AgendaPages.element(panel, "class=\"agenda-panel-controls\""))
                .doesNotContain("agenda-open-none");
    }

    @Test
    @DisplayName("i numeri come tessere, e subito sotto la nota: cosa è previsto")
    void theFiguresAndThenWhatItIs() {
        String panel = panel(page(), GIOVEDI);

        int tiles = panel.indexOf("class=\"tiles agenda-sheet-facts\"");
        assertThat(tiles).as("le tessere dei numeri").isPositive();
        String facts = AgendaPages.whole(panel, panel.lastIndexOf('<', tiles));
        assertThat(facts).containsPattern("<b>8</b>\\s*<em>km</em>")
                .containsPattern("<b>45</b>\\s*<em>min</em>");
        int note = panel.indexOf("Ripetute 6x1000");
        assertThat(note).as("la nota viene dopo i numeri").isGreaterThan(tiles);
        assertThat(note).as("e prima dei comandi").isLessThan(panel.indexOf("agenda-panel-controls"));
        assertThat(panel.substring(panel.lastIndexOf('<', note), note)).contains("agenda-sheet-plan");
    }

    @Test
    @DisplayName("sposta, salta ed elimina sulla stessa riga; «Modifica» sotto; la tendina sopra, legata per id")
    void theThreeCommandsShareOneRowAndChangeItSitsBelow() {
        String panel = panel(page(), GIOVEDI);

        String row = AgendaPages.element(panel, "class=\"agenda-panel-controls\"");
        assertThat(row).contains("class=\"agenda-move\"").contains(">Sposta<")
                .contains("id=\"move-" + GIOVEDI.id() + "\"")
                .contains("/skip").contains(">Salta<")
                .contains("/delete").contains(">Elimina<");
        assertThat(row.indexOf("class=\"planned-edit\""))
                .as("«Modifica» viene dopo i tre comandi")
                .isGreaterThan(row.indexOf("/delete"));
        int select = panel.indexOf("<select id=\"to-" + GIOVEDI.id() + "\"");
        assertThat(select).as("la tendina dei giorni").isPositive();
        assertThat(panel.substring(select, panel.indexOf('>', select)))
                .contains("form=\"move-" + GIOVEDI.id() + "\"");
        assertThat(select).as("sopra alla fila, fuori dal modulo dello sposta")
                .isLessThan(panel.indexOf("agenda-panel-controls"));
        assertThat(panel).contains("Sposta l’icona o scegli in che giorno spostarla");
        assertThat(panel).as("una seduta alla volta, detto con un valore vero")
                .contains("Una seduta alla volta.");
    }

    @Test
    @DisplayName("una seduta fatta non si sposta, e dice cosa è stato registrato")
    void aDoneSessionSaysWhatHappenedAndDoesNotMove() {
        String panel = panel(page(), OGGI_FATTA);

        assertThat(panel).as("S-168: niente tendina e niente «Sposta»")
                .doesNotContain("<select id=\"to-")
                .as("il nome dentro all'attributo, con i confini: un'assenza sull'attributo intero"
                        + " passa per sempre il giorno in cui il modulo prende una seconda classe")
                .doesNotContainPattern("class=\"[^\"]*\\bagenda-move\\b").doesNotContain(">Sposta<");
        assertThat(panel).contains("Fatta").contains("7,2 km").contains("52 min").contains("90%");
    }

    @Test
    @DisplayName("una seduta saltata offre «Rimettila» al posto di «Salta»")
    void aSkippedSessionOffersToPutItBack() {
        String row = AgendaPages.element(panel(page(), VENERDI_SALTATA), "class=\"agenda-panel-controls\"");

        assertThat(row).contains(">Rimettila<").doesNotContain(">Salta<").contains(">Elimina<");
    }
}
