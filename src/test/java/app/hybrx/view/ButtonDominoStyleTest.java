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
 * Ogni bottone cliccabile è metallo bombato, con il bordo tagliato e il suo spessore - quattro pixel dal 27/09, due dal
 * 28/09 (Luca, <i>«fianco ridotto a 2px»</i>: {@link #theButtonSideIsTwoPixelsThick}).
 *
 * <p><b>Chiesto così</b> (Luca, 27/09): <i>«tutti i bottoni cliccabili devono avere effetto metallico,
 * superficie lievemente bombata, tridimensionalità e bordo tagliato con spessore di 6px con
 * ombreggiatura e illuminazione coerente»</i>. Sostituisce la tessera da quattro pixel del 25/09, che
 * era la stessa dei riquadri: un bottone e un riquadro con lo stesso spessore e la stessa faccia non
 * dicono quale dei due si preme. E lo stesso giorno gli spessori: <i>«Bottoni principali 4px spessore,
 * schede ecc 2px»</i> - il bottone scende da sei a quattro, il riquadro da quattro a due, e la
 * distanza fra i due resta.
 *
 * <p>Le prove chiedono alla cascata chi vince per un bottone vero ({@link Cascade}): una prova che cerca
 * «una regola con {@code --button-face}» resta verde il giorno che una regola scritta dopo rimette la faccia
 * piatta. Fino al 03/10 lo chiedevano anche al tema chiaro, uscito quel giorno.
 */
class ButtonDominoStyleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** L'allenamento in corso, in home: un collegamento intero, sotto l'anello. */
    private static final List<Cascade.El> ALLENAMENTO =
            Cascade.chain("html", "body", "main.app-shell", "section#load.card", "a.running-workout.session-counter");

    /** La carta dell'esercizio nel costruttore delle schede, chiusa: una piega che si preme. */
    private static final List<Cascade.El> CARTA_ESERCIZIO = Cascade.chain("html", "body", "main.app-shell",
            "section.card.plan-create", "form.plan-create-wizard", "div#plan-create-steps", "fieldset.plan-create-step",
            "div.plan-create-exercise-list", "details.plan-create-exercise-card");

    /**
     * I bottoni della casa, con la catena vera: pieno, secondario, piccolo, distruttivo, i collegamenti a
     * bottone, e le due cose che si premono senza chiamarsi bottone - l'allenamento in corso (anche rimasto
     * aperto) e la carta dell'esercizio: <i>«Anche allenamento e carta esercizio 4px»</i> (Luca, 27/09).
     */
    private static final List<List<Cascade.El>> BOTTONI = List.of(
            Cascade.chain("html", "body", "main.app-shell", "section.card", "form", "button.btn.btn-primary"),
            Cascade.chain("html", "body", "main.app-shell", "section.card", "a.btn.btn-secondary"),
            Cascade.chain("html", "body", "main.app-shell", "section.card", "form", "button.btn.btn-secondary.btn-small"),
            Cascade.chain("html", "body", "main.app-shell", "section.card", "form", "button.btn.btn-danger"),
            Cascade.chain("html", "body", "main.app-shell", "a.plan-new"),
            Cascade.chain("html", "body", "nav.bottom-bar", "a#mic-button.mic-fab"),
            Cascade.chain("html", "body", "main.app-shell", "form", "button.chat-send"),
            ALLENAMENTO,
            Cascade.chain("html", "body", "main.app-shell", "section#load.card",
                    "a.running-workout.session-counter.running-workout-stale"),
            CARTA_ESERCIZIO,
            // I bottoni dell'ingresso, sotto i loro contenitori (verifiche del taglio 10, C1 e C3): «Accedi» e «Crea
            // account», «Avanti» e «Indietro» della configurazione, «Analizza» degli obiettivi e «Vai alla home» della
            // fine. Nessuna catena dell'ingresso era qui, e una regola sotto .auth o .onboarding che li faceva piatti
            // restava verde.
            Cascade.chain("html", "body", "main.app-shell.auth", "form.auth-form", "button.btn.btn-primary.auth-go"),
            Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body",
                    "a.btn.btn-primary.btn-block.onboarding-go"),
            Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body", "div.onboarding-nav",
                    "a.btn.btn-quiet.onboarding-back"),
            Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body", "form#goals-form",
                    "div.goal-text", "button.btn.btn-secondary"),
            Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body", "form.onboarding-close",
                    "button.btn.btn-primary.btn-block.onboarding-go"));

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    private static String rule(String sheet, String selector) {
        int start = sheet.indexOf(selector);
        assertThat(start).as("selector " + selector).isGreaterThanOrEqualTo(0);
        return sheet.substring(start, sheet.indexOf('}', start));
    }

    /** Il blocco delle proprietà calcolate per elemento ({@code *, *::before}). */
    static String perElementBlock(String css) {
        String head = "*, *::before, *::after {";
        int start = css.indexOf(head);
        assertThat(start).as("il blocco «%s»", head).isGreaterThanOrEqualTo(0);
        return css.substring(start, css.indexOf("\n}", start)).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Il blocco della radice ({@code :root {}}). */
    static String rootBlock(String css) {
        String head = "\n:root {";
        int start = css.indexOf(head);
        assertThat(start).as("il blocco «%s»", head).isGreaterThanOrEqualTo(0);
        return css.substring(start, css.indexOf("\n}", start + 1)).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    static String token(String block, String name) {
        Matcher m = Pattern.compile("(?<![\\w-])" + Pattern.quote(name) + ":\\s*([^;]+);").matcher(block);
        assertThat(m.find()).as("%s è dichiarato", name).isTrue();
        return m.group(1).replaceAll("\\s+", " ").trim();
    }

    @Test
    @DisplayName("ogni bottone ha la faccia bombata, il taglio e il suo fianco")
    void everyButtonIsDomedAndBevelled() throws IOException {
        Cascade sheet = Cascade.app();
        for (List<Cascade.El> chain : BOTTONI) {
            String dove = String.valueOf(chain.get(chain.size() - 1));

            Cascade.Winner faccia = sheet.winner(chain, "background", Cascade.Context.PHONE);
            assertThat(faccia).as("la faccia di %s", dove).isNotNull();
            assertThat(faccia.value()).as("la faccia di %s (vince «%s»)", dove, faccia.selector())
                    .isEqualTo("var(--button-face)");

            Cascade.Winner ombre = sheet.winner(chain, "box-shadow", Cascade.Context.PHONE);
            assertThat(ombre).as("le ombre di %s", dove).isNotNull();
            assertThat(ombre.value().replaceAll("\\s+", " "))
                    .as("il taglio, il fianco dei bottoni, l'ombra alta: %s (vince «%s»)", dove, ombre.selector())
                    .startsWith("var(--button-bevel), var(--button-edge), var(--shadow-button)")
                    .doesNotContain("var(--lift-edge");
        }
    }

    /** Due gradini, un pixel l'uno, fino a {@code 2px 2px}: il bottone resta compatto. */
    @Test
    @DisplayName("il fianco dei bottoni è di due pixel")
    void theButtonSideIsTwoPixelsThick() throws IOException {
        String css = css();
        String rampa = token(perElementBlock(css), "--button-edge");
        assertThat(rampa.split("px 0 0", -1).length - 1).as("i gradini di «%s»", rampa).isEqualTo(2);
        for (int i = 1; i <= 2; i++) {
            assertThat(rampa).as("il gradino a %dpx in «%s»", i, rampa).contains(i + "px " + i + "px 0 0");
        }
        assertThat(rampa).as("il fianco è del colore del bottone").contains("var(--solid)");
    }

    /**
     * Lievemente bombata: una luce ellittica al centro alto, spostata verso la luce, che si spegne verso i
     * bordi. Una sfumatura lineare è una lastra; una radiale che scurisce al bordo è una superficie che
     * si volta.
     */
    @Test
    @DisplayName("la faccia del bottone è bombata: chiara al centro alto, scura verso i bordi")
    void theButtonFaceIsDomed() throws IOException {
        String css = css();
        String faccia = token(perElementBlock(css), "--button-face");
        Matcher dome = Pattern.compile("radial-gradient\\(\\s*ellipse[^,]*at (\\d+)% (\\d+)%,\\s*rgba\\(255, 255, 255, \\.(\\d+)\\)[^()]*"
                + "(?:\\([^()]*\\)[^()]*)*?rgba\\(0, 0, 0, \\.(\\d+)\\) 100%\\)").matcher(faccia);
        assertThat(dome.find()).as("una radiale chiara al centro e scura al bordo in «%s»", faccia).isTrue();
        assertThat(Integer.parseInt(dome.group(1))).as("la luce viene da sinistra: il colmo sta a sinistra del centro")
                .isBetween(30, 50);
        assertThat(Integer.parseInt(dome.group(2))).as("e dall'alto: il colmo sta nella metà alta")
                .isBetween(10, 40);
        assertThat(faccia).as("metallo: la spazzolatura").contains("repeating-linear-gradient(");
        assertThat(faccia).as("e il colore del bottone sotto").endsWith("linear-gradient(var(--solid), var(--solid))");
    }

    /** Il bordo tagliato: una faccetta chiara in alto a sinistra, una scura in basso a destra. */
    @Test
    @DisplayName("il bordo è tagliato: una faccetta alla luce e una in ombra")
    void theEdgeIsBevelled() throws IOException {
        String css = css();
        String taglio = token(rootBlock(css), "--button-bevel");
        assertThat(taglio).as("la faccetta alla luce, in alto a sinistra")
                .containsPattern("inset [1-3]px [1-3]px 0 rgba\\(255, 255, 255,");
        assertThat(taglio).as("la faccetta in ombra, in basso a destra")
                .containsPattern("inset -[1-3]px -[1-3]px 0 rgba\\(0, 0, 0,");
    }

    /** Una luce sola: ogni ombra portata cade in basso a destra, quella dei riquadri e quella dei bottoni. */
    @Test
    @DisplayName("le ombre portate cadono in basso a destra")
    void oneLightForEverything() throws IOException {
        String css = css();
        for (String name : List.of("--shadow-card", "--shadow-button")) {
            String ombra = token(rootBlock(css), name);
            for (String strato : ombra.split(",(?![^()]*\\))")) {
                Matcher m = Pattern.compile("^(-?\\d+)(?:px)? (-?\\d+)(?:px)?").matcher(strato.trim());
                assertThat(m.find()).as("uno strato di %s: «%s»", name, strato).isTrue();
                assertThat(Integer.parseInt(m.group(1))).as("verso destra: «%s»", strato).isPositive();
                assertThat(Integer.parseInt(m.group(2))).as("verso il basso: «%s»", strato).isPositive();
            }
        }
    }

    /**
     * Il bottone e il riquadro non hanno la stessa faccia ne' lo stesso fianco, anche se oggi spessi uguale: metallo
     * bombato con il taglio contro metallo piatto con il filo. Luca il 28/09 ha portato i bottoni da quattro a due
     * pixel (<i>«fianco ridotto a 2px»</i>, c3b8beb) e la prova di «quattro contro due» e' rimasta a dire il
     * contrario: quello che li distingue e' la rampa (le sue tinte e il taglio), non lo spessore.
     */
    @Test
    @DisplayName("un bottone e un riquadro hanno lo stesso spessore ma non la stessa faccia ne' la stessa rampa")
    void aButtonIsNotABox() throws IOException {
        String css = css();
        String block = perElementBlock(css);
        assertThat(lastStep(token(block, "--button-edge"))).as("il fianco dei bottoni").isEqualTo(2);
        assertThat(lastStep(token(block, "--lift-edge"))).as("il fianco dei riquadri").isEqualTo(2);
        assertThat(token(block, "--button-edge")).as("la rampa e' un'altra")
                .isNotEqualTo(token(block, "--lift-edge"));
        Cascade sheet = Cascade.app();
        String carta = sheet.winner(Cascade.chain("html", "body", "main.app-shell", "section.card"),
                "box-shadow", Cascade.Context.PHONE).value();
        String bottone = sheet.winner(BOTTONI.get(0), "box-shadow", Cascade.Context.PHONE).value();
        assertThat(carta).contains("var(--lift-edge)").doesNotContain("--button-edge");
        assertThat(bottone).contains("var(--button-edge)").doesNotContain("--lift-edge");
        // E la faccia: tutte e due di metallo, dal 27/09 anche la carta con la sua luce («le schede
        // contenenti informazioni prima avevano effetto metallico ora sono piatte, adeguare»), ma bombata
        // solo quella del bottone.
        List<Cascade.El> cartaVera = Cascade.chain("html", "body", "main.app-shell", "section.card");
        assertThat(sheet.winner(cartaVera, "--metal-face", Cascade.Context.PHONE).value())
                .as("la luce della carta, una lineare dall'alto a sinistra")
                .containsPattern("(?<!repeating-)linear-gradient\\(\\s*168deg")
                .doesNotContain("radial-gradient(");
        assertThat(sheet.winner(BOTTONI.get(0), "--button-face", Cascade.Context.PHONE).value())
                .contains("radial-gradient(");
    }

    /**
     * L'allenamento in corso e la carta dell'esercizio erano riquadri con un fianco da tre tutto loro, e si
     * premono: dal 27/09 sono bottoni (<i>«Anche allenamento e carta esercizio 4px»</i>). Due cose loro
     * restano, e si chiedono alla cascata: l'allenamento in corso tiene la velatura dell'accento come colore
     * del bottone (rimasto aperto torna al metallo di tutti), e la carta aperta tiene fianco e taglio ma ha
     * la faccia dei riquadri, metallo non bombato - sotto c'è un modulo, e una bombatura in percentuale su
     * cinquecento punti è una vignetta sotto ai campi.
     */
    @Test
    @DisplayName("l'allenamento in corso e la carta dell'esercizio si premono: sono bottoni da quattro")
    void whatIsPressedIsAButton() throws IOException {
        Cascade sheet = Cascade.app();

        List<Cascade.El> allenamento = ALLENAMENTO;
        assertThat(sheet.winner(allenamento, "--solid", Cascade.Context.PHONE).value())
                .as("l'allenamento in corso ha il colore della velatura dell'accento")
                .contains("var(--accent)");
        List<Cascade.El> fermo = new java.util.ArrayList<>(allenamento);
        Cascade.El a = fermo.get(fermo.size() - 1);
        java.util.Set<String> classi = new java.util.LinkedHashSet<>(a.classes());
        classi.add("running-workout-stale");
        fermo.set(fermo.size() - 1, new Cascade.El(a.tag(), a.id(), classi, a.attributes(), a.first(), a.last()));
        assertThat(sheet.winner(fermo, "--solid", Cascade.Context.PHONE).value())
                .as("rimasto aperto torna al metallo di tutti")
                .isEqualTo("var(--surface-2)");

        List<Cascade.El> aperta = new java.util.ArrayList<>(CARTA_ESERCIZIO);
        Cascade.El d = aperta.get(aperta.size() - 1);
        aperta.set(aperta.size() - 1, new Cascade.El(d.tag(), d.id(), d.classes(), java.util.Set.of("open"), d.first(), d.last()));
        Cascade.Winner ombre = sheet.winner(aperta, "box-shadow", Cascade.Context.PHONE);
        assertThat(ombre.value().replaceAll("\\s+", " "))
                .as("aperta tiene il taglio e il fianco da quattro (vince «%s»)", ombre.selector())
                .startsWith("var(--button-bevel), var(--button-edge), var(--shadow-button)");
        assertThat(sheet.winner(aperta, "background", Cascade.Context.PHONE).value())
                .as("aperta la faccia è piatta, sotto c'è un modulo")
                .isEqualTo("var(--metal-face)");
        assertThat(sheet.winner(aperta, "--button-glow", Cascade.Context.PHONE).value())
                .as("e l'anello dell'accento passa dal bagliore del bottone")
                .contains("var(--accent-line)");
    }

    private static int lastStep(String ramp) {
        Matcher m = Pattern.compile("(\\d+)px \\1px 0 0").matcher(ramp);
        int last = 0;
        while (m.find()) {
            last = Math.max(last, Integer.parseInt(m.group(1)));
        }
        return last;
    }

    @Test
    @DisplayName("alla pressione il bottone resta com'è, spessore compreso")
    void activeButtonsStayStill() throws IOException {
        String sheet = css();
        assertThat(sheet).contains(".btn:active { transform: none; }");
        assertThat(rule(sheet, "button[class]:active,"))
                .contains("var(--button-bevel)")
                .contains("var(--button-edge)")
                .doesNotContain("var(--lift-edge");
    }

    /**
     * Le scelte e le righe non prendono la materia dei bottoni: non sono bottoni da premere. Dal 27/09 le
     * pastiglie di scelta hanno il fianco da due dei riquadri, e i passi «‹ Precedente / Successiva ›»
     * restano piatti (Luca: «pastiglie con bordo 2px, presente e successiva piatti»). I segni ({@code .orb-x}) non prendono
     * la materia dei bottoni sull'elemento: dal 27/09 hanno una tessera loro, più sottile, sul
     * {@code ::before} ({@code OrbXStyleTest}).
     */
    @Test
    @DisplayName("segni, chip e comandi compatti non prendono la materia dei bottoni")
    void compactControlsAreFlat() throws IOException {
        String sheet = css();

        assertThat(rule(sheet, ".programme-step {")).as(".programme-step {")
                .doesNotContain("var(--lift-edge")
                .doesNotContain("var(--button-");
        // Le pastiglie della striscia hanno il fianco da due dei riquadri dal 27/09 («pastiglie con bordo
        // 2px», Luca), ma non la materia dei bottoni (DominoTileStyleTest.theChoicePillsHaveATwoPixelSide).
        assertThat(rule(sheet, ".programme-chip {")).as(".programme-chip {").doesNotContain("var(--button-");
        Cascade cascade = Cascade.app();
        List<Cascade.El> x = Cascade.chain("html", "body", "main.app-shell", "section.card", "button.orb-x");
        assertThat(cascade.winner(x, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(cascade.winner(x, "background", Cascade.Context.PHONE).value()).isEqualTo("transparent");
        // Le X della scheda, che dal 05/10 stanno nella carta: quella dell'esercizio e quella di ogni serie.
        for (List<Cascade.El> planX : List.of(
                Cascade.chain("html", "body", "main.app-shell", "div#plan-builder", "section#plan-read.plan-read",
                        "ol.plan-read-list", "li.card.plan-read-item", "form.plan-line-remove", "button.orb-x.plan-exercise-x"),
                Cascade.chain("html", "body", "main.app-shell", "div#plan-builder", "section#plan-read.plan-read",
                        "ol.plan-read-list", "li.card.plan-read-item", "form.plan-line", "div.session-grid.session-grid-kg",
                        "button.orb-x.plan-set-x"))) {
            assertThat(cascade.winner(planX, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
            assertThat(cascade.winner(planX, "background", Cascade.Context.PHONE).value()).isEqualTo("transparent");
        }
    }
}
