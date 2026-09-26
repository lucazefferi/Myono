package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le righe del corpo e del cibo prendono il dito dappertutto (taglio 6, 26/09), chiesto alla cascata.
 *
 * <p>La regola del taglio 5 (<i>«ogni punto della riga risponde, e il posto di un comando che manca lo
 * prende un altro»</i>): la X di un pasto e il {@code +} della porta sono alti quanto la riga, larghi 44;
 * la porta senza {@code +} (niente modello) non tiene un posto vuoto a destra; il margine sta sul
 * collegamento e non sulla tessera. E «Registra» e «Analizza foto», che lo script alterna con
 * {@code hidden}: vince {@code [hidden] { display: none !important }} in cima al foglio, e la riga dello
 * script che nasconde «Registra» quando c'è una foto deve esserci, o i due bottoni pieni starebbero sotto
 * al foglio insieme.
 */
class TheFoodPageTakesAFingerTest {

    private static List<Cascade.El> row(String tile) {
        return Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page", "section.nutrition-meals",
                "div.card", "ul.record-list.meal-list", tile);
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    @Test
    @DisplayName("la riga di un pasto: il collegamento con il suo margine, la X alta quanto la riga e larga 44")
    void theMealRow() throws IOException {
        Cascade css = Cascade.app();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            List<Cascade.El> tile = row("li.record-tile.meal-row");
            assertThat(Cascade.px(css.winner(tile, "padding-top", where))).isZero();
            assertThat(Cascade.px(css.winner(with(tile, "a.record-open"), "padding-top", where))).isEqualTo(12);
            List<Cascade.El> erase = with(tile, "form.record-erase.meal-erase");
            assertThat(css.winner(erase, "align-self", where).value()).isEqualTo("stretch");
            List<Cascade.El> x = with(erase, "button.rbtn.delete-x.orb-x");
            assertThat(Cascade.px(css.winner(x, "width", where))).isEqualTo(44);
            assertThat(css.winner(x, "height", where).value()).isEqualTo("auto");
            assertThat(Cascade.px(css.winner(x, "min-height", where))).isGreaterThanOrEqualTo(44);
            assertThat(css.winner(with(tile, "a.record-open"), "flex-basis", where).value()).isEqualTo("0");
            List<Cascade.El> kcal = with(with(tile, "a.record-open"), "span.record-time");
            assertThat(Cascade.px(css.winner(kcal, "min-width", where)))
                    .as("la colonna delle calorie larga uguale su ogni riga: i bordi destri allo stesso punto")
                    .isGreaterThanOrEqualTo(62);
        }
        assertThat(Cascade.px(css.winner(with(row("li.record-tile.meal-row"), "a.record-open"),
                "padding-right", Cascade.Context.PHONE))).as("la X segue il collegamento: niente striscia morta").isLessThanOrEqualTo(6);
    }

    /**
     * Il nome di un pasto ha tutto lo spazio che la riga gli può dare (verifica del browser, D2, 26/09).
     *
     * <p>A 360 punti la colonna del nome era larga 110: «Pane e marmellata» diventava «Pane e mar…», un nome
     * normale e non uno lungo. Le cifre restano in una colonna sola (Luca, <i>«Cifre allineate»</i>) e la X
     * a 44 punti: quello che si riprende è il doppio rientro della tessera dentro alla carta - 18 punti
     * della carta più i 12 del collegamento, per lato - e i 4 punti fra la cifra e la X. Il conto dalla
     * cascata, come lo fa il browser: la pagina, la carta, il filo della tessera, il collegamento, il
     * segno, i due spazi, la cifra e la X. Misurato nel browser dopo: 138 punti a 360, 168 a 390.
     */
    @Test
    @DisplayName("a 360 punti il nome di un pasto ha almeno 136 punti: niente doppio rientro, niente striscia vuota")
    void theMealNameHasTheRoom() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> shell = Cascade.chain("html", "body", "main.app-shell");
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section#pasti.nutrition-meals", "div.card.meal-card");
        List<Cascade.El> link = with(row("li.record-tile.meal-row"), "a.record-open");
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            int name = where.width()
                    - 2 * Cascade.px(css.winner(shell, "padding-left", where))
                    - 2 * (1 + Cascade.px(css.winner(card, "padding-left", where)))
                    - 2 * 1
                    - Cascade.px(css.winner(link, "padding-left", where))
                    - Cascade.px(css.winner(link, "padding-right", where))
                    - Cascade.px(css.winner(with(link, "span.record-ico"), "width", where))
                    - 2 * Cascade.px(css.winner(link, "gap", where))
                    - Cascade.px(css.winner(with(link, "span.record-time"), "min-width", where))
                    - Cascade.px(css.winner(with(with(row("li.record-tile.meal-row"), "form.record-erase.meal-erase"),
                            "button.rbtn.delete-x.orb-x"), "width", where));
            assertThat(name).as("la colonna del nome a 360 punti").isGreaterThanOrEqualTo(136);
        }
        List<Cascade.El> more = with(with(card, "details.meal-more"), "summary");
        assertThat(Cascade.px(css.winner(more, "padding-left", Cascade.Context.PHONE)))
                .as("«e altri N» con il suo margine: la carta non ne ha più").isGreaterThanOrEqualTo(12);
    }

    /**
     * «e altri N» apre righe della stessa lista, e le righe di una lista si incolonnano: il binario delle
     * pieghe (16 punti a destra) metteva i segni e i nomi dei pasti più vecchi fuori colonna rispetto al
     * più nuovo, misurato a 360 (35 contro 51).
     */
    @Test
    @DisplayName("aperta «e altri N», le righe restano nella colonna del pasto sopra: niente binario")
    void theOlderMealsStayInColumn() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> fold = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-meals", "div.card.meal-card", "details.meal-more[open]");
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            Cascade.Winner padding = css.winner(fold, "padding-left", where);
            assertThat(padding == null ? 0 : Cascade.px(padding)).isZero();
            Cascade.Winner rail = css.winner(fold, "border-left", where);
            assertThat(rail == null ? "nessuno" : rail.value()).as("nessun binario").isIn("nessuno", "0", "none");
        }
    }

    @Test
    @DisplayName("la porta: il + alto quanto la riga e largo 44; senza, il collegamento prende la riga")
    void theDoor() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> tile = Cascade.chain("html", "body", "main.app-shell", "div#nutrition-door",
                "section.card.nutrition-door", "ul.record-list", "li.record-tile.body-row");
        List<Cascade.El> plus = with(tile, "a.orb-x.nutrition-door-add");
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(plus, "width", where))).isEqualTo(44);
            assertThat(css.winner(plus, "align-self", where).value()).isEqualTo("stretch");
            assertThat(css.winner(plus, "color", where).value()).isEqualTo("var(--accent-text)");
        }
        List<Cascade.El> alone = Cascade.chain("html", "body", "main.app-shell", "div#nutrition-door",
                "section.card.nutrition-door", "ul.record-list", "li.record-tile.body-row.nutrition-door-alone", "a.record-open");
        assertThat(Cascade.px(css.winner(alone, "padding-right", Cascade.Context.PHONE)))
                .as("senza + nessun posto tenuto a destra").isLessThanOrEqualTo(12);
        List<Cascade.El> icon = with(with(Cascade.chain("html", "body", "main.app-shell", "div#nutrition-door",
                "section.card.nutrition-door", "ul.record-list", "li.record-tile.body-row", "a.record-open"),
                "span.record-ico"), "svg.ico.ico-intake");
        assertThat(css.winner(icon, "--ico-tint", Cascade.Context.PHONE).value())
                .as("il segno del cibo nell'accento da leggere: --accent-3 con volt è quasi bianco").isEqualTo("var(--accent-text)");
        // Il «+» disegnato come lo disegna la casa, con due barre: il carattere del font sta un terzo di pixel
        // fuori centro (verifica delle regole, B5).
        List<Cascade.El> sign = with(plus, "span.nutrition-door-plus");
        assertThat(Cascade.px(css.winner(sign, "font-size", Cascade.Context.PHONE))).as("il glifo non si vede").isZero();
        for (String bar : List.of("::before", "::after")) {
            assertThat(css.winner(sign, "background", Cascade.Context.PHONE, bar).value()).as(bar).isEqualTo("currentColor");
            assertThat(css.winner(sign, "margin", Cascade.Context.PHONE, bar).value()).as(bar).isEqualTo("auto");
        }
        assertThat(Cascade.px(css.winner(sign, "width", Cascade.Context.PHONE, "::before")))
                .isEqualTo(Cascade.px(css.winner(sign, "height", Cascade.Context.PHONE, "::after")));
    }

    @Test
    @DisplayName("«Registra» e «Analizza foto»: hidden vince, e l'uno o l'altro è pieno")
    void theTwoSaves() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> form = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "dialog.checkin-dialog", "form.checkin-form.meal-form", "div.checkin-save-row");
        for (String button : List.of("button.btn.btn-primary.checkin-submit.meal-log-save[hidden]",
                "button.btn.btn-primary.checkin-submit.meal-analyse[hidden]")) {
            assertThat(css.winner(with(form, button), "display", Cascade.Context.PHONE).value()).as(button).isEqualTo("none");
        }
        String script = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/js/app.js"),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(script).as("scelta una foto, «Analizza foto» prende il posto di «Registra»")
                .contains("analyse.hidden = names.length === 0;")
                .contains("var send = form.querySelector('.meal-log-save');")
                .contains("if (send) send.hidden = names.length > 0;");
    }

    @Test
    @DisplayName("i comandi pieni della pagina alti almeno 44")
    void theCommands() throws IOException {
        Cascade css = Cascade.app();
        for (String command : List.of("a.btn.btn-primary.weight-new", "a.btn.btn-primary.meal-new")) {
            List<Cascade.El> chain = Cascade.chain("html", "body", "main.app-shell", command);
            assertThat(Cascade.px(css.winner(chain, "min-height", Cascade.Context.PHONE))).as(command)
                    .isGreaterThanOrEqualTo(44);
        }
        // «Indietro», su ogni pagina che non è della barra in basso: era alto 36 (verifica del browser, 26/09).
        // I margini negativi riprendono gli 8 punti in più, quindi la pagina sotto non si sposta: 42 in tutto,
        // com'era (36 - 4 + 10).
        List<Cascade.El> back = Cascade.chain("html", "body", "main.app-shell", "a.back-link");
        int height = Cascade.px(css.winner(back, "min-height", Cascade.Context.PHONE));
        assertThat(height).as("«Indietro» prende il dito").isGreaterThanOrEqualTo(44);
        assertThat(height + Cascade.px(css.winner(back, "margin-top", Cascade.Context.PHONE))
                + Cascade.px(css.winner(back, "margin-bottom", Cascade.Context.PHONE)))
                .as("e il titolo sotto resta dov'era").isEqualTo(42);
    }
}
