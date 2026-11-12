package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il comando «condividi» è colorato, in tutte e due le schermate e anche sotto al dito.
 *
 * <p><b>Scritto perché non lo era:</b> <i>"l'icona condividi deve essere sempre colorata"</i>. Nello
 * storico usciva nell'inchiostro della pagina e sulla carta dell'ultima seduta nell'accento — lo
 * stesso comando di due colori a due schermate di distanza. Misurato con un browser prima di
 * toccare niente: {@code rgb(242,243,247)} sulla prima, {@code rgb(255,0,159)} sulla seconda.
 *
 * <p>La causa è la trappola della specificità già scritta in {@code CLAUDE.md}, vista dai bottoni:
 * {@code button.history-share} pesa 0-1-1 e {@code button.orb-x} pesa 0-1-1, e a parità vince chi
 * viene dopo — l'orb-x sta seimila righe più in giù. La regola giusta e quella sbagliata erano
 * decise dalla riga in cui erano scritte, non da quello che dicevano.
 *
 * <p><b>Quindi questo non cerca una regola nel testo: calcola la cascata.</b> Un test che cercasse
 * {@code "color: var(--accent)"} accanto a {@code .history-share} sarebbe stato verde per tutto il
 * tempo in cui il difetto è esistito — la regola c'era, semplicemente perdeva. Qui si raccolgono
 * <i>tutte</i> le regole del foglio che assegnano {@code color} e che si applicano davvero a quel
 * bottone, si ordinano per specificità e poi per posizione, e si guarda chi vince. Che è quello che
 * fa il browser.
 *
 * <p>Dal 26/09 la cascata la calcola {@link Cascade}, con la catena vera degli antenati del bottone,
 * e guarda anche il segno dentro: prima un selettore con un antenato faceva fallire la prova, e il
 * segno si poteva ricolorare con una regola che non nominava il bottone (verifica delle prove del
 * taglio 5: {@code .history-tile svg.ico} nell'accento pieno restava verde).
 *
 * <p>Il riposo e il passaggio del dito sono due domande diverse e si chiedono tutte e due:
 * {@code .orb-x:hover} pesa 0-2-0, più di quanto pesasse ciascuna delle due regole giuste, e su un
 * telefono lo stato {@code :hover} resta appiccicato dopo il tocco.
 *
 * <p><b>Colorata e leggibile: {@code --accent-text}, non {@code --accent}</b> (taglio 5, D3, 26/09).
 * Nel tema chiaro l'icona non si vedeva con cinque tavolozze su sette: misurato sulla riga dello
 * storico, volt {@code rgb(215,255,46)} e tiffany {@code rgb(46,230,223)} su {@code rgb(246,246,248)}.
 * {@code --accent} è il colore del riempimento; un segno su fondo chiaro è {@code --accent-text}, che
 * nel chiaro si scurisce e nel buio è lo stesso colore. La regola è una per i due bottoni, quindi
 * cambia anche la carta dell'ultima seduta sulla home, e solo nel chiaro: <i>«l'icona condividi deve
 * essere sempre colorata»</i> vale per tutte e due.
 */
class ShareIsAlwaysColouredTest {

    /** I due bottoni, con le classi e gli antenati che portano nel markup. */
    private static final List<List<Cascade.El>> BOTTONI = List.of(
            Cascade.chain("html", "body", "main.app-shell", "div#workout-history", "ul.record-list",
                    "li.record-tile.history-tile", "div.history-tools", "button.rbtn.orb-x.history-share"),
            Cascade.chain("html", "body", "main.app-shell", "section#last-session.card.last-session", "div.last-session-block",
                    "div.record-tile.last-session-row", "div.last-session-tools", "button.rbtn.orb-x.session-share"));

    @Test
    @DisplayName("il comando condividi vince con l'accento da leggere, da fermo e sotto al dito")
    void theShareCommandKeepsTheAccent() throws IOException {
        Cascade css = Cascade.app();
        for (List<Cascade.El> bottone : BOTTONI) {
            String nome = bottone.get(bottone.size() - 1).classes().toString();
            for (boolean sottoIlDito : new boolean[] {false, true}) {
                Cascade.Context dove = new Cascade.Context(360, true, sottoIlDito);
                Cascade.Winner vincitrice = css.winner(bottone, "color", dove);
                assertThat(vincitrice).as("%s%s: nessuna regola gli dà un colore", nome,
                        sottoIlDito ? " (hover)" : "").isNotNull();
                assertThat(vincitrice.value()).as("%s%s: vince «%s», che non è l'accento da leggere", nome,
                        sottoIlDito ? " (hover)" : "", vincitrice.selector()).isEqualTo("var(--accent-text)");

                // Il segno dentro: eredita dal bottone, o si colora con lo stesso gettone.
                List<Cascade.El> segno = new ArrayList<>(bottone);
                segno.add(Cascade.El.of("svg.ico"));
                Cascade.Winner delSegno = css.winner(segno, "color", dove);
                assertThat(delSegno == null || List.of("var(--accent-text)", "currentColor", "inherit")
                        .contains(delSegno.value()))
                        .as("%s%s: il segno lo colora «%s»", nome, sottoIlDito ? " (hover)" : "",
                                delSegno == null ? null : delSegno.selector() + " { color: " + delSegno.value() + " }")
                        .isTrue();
            }
        }
    }
}
