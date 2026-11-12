package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;
import app.myono.view.Cascade.Winner;

/**
 * <b>Lo storico prende il dito</b> (taglio 5, 26/09): il bersaglio è la tessera intera, ogni comando
 * piccolo prende 44 punti, e ogni punto della riga risponde. Misurato il 26/09 prima del taglio:
 * collegamento alto 41 su una riga di 67 (i dodici punti sopra e sotto erano della tessera e non
 * aprivano niente), condividi e la X 34×30, il «+» in fondo a tutta riga, «Più vecchi» 56×20.
 *
 * <p><b>E dopo il taglio, la zona morta</b> (verifica nel browser, D1): la colonna dei comandi era
 * larga 88 su ogni riga, e sulle righe con un comando solo il quadrato fra la cifra e condividi non
 * rispondeva al dito; i bottoni alti 44 su una riga di 67 lasciavano morte le fasce sopra e sotto; senza
 * script la colonna era vuota e morta, e il nome si tagliava per lei. Col dito vero (CDP) sul punto:
 * niente, a 360 e 390, con e senza script.
 *
 * <p>Sono fatti del foglio di stile, e qui <b>si calcola chi vince</b> ({@link Cascade}) per gli
 * elementi veri della riga - la tessera, il collegamento, la colonna, condividi, la X, il «+» - con e
 * senza script: una regola scritta dopo con un altro selettore che rimette la X a 34, il «+» a 37 o il
 * margine sulla tessera va rossa (la verifica delle prove: tre prove su cinque cercavano solo che
 * esistesse una regola col valore giusto). Che a schermo sia così lo misura il controllo col dito
 * (skill {@code controllo-ui}).
 */
class TheHistoryTakesAFingerTest {

    // Dal 24/10 la carta sta dentro alla regione che la X ridisegna, sotto alle pastiglie: la catena e' quella vera.
    private static final List<El> LIST = Cascade.chain("html", "body", "main.app-shell",
            "div#workout-history", "div.card", "ul.record-list");

    /** I quattro tipi di riga, per quello che il server disegna nella colonna dei comandi. */
    private enum Row {
        SHARE_AND_X("", true, true),
        SHARE_ONLY(" history-no-x", true, false),
        X_ONLY(" history-no-share", false, true),
        NOTHING(" history-no-share history-no-x", false, false);

        final String classes;
        final boolean share;
        final boolean x;

        Row(String classes, boolean share, boolean x) {
            this.classes = classes;
            this.share = share;
            this.x = x;
        }

        List<El> tile() {
            List<El> chain = new ArrayList<>(LIST);
            chain.add(El.of("li.record-tile.history-tile" + classes.replace(' ', '.').replace("..", ".")));
            return chain;
        }

        List<El> link() {
            return with(tile(), El.of("a.record-open").at(true, false));
        }

        List<El> tools() {
            return with(tile(), El.of("div.history-tools").at(false, true));
        }

        List<El> shareButton() {
            return with(tools(), El.of("button.rbtn.orb-x.history-share").at(true, !x));
        }

        List<El> form() {
            return with(tools(), El.of("form.history-delete").at(!share, true));
        }

        List<El> xButton() {
            return with(form(), El.of("button.rbtn.delete-x.orb-x"));
        }
    }

    private static List<El> with(List<El> chain, El last) {
        List<El> out = new ArrayList<>(chain);
        out.add(last);
        return out;
    }

    private static String value(Cascade css, List<El> el, String property, Context context) {
        Winner winner = css.winner(el, property, context);
        return winner == null ? null : winner.value();
    }

    private static int px(Cascade css, List<El> el, String property, Context context) {
        Winner winner = css.winner(el, property, context);
        Integer px = Cascade.px(winner);
        assertThat(px).as("%s di %s: «%s» non e' un numero di punti", property, el.get(el.size() - 1),
                winner == null ? null : winner.value() + " da " + winner.selector()).isNotNull();
        return px;
    }

    private static boolean drawn(Cascade css, List<El> el, Context context) {
        return !"none".equals(value(css, el, "display", context));
    }

    @Test
    @DisplayName("la guardia calcola la cascata come il browser")
    void theGuardComputesTheCascade() {
        Cascade.selfCheck();
    }

