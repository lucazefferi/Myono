package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due attività fatte nello stesso giorno si vedono come due, e si vede che sono dello stesso giorno.
 *
 * <p><b>Segnalato così:</b> <i>"pallino colorato su entrambe le icone delle attività completate"</i>
 * — e poi, guardandolo: <i>"anzi, le altre attività completate mettile in un cerchio attorno, stesso
 * colore del pallino, collegato da una linea al pallino, per far capire che sono collegate"</i>.
 *
 * <p>Il giorno ha <b>un</b> cerchio pieno — la disciplina principale — e le altre stavano sotto come
 * sagome nude: due attività fatte lo stesso giorno si leggevano come una fatta e una no.
 *
 * <p>La seconda richiesta dice perché riempirle tutte non andava bene: <b>due pieni identici sono due
 * giorni, non un giorno con due cose dentro.</b> Il contorno dice «stessa famiglia», la linea dice
 * «stessa giornata». E il pieno resta il segno del giorno, uno per colonna: se lo prendessero in tre,
 * la colonna perderebbe il suo punto di lettura.
 *
 * <p><b>Perché qui si fa della geometria invece di fissare i numeri.</b> La forma è passata per
 * quattro giri di correzioni — <i>"smussa gli spigoli"</i>, <i>"intendevo stondare così"</i>,
 * <i>"strozzatura simmetrica tra sopra e sotto"</i>, <i>"più raccordo, zero spigolo, deve essere una
 * curva unica"</i> — e ogni giro ha cambiato tutti i numeri insieme, perché dipendono l'uno
 * dall'altro. Un test che fissa <i>height: 13px</i> si rompe da solo al giro dopo su una cosa che non
 * lo riguarda, e il modo più economico di rifarlo verde è cancellare l'asserzione: è così che una
 * regola scritta una volta sparisce. Qui si verifica la <b>proprietà</b> — il raccordo è tangente,
 * la vita cade a metà del vuoto, l'anello è spesso quanto la barra — e i numeri si ricavano dalle
 * misure che stanno nel foglio di stile.
 */
class BothDoneShowTogetherTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutCodeComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il corpo di una regola, commenti tolti: il primo {@code }} dopo la sua apertura. */
    private static String rule(String css, String selector) {
        int at = css.indexOf(selector);
        assertThat(at).as("manca la regola " + selector).isNotNegative();
        return css.substring(at, css.indexOf('}', at));
    }

    private static double px(String block, String pattern) {
        Matcher found = Pattern.compile(pattern).matcher(block);
        assertThat(found.find()).as("in questa regola manca " + pattern).isTrue();
        return Double.parseDouble(found.group(1));
    }

    private static List<Double> allPx(String block, String pattern) {
        Matcher found = Pattern.compile(pattern).matcher(block);
        List<Double> numbers = new ArrayList<>();
        while (found.find()) {
            numbers.add(Double.parseDouble(found.group(1)));
        }
        return numbers;
    }

    @Test
    @DisplayName("una disciplina fatta porta la sua classe, e non è quella della saltata")
    void aDoneDisciplineIsMarked() throws IOException {
        assertThat(read(STRIP).replaceAll("(?s)<!--.*?-->", ""))
                .contains("${sport.missed()} ? 'week-sport-missed'")
                .contains("(${sport.done()} ? 'week-sport-done' : '')");
    }

    /**
     * Il selettore passa dal genitore, e non è stile: la regola che riguarda questa voce è scritta su
     * {@code .week-sport > .week-sport-item}, che vale due classi — una sola non la batte. Visto
     * rendendo: la linea c'era e il cerchio no.
     *
     * <p>E l'anello è dipinto dal <b>fondo</b>, fino al bordo esterno. Il bordo qui è largo 1,5 pixel
     * e non è decorativo: esiste trasparente su tutte le voci per pareggiare i riquadri interni, ed è
     * ciò che fa cadere le due spunte sulla stessa verticale. Ingrossarlo sposterebbe l'ancoraggio
     * della spunta di mezzo pixel, cioè scioglierebbe proprio la cosa che quel bordo serve a tenere.
     * Un fondo dipinge senza occupare — e, a differenza di un'ombra interna, arriva al bordo esterno:
     * è ciò che gli dà <i>"lo stesso diametro del pallino sopra"</i>.
     */
    @Test
    @DisplayName("il contorno si accende davvero, senza toccare la scatola e largo quanto il pallino")
    void theRingActuallyWins() throws IOException {
        String css = withoutCodeComments(read(CSS));

        assertThat(css)
                .as("due classi come la regola del genitore, se no non vince")
                .contains(".week-sport > .week-sport-done {");
        String block = rule(css, ".week-sport > .week-sport-done {");
        assertThat(block)
                .contains("border-radius: 50%")
                .as("alta quanto il cerchio, se no e' un'ellisse")
                .contains("height: var(--week-disc)")
                .as("dipinto dal fondo fino al bordo ESTERNO: e' cio' che gli da' il diametro del"
                        + " pallino sopra. Dentro il riquadro di riempimento - un'ombra interna, un"
                        + " gradiente senza border-box - torna tre pixel piu' stretto.")
                .contains("border-box");
        assertThat(block)
                .as("e la larghezza del bordo resta quella di tutte le voci")
                .doesNotContain("border-width");
    }

    /**
     * <i>"Spessore cerchio uguale a spessore linea che li collega."</i> Le due misure stanno in due
     * regole diverse — l'anello nel gradiente della voce, la barra nel gradiente del raccordo — e
     * niente, nel foglio di stile, le tiene in pari. Le tiene in pari questo test.
     */
    @Test
    @DisplayName("l'anello è spesso quanto la barra che lo lega al pallino")
    void theRingIsAsThickAsTheLine() throws IOException {
        String css = withoutCodeComments(read(CSS));

        double ring = px(rule(css, ".week-sport > .week-sport-done {"),
                "transparent calc\\(100% - ([0-9.]+)px\\)");
        double bar = px(rule(css, ".week-day.day-done .week-sport-done::before {"),
                "linear-gradient\\(currentColor, currentColor\\) 50% 100% / ([0-9.]+)px");

        assertThat(ring).as("anello e barra, stessa misura").isEqualTo(bar);
    }

    /**
     * La linea solo dentro un giorno con il cerchio pieno: senza, salirebbe verso una sagoma vuota e
     * direbbe che sono collegate a qualcosa che non è successo.
     */
    @Test
    @DisplayName("la linea lega la sagoma al pallino, e solo dove il pallino c'è")
    void theLineOnlyRunsWhereThereIsADotToRunTo() throws IOException {
        String css = withoutCodeComments(read(CSS));

        assertThat(css).contains(".week-day.day-done .week-sport-done::before {");
        assertThat(rule(css, ".week-day.day-done .week-sport-done::before {"))
                .contains("position: absolute")
                .as("sale verso il cerchio, non scende")
                .containsPattern("top: -[0-9.]+px");
    }

    /**
     * <i>"Quando passano in settimana scorsa deve essere grigio come il pallino."</i>
     *
     * <p>Una settimana passata perde il colore: il cerchio si svuota e diventa inchiostro, e c'è già
     * una regola che lo fa per il pallino, per la spunta e per le discipline. La catena era l'unica
     * cosa rimasta rosa in una colonna tutta grigia — con l'anello acceso diceva «questa è di
     * adesso» di un giorno di otto giorni fa.
     *
     * <p>Il rimedio non è un'altra regola per la settimana passata: è far dipingere anello e raccordo
     * con <b>currentColor</b>. Quella regola cambia il <i>colore</i> della voce, non il suo fondo —
     * scritto {@code var(--accent)} dentro il gradiente non poteva arrivarci, scritto currentColor ci
     * arriva senza sapere che esiste una catena. E ci arriverà anche la prossima regola che spegne
     * una colonna, che è il punto: le regole che spengono sono tre e nessuna sa di questa forma.
     */
    @Test
    @DisplayName("la catena si spegne con la colonna: dipinge con currentColor, non con l'accento")
    void theChainFollowsTheColumnItIsIn() throws IOException {
        String css = withoutCodeComments(read(CSS));

        String ring = rule(css, ".week-sport > .week-sport-done {");
        String line = rule(css, ".week-day.day-done .week-sport-done::before {");

        assertThat(ring)
                .as("l'accento sta sul colore della voce: i figli dichiarano il loro, quindi tinge"
                        + " anello e raccordo e nient'altro")
                .contains("color: var(--accent)");
        assertThat(ring.substring(ring.indexOf("background:")))
                .as("l'anello dipinge con il colore della voce")
                .contains("currentColor")
                .doesNotContain("var(--accent)");
        assertThat(line.substring(line.indexOf("background:")))
                .as("e il raccordo pure, se no la meta' di sopra resta rosa")
                .contains("currentColor")
                .doesNotContain("var(--accent)");

        assertThat(css)
                .as("la regola che spegne la colonna passata passa dalle voci: e' quella che la"
                        + " catena segue")
                .contains(".week-panel[data-week-offset^=\"-\"] .week-day .week-sport-item");
    }

    /**
     * <i>"Strozzatura simmetrica tra sopra e sotto."</i> La vita deve cadere <b>a metà del vuoto</b>
     * fra i due cerchi, e i due imbuti devono scoprirsi per la stessa quantità.
     *
     * <p>Il vuoto è il {@code gap} della colonna delle discipline, che sta in un'altra regola ancora:
     * chi lo cambia sposta la vita senza accorgersene, e la clessidra diventa storta. Il conto tiene
     * insieme le due regole — e il pixel e mezzo di bordo, perché un elemento assoluto si ancora al
     * riquadro <i>interno</i> del genitore e non al suo bordo esterno.
     */
    @Test
    @DisplayName("la vita della clessidra cade esattamente a metà del vuoto fra i due cerchi")
    void theWaistFallsInTheMiddleOfTheGap() throws IOException {
        String css = withoutCodeComments(read(CSS));

        double gap = px(rule(css, ".week-sport {"), "gap: ([0-9.]+)px");
        double border = px(rule(css, ".week-sport > .week-sport-item {"),
                "border: ([0-9.]+)px solid transparent");
        String line = rule(css, ".week-day.day-done .week-sport-done::before {");
        double top = px(line, "top: -([0-9.]+)px");
        double height = px(line, "height: ([0-9.]+)px");

        // Dal bordo esterno della voce in su: quanto sta la vita sopra la voce. Lo scostamento parte
        // dal riquadro INTERNO, che sta un bordo piu' in basso - da qui il meno.
        double waistAboveTheItem = top - border - height / 2;
        assertThat(waistAboveTheItem)
                .as("la vita a meta' del vuoto: sopra e sotto scoprono lo stesso")
                .isEqualTo(gap / 2);

        // E i due imbuti sono uno il riflesso dell'altro: stesso scostamento dai due bordi.
        List<Double> offsets = allPx(line, "(?:0|100%) (?:calc\\(100% - )?([0-9.]+)px");
        assertThat(offsets).as("quattro raccordi").hasSize(4);
        assertThat(offsets).as("specchiati: un solo scostamento").containsOnly(offsets.get(0));
    }

    /**
     * <i>"Più raccordo, zero spigolo, deve essere una curva unica."</i>
     *
     * <p>Vuol dire una cosa precisa, e calcolabile: il cerchietto del raccordo è <b>tangente</b> alla
     * barra da una parte e al cerchio grande dall'altra. Più piccolo e i due non si toccano — resta
     * una tacca; più grande ed entra nel cerchio tagliandolo, e nel punto in cui esce si vede lo
     * spigolo che è stato chiesto di togliere.
     *
     * <p>Il raggio quindi non si sceglie, si ricava: con la vita a metà del vuoto, il centro del
     * raccordo sta a (barra/2 + R) dall'asse, e la tangenza al cerchio grande vuole che disti
     * (raggio + R) dal suo centro. Da qui R, in funzione del diametro del cerchio, della larghezza
     * della barra e del vuoto — se un domani cambia una di quelle tre, questo test dice il numero
     * nuovo invece di rompersi su quello vecchio.
     *
     * <p>Un pelo sopra la tangenza è giusto e non è sciatteria: a filo esatto, fra due curve che si
     * sfiorano, resta il capello di antialias. Un centesimo di sovrapposizione lo chiude e lo spigolo
     * che introduce sta sotto il pixel. Un decimo no: quello si vede.
     */
    @Test
    @DisplayName("il raccordo è tangente alla barra e al cerchio: nessuno spigolo, e il più largo possibile")
    void theFilletIsTangentToBothSoTheOutlineIsOneCurve() throws IOException {
        String css = withoutCodeComments(read(CSS));

        double disc = px(rule(css, ".week-day {"), "--week-disc: ([0-9.]+)px");
        double gap = px(rule(css, ".week-sport {"), "gap: ([0-9.]+)px");
        String line = rule(css, ".week-day.day-done .week-sport-done::before {");
        double bar = px(line, "linear-gradient\\(currentColor, currentColor\\) 50% 100% / ([0-9.]+)px");

        List<Double> radii = allPx(line, "transparent ([0-9.]+)px, currentColor");
        assertThat(radii).as("quattro raccordi").hasSize(4);
        assertThat(radii).as("uno solo, se no la clessidra e' storta").containsOnly(radii.get(0));
        double radius = radii.get(0);

        // Tangente alla barra e al cerchio: (barra/2 + R)^2 + (vuoto/2 + r)^2 = (r + R)^2
        double r = disc / 2;
        double half = bar / 2;
        double k = gap / 2 + r;
        double tangent = (k * k + half * half - r * r) / (2 * (r - half));

        assertThat(radius)
                .as("il raggio del raccordo si ricava da cerchio, barra e vuoto: qui varrebbe %.2f",
                        tangent)
                .isCloseTo(tangent, within(0.06));
        assertThat(radius)
                .as("un pelo sopra la tangenza, mai sotto: sotto resta la tacca fra barra e cerchio")
                .isGreaterThan(tangent);

        // E il quadratino del raccordo e' largo quanto il raggio: e' cio' che mette il centro del
        // cerchietto trasparente esattamente sul filo della barra, cioe' la tangenza di quel lato.
        List<Double> blocks = allPx(line, "/ ([0-9.]+)px [0-9.]+px no-repeat");
        assertThat(blocks).as("quattro quadratini").hasSize(4);
        assertThat(blocks).as("larghi quanto il raggio: e' la tangenza alla barra")
                .containsOnly(radius);
    }
}
