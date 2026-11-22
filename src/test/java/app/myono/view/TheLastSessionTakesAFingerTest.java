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
 * <b>La riga di un allenamento sulla carta «Ultima sessione» prende il dito</b> (27/09), come quelle
 * dello storico: il margine sta sul collegamento e non sulla tessera, e i comandi prendono tutta
 * l'altezza della riga - ogni punto della riga risponde. Erano tre da 44; dal 13/10 sono quattro da 30
 * (il «+» dei dati dell'orologio), sotto.
 *
 * <p>La scelta di Luca: <i>«A con aggiunta dell'icona in foto come collegamento ai grafici e dettagli.
 * Ordine: condividi, grafici, x»</i>. Tre comandi piccoli in coda a una riga sono tre bersagli da
 * mancare, e una regola scritta dopo con un altro selettore - {@code .record-tile .orb-x}, 34 per 30,
 * c'e' gia' - li rimpicciolirebbe senza che una prova che cerca «una regola con 44» se ne accorga. Quindi
 * si chiede alla cascata ({@link Cascade}), sulla catena vera: la riga in cima e quella dentro alla
 * piega aperta del giorno prima, con e senza script.
 *
 * <p>E la piega del giorno prima ha <b>una freccia sola</b>: <i>«non mi piace "altri" perché di fianco
 * c'è la data con un altro simbolo espandi»</i> - erano due, un «›» davanti e la «v» delle pieghe dopo.
 */
class TheLastSessionTakesAFingerTest {

    private static final List<El> CARD = Cascade.chain("html", "body", "main.app-shell",
            "section#last-session.card.last-session");

    /** La riga in cima, e quella dentro alla piega aperta del giorno prima. */
    private static List<List<El>> rows() {
        List<El> top = with(CARD, El.of("div.last-session-block"));
        List<El> fold = with(with(CARD, El.of("details.last-session-more[open]")), El.of("div.last-session-block"));
        return List.of(with(top, El.of("div.record-tile.last-session-row").at(true, false)),
                with(fold, El.of("div.record-tile.last-session-row").at(true, false)));
    }

    private static List<El> link(List<El> row) {
        return with(row, El.of("a.record-open").at(true, false));
    }

    private static List<El> tools(List<El> row) {
        return with(row, El.of("div.last-session-tools").at(false, true));
    }

    private static List<El> share(List<El> row) {
        return with(tools(row), El.of("button.rbtn.orb-x.session-share").at(true, false));
    }

    private static List<El> charts(List<El> row) {
        return with(tools(row), El.of("a.orb-x.last-session-charts"));
    }

    /** La X e' l'ultimo comando della colonna dal 24/10 (mock A): un modulo, dopo condividi e i grafici. */
    private static List<El> form(List<El> row) {
        return with(tools(row), El.of("form.session-delete").at(false, true));
    }

    private static List<El> x(List<El> row) {
        return with(form(row), El.of("button.rbtn.delete-x.orb-x"));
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

    /** La misura lungo la riga: la base se c'è, altrimenti la larghezza. */
    private static int basis(Cascade css, List<El> el, Context context) {
        Winner basis = css.winner(el, "flex-basis", context);
        if (basis != null && !"auto".equals(basis.value())) {
            return px(css, el, "flex-basis", context);
        }
        return px(css, el, "width", context);
    }

    private static boolean drawn(Cascade css, List<El> el, Context context) {
        return !"none".equals(value(css, el, "display", context));
    }

    @Test
    @DisplayName("il margine sta sul collegamento e non sulla tessera, in cima e nella piega")
    void theMarginIsOnTheLink() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (List<El> row : rows()) {
                for (String side : List.of("top", "right", "bottom", "left")) {
                    assertThat(px(css, row, "padding-" + side, context))
                            .as("la tessera non ha margine %s, o i punti del bordo non aprono niente", side).isZero();
                }
                for (String side : List.of("top", "bottom", "left")) {
                    assertThat(px(css, link(row), "padding-" + side, context))
                            .as("il margine %s lo ha il collegamento", side).isGreaterThanOrEqualTo(8);
                }
                assertThat(value(css, link(row), "align-self", context))
                        .as("il collegamento e' alto quanto la riga").isEqualTo("stretch");
            }
        }
    }

    /**
     * <b>Tre comandi nella riga dal 13/10 sera</b>, condividi, i grafici e i grafici con il «+» (<i>«una senza + che porta
     * direttamente alla schermata dei grafici, una con + che apre opzioni di caricamento»</i>), e la X sopra all'ultimo. Quel giorno
     * erano stati quattro - <i>«Quarto comando, rimpicciolisci gli altri e metti la X equidistante dalle altre icone
     * eguagliando l'area di clic»</i>, poi <i>«il bottone elimina è troppo staccato dagli altri e i bottoni sono ancora
     * troppo grossi»</i> - e la sera Luca li ha ridisegnati: <i>«sposta la X [...] in alto a dx della card [...] ultima
     * icona a dx allineata orizzontalmente alla X»</i>. Delle misure di quel giro restano le colonne: larghe 30 e alte
     * quanto la riga, almeno 65 (30 per 65 e' un bersaglio piu' grande di un 44 per 44, come la presa della libreria), con
     * la tessera da 22, che dal 24/10 e' da 27 come ogni bottone a icona e la colonna da 36 (Luca: <i>«migliorare questi 3 bottoni, sia icona che
     * leggermente più grandi»</i>; dai mock «le stesse di oggi», tessera da 28, la stessa dello storico).
     */
    @Test
    @DisplayName("condividi, i grafici e i grafici con il «+»: colonne uguali, alte quanto la riga, piu' di un 44 per 44, tessere da 27")
    void theCommandsTakeTheWholeHeightAndTheSameArea() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (List<El> row : rows()) {
                assertThat(value(css, tools(row), "display", context)).isEqualTo("flex");
                assertThat(value(css, tools(row), "align-self", context))
                        .as("la colonna dei comandi e' alta quanto la riga").isEqualTo("stretch");
                assertThat(value(css, tools(row), "align-items", context))
                        .as("e stende i comandi per tutta l'altezza").isEqualTo("stretch");

                List<List<El>> commands = new ArrayList<>(List.of(charts(row), x(row)));
                if (context.script()) {
                    commands.add(0, share(row));
                }
                Integer width = null;
                for (List<El> command : commands) {
                    String name = command.get(command.size() - 1).classes().toString()
                            + (context.script() ? "" : " senza script");
                    assertThat(drawn(css, command, context)).as("%s si disegna", name).isTrue();
                    int wide = Math.max(px(css, command, "min-width", context), basis(css, command, context));
                    int tall = px(css, command, "min-height", context);
                    assertThat(wide * tall).as("%s: %d per %d, piu' di un 44 per 44", name, wide, tall)
                            .isGreaterThanOrEqualTo(44 * 44);
                    assertThat(wide).as("%s: largo quanto gli altri", name).isEqualTo(width == null ? wide : width);
                    width = wide;
                    assertThat(value(css, command, "height", context))
                            .as("%s: alto quanto la riga, non una misura", name).isEqualTo("auto");
                    // Da 22 a 28 il 24/10, «leggermente più grandi», e poi 27 come ogni bottone a icona («I bottoni tutti da 27 px»).
                    Integer tile = Cascade.px(css.winner(command, "width", context, "::before"));
                    assertThat(tile).as("%s: la tessera", name).isNotNull().isEqualTo(27);
                    for (String most : List.of("max-width", "max-height")) {
                        Integer cap = Cascade.px(css.winner(command, most, context));
                        assertThat(cap == null || cap >= wide).as("%s: %s %s", name, most, cap).isTrue();
                    }
                }
            }
        }
    }

    /**
     * <b>La X e' l'ultimo comando della riga</b> (24/10, mock A di Luca: la X scende dall'angolo al posto dei grafici con il
     * «+»). Dal 13/10 stava sopra alla riga, posata nell'angolo della carta. Ora e' un modulo nella colonna, steso per
     * l'altezza della riga, con la colonna e la tessera dei grafici accanto: equidistante, come Luca l'ha voluta il 13/10.
     */
    @Test
    @DisplayName("la X e' l'ultimo comando della riga, con la colonna e la tessera degli altri")
    void theXIsTheLastCommand() throws IOException {
        Cascade css = Cascade.app();
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            for (List<El> row : rows()) {
                assertThat(value(css, form(row), "position", context)).as("nel flusso della colonna, non posata sopra")
                        .isIn(null, "static");
                assertThat(value(css, form(row), "display", context)).as("il modulo si stende").isEqualTo("flex");
                assertThat(basis(css, x(row), context)).isEqualTo(basis(css, charts(row), context));
                assertThat(px(css, x(row), "min-height", context)).isEqualTo(px(css, charts(row), "min-height", context));
                assertThat(Cascade.px(css.winner(x(row), "width", context, "::before"))).as("la tessera della X")
                        .isEqualTo(Cascade.px(css.winner(charts(row), "width", context, "::before")));
            }
        }
    }

    /**
     * <b>«Carica foto, screen o file .FIT» sotto alle caselle</b> (24/10, mock A): era l'icona dei grafici con il «+», l'ultima
     * della riga e attaccata al bordo. Tratteggiato dal 24/10, un bottone secondario per un giorno, e dal 22/11 la tessera di
     * «Avvia o registra un allenamento» (Luca: <i>«stesso stile del bottone che c'è ora in alto [...] ma anziché l'icona del
     * più c'è l'icona del caricamento in color dettaglio»</i>): il quadrato da 32 nel colore di dettaglio, senza le barre del
     * «+», e la frase su una riga.
     */
    @Test
    @DisplayName("«Carica foto, screen o file .FIT» e' la tessera di «Avvia o registra», con il caricamento nel quadrato di dettaglio (22/11)")
    void theUploadIsADashedCommand() throws IOException {
        Cascade css = Cascade.app();
        List<El> row = with(with(CARD, El.of("div.last-session-block")), El.of("div.next-commands.next-commands-one.workout-load-row"));
        List<El> open = with(row, El.of("a.manual-entry.manual-entry-open.workout-load").at(false, true));
        List<El> square = with(open, El.of("span.manual-entry-plus.manual-entry-upload"));
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(value(css, open, "display", context)).isEqualTo("grid");
            assertThat(value(css, open, "grid-template-columns", context)).isEqualTo("32px minmax(0, 1fr)");
            assertThat(String.valueOf(value(css, open, "border", context))).doesNotContain("dashed");
            assertThat(value(css, square, "background", context)).isEqualTo("var(--accent-2)");
            assertThat(value(css, square, "color", context)).isEqualTo("var(--on-accent-2)");
            assertThat(value(css, square, "width", context)).isEqualTo("32px");
            assertThat(css.winner(square, "content", context, "::before").value()).isEqualTo("none");
        }
    }

    /**
     * La cartolina è uno script: senza, «condividi» è un bottone che non fa niente, e non si disegna -
     * come nello storico. Il suo posto lo prende il collegamento, che cede con {@code flex: 1 1 0}: nessun
     * quadrato morto in coda alla riga.
     */
    @Test
    @DisplayName("senza script condividi non si disegna, e il nome prende il suo posto")
    void shareIsNotDrawnWithoutAScript() throws IOException {
        Cascade css = Cascade.app();
        for (List<El> row : rows()) {
            assertThat(drawn(css, share(row), Context.PHONE_WITHOUT_SCRIPT)).isFalse();
            assertThat(drawn(css, share(row), Context.PHONE)).isTrue();
            assertThat(value(css, tools(row), "flex-basis", Context.PHONE_WITHOUT_SCRIPT))
                    .as("la colonna e' larga quanto quello che ha dentro, non una misura fissa")
                    .isIn(null, "auto");
            assertThat(value(css, link(row), "flex-grow", Context.PHONE_WITHOUT_SCRIPT)).isEqualTo("1");
        }
    }

    /** I grafici sono una porta, come condividi, e quelli con il «+» anche: nell'accento da leggere, anche sotto al dito. */
    @Test
    @DisplayName("le due icone dei grafici sono nell'accento da leggere, da ferme e sotto al dito")
    void theChartsWearTheAccent() throws IOException {
        Cascade css = Cascade.app();
        for (List<El> row : rows()) {
            for (boolean hover : new boolean[] {false, true}) {
                Context where = new Context(360, true, hover);
                for (List<El> door : List.of(charts(row))) {
                    assertThat(value(css, door, "color", where)).as(hover ? "sotto al dito" : "da ferma")
                            .isEqualTo("var(--accent-text)");
                }
            }
        }
    }

    /**
     * La X e l'origine sono grigie: <i>«Sulla carta X è origine grigie»</i> (Luca, 27/09). Nel mock A la X
     * era grigia e l'origine nell'accento; la carta le aveva messe tutte e due nell'accento. Grigie da
     * ferme e sotto al dito: {@code .orb-x:hover} porterebbe la X all'accento.
     */
    @Test
    @DisplayName("la X e l'origine sono grigie, da ferme e sotto al dito")
    void theXAndTheSourceAreGrey() throws IOException {
        Cascade css = Cascade.app();
        for (List<El> row : rows()) {
            List<El> source = with(with(link(row), El.of("span.record-sub.last-session-sub")),
                    El.of("span.last-session-source"));
            for (boolean hover : new boolean[] {false, true}) {
                Context where = new Context(360, true, hover);
                assertThat(value(css, x(row), "color", where)).as(hover ? "la X sotto al dito" : "la X da ferma")
                        .isEqualTo("var(--mut)");
                assertThat(value(css, source, "color", where)).as("l'origine").isEqualTo("var(--mut)");
            }
        }
    }

    /**
     * <b>Una freccia sola</b>, in fondo alla riga-piega, che gira quando la piega è aperta; e niente
     * binario: dentro ci sono righe della stessa carta, e i sedici punti del binario erano i punti che il
     * nome «Trail e trekking» chiede a 360 (lo stesso caso di «e altri N» dei pasti, 26/09).
     */
    @Test
    @DisplayName("la piega del giorno prima ha una freccia sola, che gira, e nessun binario")
    void theFoldHasOneArrow() throws IOException {
        Cascade css = Cascade.app();
        List<El> closed = with(with(CARD, El.of("details.last-session-more")), El.of("summary").at(true, false));
        List<El> open = with(with(CARD, El.of("details.last-session-more[open]")), El.of("summary").at(true, false));
        for (List<El> summary : List.of(closed, open)) {
            Winner before = css.winner(summary, "content", Context.PHONE, "::before");
            assertThat(before == null || "none".equals(before.value()))
                    .as("nessun segno davanti: «%s»", before == null ? null : before.selector()).isTrue();
            assertThat(value(css, summary, "justify-content", Context.PHONE))
                    .as("il giorno a sinistra, la freccia in fondo").isEqualTo("space-between");
        }
        Winner after = css.winner(closed, "content", Context.PHONE, "::after");
        assertThat(after).as("la freccia").isNotNull();
        assertThat(after.value()).isEqualTo("\"\"");
        assertThat(css.winner(open, "transform", Context.PHONE, "::after").value())
                .as("aperta, la freccia gira")
                .isNotEqualTo(css.winner(closed, "transform", Context.PHONE, "::after").value());

        // Il punto fra il giorno e il conteggio lo scrive il foglio sul conteggio, nel margine davanti: a
        // 360 il conteggio va a capo intero, e il punto resta fuori dalla colonna, che taglia.
        List<El> column = with(closed, El.of("span.last-session-fold"));
        List<El> count = with(with(column, El.of("span.last-session-fold-day")),
                El.of("span.last-session-fold-count").at(false, true));
        assertThat(css.winner(count, "content", Context.PHONE, "::before").value()).isEqualTo("\"\\00b7\"");
        assertThat(value(css, column, "overflow", Context.PHONE)).isEqualTo("hidden");
        assertThat(value(css, with(column, El.of("span.last-session-fold-day")), "flex-wrap", Context.PHONE))
                .isEqualTo("wrap");

        List<El> fold = with(CARD, El.of("details.last-session-more[open]"));
        Integer rail = Cascade.px(css.winner(fold, "padding-left", Context.PHONE));
        assertThat(rail == null || rail == 0).as("nessun rientro del binario: %s", rail).isTrue();
        assertThat(value(css, fold, "border-left", Context.PHONE)).isIn(null, "0", "none");
    }

    /**
     * I comandi a dodici punti dal bordo della riga, non sette (24/10, Luca: <i>«l'icona per caricare una foto o un file fit
     * nell'allenamento è troppo attaccata al bordo destro, dai un po' di spazio»</i>): l'ultima tessera stava a 6,5 punti
     * dal bordo; misurata nel browser, ora a 11,5. Dal mock A dello stesso giorno l'ultima e' la X.
     */
    @Test
    @DisplayName("i comandi della riga stanno dodici punti dentro al bordo")
    void theCommandsKeepAwayFromTheEdge() throws IOException {
        Cascade css = Cascade.app();
        for (List<El> row : rows()) {
            for (List<El> command : List.of(share(row), charts(row), x(row))) {
                assertThat(value(css, command, "translate", Context.PHONE)).isEqualTo("-12px 0");
            }
        }
    }
}