    @Test
    @DisplayName("il margine sta sul collegamento e non sulla tessera, anche con una regola scritta dopo")
    void theMarginIsOnTheLink() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (Row row : Row.values()) {
                for (String side : List.of("top", "right", "bottom", "left")) {
                    assertThat(px(css, row.tile(), "padding-" + side, context))
                            .as("%s, %s: la tessera non ha margine, o i punti del bordo non aprono niente", row, side)
                            .isZero();
                }
                for (String side : List.of("top", "bottom", "left", "right")) {
                    assertThat(px(css, row.link(), "padding-" + side, context))
                            .as("%s: il margine %s lo ha il collegamento", row, side).isGreaterThanOrEqualTo(8);
                }
                assertThat(value(css, row.link(), "align-self", context))
                        .as("%s: il collegamento e' alto quanto la riga", row).isEqualTo("stretch");
            }
        }
    }

    /**
     * Condividi e la X prendono 44 punti di larghezza e tutta l'altezza della riga: un bottone alto 44
     * su una riga di 67 lasciava undici punti morti sopra e sotto (D1).
     */
    @Test
    @DisplayName("condividi e la X prendono 44 punti e tutta l'altezza, e nessuna regola dopo li rimpicciolisce")
    void theCommandsTake44AndTheWholeHeight() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (Row row : Row.values()) {
                List<List<El>> buttons = new ArrayList<>();
                if (row.share && context.script()) {
                    buttons.add(row.shareButton());
                }
                if (row.x) {
                    buttons.add(row.xButton());
                    assertThat(value(css, row.form(), "align-items", context))
                            .as("%s: il modulo della X stende il bottone", row).isEqualTo("stretch");
                }
                if (!buttons.isEmpty()) {
                    assertThat(value(css, row.tools(), "align-items", context))
                            .as("%s: la colonna stende i comandi per tutta l'altezza", row).isEqualTo("stretch");
                    assertThat(value(css, row.tools(), "align-self", context)).isEqualTo("stretch");
                }
                for (List<El> button : buttons) {
                    String name = row + " " + button.get(button.size() - 1).classes();
                    assertThat(Math.max(px(css, button, "min-width", context), basis(css, button, context)))
                            .as("%s: largo 44", name).isGreaterThanOrEqualTo(44);
                    assertThat(px(css, button, "min-height", context)).as("%s: alto almeno 44", name)
                            .isGreaterThanOrEqualTo(44);
                    assertThat(value(css, button, "height", context))
                            .as("%s: alto quanto la riga, non una misura", name).isEqualTo("auto");
                    for (String most : List.of("max-width", "max-height")) {
                        Integer cap = Cascade.px(css.winner(button, most, context));
                        assertThat(cap == null || cap >= 44).as("%s: %s %s", name, most, cap).isTrue();
                    }
                }
            }
        }
    }

    /**
     * <b>Ogni punto della riga risponde, e la cifra cade nello stesso punto su ogni riga</b> (D1, e la
     * regola della casa: <i>«i bordi destri devono stampare lo stesso numero su ogni riga»</i>). La
     * colonna è piena di quello che c'è - due comandi, o condividi che prende anche il posto della X, o
     * la X sola - e dove un comando manca il posto lo prende il collegamento, con il suo margine: la
     * distanza della cifra dal bordo della tessera è la stessa per i quattro tipi di riga, con lo script
     * e senza. Senza script condividi non si disegna, e la colonna è quella della X o niente.
     */
    @Test
    @DisplayName("la colonna e' piena di quello che c'e', e la cifra sta nello stesso punto su ogni riga")
    void theColumnIsFullAndTheFigureStaysPut() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            Integer reach = null;
            for (Row row : Row.values()) {
                int column = 0;
                int margins = 0;
                if (drawn(css, row.tools(), context)) {
                    column = basis(css, row.tools(), context);
                    margins = px(css, row.tools(), "margin-left", context) + px(css, row.tools(), "margin-right", context);
                    int filled = 0;
                    if (row.share && drawn(css, row.shareButton(), context)) {
                        filled += basis(css, row.shareButton(), context);
                    }
                    if (row.x) {
                        filled += basis(css, row.xButton(), context);
                    }
                    assertThat(filled).as("%s%s: la colonna (%d) e' piena dei comandi, nessun posto morto", row,
                            context.script() ? "" : " senza script", column).isEqualTo(column);
                }
                int figure = column + margins + px(css, row.link(), "padding-right", context);
                if (reach == null) {
                    reach = figure;
                }
                assertThat(figure).as("%s%s: la cifra a %d punti dal bordo, come sulle altre righe", row,
                        context.script() ? "" : " senza script", figure).isEqualTo(reach);
            }
        }
    }

    /** La misura lungo la riga: la base se c'è, altrimenti la larghezza. */
    private static int basis(Cascade css, List<El> el, Context context) {
        Winner basis = css.winner(el, "flex-basis", context);
        if (basis != null && !"auto".equals(basis.value())) {
            return px(css, el, "flex-basis", context);
        }
        return px(css, el, "width", context);
    }

    /**
     * La cartolina è uno script: senza, «condividi» è un bottone che non fa niente, e non si disegna.
     */
    @Test
    @DisplayName("senza script condividi non si disegna, con lo script si'")
    void shareIsNotDrawnWithoutAScript() throws IOException {
        Cascade css = Cascade.app();
        for (Row row : List.of(Row.SHARE_AND_X, Row.SHARE_ONLY)) {
            assertThat(drawn(css, row.shareButton(), Context.PHONE_WITHOUT_SCRIPT)).as("%s", row).isFalse();
            assertThat(drawn(css, row.shareButton(), Context.PHONE)).as("%s", row).isTrue();
        }
    }

    /**
     * <b>Una seduta aperta dice «In corso» al posto della cifra, e non si prende il nome</b> (Luca, 24/10, «Sì,
     * adesso»): «ANCORA APERTO» non aveva un tetto, e a 360 il nome era «B…» e la data «23/1».
     */
    @Test
    @DisplayName("lo stato di una seduta aperta ha un tetto, e «In corso» ci sta intero")
    void anOpenWorkoutKeepsToTheFigureColumn() throws IOException {
        Cascade css = Cascade.app();
        List<El> state = new ArrayList<>(Row.X_ONLY.tile());
        state.add(El.of("a.record-open"));
        state.add(El.of("span.record-state.history-open"));
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(px(css, state, "max-width", context)).as("«IN CORSO» chiede 68 punti: il tetto e' 70").isEqualTo(70);
            assertThat(css.winner(state, "text-overflow", context).value()).isEqualTo("ellipsis");
        }
    }

    @Test
    @DisplayName("il «+» dello storico e «Più vecchi» prendono 44 punti d'altezza, anche contro una regola dopo")
    void thePlusAndThePagerTake44() throws IOException {
        Cascade css = Cascade.app();
        List<El> plus = Cascade.chain("html", "body", "main.app-shell", "div.history-commands",
                "div.manual-entry", "a.manual-entry-open");
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(px(css, plus, "min-height", context)).as("il «+», alto 44").isGreaterThanOrEqualTo(44);
            Integer height = Cascade.px(css.winner(plus, "height", context));
            assertThat(height == null || height >= 44).as("il «+» non ha un'altezza piu' bassa: %s", height).isTrue();
        }
        List<El> older = Cascade.chain("html", "body", "main.app-shell", "div#workout-history", "nav.history-pager", "a");
        assertThat(css.winner(older, "position", Context.PHONE, "::after").value()).isEqualTo("absolute");
        assertThat(css.winner(older, "inset", Context.PHONE, "::after").value())
                .as("un bersaglio trasparente attorno a «Più recenti» e «Più vecchi»").startsWith("-12px");
    }

    /**
     * La riga piccola in pezzi che non cedono, alta una riga: quello che non ci sta va a capo dove non
     * si vede. Con i puntini se ne andavano i minuti, l'unica cosa che distingue due sedute dello
     * stesso giorno; e il record, che c'era intero o niente, a 360 non c'era mai (M1).
     */
    @Test
    @DisplayName("nella riga piccola i pezzi non cedono, e la riga resta alta una riga")
    void thePiecesDoNotGiveWay() throws IOException {
        Cascade css = Cascade.app();
        List<El> sub = with(with(Row.SHARE_ONLY.link(), El.of("span.record-head")), El.of("span.record-sub.history-sub"));
        assertThat(value(css, sub, "flex-wrap", Context.PHONE)).isEqualTo("wrap");
        assertThat(value(css, sub, "height", Context.PHONE)).isEqualTo("1.4em");
        assertThat(value(css, sub, "overflow", Context.PHONE)).isEqualTo("hidden");
        for (String piece : List.of("span", "span.history-pb", "span.history-day")) {
            assertThat(value(css, with(sub, El.of(piece)), "flex", Context.PHONE)).as(piece).isEqualTo("none");
            // Ogni pezzo alto quanto la riga: la corona e «Record» hanno una riga di un em, e da soli sulla
            // prima riga la facevano piu' bassa - la cima del giorno, mandato a capo, si vedeva sotto (visto
            // nel browser dopo le verifiche del 26/09).
            assertThat(value(css, with(sub, El.of(piece)), "height", Context.PHONE))
                    .as("%s: alto quanto la riga piccola", piece).isEqualTo("1.4em");
        }
    }

    /**
     * Condividi e la X hanno la tessera di «Ultima sessione» (24/10, Luca: <i>«Stessa cosa anche qui, mock e stessa
     * grandezza che sceglierei per la IMG precedente»</i>; scelta la 28, e lo stesso giorno la 27 per tutti i bottoni a
     * icona: <i>«I bottoni tutti da 27 px»</i>). Era la 32 di ogni segno, e sulla home 22: lo stesso comando di due misure
     * a due schermate di distanza. Il bersaglio resta 44.
     */
    @Test
    @DisplayName("condividi e la X con la tessera da 27 e il segno da 17, come sulla carta della home")
    void theCommandsHaveTheHomeTile() throws IOException {
        Cascade css = Cascade.app();
        for (Row row : List.of(Row.SHARE_AND_X, Row.SHARE_ONLY, Row.X_ONLY)) {
            List<List<El>> commands = new ArrayList<>();
            if (row.share) {
                commands.add(row.shareButton());
            }
            if (row.x) {
                commands.add(row.xButton());
            }
            for (List<El> command : commands) {
                assertThat(Cascade.px(css.winner(command, "width", Context.PHONE, "::before")))
                        .as("%s %s: la tessera", row, command.get(command.size() - 1)).isEqualTo(27);
                assertThat(px(css, with(command, El.of("svg.ico")), "width", Context.PHONE))
                        .as("%s: il segno", row).isEqualTo(17);
                assertThat(px(css, command, "min-width", Context.PHONE)).as("il bersaglio").isGreaterThanOrEqualTo(44);
            }
        }
    }

    /**
     * Condividi sta a nove punti dalla X, come i comandi della carta «Ultima sessione» (24/10, Luca: <i>«C'è troppa spazio
     * tra il condividi e la x»</i>): con le tessere da 27 su due colonne da 44 ne restavano 17. La tessera e il segno si
     * spostano di otto punti dentro alla loro colonna; i bersagli restano due 44 che non si toccano, e senza la X
     * condividi sta nello stesso punto.
     */
    @Test
    @DisplayName("condividi si avvicina alla X di otto punti, tessera e segno, senza toccare i bersagli")
    void shareSitsNextToTheX() throws IOException {
        Cascade css = Cascade.app();
        for (Row row : List.of(Row.SHARE_AND_X, Row.SHARE_ONLY)) {
            List<El> share = row.shareButton();
            assertThat(css.winner(share, "translate", Context.PHONE, "::before")).as("%s: la tessera", row).isNotNull();
            assertThat(css.winner(share, "translate", Context.PHONE, "::before").value()).isEqualTo("8px 0");
            assertThat(value(css, with(share, El.of("svg.ico")), "translate", Context.PHONE)).as("%s: il segno", row)
                    .isEqualTo("8px 0");
            assertThat(value(css, share, "translate", Context.PHONE)).as("%s: il bersaglio resta dov'e'", row)
                    .isIn(null, "none");
        }
    }

    /**
     * La cifra della riga e' da 15 (24/10, Luca: <i>«Fai più piccoli i testi del riepilogo attività tipo 8km, 10/19 di
     * fianco elimina e condividi nello storico»</i>): erano i 19 delle cifre di tutte le righe, piu' grandi del nome.
     */
    @Test
    @DisplayName("la cifra accanto a condividi e alla X e' da 15, piu' piccola del nome")
    void theFigureIsSmall() throws IOException {
        Cascade css = Cascade.app();
        for (Row row : Row.values()) {
            assertThat(value(css, with(row.link(), El.of("span.record-time")), "font-size", Context.PHONE))
                    .as("%s", row).isEqualTo("15px");
            // E la colonna da 52 (Luca, lo stesso giorno: «Sì, stringi»): il nome prende i dieci punti.
            assertThat(px(css, with(row.link(), El.of("span.record-time")), "min-width", Context.PHONE))
                    .as("%s: la colonna della cifra", row).isEqualTo(52);
        }
    }
}
