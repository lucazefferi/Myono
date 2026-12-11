package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La casella del mese: la sagoma al centro, il numero del giorno in un angolo.
 *
 * <p><b>Chiesto così:</b> <i>«L'icona della disciplina deve essere centrata e il giorno del mese
 * decentrato, così le icone sono compresse male.»</i>
 *
 * <p>Erano in colonna, una sopra l'altra: due righe dentro a un quadrato da trentaquattro pixel
 * vuol dire che nessuna delle due ne ha più di sedici, e la sagoma — che è la cosa che si guarda —
 * ne prendeva quattordici.
 *
 * <p><b>E sotto c'era un difetto vero</b>, che è quello che questo file esiste per non far tornare:
 * la regola della stella delle date segnate era scritta {@code .agenda-month-cell .ico}, cioè su
 * <em>qualunque</em> icona dentro alla casella — sagome delle discipline comprese. Delle sue due
 * dichiarazioni in conflitto, la regola delle sagome più in giù rifaceva solo la <b>misura</b>: il
 * {@code position: absolute; left: 3px; top: 3px} restava addosso a ogni disciplina, che finiva
 * inchiodata all'angolo invece di stare al centro. Non si vedeva come un errore di CSS — si vedeva
 * come icone piccole e storte.
 *
 * <p><b>Il resto si verifica guardandolo</b>, ed è stato guardato: reso in Chromium dentro a un
 * riquadro largo quanto la carta sul telefono più stretto (292 a 360, 322 a 390), con una, due e
 * tre discipline sulla stessa griglia. Misurato lì: <b>zero sagome fuori dalla propria casella</b>
 * a tutte e due le larghezze. A undici pixel le tre in fila ne facevano trentasette contro i
 * trentaquattro della casella e uscivano dai bordi — dove il riquadro è già finito, quindi a occhio
 * la casella sembrava solo un po' piena.
 */
class TheMonthCellPutsTheIconInTheMiddleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** Il foglio senza i suoi commenti: qui sotto si cercano regole, non spiegazioni di regole. */
    private static String foglio() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", " ");
    }

    private static String regola(String selettore) throws IOException {
        String css = foglio();
        int da = css.indexOf("\n" + selettore + " {");
        assertThat(da).as("la regola " + selettore).isGreaterThan(0);
        return css.substring(da, css.indexOf("}", da));
    }

    /**
     * Dall'11/12 la stella d'angolo non c'è più: il segno di una data (la T, la bandiera, la stella) è uno per casella, nel suo
     * angolo in basso a destra, e solo lui sta appeso a un angolo. Una regola su un discendente qualunque della casella le
     * inchioderebbe di nuovo tutte.
     */
    @Test
    @DisplayName("il segno di una data sta sulla sua sagoma, e nessuna regola inchioda le sagome all'angolo")
    void theStarRuleDoesNotReachTheSportIcons() throws IOException {
        String css = foglio();

        assertThat(css)
                .as("un discendente qualunque prende anche le discipline, e le inchioda all'angolo")
                .doesNotContain(".agenda-month-cell .ico {").doesNotContain(".agenda-month-cell > * > .ico {");
        assertThat(regola(".agenda-month-sports > .agenda-month-sign"))
                .as("il segno, uno per casella, e' l'unico appeso: in basso a destra").contains("position: absolute")
                .contains("right: 3px").contains("bottom: 3px");
        assertThat(regola(".agenda-month-sport .ico"))
                .as("e la sagoma dichiara di non stare appesa a un angolo, qualunque cosa le"
                        + " arrivi addosso da sopra")
                .contains("position: static");
    }

    /** Il numero esce dal flusso e va nell'angolo; la sagoma resta sola al centro. */
    @Test
    @DisplayName("il numero sta in un angolo, e non divide piu' la casella con la sagoma")
    void theDayNumberStepsAside() throws IOException {
        String numero = regola(".agenda-month-num");

        assertThat(numero)
                .as("fuori dal flusso, in alto a sinistra")
                .contains("position: absolute")
                .contains("top:")
                .contains("left:");
        // Sul foglio e non su una regola sola: il selettore compare due volte - la regola di base
        // e quella che le toglie il riempimento - e quello che conta e' che NESSUNA delle due la
        // rimetta in colonna. Un ritaglio sulla prima sarebbe verde anche con la seconda storta.
        assertThat(foglio())
                .as("e la casella non e' piu' divisa in due righe")
                .doesNotContainPattern(
                        "\\.agenda-month-cell > \\*[^{]*\\{[^}]*flex-direction:\\s*column");
    }

    /**
     * Le misure che la resa ha deciso. Non il valore per il valore: <b>la proprietà</b> — la sagoma
     * sola è la più grande, e più ce ne sono più si stringono, perché è quello che le tiene dentro
     * alla casella.
     */
    @Test
    @DisplayName("una sagoma e' grande, due si stringono, tre di piu'")
    void moreIconsMeanSmallerIcons() throws IOException {
        int una = larghezza(regola(".agenda-month-sport .ico"));
        int due = larghezza(regola(
                ".agenda-month-sports:has(.agenda-month-sport:nth-child(2)) .agenda-month-sport .ico"));
        int tre = larghezza(regola(
                ".agenda-month-sports:has(.agenda-month-sport:nth-child(3)) .agenda-month-sport .ico"));

        assertThat(una).as("da sola ha tutta la casella").isGreaterThan(due);
        assertThat(due).isGreaterThan(tre);
        // La casella su un telefono da 360 e' un quadrato da 34, e tre sagome con due stacchi da
        // due devono starci dentro. Il conto e' la ragione del numero, non il numero.
        assertThat(tre * 3 + 4)
                .as("tre sagome e due stacchi dentro ai 34 pixel della casella piu' stretta")
                .isLessThanOrEqualTo(34);
    }

    private static int larghezza(String regola) {
        var m = java.util.regex.Pattern.compile("width:\\s*(\\d+)px").matcher(regola);
        assertThat(m.find()).as("la regola dichiara una larghezza").isTrue();
        return Integer.parseInt(m.group(1));
    }
}
