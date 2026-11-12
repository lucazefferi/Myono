package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * Il testo di una nota non passa sotto la penna e la X, e sotto di loro ha tutta la larghezza.
 *
 * <p>Luca, 04/10, con un riassunto a 360 punti che scorreva sotto la penna: <i>«il testo del riassunto non deve
 * toccare le icone cancella e modo a destra, e il testo deve essere espandibile»</i>. La causa era nella cascata: il
 * margine di 54 punti che lasciava il posto alla penna lo batteva la regola di gruppo delle righe, scritta dopo con lo
 * stesso peso. Quindi qui si chiede alla cascata chi vince, non a una regola: le icone nell'angolo in alto a destra,
 * fuori dal flusso; un segnaposto che galleggia a destra del testo, largo e alto quanto loro; e la piega che taglia
 * con {@code overflow: clip}, che non apre un contesto di formattazione - con {@code hidden} il testo starebbe tutto
 * accanto al segnaposto, stretto su ogni riga. La geometria vera la misura il browser (controllo-ui, 04/10).
 */
class TheNoteTextGoesRoundTheIconsTest {

    private static final Context PHONE = Context.PHONE;
    private static final List<El> ROW = Cascade.chain("html", "body", "main.app-shell", "div#memory-list",
            "section.memory-summaries", "ul.record-list", "li.record-tile.memory-row.has-edit");

    private static List<El> with(List<El> chain, String... more) {
        List<El> all = new ArrayList<>(chain);
        for (String one : more) {
            all.add(El.of(one));
        }
        return all;
    }

    private static String value(Cascade css, List<El> el, String property) {
        return value(css, el, property, null);
    }

    private static String value(Cascade css, List<El> el, String property, String pseudo) {
        Cascade.Winner winner = css.winner(el, property, PHONE, pseudo);
        return winner == null ? null : winner.value();
    }

    /** Il numero di punti davanti a «+ var(--destructive-gap)» in un calc, o il numero di punti da solo. */
    private static int pointsBeforeTheGap(String value) {
        Matcher calc = Pattern.compile("calc\\((\\d+)px \\+ var\\(--destructive-gap\\)\\)").matcher(value);
        assertThat(calc.matches()).as("«%s» con l'aria della X", value).isTrue();
        return Integer.parseInt(calc.group(1));
    }

    @Test
    @DisplayName("penna e X fuori dal flusso in alto a destra, e il segnaposto del testo copre il loro angolo")
    void theTextLeavesTheCornerToTheIcons() throws IOException {
        Cascade css = Cascade.app();
        List<El> x = with(ROW, "form.record-erase");
        List<El> pen = with(ROW, "a.memory-row-edit");
        List<El> open = with(ROW, "div.record-open");
        List<El> text = with(open, "span.record-head", "span.memory-row-text");

        assertThat(value(css, ROW, "position")).isEqualTo("relative");
        assertThat(value(css, x, "position")).as("la X non toglie una colonna al testo").isEqualTo("absolute");
        assertThat(value(css, pen, "position")).isEqualTo("absolute");
        assertThat(value(css, pen, "top")).isEqualTo("6px");

        // Da destra: la X larga 44 con 4 di margine (48), l'aria, la penna larga 44; il testo finisce al margine
        // destro del suo blocco. Il segnaposto deve coprire tutto, e qualche punto in più.
        int penFromTheRight = pointsBeforeTheGap(value(css, pen, "right"));
        int penWidth = Cascade.px(css.winner(pen, "width", PHONE));
        int textEndsAt = Cascade.px(css.winner(open, "padding-right", PHONE));
        int spacer = pointsBeforeTheGap(value(css, text, "width", "::before"));
        assertThat(value(css, text, "float", "::before")).isEqualTo("right");
        assertThat(spacer).as("il segnaposto copre penna, aria e X").isGreaterThanOrEqualTo(penFromTheRight + penWidth - textEndsAt);

        // In altezza: le icone finiscono a 6 + 44 dal bordo alto della tessera, il testo comincia dopo il margine
        // del suo blocco e il filo della tessera.
        int textStartsAt = Cascade.px(css.winner(open, "padding-top", PHONE)) + 1;
        int iconsEndAt = 6 + Cascade.px(css.winner(pen, "height", PHONE));
        assertThat(Cascade.px(css.winner(text, "height", PHONE, "::before")))
                .as("il segnaposto è alto quanto le icone").isGreaterThanOrEqualTo(iconsEndAt - textStartsAt);
    }

    @Test
    @DisplayName("la piega taglia il testo senza aprire un contesto di formattazione")
    void theFoldClipsWithoutABlockOfItsOwn() throws IOException {
        Cascade css = Cascade.app();
        List<El> folded = with(ROW, "div.record-open", "span.record-head", "details.memory-row-fold",
                "summary.memory-row-text", "span.record-what");

        assertThat(value(css, folded, "overflow")).as("hidden metterebbe tutto il testo accanto al segnaposto")
                .isEqualTo("clip");
        assertThat(value(css, folded, "max-height")).isEqualTo("calc(1.4em * 4)");
        assertThat(value(css, folded, "display")).isEqualTo("block");
    }
}
