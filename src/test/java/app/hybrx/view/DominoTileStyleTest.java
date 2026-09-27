package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni riquadro è una tessera: faccia metallica, due pixel di spessore, luce e ombra.
 *
 * <p><b>Chiesto così:</b> <i>"dai ai box un effetto metallico, sopraelevato come tessere di un
 * domino, 4px di spessore, illuminazione e ombre realistiche, le card devono essere tutte così,
 * mettilo come regola"</i>. La regola a parole sta in {@code CLAUDE.md}; questa è la metà che non
 * si può dimenticare.
 *
 * <p><b>E dal 27/09 la tessera dei riquadri è di mosaico</b> (Luca): <i>«I box non interagibili devono
 * avere effetto metallico, superficie piatta stile tessera mosaico, bordo spessore 4px e ombreggiatura
 * e illuminazione coerente»</i>. La faccia è piatta; bombata e con un fianco più spesso è quella dei
 * bottoni ({@code ButtonDominoStyleTest}), perché un riquadro non si preme. E lo stesso giorno gli
 * spessori (Luca): <i>«Bottoni principali 4px spessore, schede ecc 2px»</i> - il fianco dei riquadri
 * passa da quattro a due.
 *
 * <p>La macchina c'era già — {@code --metal-face}, {@code --lift-edge}, {@code --edge-lit},
 * {@code --shadow-card} — e non si vedeva: la faccia della carta era {@code --surface-2}
 * (<i>#0e1625</i>) su un fondo <i>#0b1220</i>, cioè lo stesso colore a occhio, e il fianco scuro
 * cadeva fra due cose scure. Il rilievo esisteva nel foglio di stile e non nel disegno, che è il
 * modo in cui un difetto di questo tipo sopravvive: <b>rende</b>.
 *
 * <p>Quindi qui si asserisce la forma, e la si guarda con un browser prima di tenerla. Le due cose
 * insieme: il test tiene i numeri, il rendering dice se i numeri sono quelli giusti.
 */
class DominoTileStyleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String regola(String css, String selettore) {
        int inizio = css.indexOf(selettore);
        assertThat(inizio).as("il selettore «%s» c'è", selettore).isGreaterThanOrEqualTo(0);
        return css.substring(inizio, css.indexOf('}', inizio));
    }

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    /** I riquadri che non si premono: la carta, le caselle dei numeri, le caselle di un foglio. */
    private static final List<List<Cascade.El>> RIQUADRI = List.of(
            Cascade.chain("html", "body", "main.app-shell", "section.card"),
            Cascade.chain("html", "body", "main.app-shell", "div.card", "div.metric-grid", "div.metric"),
            Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog", "div.tiles", "div.tile"));

    /**
     * La carta, la casella dei numeri e la casella di un foglio sono tessere di mosaico: faccia metallica
     * piatta, il filo di luce, il fianco da due e l'ombra - chiesto alla cascata, nei due temi, perché
     * una regola scritta dopo, o una del tema chiaro, che rimette il fianco da tre resterebbe invisibile a
     * una prova che cerca «una regola con…». Le caselle avevano il fianco da tre ({@code --lift-edge-sm}, uscito)
     * fino al 27/09: <i>«I box non interagibili devono avere effetto metallico, superficie piatta stile
     * tessera mosaico, bordo spessore 4px»</i>; e dallo stesso giorno il fianco è da due: <i>«schede ecc
     * 2px»</i>.
     */
    @Test
    @DisplayName("ogni riquadro è una tessera: faccia piatta, filo di luce, fianco da 2px e ombra, nei due temi")
    void theCardIsATile() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        for (List<Cascade.El> riquadro : RIQUADRI) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(riquadro) : riquadro;
                String dove = riquadro.get(riquadro.size() - 1) + (chiaro ? " in chiaro" : " in scuro");

                assertThat(sheet.winner(chain, "background", Cascade.Context.PHONE).value())
                        .as("la faccia metallica di %s", dove).isEqualTo("var(--metal-face)");
                Cascade.Winner ombre = sheet.winner(chain, "box-shadow", Cascade.Context.PHONE);
                assertThat(ombre.value().replaceAll("\\s+", " "))
                        .as("il filo di luce, il fianco da due e l'ombra, in quest'ordine: %s (vince «%s»)",
                                dove, ombre.selector())
                        .startsWith("var(--edge-lit), var(--lift-edge),")
                        .doesNotContain("--lift-edge-")
                        .doesNotContain("--button-");
                assertThat(sheet.inherited(chain, "--solid", Cascade.Context.PHONE))
                        .as("un --solid suo, altrimenti faccia e fianco leggono quello della pagina: %s", dove)
                        .isNotNull();
            }
        }
    }

    /**
     * Piatta, stile tessera di mosaico: la faccia non si spegne più verso il basso e non ha una fascia di
     * luce. Resta la spazzolatura, che è il metallo, e sotto il colore del riquadro. La bombatura è dei
     * bottoni: una faccia che si volta dice «premimi», e un riquadro non si preme.
     */
    @Test
    @DisplayName("la faccia dei riquadri è piatta: spazzolata, senza fascia di luce né spegnimento")
    void theBoxFaceIsFlat() throws IOException {
        String css = css();
        for (boolean light : new boolean[] {false, true}) {
            String faccia = ButtonDominoStyleTest.token(ButtonDominoStyleTest.perElementBlock(css, light), "--metal-face");
            assertThat(faccia).as("metallo: la spazzolatura").contains("repeating-linear-gradient(");
            assertThat(faccia).as("nessuna bombatura").doesNotContain("radial-gradient(");
            assertThat(faccia.split("(?<!repeating-)linear-gradient\\(", -1).length - 1)
                    .as("una sola sfumatura lineare, il colore pieno: niente fascia di luce né spegnimento in «%s»", faccia)
                    .isEqualTo(1);
            assertThat(faccia).endsWith("linear-gradient(var(--solid), var(--solid))");
        }
    }

    /** Il filo di luce prende il bordo alto e quello sinistro: la luce viene da lì, come per il taglio dei bottoni. */
    @Test
    @DisplayName("il filo di luce prende il bordo alto e quello sinistro, nei due temi")
    void theLitEdgeFacesTheLight() throws IOException {
        String css = css();
        for (boolean light : new boolean[] {false, true}) {
            assertThat(ButtonDominoStyleTest.token(ButtonDominoStyleTest.rootBlock(css, light), "--edge-lit"))
                    .startsWith("inset 1px 1px 0 rgba(255, 255, 255,");
        }
    }

    /**
     * La faccia è più chiara del piano su cui poggia, altrimenti non c'è nessuna tessera.
     *
     * <p>È la condizione che mancava: {@code --surface-2} e {@code --bg} sono due scuri che a occhio
     * sono lo stesso, e un fianco scuro fra due scuri non è uno spessore. Qui si confronta la
     * luminosità dei due colori del tema notturno, che è un fatto sui valori e non sulla frase che
     * li descrive.
     */
    @Test
    @DisplayName("la faccia della tessera è più chiara della pagina")
    void theFaceIsLighterThanThePage() throws IOException {
        String css = css();
        String usato = valore(regola(css, ".card {"), "--solid");
        assertThat(usato).as("la carta dichiara il proprio --solid").isNotNull();

        String nome = usato.replaceAll(".*var\\(\\s*(--[\\w-]+)\\s*\\).*", "$1");
        int faccia = luminosita(coloreDiRadice(css, nome));
        int pagina = luminosita(coloreDiRadice(css, "--bg"));

        assertThat(faccia)
                .as("la faccia (%s) deve staccarsi dal fondo: senza, il fianco cade fra due cose"
                        + " dello stesso colore e il rilievo resta solo nel foglio di stile", nome)
                .isGreaterThan(pagina + 8);
    }

    /**
     * Due gradini, e l'ultimo a due pixel: lo spessore chiesto, in tutti e due i temi.
     *
     * <p>Il numero è nella richiesta — era <i>"4px di spessore"</i>, e dal 27/09 <i>«schede ecc
     * 2px»</i> — quindi è il numero che si asserisce. E si asserisce in tutte e due le rampe, perché
     * un tema con un gradino e l'altro con due è la stessa applicazione con due spessori.
     */
    @Test
    @DisplayName("il fianco è di due gradini e arriva a 2px, in tutti e due i temi")
    void theSideIsTwoPixelsThick() throws IOException {
        String css = css();
        Matcher rampe = Pattern.compile("--lift-edge:\\s*([^;]+);").matcher(css);

        int trovate = 0;
        while (rampe.find()) {
            String rampa = rampe.group(1);
            trovate++;
            assertThat(rampa.split("px 0 0", -1).length - 1)
                    .as("la rampa «%s» non ha due gradini", rampa.trim())
                    .isEqualTo(2);
            assertThat(rampa)
                    .as("l'ultimo gradino porta lo spessore a due pixel")
                    .contains("2px 2px 0 0");
            assertThat(rampa).as("manca il gradino a 1px").contains("1px 1px 0 0");
        }
        assertThat(trovate).as("le due rampe, una per tema").isEqualTo(2);
    }

    /**
     * Una tessera sopra a un'altra tessera prende un gradino di chiaro.
     *
     * <p>Senza, le due facce sono lo stesso colore e quella dentro sparisce in quella fuori — che è
     * il caso di ogni esercizio dentro alla scheda, cioè la schermata in cui si passa più tempo, e
     * quella da cui è arrivata la segnalazione.
     */
    @Test
    @DisplayName("una carta dentro a una carta ha una faccia sua")
    void anestedCardHasItsOwnFace() throws IOException {
        assertThat(regola(css(), ".card .card {"))
                .as("la faccia della tessera interna")
                .contains("--solid:");
    }

    private static String valore(String regola, String proprieta) {
        Matcher m = Pattern.compile(Pattern.quote(proprieta) + "\\s*:\\s*([^;]+)").matcher(regola);
        return m.find() ? m.group(1).trim() : null;
    }

    /** Il valore che il tema notturno dà a un token, letto dalla radice. */
    private static String coloreDiRadice(String css, String token) {
        Matcher m = Pattern.compile(Pattern.quote(token) + ":\\s*(#[0-9a-fA-F]{6})").matcher(css);
        assertThat(m.find()).as("«%s» è dichiarato come esadecimale", token).isTrue();
        return m.group(1);
    }

    /** Quanta luce porta un colore, nei pesi con cui la vede un occhio. */
    private static int luminosita(String esadecimale) {
        int r = Integer.parseInt(esadecimale.substring(1, 3), 16);
        int g = Integer.parseInt(esadecimale.substring(3, 5), 16);
        int b = Integer.parseInt(esadecimale.substring(5, 7), 16);
        return (299 * r + 587 * g + 114 * b) / 1000;
    }
}
