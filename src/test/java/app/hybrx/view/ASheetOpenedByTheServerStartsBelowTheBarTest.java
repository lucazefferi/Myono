package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un foglio che il server manda aperto arriva con la testa sotto la barra in alto, non dietro.</b>
 *
 * <p>Senza script un foglio aperto da un parametro ({@code ?pasto}, {@code ?pesa}, {@code ?correggi=id}…) è un
 * pannello nel flusso, e l'indirizzo porta alla sua ancora: il browser mette il bordo del foglio a y=0, e la
 * barra in alto, appiccicata e alta 69 punti, copriva l'occhiello, il titolo e la X - l'unico modo di
 * chiuderlo. Misurato col dito a 360 e 390 (verifica del browser del taglio 6, D1, 26/09): 16 casi su 16,
 * {@code elementFromPoint} al centro della X non restituiva la X. Le sezioni con un id ne erano già fuori
 * ({@code section[id]}, 90 punti); i fogli no.
 *
 * <p>Chiesto alla cascata, per ogni foglio con un id, senza script (dove l'ancora conta) e con.
 */
class ASheetOpenedByTheServerStartsBelowTheBarTest {

    @Test
    @DisplayName("ogni foglio con un id si ferma sotto la barra in alto quando l'indirizzo lo nomina")
    void theHeadIsNotUnderTheBar() throws IOException {
        Cascade css = Cascade.app();
        for (String sheet : List.of("dialog#pasto.checkin-dialog[id][open]", "dialog#pesa.checkin-dialog[id][open]",
                "dialog#obiettivi.checkin-dialog[id][open]", "dialog#scheda.checkin-dialog[id][open]",
                "dialog#fix-1.checkin-dialog[id][open]", "dialog#promemoria.checkin-dialog[id][open]")) {
            for (Cascade.Context where : List.of(Cascade.Context.PHONE_WITHOUT_SCRIPT, Cascade.Context.PHONE)) {
                Cascade.Winner margin = css.winner(Cascade.chain("html", "body", "main.app-shell", sheet),
                        "scroll-margin-top", where);
                assertThat(margin).as(sheet + ": nessuno scarto, la testa finisce sotto la barra").isNotNull();
                assertThat(Cascade.px(margin)).as(sheet).isGreaterThanOrEqualTo(80);
            }
        }
    }

    /**
     * E i fogli dello storico (taglio 8, D3), dove stanno davvero: quello di una gara e di un infortunio dentro
     * alla loro riga, nella carta dell'elenco; quello di un record dentro alla carta piegata della sua area; i
     * fogli d'aggiunta nel {@code <main>}, e quello delle gare sotto il comando della testata.
     */
    @Test
    @DisplayName("i fogli dello storico, aperti dall'indirizzo, si fermano sotto la barra in alto")
    void theHistorySheetsToo() throws IOException {
        Cascade css = Cascade.app();
        List<List<Cascade.El>> sheets = List.of(
                Cascade.chain("html", "body", "main.app-shell", "div#elenco.card.history-rows", "ul.record-list",
                        "li.record-tile.event-row.race-row", "dialog#race-1.checkin-dialog[id][open]"),
                Cascade.chain("html", "body", "main.app-shell", "div#elenco.card.history-rows", "ul.record-list",
                        "li.record-tile.injury-row", "dialog#inj-1.checkin-dialog[id][open]"),
                Cascade.chain("html", "body", "main.app-shell", "details#rec-card-gym.card.card-fold.record-card[open]",
                        "ul.record-list", "li.record-tile.pr-row", "dialog#rec-gym-0.checkin-dialog[id][open]"),
                Cascade.chain("html", "body", "main.app-shell", "div.history-commands",
                        "dialog#event-sheet.checkin-dialog[id][open]"),
                Cascade.chain("html", "body", "main.app-shell", "dialog#inj-add.checkin-dialog[id][open]"),
                Cascade.chain("html", "body", "main.app-shell", "dialog#rec-add.checkin-dialog[id][open]"));
        for (List<Cascade.El> sheet : sheets) {
            for (Cascade.Context where : List.of(Cascade.Context.PHONE_WITHOUT_SCRIPT, Cascade.Context.PHONE)) {
                Cascade.Winner margin = css.winner(sheet, "scroll-margin-top", where);
                assertThat(margin).as(sheet + ": nessuno scarto").isNotNull();
                assertThat(Cascade.px(margin)).as(sheet.toString()).isGreaterThanOrEqualTo(80);
            }
        }
    }
    /**
     * E quelli dell'account (taglio 9, 27/09): i fogli del profilo, «I dati letti» dentro al blocco di quello
     * che il telefono ha letto, «Elimina i dati importati» e «Elimina l'account», tutti aperti dall'indirizzo.
     */
    @Test
    @DisplayName("i fogli dell'account, aperti dall'indirizzo, si fermano sotto la barra in alto")
    void theAccountSheetsToo() throws IOException {
        Cascade css = Cascade.app();
        List<List<Cascade.El>> sheets = new java.util.ArrayList<>();
        for (String id : List.of("nome", "corpo", "eta", "fc", "circonferenze", "tipo", "attivita", "lingua",
                "foto", "password", "ricomincia", "elimina-dati", "elimina")) {
            sheets.add(Cascade.chain("html", "body", "main.app-shell", "dialog#" + id + ".checkin-dialog[id][open]"));
        }
        sheets.add(Cascade.chain("html", "body", "main.app-shell", "div#letto",
                "dialog#dati.checkin-dialog[id][open]"));
        for (List<Cascade.El> sheet : sheets) {
            for (Cascade.Context where : List.of(Cascade.Context.PHONE_WITHOUT_SCRIPT, Cascade.Context.PHONE)) {
                Cascade.Winner margin = css.winner(sheet, "scroll-margin-top", where);
                assertThat(margin).as(sheet + ": nessuno scarto").isNotNull();
                assertThat(Cascade.px(margin)).as(sheet.toString()).isGreaterThanOrEqualTo(80);
            }
        }
    }
}
