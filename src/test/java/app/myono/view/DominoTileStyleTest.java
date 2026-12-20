package app.myono.view;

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
 * <p><b>E piatta vuol dire non bombata, non senza metallo.</b> Per qualche ora del 27/09 la faccia dei
 * riquadri è stata solo la spazzolatura sul colore, senza la luce; Luca, guardandola in produzione:
 * <i>«le schede contenenti informazioni prima avevano effetto metallico ora sono piatte, adeguare
 * sennò i bottoni ora risultano fuori luogo rispetto al resto delle grafiche»</i>. La luce che scende
 * dall'alto a sinistra e lo spegnimento in basso a destra sono tornati; la bombatura resta dei bottoni,
 * e il fianco resta da due.
 *
 * <p>La macchina c'era già — {@code --metal-face}, {@code --lift-edge}, {@code --edge-lit},
 * {@code --shadow-card} — e non si vedeva: la faccia della carta era {@code --surface-2}
 * (<i>#0e1625</i>) su un fondo <i>#0b1220</i>, cioè lo stesso colore a occhio, e il fianco scuro
 * cadeva fra due cose scure. Il rilievo esisteva nel foglio di stile e non nel disegno, che è il
 * modo in cui un difetto di questo tipo sopravvive: <b>rende</b>.
 *
 * <p><b>Dal 19/12 la carta è piatta</b> (C1, Luca con il video di un'altra app: <i>«i colori degli sfondi non sono
 * pesanti come i nostri attuali»</i>, poi <i>«C1»</i>): il colore della carta, un gradino più chiaro della pagina, con un
 * filo; niente luce del metallo, spazzolatura, velo dell'accento, fianco, filo di luce né ombra. Le prove qui sotto tengono
 * la forma nuova; la condizione che la faccia sia più chiara della pagina resta com'era.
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
     * La carta, la casella dei numeri e la casella di un foglio prendono la stessa faccia e le stesse ombre, in quest'ordine -
     * chiesto alla cascata, perché una regola scritta dopo che ne rimette una sua resterebbe invisibile a una prova che cerca
     * «una regola con…». Dal 19/12 (C1) quei gettoni sono piatti e trasparenti; l'ordine resta, così un riquadro nuovo li prende
     * tutti e un cambio futuro vale ovunque in un posto solo.
     */
    @Test
    @DisplayName("ogni riquadro prende la faccia e le ombre della casa, in quest'ordine")
    void theCardIsATile() throws IOException {
        Cascade sheet = Cascade.app();
        for (List<Cascade.El> riquadro : RIQUADRI) {
            List<Cascade.El> chain = riquadro;
            String dove = String.valueOf(riquadro.get(riquadro.size() - 1));

            // La carta di primo livello ha sopra al metallo la luce dell'accento dall'angolo in alto a
            // sinistra (Luca, 27/09: «un leggero irradiamento del colore»): il metallo resta l'ultimo strato.
            assertThat(sheet.winner(chain, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                    .as("la faccia metallica di %s", dove).endsWith("var(--metal-face)");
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

    /**
     * La faccia piatta, chiesta alla cascata per ogni riquadro vero, perché {@code --metal-face} e {@code --lift-edge} si
     * calcolano sull'elemento ({@code *}): una dichiarazione scritta dopo vincerebbe senza che una prova sul blocco la vedesse.
     *
     * <p>Dal 27/09 al 19/12 era metallo piatto - la luce in pixel dall'alto a sinistra, lo spegnimento in basso a destra, la
     * spazzolatura e un fianco da due (Luca, 27/09: <i>«le schede contenenti informazioni prima avevano effetto metallico ora
     * sono piatte, adeguare»</i>). Dal 19/12 la piattezza è voluta: C1, la carta del suo colore.
     */
    @Test
    @DisplayName("dal 19/12 la faccia dei riquadri è piatta: il colore, senza luce, spazzolatura né fianco")
    void theBoxFaceIsFlatMetal() throws IOException {
        // Dal 19/12 (C1, Luca: «i colori degli sfondi non sono pesanti come i nostri», poi «C1») la faccia è piatta: il
        // colore del riquadro e basta, senza la luce del metallo, la spazzolatura e il fianco.
        Cascade sheet = Cascade.app();
        for (List<Cascade.El> riquadro : RIQUADRI) {
            String dove = String.valueOf(riquadro.get(riquadro.size() - 1));
            assertThat(sheet.winner(riquadro, "--metal-face", Cascade.Context.PHONE).value()).as("la faccia di %s", dove)
                    .isEqualTo("linear-gradient(var(--solid), var(--solid))");
            assertThat(sheet.winner(riquadro, "--lift-edge", Cascade.Context.PHONE).value()).as("il fianco di %s", dove)
                    .isEqualTo("0 0 0 0 transparent");
        }
    }

    /**
     * Le cose più corte della fascia di luce restano senza: le pastiglie di scelta, i passi «‹ Precedente
     * / Successiva ›» e le colonne della settimana, in home e su /planned. La loro faccia è
     * {@code --plain-face}, la spazzolatura e il colore, che è la faccia di oggi. Misurato sui pixel resi
     * il 27/09: la luce (78 punti) e lo spegnimento (64) coprono per intero una pastiglia da 34 o da 44 e
     * una colonna larga 40, e la cifra della settimana accesa scendeva da 4,9 a 4,1 a 1 (rosa, scuro) e da
     * 11,7 a 3,2 (mono, chiaro), «Successiva ›» da 4,2 a 4,0, il «DOM» di oggi da 4,2 a 3,6. E Luca, lo
     * stesso giorno: <i>«pastiglie con bordo 2px, presente e successiva piatti»</i>. Chiesto alla cascata,
     * con {@code --plain-face} calcolata sull'elemento.
     */
    @Test
    @DisplayName("pastiglie, passi e colonne della settimana hanno la faccia senza luce")
    void theShortThingsHaveNoLight() throws IOException {
        Cascade sheet = Cascade.app();
        List<List<Cascade.El>> corte = List.of(
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip.programme-chip-on"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-week",
                        "nav.programme-nav", "div.programme-steps", "a.programme-step"),
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-goals", "label.programme-goal"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day.week-day-event"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day.is-open"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day.agenda-day-event"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day.is-target"));
        for (List<Cascade.El> corta : corte) {
            List<Cascade.El> chain = corta;
            String dove = String.valueOf(corta.get(corta.size() - 1));
            Cascade.Winner fondo = sheet.winner(chain, "background", Cascade.Context.PHONE);
            assertThat(fondo.value()).as("la faccia senza luce di %s (vince «%s»)", dove, fondo.selector())
                    .isEqualTo("var(--plain-face)");
            // Dal 19/12 (C1) senza spazzolatura: il colore e niente altro.
            assertThat(sheet.winner(chain, "--plain-face", Cascade.Context.PHONE).value()).as("il colore: %s", dove)
                    .isEqualTo("linear-gradient(var(--solid), var(--solid))");
        }
    }

    /** Le card esterne hanno un contorno neutro: l'accento resta agli stati attivi/interattivi interni.
     * La tridimensionalita' della card arriva dal metallo, dal fianco e dall'ombra in basso a destra. */
    @Test
    @DisplayName("la card esterna ha contorno neutro e rilievo senza bordo accentato")
    void theCardHasANeutralEdge() throws IOException {
        Cascade dark = Cascade.app();
        List<Cascade.El> carta = Cascade.chain("html", "body", "main.app-shell", "section.card");
        assertThat(dark.winner(carta, "border", Cascade.Context.PHONE).value()).isEqualTo("1px solid var(--line)");
        assertThat(dark.winner(carta, "border-width", Cascade.Context.PHONE).value()).isEqualTo("1px");
        // La carta esterna ha sopra al metallo un velo dell'accento dall'angolo in alto a sinistra (la luce della
        // casa); quella dentro a un'altra carta non ha faccia sua dal 29/09 (NoCardInsideACardTest).
        // Dal 19/12 (C1) senza il velo dell'accento nell'angolo: la carta è il suo colore.
        assertThat(dark.winner(carta, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--metal-face)");
        assertThat(dark.winner(carta, "box-shadow", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .isEqualTo("var(--edge-lit), var(--lift-edge), var(--shadow-card)");
        List<Cascade.El> dentro = Cascade.chain("html", "body", "main.app-shell", "section.card", "div.card");
        assertThat(dark.winner(dentro, "border", Cascade.Context.PHONE).value()).isEqualTo("0");
        assertThat(dark.winner(dentro, "background", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(dark.winner(dentro, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
    }

    /**
     * Le caselle dei giorni della settimana hanno un contorno che si vede: grigio scuro (il grigio chiaro del
     * tema chiaro è uscito con lui, il 03/10). Luca, 27/09, su una foto della settimana della home: <i>«Metti dei contorni
     * alle pastiglie e box della settimana, grigio scuro e grigio chiaro nei rispettivi modalità
     * sfondo»</i>. Era {@code --line-soft}, un bianco al 6% che sul fondo scuro non si vedeva. Vale per la
     * home e per le attività programmate; la data segnata e il giorno aperto tengono il loro colore.
     */
    @Test
    @DisplayName("le caselle della settimana hanno il contorno grigio")
    void theWeekDaysHaveAnOutline() throws IOException {
        Cascade sheet = Cascade.app();
        List<List<Cascade.El>> giorni = List.of(
                Cascade.chain("html", "body", "main.app-shell", "section#next.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day"));
        for (List<Cascade.El> giorno : giorni) {
            assertThat(sheet.winner(giorno, "border", Cascade.Context.PHONE).value())
                    .as("il contorno di %s", giorno.get(giorno.size() - 1))
                    .isEqualTo("1px solid var(--week-outline)");
        }
        List<Cascade.El> radice = Cascade.chain("html");
        assertThat(sheet.winner(radice, "--week-outline", Cascade.Context.PHONE).value())
                .as("grigio scuro").isEqualTo("#3a3f4b");
    }

    /**
     * Il pannello del giorno, sotto la settimana della home, e' una carta come quella delle schede palestra
     * (Luca, 29/09: <i>«identica a schede palestra»</i>, <i>«togli i bordini vari colorati»</i>): la faccia e il
     * fianco di tutte, e nessuna velatura dell'accento. Fino al 28/09 era metallo velato (27/09, <i>«Pannelli del
     * giorno velato di metallo»</i>): la velatura e' la cosa che il 29/09 e' stata tolta. Dal 04/10 sta in due posti,
     * e in tutti e due e' la stessa carta; le righe grigie di prima sono diventate i dettagli dell'agenda.
     */
    @Test
    @DisplayName("il pannello del giorno e' una carta: faccia di metallo, filo e fianco da due, senza velatura")
    void theDayPanelIsACard() throws IOException {
        Cascade sheet = Cascade.app();
        // Dove sta dal 04/10: sotto la settimana, dentro la carta «Piano di allenamento», dove `.card .card` la
        // spoglierebbe; e fra le carte sotto la settimana (dal 03/11 al 06/12 nella scheda unica di «In programma»), dove la spoglierebbe lo stesso.
        List<Cascade.El> pannello = Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-plans", "div.week-plan-day", "div.card.next-planned.week-plan");
        List<Cascade.El> inAlto = TheCardsUnderTheWeekTest.planned();

        String fondo = sheet.winner(pannello, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " ");
        List<Cascade.El> carta = Cascade.chain("html", "body", "main.app-shell", "section.card");
        assertThat(fondo).as("la faccia delle carte, identica, senza una velatura sua")
                .isEqualTo(sheet.winner(carta, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "));
        assertThat(sheet.winner(inAlto, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .as("e in alto la stessa").isEqualTo(fondo);
        assertThat(sheet.winner(pannello, "box-shadow", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .as("il filo di luce, il fianco da due e l'ombra")
                .startsWith("var(--edge-lit), var(--lift-edge),")
                .doesNotContain("--button-");
    }

    /**
     * Le pastiglie di scelta prendono il fianco da due, con il filo di luce in alto a sinistra e l'ombra
     * corta in basso a destra; la faccia resta la loro, non bombata. Luca, 27/09: <i>«pastiglie con bordo
     * 2px»</i>. Erano piatte dal 25/09, con un filo (la settimana della striscia) o senza niente.
     * Il fianco è quello dei riquadri e non quello dei segni ({@code --sign-edge}): la faccia è piatta,
     * e il fianco parte sotto al suo punto più scuro, non sotto il bordo di una bombatura.
     */
    @Test
    @DisplayName("le pastiglie di scelta hanno il fianco da 2px, il filo e l'ombra corta")
    void theChoicePillsHaveATwoPixelSide() throws IOException {
        Cascade sheet = Cascade.app();
        List<List<Cascade.El>> pastiglie = List.of(
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-kinds", "label.programme-pill"),
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-days-choice", "label.programme-pill"),
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-days-off", "label.programme-pill"),
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-goals", "label.programme-goal"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip.programme-chip-on"));
        for (List<Cascade.El> pastiglia : pastiglie) {
            List<Cascade.El> chain = pastiglia;
            String dove = String.valueOf(pastiglia.get(pastiglia.size() - 1));
            Cascade.Winner ombre = sheet.winner(chain, "box-shadow", Cascade.Context.PHONE);
            assertThat(ombre).as("le ombre di %s", dove).isNotNull();
            assertThat(ombre.value().replaceAll("\\s+", " "))
                    .as("il filo, il fianco da due e l'ombra corta: %s (vince «%s»)", dove, ombre.selector())
                    .isEqualTo("var(--edge-lit), var(--lift-edge), var(--shadow-tile)");
            // La faccia di .programme-pill non si chiede alla cascata: la scelta del tono del coach la
            // riscrive con un :has(), che Cascade non sa valutare e che fa fallire la domanda. Le regole
            // che la dichiarano sono lette qui sotto.
            if (!pastiglia.get(pastiglia.size() - 1).classes().contains("programme-pill")) {
                assertThat(sheet.winner(chain, "background", Cascade.Context.PHONE).value())
                        .as("la faccia resta la sua, non bombata: %s", dove).doesNotContain("--button-face");
            }
        }
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher regole = Pattern.compile("([^{}]*\\.programme-pill[^{}]*)\\{([^{}]*)\\}").matcher(css);
        while (regole.find()) {
            assertThat(regole.group(2)).as("la faccia di «%s» non è bombata", regole.group(1).trim())
                    .doesNotContain("--button-face");
        }
    }

    /** Il filo di luce in alto a sinistra c'era fino al 19/12; con la carta piatta di C1 non c'è più. */
    @Test
    @DisplayName("dal 19/12 niente filo di luce: la carta è piatta")
    void theLitEdgeFacesTheLight() throws IOException {
        // Dal 19/12 (C1) la carta piatta non ha il filo di luce in alto a sinistra.
        String css = css();
        assertThat(ButtonDominoStyleTest.token(ButtonDominoStyleTest.rootBlock(css), "--edge-lit"))
                .isEqualTo("inset 0 0 0 0 transparent");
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
     * Due gradini, e l'ultimo a due pixel: lo spessore chiesto.
     *
     * <p>Il numero è nella richiesta — era <i>"4px di spessore"</i>, e dal 27/09 <i>«schede ecc
     * 2px»</i> — quindi è il numero che si asserisce. E si asserisce in tutte e due le rampe, perché
     * un tema con un gradino e l'altro con due è la stessa applicazione con due spessori.
     */
    @Test
    @DisplayName("dal 19/12 i riquadri non hanno fianco")
    void theSideIsTwoPixelsThick() throws IOException {
        // Dal 19/12 (C1) il fianco non c'è: una rampa sola, trasparente.
        String css = css();
        Matcher rampe = Pattern.compile("--lift-edge:\\s*([^;]+);").matcher(css);
        int trovate = 0;
        while (rampe.find()) {
            trovate++;
            assertThat(rampe.group(1).trim()).isEqualTo("0 0 0 0 transparent");
        }
        assertThat(trovate).as("la rampa, una sola").isEqualTo(1);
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
