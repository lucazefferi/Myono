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
     * La carta, la casella dei numeri e la casella di un foglio sono tessere: faccia di metallo non
     * bombata, il filo di luce, il fianco da due e l'ombra - chiesto alla cascata, nei due temi, perché
     * una regola scritta dopo, o una del tema chiaro, che rimette il fianco da tre resterebbe invisibile a
     * una prova che cerca «una regola con…». Le caselle avevano il fianco da tre ({@code --lift-edge-sm}, uscito)
     * fino al 27/09: <i>«I box non interagibili devono avere effetto metallico, superficie piatta stile
     * tessera mosaico, bordo spessore 4px»</i>; e dallo stesso giorno il fianco è da due: <i>«schede ecc
     * 2px»</i>.
     */
    @Test
    @DisplayName("ogni riquadro è una tessera: faccia di metallo, filo di luce, fianco da 2px e ombra, nei due temi")
    void theCardIsATile() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        for (List<Cascade.El> riquadro : RIQUADRI) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(riquadro) : riquadro;
                String dove = riquadro.get(riquadro.size() - 1) + (chiaro ? " in chiaro" : " in scuro");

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
    }

    /**
     * Metallo piatto: la luce che scende dall'alto a sinistra e si spegne in basso a destra, ma non
     * bombata, con il fianco da due che parte sotto al punto più scuro della faccia - chiesto alla
     * cascata per ogni riquadro vero, nei due temi, perché {@code --metal-face} e {@code --lift-edge} si
     * calcolano sull'elemento ({@code *}, e {@code :root[data-theme="light"] *} in chiaro): una
     * dichiarazione scritta dopo, o in un blocco del tema, vincerebbe senza che una prova sul blocco la
     * vedesse.
     *
     * <p>Fino al 27/09 questa prova chiedeva il contrario - <i>una sola sfumatura lineare, il colore
     * pieno</i> - ed è la faccia che Luca ha trovato piatta: <i>«le schede contenenti informazioni prima
     * avevano effetto metallico ora sono piatte, adeguare»</i>. Le lunghezze sono in pixel e non in
     * percentuale: in percentuale, su una carta alta seicento punti, il riflesso era <i>«scolorito e
     * slavato»</i> (13/09).
     */
    @Test
    @DisplayName("la faccia dei riquadri è metallo piatto: luce dall'alto a sinistra, spegnimento in basso a destra, niente bombatura, fianco da due sotto il punto più scuro")
    void theBoxFaceIsFlatMetal() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        for (List<Cascade.El> riquadro : RIQUADRI) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(riquadro) : riquadro;
                String dove = riquadro.get(riquadro.size() - 1) + (chiaro ? " in chiaro" : " in scuro");

                Cascade.Winner vince = sheet.winner(chain, "--metal-face", Cascade.Context.PHONE);
                assertThat(vince).as("--metal-face calcolata su %s", dove).isNotNull();
                String faccia = vince.value().replaceAll("\\s+", " ").replace("( ", "(").trim();
                // Sotto la luce, la faccia senza luce: --plain-face, calcolata anche lei sull'elemento.
                Cascade.Winner senzaLuce = sheet.winner(chain, "--plain-face", Cascade.Context.PHONE);
                if (senzaLuce != null) {
                    faccia = faccia.replace("var(--plain-face)",
                            senzaLuce.value().replaceAll("\\s+", " ").replace("( ", "(").trim());
                }
                List<String> strati = strati(faccia);

                assertThat(faccia).as("non bombata, la bombatura è dei bottoni: %s", dove)
                        .doesNotContain("radial-gradient(");
                assertThat(strati).as("la spazzolatura, il metallo: %s", dove)
                        .anyMatch(strato -> strato.startsWith("repeating-linear-gradient(168deg"));
                assertThat(strati.get(strati.size() - 1)).as("sotto, il colore del riquadro: %s", dove)
                        .isEqualTo("linear-gradient(var(--solid), var(--solid))");

                Sfumatura luce = null;
                Sfumatura ombra = null;
                for (String strato : strati) {
                    Sfumatura una = Sfumatura.of(strato);
                    if (una == null) {
                        continue;
                    }
                    if (una.chiara()) {
                        assertThat(luce).as("una sola fascia di luce in «%s»", faccia).isNull();
                        luce = una;
                    } else {
                        assertThat(ombra).as("un solo spegnimento in «%s»", faccia).isNull();
                        ombra = una;
                    }
                }
                assertThat(luce).as("la fascia di luce in «%s» (%s)", faccia, dove).isNotNull();
                assertThat(ombra).as("lo spegnimento in «%s» (%s)", faccia, dove).isNotNull();
                assertThat(luce.gradi()).as("la luce scende dall'alto e parte da sinistra: %s", dove)
                        .isBetween(150, 179);
                assertThat(ombra.gradi()).as("lo spegnimento è lo stesso asse letto dal basso a destra: %s", dove)
                        .isEqualTo(luce.gradi() + 180);
                assertThat(luce.lunghezza()).as("un riflesso con una lunghezza sua, in pixel: %s", dove)
                        .isBetween(40, 120);
                assertThat(ombra.lunghezza()).as("lo spegnimento, in pixel: %s", dove).isBetween(40, 120);
                assertThat(ombra.alfa()).as("uno spegnimento che si vede e non fa una macchia: %s", dove)
                        .isBetween(chiaro ? 0.02 : 0.08, chiaro ? 0.08 : 0.25);

                Cascade.Winner fianco = sheet.winner(chain, "--lift-edge", Cascade.Context.PHONE);
                assertThat(fianco).as("--lift-edge calcolato su %s", dove).isNotNull();
                String rampa = fianco.value().replaceAll("\\s+", " ").trim();
                assertThat(rampa.split("px 0 0", -1).length - 1).as("due gradini in «%s» (%s)", rampa, dove)
                        .isEqualTo(2);
                assertThat(rampa).as("fino a due pixel: %s", dove).contains("2px 2px 0 0").doesNotContain("3px 3px");
                Matcher primo = Pattern.compile("^1px 1px 0 0 color-mix\\(in srgb, var\\(--solid\\) (\\d+)%, #000\\)")
                        .matcher(rampa);
                assertThat(primo.find()).as("il primo gradino in «%s»", rampa).isTrue();
                double spenta = 100 * (1 - ombra.alfa());
                assertThat(Double.parseDouble(primo.group(1)))
                        .as("il fianco parte sotto al punto più scuro della faccia (%s%%): %s", spenta, dove)
                        .isLessThan(spenta);
            }
        }
    }

    /**
     * Le cose più corte della fascia di luce restano senza: le pastiglie di scelta, i passi «‹ Precedente
     * / Successiva ›» e le colonne della settimana, in home e su /planned. La loro faccia è
     * {@code --plain-face}, la spazzolatura e il colore, che è la faccia di oggi. Misurato sui pixel resi
     * il 27/09: la luce (78 punti) e lo spegnimento (64) coprono per intero una pastiglia da 34 o da 44 e
     * una colonna larga 40, e la cifra della settimana accesa scendeva da 4,9 a 4,1 a 1 (rosa, scuro) e da
     * 11,7 a 3,2 (mono, chiaro), «Successiva ›» da 4,2 a 4,0, il «DOM» di oggi da 4,2 a 3,6. E Luca, lo
     * stesso giorno: <i>«pastiglie con bordo 2px, presente e successiva piatti»</i>. Chiesto alla cascata
     * nei due temi, con {@code --plain-face} calcolata sull'elemento.
     */
    @Test
    @DisplayName("pastiglie, passi e colonne della settimana hanno la faccia senza luce, nei due temi")
    void theShortThingsHaveNoLight() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        List<List<Cascade.El>> corte = List.of(
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip.programme-chip-on"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-head",
                        "ol.programme-strip", "li", "a.programme-chip"),
                Cascade.chain("html", "body", "main.app-shell", "div#programme-week", "section.card.programme-week",
                        "nav.programme-nav", "div.programme-steps", "a.programme-step"),
                Cascade.chain("html", "body", "dialog.checkin-dialog", "form#event-sheet-form", "fieldset.event-step",
                        "fieldset.programme-goals", "label.programme-goal"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.card.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.card.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day.week-day-event"),
                Cascade.chain("html", "body", "main.app-shell", "section#next.card.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day.is-open"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day.agenda-day-event"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day.is-target"));
        for (List<Cascade.El> corta : corte) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(corta) : corta;
                String dove = corta.get(corta.size() - 1) + (chiaro ? " in chiaro" : " in scuro");
                Cascade.Winner fondo = sheet.winner(chain, "background", Cascade.Context.PHONE);
                assertThat(fondo.value()).as("la faccia senza luce di %s (vince «%s»)", dove, fondo.selector())
                        .isEqualTo("var(--plain-face)");
                List<String> strati = strati(sheet.winner(chain, "--plain-face", Cascade.Context.PHONE).value()
                        .replaceAll("\\s+", " ").replace("( ", "(").trim());
                assertThat(strati).as("la spazzolatura e il colore, e niente altro: %s", dove).hasSize(2);
                assertThat(strati.get(0)).startsWith("repeating-linear-gradient(168deg");
                assertThat(strati.get(1)).isEqualTo("linear-gradient(var(--solid), var(--solid))");
            }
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
        // casa); quella dentro a un'altra carta e' metallo e basta.
        assertThat(dark.winner(carta, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .startsWith("radial-gradient(130% 90% at 0 0, color-mix(in srgb, var(--accent)")
                .endsWith(", var(--metal-face)");
        assertThat(dark.winner(carta, "box-shadow", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                .isEqualTo("var(--edge-lit), var(--lift-edge), var(--shadow-card)");
        List<Cascade.El> dentro = Cascade.chain("html", "body", "main.app-shell", "section.card", "div.card");
        assertThat(dark.winner(dentro, "border", Cascade.Context.PHONE).value()).isEqualTo("1px solid var(--line-soft)");
        assertThat(dark.winner(dentro, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--metal-face)");
    }

    /**
     * Le caselle dei giorni della settimana hanno un contorno che si vede: grigio scuro nel tema scuro,
     * grigio chiaro nel chiaro. Luca, 27/09, su una foto della settimana della home: <i>«Metti dei contorni
     * alle pastiglie e box della settimana, grigio scuro e grigio chiaro nei rispettivi modalità
     * sfondo»</i>. Era {@code --line-soft}, un bianco al 6% che sul fondo scuro non si vedeva. Vale per la
     * home e per le attività programmate; la data segnata e il giorno aperto tengono il loro colore.
     */
    @Test
    @DisplayName("le caselle della settimana hanno il contorno grigio del loro tema")
    void theWeekDaysHaveAnOutline() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        List<List<Cascade.El>> giorni = List.of(
                Cascade.chain("html", "body", "main.app-shell", "section#next.card.next-workout", "div.week-carousel",
                        "div.week-track", "section.week-panel", "ul.week-strip", "li.week-day"),
                Cascade.chain("html", "body", "main.app-shell", "section#settimana.card.agenda-week-card",
                        "details.card-fold.agenda-week-fold", "ul.agenda-week", "li.agenda-day"));
        for (List<Cascade.El> giorno : giorni) {
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(giorno) : giorno;
                assertThat(sheet.winner(chain, "border", Cascade.Context.PHONE).value())
                        .as("il contorno di %s", giorno.get(giorno.size() - 1))
                        .isEqualTo("1px solid var(--week-outline)");
            }
        }
        List<Cascade.El> radice = Cascade.chain("html");
        assertThat(dark.winner(radice, "--week-outline", Cascade.Context.PHONE).value())
                .as("grigio scuro nel tema scuro").isEqualTo("#3a3f4b");
        assertThat(light.winner(ButtonDominoStyleTest.inLight(radice), "--week-outline", Cascade.Context.PHONE).value())
                .as("grigio chiaro nel tema chiaro").isEqualTo("#cfd3db");
    }

    /**
     * Il pannello del giorno, sotto la settimana della home, e' una carta come quella delle schede palestra
     * (Luca, 29/09: <i>«identica a schede palestra»</i>, <i>«togli i bordini vari colorati»</i>): la faccia e il
     * fianco di tutte, e nessuna velatura dell'accento. Fino al 28/09 era metallo velato (27/09, <i>«Pannelli del
     * giorno velato di metallo»</i>): la velatura e' la cosa che il 29/09 e' stata tolta. Le righe grigie dentro
     * restano {@code --mut}, non {@code --mut2}.
     */
    @Test
    @DisplayName("il pannello del giorno e' una carta: faccia di metallo, filo e fianco da due, senza velatura, nei due temi")
    void theDayPanelIsACard() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        List<Cascade.El> pannello = Cascade.chain("html", "body", "main.app-shell", "div.week-plans",
                "div.card.next-planned.week-plan");
        List<Cascade.El> righe = Cascade.chain("html", "body", "main.app-shell", "div.week-plans",
                "div.card.next-planned.week-plan", "span.next-planned-what");
        for (boolean chiaro : new boolean[] {false, true}) {
            Cascade sheet = chiaro ? light : dark;
            List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(pannello) : pannello;
            String dove = chiaro ? "in chiaro" : "in scuro";

            String fondo = sheet.winner(chain, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " ");
            List<Cascade.El> carta = chiaro ? ButtonDominoStyleTest.inLight(
                    Cascade.chain("html", "body", "main.app-shell", "section.card")) : Cascade.chain("html", "body",
                    "main.app-shell", "section.card");
            assertThat(fondo).as("la faccia delle carte, identica, senza una velatura sua, %s", dove)
                    .isEqualTo(sheet.winner(carta, "background", Cascade.Context.PHONE).value().replaceAll("\\s+", " "));
            assertThat(sheet.winner(chain, "box-shadow", Cascade.Context.PHONE).value().replaceAll("\\s+", " "))
                    .as("il filo di luce, il fianco da due e l'ombra, %s", dove)
                    .startsWith("var(--edge-lit), var(--lift-edge),")
                    .doesNotContain("--button-");
            assertThat(sheet.winner(chiaro ? ButtonDominoStyleTest.inLight(righe) : righe, "color",
                    Cascade.Context.PHONE).value())
                    .as("le righe grigie sotto la luce, %s", dove).isEqualTo("var(--mut)");
        }
    }

    /**
     * Le pastiglie di scelta prendono il fianco da due, con il filo di luce in alto a sinistra e l'ombra
     * corta in basso a destra; la faccia resta la loro, non bombata. Luca, 27/09: <i>«pastiglie con bordo
     * 2px»</i>. Erano piatte dal 25/09, con un filo (la settimana della striscia) o senza niente.
     * Il fianco è quello dei riquadri e non quello dei segni ({@code --sign-edge}): la faccia è piatta,
     * e il fianco parte sotto al suo punto più scuro, non sotto il bordo di una bombatura.
     */
    @Test
    @DisplayName("le pastiglie di scelta hanno il fianco da 2px, il filo e l'ombra corta, nei due temi")
    void theChoicePillsHaveATwoPixelSide() throws IOException {
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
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
            for (boolean chiaro : new boolean[] {false, true}) {
                Cascade sheet = chiaro ? light : dark;
                List<Cascade.El> chain = chiaro ? ButtonDominoStyleTest.inLight(pastiglia) : pastiglia;
                String dove = pastiglia.get(pastiglia.size() - 1) + (chiaro ? " in chiaro" : " in scuro");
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
        }
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        Matcher regole = Pattern.compile("([^{}]*\\.programme-pill[^{}]*)\\{([^{}]*)\\}").matcher(css);
        while (regole.find()) {
            assertThat(regole.group(2)).as("la faccia di «%s» non è bombata", regole.group(1).trim())
                    .doesNotContain("--button-face");
        }
    }

    /** Gli strati di un fondo, separati dalle virgole fuori dalle parentesi. */
    private static List<String> strati(String fondo) {
        List<String> out = new java.util.ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < fondo.length(); i++) {
            char c = fondo.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                out.add(fondo.substring(start, i).trim());
                start = i + 1;
            }
        }
        out.add(fondo.substring(start).trim());
        return out;
    }

    /**
     * Una sfumatura lineare con un angolo: da un bianco o da uno scuro con alfa, al punto zero, fino a
     * trasparente dopo {@code lunghezza} pixel. Null per uno strato che non è questo (la spazzolatura, il
     * colore pieno), e una prova rossa per uno strato che non si sa leggere.
     */
    private record Sfumatura(int gradi, boolean chiara, double alfa, int lunghezza) {
        static Sfumatura of(String strato) {
            Matcher m = Pattern.compile("^linear-gradient\\((\\d+)deg, rgba\\((\\d+), (\\d+), (\\d+), (\\d*\\.?\\d+)\\) 0,"
                    + ".*rgba\\(\\d+, \\d+, \\d+, 0\\) (\\d+)px\\)$").matcher(strato);
            if (!m.matches()) {
                assertThat(strato).as("uno strato della faccia che non si sa leggere")
                        .matches("^(repeating-linear-gradient\\(.*|linear-gradient\\(var\\(--solid\\), var\\(--solid\\)\\))$");
                return null;
            }
            boolean bianca = m.group(2).equals("255") && m.group(3).equals("255") && m.group(4).equals("255");
            return new Sfumatura(Integer.parseInt(m.group(1)), bianca, Double.parseDouble(m.group(5)),
                    Integer.parseInt(m.group(6)));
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
