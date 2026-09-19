package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il cassetto è sceso nella barra, il profilo è salito in testata, e tutto quello che sta sulla
 * barra è inclinato come la barra.
 *
 * <p><b>Chiesto così:</b> <i>"inverti queste icone"</i>, con una freccia dall'hamburger in alto a
 * destra all'omino della barra e una nell'altro verso. E: <i>"dai inclinazione alle icone della
 * barra come la barra"</i>.
 *
 * <p><b>Lo scambio ha una ragione sola, che vale per tutti e due i versi.</b> Il cassetto è la cosa
 * che si apre più spesso di questa applicazione — ci stanno dentro venti destinazioni — e viveva
 * nell'angolo in alto a destra, cioè il punto più lontano dal pollice su un telefono tenuto in una
 * mano. Il profilo si apre una volta ogni tanto, e occupava uno dei cinque posti della barra, che
 * sono i cinque posti più comodi dello schermo.
 */
class TheMenuCameDownToTheBarTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String layout() throws IOException {
        return withoutComments(Files.readString(LAYOUT, StandardCharsets.UTF_8));
    }

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /**
     * <b>I commenti si tolgono prima di cercare.</b> Quello rimasto in testata <em>spiega</em> che
     * l'hamburger se n'è andato, quindi lo nomina, e una grep sul file intero troverebbe la
     * spiegazione al posto del markup. È la trappola scritta in {@code CLAUDE.md}, e morde sempre
     * sulle verifiche di assenza come questa.
     */
    @Test
    @DisplayName("in testata c'e' il profilo, e nessun hamburger")
    void theHeaderCarriesTheProfile() throws IOException {
        String markup = layout();
        String header = markup.substring(markup.indexOf("<nav class=\"top\""),
                markup.indexOf("</nav>", markup.indexOf("<nav class=\"top\"")));

        assertThat(header)
                .contains("th:href=\"@{/profile}\"")
                .contains("aria-label=#{nav.profile}")
                .as("le tre righe non sono piu' qui")
                .doesNotContain("class=\"rbtn burger\"");
        assertThat(css())
                .as("e non c'e' piu' nemmeno il foglio che le disegnava")
                .doesNotContain(".burger span");
    }

    /**
     * <b>Una {@code <label>}, non un bottone e non un link.</b> Il cassetto è una casella di spunta
     * in cima al documento e si apre senza una riga di JavaScript; una label può vivere ovunque
     * nella pagina, ed è il motivo per cui lo scambio non ha dovuto toccare né il cassetto né il
     * modo in cui si apre.
     */
    @Test
    @DisplayName("il cassetto si apre dalla barra, e ancora senza script")
    void theDrawerOpensFromTheBar() throws IOException {
        String markup = layout();
        String bar = markup.substring(markup.indexOf("<nav class=\"bottom-bar\""));
        bar = bar.substring(0, bar.indexOf("</nav>"));

        assertThat(bar)
                .contains("<label for=\"menu-toggle\" class=\"bar-icon bar-menu\"")
                .contains("aria-label=#{nav.menu}")
                .as("e il profilo ha lasciato il posto")
                .doesNotContain("@{/profile}");
        assertThat(markup)
                .as("la casella di spunta che apre il cassetto e' sempre quella")
                .contains("id=\"menu-toggle\"");
    }

    /**
     * <b>La regola globale delle etichette va azzerata.</b> Il cassetto si apre da una {@code
     * <label>}, che in questo foglio prende {@code margin: 16px 0 8px}: dentro una riga di cinque
     * icone allineate al centro, un margine verticale asimmetrico spinge questa sola quattro pixel
     * più in basso delle altre quattro. È la stessa trappola che l'hamburger aveva già pagato in
     * testata, e si è portata dietro anche il trasloco.
     */
    @Test
    @DisplayName("la label del menu non prende il margine delle etichette dei moduli")
    void theMenuLabelUndoesTheGlobalMargin() throws IOException {
        // A CAPO PRIMA DEL SELETTORE, e non e' pignoleria: ".bar-menu {" sta anche dentro
        // ".menu-toggle:focus-visible ~ .bottom-bar .bar-menu {", che e' la regola del focus e non
        // ha nessun margine. Senza l'ancora questa prova leggeva quella e falliva su una regola
        // giusta - e' la trappola del nome dentro un nome piu' lungo, presa in casa.
        String css = css();
        int rule = css.indexOf("\n.bar-menu {");
        assertThat(rule).as("la regola della voce del menu nella barra").isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule))).contains("margin: 0");
    }

    /**
     * <b>L'inclinazione sta sui glifi, non sulla barra.</b> Un transform sull'elemento fisso lo
     * consegna al compositore, che i browser mobili riposizionano un fotogramma in ritardo durante
     * lo scorrimento — la barra balla, e {@code BottomBarAndSavedTest} lo sorveglia. Questi sono
     * figli, non l'elemento fisso.
     *
     * <p>E il microfono ha smesso di raddrizzarsi: il tasto era già inclinato e il suo glifo aveva
     * una controinclinazione apposta per restare dritto. Toglierla è tutto ciò che serviva.
     */
    @Test
    @DisplayName("i glifi della barra hanno la stessa inclinazione della barra")
    void theGlyphsLeanLikeTheBar() throws IOException {
        String css = css();

        assertThat(css)
                .contains(".bar-icon > svg { transform: skewX(-8deg); }")
                .as("il glifo del microfono non si raddrizza piu' dentro al suo tasto")
                .doesNotContain(".mic-fab > svg { transform: skewX(8deg); }");

        int bar = css.split("\\.bottom-bar::before \\{")[1].indexOf("skewX(-8deg)");
        assertThat(bar).as("ed e' la stessa della barra, non un angolo a caso").isGreaterThan(-1);
    }

    /**
     * <b>Il menu non ha nessun caso speciale</b>, ed è il punto d'arrivo di due tentativi sbagliati.
     *
     * <p>Uno {@code skewX} sposta la x in proporzione alla y: piega i tratti verticali e lascia
     * piatti quelli orizzontali, spostandoli. Su tre righe piatte il segno che ne esce è il
     * <em>taglio</em> della pila — quella di sopra un filo più a destra di quella sotto — e su dieci
     * pixel di altezza, a otto gradi, fa <b>1,4 px</b> in tutto. Discreto, ma è esattamente quanto
     * pende la barra.
     *
     * <p><b>Prima è stato disegnato nel tracciato, due volte, e tutte e due sbagliate.</b> Le righe
     * inclinate, ognuna in salita verso destra: <i>"righe orizzontali parallele, l'inclinazione deve
     * essere sull'asse X"</i>. Poi piatte ma sfalsate di due pixel l'una, scelti perché si vedessero:
     * due pixel su cinque di altezza sono ventidue gradi, quasi il triplo della barra — <i>"troppo
     * inclinato, allinea l'inclinazione dell'icona con quella del bordo della barra"</i>, segnalato
     * con due righe tracciate sopra la schermata che non erano parallele.
     *
     * <p>Quindi questa prova guarda un'<b>assenza</b>: che il tracciato sia tre tratti piatti e che
     * non esista nessuna regola che esenti o corregga questa icona. La misura giusta ce l'ha già il
     * foglio, una volta sola, per tutte e cinque.
     */
    @Test
    @DisplayName("il menu prende lo stesso skew delle altre, senza correzioni sue")
    void theMenuTakesTheSameSkewAsTheOthers() throws IOException {
        assertThat(layout())
                .as("tre tratti piatti: e' lo skew a sfalsarli, non il disegno")
                .contains("M4 7h16M4 12h16M4 17h16");
        assertThat(css())
                .as("nessuna regola sua: ci si e' provato due volte, ed era sbagliato due volte")
                .doesNotContain(".bar-menu > svg");
    }
}
