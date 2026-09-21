package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni riquadro è una tessera: faccia metallica, quattro pixel di spessore, luce e ombra.
 *
 * <p><b>Chiesto così:</b> <i>"dai ai box un effetto metallico, sopraelevato come tessere di un
 * domino, 4px di spessore, illuminazione e ombre realistiche, le card devono essere tutte così,
 * mettilo come regola"</i>. La regola a parole sta in {@code CLAUDE.md}; questa è la metà che non
 * si può dimenticare.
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

    @Test
    @DisplayName("la carta è una tessera: faccia, spessore, filo di luce e ombra")
    void theCardIsATile() throws IOException {
        String regola = regola(css(), ".card {");

        assertThat(regola)
                .as("la faccia metallica")
                .contains("background: var(--metal-face)")
                .as("il filo di luce sul bordo alto, il fianco e l'ombra, in quest'ordine")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-card)")
                .as("e un --solid suo, altrimenti faccia e fianco leggono quello della pagina")
                .contains("--solid:");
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
     * Quattro gradini, e l'ultimo a quattro pixel: lo spessore chiesto, in tutti e due i temi.
     *
     * <p>Il numero è nella richiesta — <i>"4px di spessore"</i> — quindi è il numero che si
     * asserisce. E si asserisce in tutte e due le rampe, perché un tema con tre gradini e l'altro
     * con quattro è la stessa applicazione con due spessori.
     */
    @Test
    @DisplayName("il fianco è di quattro gradini e arriva a 4px, in tutti e due i temi")
    void theSideIsFourPixelsThick() throws IOException {
        String css = css();
        Matcher rampe = Pattern.compile("--lift-edge:\\s*([^;]+);").matcher(css);

        int trovate = 0;
        while (rampe.find()) {
            String rampa = rampe.group(1);
            trovate++;
            assertThat(rampa.split("px 0 0", -1).length - 1)
                    .as("la rampa «%s» non ha quattro gradini", rampa.trim())
                    .isEqualTo(4);
            assertThat(rampa)
                    .as("l'ultimo gradino porta lo spessore a quattro pixel")
                    .contains("4px 4px 0 0");
            for (String passo : new String[] {"1px 1px", "2px 2px", "3px 3px"}) {
                assertThat(rampa).as("manca il gradino a %s", passo).contains(passo);
            }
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
