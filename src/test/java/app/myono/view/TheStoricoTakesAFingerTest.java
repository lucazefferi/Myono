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
 * <b>Le righe dello storico di gare, infortuni e record prendono il dito, e le cifre stanno in colonna</b>
 * (taglio 8, 27/09).
 *
 * <p>Prima del taglio (misurato il 26/09, {@code t8/leggi.mjs}): la X 34×30, il margine di 12 punti sulla
 * tessera e non sul collegamento (i bordi della riga non aprivano niente), i nomi a 89-144 punti a 360. Ora
 * le tre sono righe della casa: il margine sul collegamento, la X alta quanto la riga e larga 44 in una
 * colonna larga uguale su ogni riga - così la cifra cade nello stesso punto (Luca, 26/09: <i>«Cifre
 * allineate»</i>) -, e senza script un foglio aperto dal server prende la riga intera sotto di lei.
 *
 * <p>Fatti del foglio di stile, chiesti alla cascata ({@link Cascade}) per gli elementi veri, con e senza
 * script: una regola scritta dopo che rimette la X a 34 o il margine sulla tessera va rossa. A schermo lo
 * misura il controllo col dito.
 */
class TheStoricoTakesAFingerTest {

    private static final List<Context> CONTEXTS = List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT,
            new Context(390, true, false), new Context(390, false, false));

    private static final List<El> RACES = Cascade.chain("html", "body", "main.app-shell",
            "div#elenco.card.history-rows", "ul.record-list");
    private static final List<El> RECORDS = Cascade.chain("html", "body", "main.app-shell",
            "details#rec-card-gym.card.card-fold.record-card[open]", "ul.record-list");

    /** Le righe dello storico, con le classi che il server scrive. */
    private enum Row {
        RACE(RACES, "li.record-tile.event-row.race-row", "div.checkin-form"),
        INJURY_OPEN(RACES, "li.record-tile.injury-row.injury-open-row", "form.injury-resolve.checkin-form"),
        INJURY_HEALED(RACES, "li.record-tile.injury-row.injury-healed", "form.injury-resolve.checkin-form"),
        RECORD(RECORDS, "li.record-tile.pr-row", "form.record-edit-form.checkin-form");

        final List<El> list;
        final String tile;
        /** Il contenitore del foglio, sotto al {@code <dialog>}: un modulo, o un {@code div} dove i moduli sono due. */
        final String sheetForm;

        Row(List<El> list, String tile, String sheetForm) {
            this.list = list;
            this.tile = tile;
            this.sheetForm = sheetForm;
        }

        List<El> tile() {
            return with(list, El.of(tile));
        }

        List<El> link() {
            return with(tile(), El.of("a.record-open").at(true, false));
        }

        List<El> form() {
            return with(tile(), El.of("form.record-erase").at(false, false));
        }

        List<El> x() {
            return with(form(), El.of("button.orb-x"));
        }

        List<El> sheet() {
            return with(tile(), El.of("dialog.checkin-dialog[id][open]").at(false, true));
        }

        /** La X nella testa del foglio: {@code <a class="orb-x" data-sheet-close>}, l'ultima della testata. */
        List<El> sheetX() {
            return with(with(with(sheet(), El.of(sheetForm)), El.of("header.checkin-dialog-head").at(true, false)),
                    El.of("a.orb-x[data-sheet-close]").at(false, true));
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
        assertThat(px).as("%s di %s: «%s»", property, el.get(el.size() - 1),
                winner == null ? null : winner.value() + " da " + winner.selector()).isNotNull();
        return px;
    }

    private static int basis(Cascade css, List<El> el, Context context) {
        Winner basis = css.winner(el, "flex-basis", context);
        if (basis != null && !"auto".equals(basis.value())) {
            return px(css, el, "flex-basis", context);
        }
        return px(css, el, "width", context);
    }

    @Test
    @DisplayName("il margine sta sul collegamento e non sulla riga, e il collegamento e' alto quanto lei")
    void theMarginIsOnTheLink() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : CONTEXTS) {
            for (Row row : Row.values()) {
                for (String side : List.of("top", "right", "bottom", "left")) {
                    assertThat(px(css, row.tile(), "padding-" + side, context))
                            .as("%s %s: la riga non ha margine", row, side).isZero();
                }
                for (String side : List.of("top", "bottom", "left")) {
                    assertThat(px(css, row.link(), "padding-" + side, context))
                            .as("%s: il margine %s lo ha il collegamento", row, side).isGreaterThanOrEqualTo(8);
                }
                assertThat(value(css, row.link(), "align-self", context)).as("%s", row).isEqualTo("stretch");
            }
        }
    }

    @Test
    @DisplayName("la X prende 44 punti, e su infortuni e record tutta l'altezza della riga")
    void theXTakes44() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : CONTEXTS) {
            for (Row row : Row.values()) {
                assertThat(Math.max(px(css, row.x(), "min-width", context), basis(css, row.x(), context)))
                        .as("%s: la X larga 44", row).isGreaterThanOrEqualTo(44);
                assertThat(px(css, row.x(), "min-height", context)).as("%s: alta almeno 44", row)
                        .isGreaterThanOrEqualTo(44);
                assertThat(value(css, row.form(), "align-self", context))
                        .as("%s: il modulo della X alto quanto la riga", row).isEqualTo("stretch");
                if (row != Row.RACE) {
                    assertThat(value(css, row.x(), "height", context))
                            .as("%s: alta quanto la riga, nessun punto morto sopra e sotto", row).isEqualTo("auto");
                }
            }
        }
    }

    /**
     * <b>La X nella testa del foglio prende 44 punti</b> (verifica col dito del taglio 8, 27/09): il foglio di un
     * infortunio e di un record sta dentro alla sua riga, e {@code .record-tile .orb-x} - 34 per 30, la X di una
     * riga di prima - prendeva anche lei. Senza script è un collegamento, e l'unico modo di chiudere il foglio.
     * Misurata a schermo 34×31 su tutte le righe, mentre quella di una gara (che ha la sua regola) era 44×45.
     */
    @Test
    @DisplayName("la X nella testa del foglio di una riga prende 44 punti, con e senza script")
    void theSheetsXTakes44() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : CONTEXTS) {
            for (Row row : Row.values()) {
                List<El> x = row.sheetX();
                int wide = Math.max(orZero(css, x, "min-width", context), basis(css, x, context));
                int tall = Math.max(orZero(css, x, "min-height", context), orZero(css, x, "height", context));
                assertThat(wide).as("%s, %s: la X del foglio larga 44", row, context).isGreaterThanOrEqualTo(44);
                assertThat(tall).as("%s, %s: la X del foglio alta 44", row, context).isGreaterThanOrEqualTo(44);
            }
        }
    }

    private static int orZero(Cascade css, List<El> el, String property, Context context) {
        Integer px = Cascade.px(css.winner(el, property, context));
        return px == null ? 0 : px;
    }

    /**
     * <b>La cifra cade nello stesso punto su ogni riga</b>: fra lei e il bordo della riga ci sono il margine
     * destro del collegamento e la colonna della X, e tutti e due sono gli stessi per l'aperto e il guarito,
     * per ogni record. La cifra ha una larghezza minima e sta a destra (`.record-time`).
     */
    @Test
    @DisplayName("le cifre allineate: la stessa distanza dal bordo su ogni riga, con e senza script")
    void theFiguresLineUp() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : CONTEXTS) {
            Integer reach = null;
            for (Row row : List.of(Row.INJURY_OPEN, Row.INJURY_HEALED, Row.RECORD)) {
                int column = px(css, row.link(), "padding-right", context) + basis(css, row.x(), context)
                        + px(css, row.x(), "margin-left", context) + px(css, row.x(), "margin-right", context);
                if (reach == null) {
                    reach = column;
                }
                assertThat(column).as("%s, %s: la colonna a destra della cifra", row, context).isEqualTo(reach);
                List<El> figure = with(row.link(), El.of("span.record-time").at(false, true));
                assertThat(px(css, figure, "min-width", context)).as("%s: la cifra ha un minimo", row)
                        .isGreaterThanOrEqualTo(44);
                assertThat(value(css, figure, "text-align", context)).isEqualTo("right");
            }
        }
    }

    @Test
    @DisplayName("la carta delle gare e degli infortuni tiene le righe a 4 punti, e il nome ha lo spazio")
    void theCardGivesTheNameItsRoom() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : CONTEXTS) {
            for (String side : List.of("top", "right", "bottom", "left")) {
                assertThat(px(css, RACES.subList(0, 4), "padding-" + side, context)).isEqualTo(4);
            }
            List<El> name = with(Row.INJURY_OPEN.link(), El.of("span.record-head"));
            assertThat(value(css, name, "min-width", context)).isEqualTo("0");
        }
    }

    /**
     * Sulla riga di una gara dello storico il tipo viene per primo: il punto passa su quanto è passato, il
     * pezzo che cede, e non pende davanti al tipo («· GARA», critica al piano R6).
     */
    @Test
    @DisplayName("sulla riga di una gara il punto e' su quanto e' passato, non davanti al tipo")
    void theDotSeparatesTheRightPiece() throws IOException {
        Cascade css = Cascade.app();
        List<El> bits = with(with(with(Row.RACE.link(), El.of("span.record-head")), El.of("span.record-sub")),
                El.of("span.event-row-bits"));
        Winner kind = css.winner(with(bits, El.of("span.event-row-kind").at(true, false)), "content",
                Context.PHONE, "::before");
        Winner away = css.winner(with(bits, El.of("span.event-row-away").at(false, true)), "content",
                Context.PHONE, "::before");
        assertThat(kind == null ? null : kind.value()).isEqualTo("none");
        assertThat(away).isNotNull();
        assertThat(away.value()).contains("00b7");
        List<El> homeKind = with(Cascade.chain("html", "body", "main.app-shell", "ul.record-list",
                "li.record-tile.event-row", "a.record-open", "span.record-head", "span.record-sub",
                "span.event-row-bits"), El.of("span.event-row-kind").at(false, true));
        assertThat(css.winner(homeKind, "content", Context.PHONE, "::before").value())
                .as("sulla home e su /programma il tipo resta dopo, con il suo punto").contains("00b7");
    }

    @Test
    @DisplayName("senza script un foglio aperto dal server prende la riga intera, sotto di lei")
    void withoutAScriptTheSheetTakesTheWholeRow() throws IOException {
        Cascade css = Cascade.app();
        for (Row row : Row.values()) {
            assertThat(value(css, row.tile(), "flex-wrap", Context.PHONE_WITHOUT_SCRIPT))
                    .as("%s: la riga va a capo", row).isEqualTo("wrap");
            assertThat(value(css, row.sheet(), "flex-basis", Context.PHONE_WITHOUT_SCRIPT))
                    .as("%s: il foglio prende la riga intera", row).isEqualTo("100%");
        }
    }

    /**
     * I colori solo a gettoni, che reggono le sette tavolozze nei due temi (la regola della riga di una data,
     * {@code TheHomeRowsFollowThePaletteTest}): i giorni di un aperto nell'avviso, quelli di un guarito
     * quieti, «Com'è andata?» nell'accento del testo.
     */
    @Test
    @DisplayName("i colori della riga sono gettoni: l'avviso sull'aperto, il grigio sul guarito, l'accento sul comando")
    void theColoursAreTokens() throws IOException {
        Cascade css = Cascade.app();
        List<El> openDays = with(Row.INJURY_OPEN.link(), El.of("span.record-time.injury-days").at(false, true));
        List<El> healedDays = with(Row.INJURY_HEALED.link(), El.of("span.record-time.injury-days").at(false, true));
        List<El> ask = with(with(with(Row.RACE.link(), El.of("span.record-head")), El.of("span.record-sub")),
                El.of("span.event-row-end.event-row-edit").at(false, true));
        assertThat(value(css, openDays, "color", Context.PHONE)).isEqualTo("var(--warn)");
        assertThat(value(css, healedDays, "color", Context.PHONE)).isEqualTo("var(--mut)");
        assertThat(value(css, ask, "color", Context.PHONE)).isEqualTo("var(--accent-text)");
    }
}
