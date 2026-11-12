package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La barra «Salva» non copre la scelta che l'ha fatta comparire</b> (verifica del browser del taglio 7,
 * difetto 1, 27/09).
 *
 * <p><b>Prima.</b> Su {@code /coach}, senza scorrere e con l'avviso del profilo in cima, le pillole di
 * «Alimentazione» stavano a 642-686 punti (390) e a 662-706 (360); il primo tocco scopriva la barra a
 * 630-686, sopra di loro. Chi cambiava idea e toccava «Severo» toccava «Salva modifiche», e salvava la scelta
 * che stava cambiando; a 360 le tre pillole erano sotto il corpo della barra, e il tocco non faceva niente.
 * E in fondo alla pagina l'ultimo comando restava fuori dalla barra solo perché le righe del piè di pagina
 * sono più alte di lei: il piè tiene lo spazio della barra in basso, non quello della barra «Salva».
 *
 * <p><b>Ora.</b> Quando la barra compare la prima volta, se la scelta toccata (una pillola, una casella, un
 * menu) sta sotto di lei la pagina sale quanto basta a lasciarla sopra, subito e una volta sola; e finché la
 * barra c'è la fine della pagina tiene anche il suo spazio, così ogni comando si porta sopra di lei. Il dito
 * sul banco, a 360 e 390 con l'avviso del profilo, è nel registro delle correzioni; qui la cascata per lo
 * spazio, e la guardia sul sorgente per l'ordine e le condizioni dello script ({@link ScriptSource}).
 */
class TheSaveBarCoversNoChoiceTest {

    /** La classe che lo script mette sul {@code body} quando la barra compare, e che il foglio legge. */
    private static final String SHOWN = "has-save-float";

    @Test
    @DisplayName("alla prima comparsa lo script segna la pagina e porta la scelta toccata sopra la barra")
    void theRevealKeepsTheChoiceAbove() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String reveal = ScriptSource.function(code, "reveal");
        assertThat(reveal).as("la funzione che scopre la barra").isNotEmpty();

        int unhide = reveal.indexOf("bar.hidden = false");
        int mark = reveal.indexOf("document.body.classList.add('" + SHOWN + "')");
        int keep = ScriptSource.at(reveal, "keepAbove\\(\\s*bar\\s*,\\s*field\\s*\\)");
        assertThat(unhide).as("la barra si scopre").isPositive();
        assertThat(ScriptSource.at(reveal, "bar\\.dataset\\.watch\\s*===\\s*owner\\s*&&\\s*bar\\.hidden"))
                .as("solo la prima volta: una barra già in vista non sposta più la pagina").isPositive()
                .isLessThan(unhide);
        assertThat(mark).as("la pagina segnata, perché il foglio le dia lo spazio della barra").isGreaterThan(unhide);
        assertThat(keep).as("e la scelta portata sopra dopo, con la barra già al suo posto").isGreaterThan(mark);

        String keepAbove = ScriptSource.function(code, "keepAbove");
        assertThat(ScriptSource.at(keepAbove, "type\\s*===\\s*'radio'")).as("una pillola").isPositive();
        assertThat(ScriptSource.at(keepAbove, "type\\s*===\\s*'checkbox'")).as("una casella").isPositive();
        assertThat(ScriptSource.at(keepAbove, "bar\\.getBoundingClientRect\\(\\)\\.top"))
                .as("misurata contro il bordo alto della barra").isPositive();
        assertThat(ScriptSource.at(keepAbove, "if\\s*\\(\\s*\\w+\\s*>\\s*0\\s*\\)\\s*\\{?\\s*window\\.scrollBy\\("))
                .as("e la pagina sale solo se la scelta è davvero sotto").isPositive();
        assertThat(keepAbove).as("subito: una salita animata lascia la barra sopra la scelta per mezzo secondo")
                .contains("behavior: 'instant'");
    }

    @Test
    @DisplayName("con la barra in vista, la fine della pagina tiene anche il suo spazio")
    void thePageEndsAboveTheBar() throws IOException {
        Cascade sheet = Cascade.app();
        List<Cascade.El> footer = Cascade.chain("body." + SHOWN, "footer.site-footer");
        List<Cascade.El> bar = Cascade.chain("body." + SHOWN, "div.save-float");
        List<Cascade.El> button = Cascade.chain("body." + SHOWN, "div.save-float", "button.btn.btn-primary.btn-small");
        for (Cascade.Context context : List.of(Cascade.Context.PHONE, new Cascade.Context(390, true, false))) {
            int offset = pixels(sheet.winner(bar, "bottom", context));
            int height = 2 * Cascade.px(sheet.winner(bar, "padding-top", context))
                    + Cascade.px(sheet.winner(button, "min-height", context)) + 2;
            Cascade.Winner reserve = sheet.winner(footer, "padding-bottom", context);
            assertThat(reserve.value()).as("%s: sopra la barra in basso, come il piè di sempre", context)
                    .contains("var(--bar-h)");
            assertThat(pixels(reserve)).as("%s: la barra «Salva» sta a %d punti sopra quella in basso ed è alta %d",
                    context, offset, height).isGreaterThanOrEqualTo(offset + height + 8);
            assertThat(pixels(sheet.winner(Cascade.chain("body", "footer.site-footer"), "padding-bottom", context)))
                    .as("%s: e senza la barra lo spazio di sempre", context).isLessThan(offset + height);
        }
    }

    /** La somma dei punti scritti in un {@code calc()}, fuori dai valori di ripiego delle variabili. */
    private static int pixels(Cascade.Winner winner) {
        assertThat(winner).isNotNull();
        String value = winner.value().replaceAll("var\\([^()]*\\)", "").replaceAll("env\\([^()]*\\)", "");
        int sum = 0;
        Matcher px = Pattern.compile("(-?\\d+)px").matcher(value);
        while (px.find()) {
            sum += Integer.parseInt(px.group(1));
        }
        return sum;
    }
}
