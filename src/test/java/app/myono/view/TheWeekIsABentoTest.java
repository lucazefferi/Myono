package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La sezione della settimana e' una pila di tessere, come nel mock del bento (Luca, 29/09: <i>«modifica la sezione della
 * settimana cosi', il piu' simile possibile, tranne le icone: voglio le nostre originali»</i>): la testata con il nome, «Il
 * mese» e le frecce; la riga del blocco con la sua barra; i sette giorni; la gara con la penna e la X in due pastiglie; i due
 * comandi in fondo. {@code section.next-workout} non e' piu' una carta.
 */
class TheWeekIsABentoTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("la sezione non e' una carta; la testata sta dentro ogni pannello; i due comandi hanno la loro etichetta")
    void theMarkupIsAStackOfTiles() throws Exception {
        String main = new HomePages().render(Map.of());
        String next = TemplatePages.element(main, "<section class=\"next-workout\"");
        assertThat(next).as("la sezione non e' una carta").isNotEmpty();
        assertThat(main).doesNotContain("class=\"card next-workout\"");
        assertThat(next).contains("class=\"week-head\"").contains("week-panel-when")
                // Luca, 06/12, con la cattura barrata: «togli le scritte sopra e le date sotto e accorcia tutto»
                .as("niente «La settimana», «Il mese» e date").doesNotContain("week-head-title").doesNotContain("week-head-month")
                .doesNotContain("week-panel-range");
        assertThat(next).as("un'etichetta piccola e una frase, sui due comandi")
                .contains("manual-entry-kicker").contains("manual-entry-what").contains("manual-entry-flag");
    }

    @Test
    @DisplayName("le tessere della settimana hanno il materiale del bento: fianco da due, filo di luce, ombra corta")
    void theTilesShareTheMaterial() throws IOException {
        String css = css();
        int at = css.indexOf(".next-workout .week-cycle,");
        assertThat(at).as("le tessere sono nel gruppo del materiale").isPositive();
        // Luca, 06/12: «togli il box che contiene le pastiglie questa settimana e le frecce laterali»
        assertThat(css).as("la testata non e' piu' una tessera").doesNotContain(".next-workout .week-head,");
        String rule = css.substring(at, css.indexOf("}", at));
        assertThat(rule).contains(".next-workout .week-cycle").contains(".next-workout .week-panel > .week-strip")
                .contains(".next-workout .record-tile.event-row > .record-open").contains(".next-commands .manual-entry-open")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-tile)");
    }

    @Test
    @DisplayName("sotto la gara: «+ un'altra» dentro alla carta, le tessere basse col titolo a destra del segno")
    void theCommandsAreLow() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".next-workout .week-dates-more { position: relative; margin: -50px 0 4px; }")
                .contains(".next-workout .week-dates-many .record-tile.event-row > .record-open { min-height: 100px; }")
                .containsPattern("\\.next-commands \\.manual-entry-open \\{\\s*display: grid;\\s*grid-template-columns: 44px minmax\\(0, 1fr\\);");
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"), StandardCharsets.UTF_8))
                .as("la classe la scrive il server").contains("'week-dates-many'");
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .as("la tessera sotto la settimana crea un piano (03/11; dal 06/10 era «Aggiungi attività»)")
                .contains("home.plan.create=Crea un piano");
    }

    /**
     * Le tre settimane della pista hanno le stesse misure (Luca, 29/09, con lo screenshot di due settimane affiancate a meta'
     * scorrimento: testate, blocchi e giorni a quote diverse). Misurato nel browser con tre pannelli: testata 125/131/125,
     * blocco 47/63/63, giorni 138/104/104 - adesso 131, 64 e 138 in tutte e tre.
     */
    @Test
    @DisplayName("le tre settimane hanno la stessa testata, lo stesso blocco e gli stessi giorni: il rientro della pastiglia a tutte")
    void theThreeWeeksLineUp() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        int name = css.indexOf(".week-panel-name {");
        assertThat(css.substring(name, css.indexOf('}', name))).as("il rientro sta sul nome, non solo su quello di oggi")
                .contains("padding: 8px 16px;").contains("border: 1px solid transparent;");
        int now = css.indexOf(".week-panel-now .week-panel-name {");
        assertThat(css.substring(now, css.indexOf('}', now))).doesNotContain("padding");
        int cycle = css.indexOf(".week-cycle {");
        assertThat(css.substring(cycle, css.indexOf('}', cycle))).contains("min-height: 64px;");
        assertThat(css).contains(".week-carousel .week-panel > .week-strip { flex: 1 1 auto; }");
    }

    /**
     * La settimana compatta. Dal 06/12 la testata e' la sola tessera del nome con le frecce, senza riquadro (Luca: <i>«togli
     * le scritte sopra e le date sotto e accorcia tutto così occupa meno spazio»</i>, e <i>«togli il box che contiene le
     * pastiglie questa settimana e le frecce laterali»</i>): alta 36 (era 136, e 131 prima del 02/11); le frecce in cima e sul
     * filo delle tessere sotto, alla stessa altezza del nome, misurato in Chromium a 390. I giorni 107 (erano 131, 02/11).
     * Qui i numeri che lo fanno, chiesti alla cascata sulla catena vera.
     */
    @Test
    @DisplayName("la testata compatta: il blocco della settimana a meta' fra titolo e bordo, le frecce sul suo centro")
    void theHeadIsCompact() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> panel = Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-carousel", "div.week-track", "section.week-panel");
        List<Cascade.El> head = with(panel, "div.week-head");
        assertThat(css.winner(head, "padding-top", phone).value()).as("senza riquadro, niente rientro (06/12)").isEqualTo("0");
        assertThat(css.winner(head, "padding-bottom", phone).value()).isEqualTo("0");
        List<Cascade.El> when = with(head, "p.week-panel-when");
        assertThat(css.winner(when, "margin-top", phone).value()).isEqualTo("0");
        List<Cascade.El> arrow = Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-carousel", "a.week-nav.week-nav-next");
        assertThat(css.winner(arrow, "top", phone).value()).as("alla stessa altezza della tessera del nome").isEqualTo("0");
        assertThat(css.winner(arrow, "right", phone).value()).as("sul filo delle tessere sotto, non piu' rientrate nel riquadro")
                .isEqualTo("0");
        // La settimana di oggi e' una tessera scura con il bordo nell'accento e il raggio delle frecce (04/11, mock A).
        List<Cascade.El> name = with(with(head, "p.week-panel-when.week-panel-now"), "span.week-panel-name");
        assertThat(css.winner(name, "border-radius", phone).value()).isEqualTo("12px");
        assertThat(css.winner(name, "border-color", phone).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(name, "background", phone).value()).as("scura, non piena nell'accento")
                .isNotEqualTo("var(--accent)");
        assertThat(css.winner(arrow, "width", phone).value()).isEqualTo("36px");
        assertThat(css.winner(arrow, "height", phone).value()).isEqualTo("36px");
        List<Cascade.El> strip = with(panel, "ul.week-strip");
        assertThat(css.winner(strip, "padding-top", phone).value()).isEqualTo("8px");
        assertThat(css.winner(strip, "padding-bottom", phone).value()).isEqualTo("8px");
        List<Cascade.El> day = with(strip, "li.week-day");
        assertThat(css.winner(day, "padding-top", phone).value()).isEqualTo("4px");
        assertThat(css.winner(day, "padding-bottom", phone).value()).isEqualTo("4px");
    }

    /**
     * Le foto nell'angolo delle due carte grandi, il calendario del piano (06/12; fino ad allora il cronometro del 02/11) e lo stacco di «Attività recenti» (03/11).
     * Luca, 03/11: <i>«La foto in attività recenti è troppo grossa, ridimensionala un pochino perché la sfumatura copre troppa
     * parte della card»</i> e <i>«tutte le immagini sfumate nelle card dell'applicazione devono avere le sfumature che
     * ricadono nello stesso punto orizzontalmente e, dove possibile, anche verticalmente, in base alla lunghezza della
     * card»</i>. Quindi una casella sola: larga il 70% della carta, la foto intera nelle sue proporzioni, il nero che entra da
     * sinistra fino al 60% della carta (il punto in cui la foto di una seduta e' piena) e sale dal basso, e solo l'ultimo
     * tratto del nero che si scioglie nella carta. Cambia la foto, nient'altro.
     */
    @Test
    @DisplayName("le foto nell'angolo del piano e di «Attività recenti»: la stessa casella e la stessa sfumatura, cambia solo la foto")
    void theCornerPhotosFadeAlike() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> plan = Cascade.chain("html", "body", "main.app-shell", "section#sezione-programma.card.home-section");
        List<Cascade.El> recent = Cascade.chain("html", "body", "main.app-shell",
                "section#sezione-allenamenti.card.home-section");
        for (List<Cascade.El> card : List.of(plan, recent)) {
            assertThat(css.winner(card, "isolation", phone).value()).isEqualTo("isolate");
            java.util.function.Function<String, String> photo = property -> css.winner(card, property, phone, "::before").value();
            assertThat(photo.apply("position")).isEqualTo("absolute");
            assertThat(photo.apply("top")).isEqualTo("0");
            assertThat(photo.apply("right")).isEqualTo("0");
            assertThat(photo.apply("z-index")).isEqualTo("-1");
            assertThat(photo.apply("width")).as("piu' piccola dell'85%% del primo giro").isEqualTo("70%");
            assertThat(photo.apply("background")).as("il nero in passi, mai dritto (04/11: «troppo netta»)")
                    .startsWith("linear-gradient(to right, rgba(0, 0, 0, .85) 0%, rgba(0, 0, 0, .5) 16%")
                    .endsWith("var(--angolo-foto) center / cover no-repeat");
            assertThat(photo.apply("mask-image")).as("un'ellisse dall'angolo, non due rettangoli che si incontrano ad angolo retto")
                    .startsWith("radial-gradient(ellipse 115% 125% at 100% 0%, #000 42%").endsWith("transparent 100%)");
            assertThat(photo.apply("-webkit-mask-image")).isEqualTo(photo.apply("mask-image"));
        }
        assertThat(css.winner(plan, "--angolo-foto", phone).value()).isEqualTo("url('/img/home/programma-calendario-scrivania.webp')");
        assertThat(css.winner(plan, "aspect-ratio", phone, "::before").value()).as("la foto del calendario (06/12)")
                .isEqualTo("480 / 282");
        assertThat(css.winner(recent, "--angolo-foto", phone).value())
                .isEqualTo("url('/img/home/attivita-stacco-intero.webp')");
        assertThat(css.winner(recent, "aspect-ratio", phone, "::before").value()).as("niente ritaglio").isEqualTo("2197 / 1536");
        assertThat(Path.of("src/main/resources/static/img/home/attivita-stacco-intero.webp")).exists();
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String... more) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        for (String one : more) {
            longer.add(Cascade.El.of(one));
        }
        return longer;
    }

    /**
     * Luca, 28/10, con la cattura della home cerchiata attorno ad «Aggiungi attività» e «Fissa una gara o un evento»:
     * <i>«Rimuovi grassetto»</i>. Le scritte delle tessere sotto la settimana (e di «Registra un allenamento» in «Attività
     * recenti», stessa regola) sono nel peso del testo. Chiesto alla cascata, sulla catena vera.
     */
    @Test
    @DisplayName("le scritte delle tessere sotto la settimana non sono in grassetto")
    void theCommandsAreNotBold() throws IOException {
        var what = Cascade.chain("html", "body", "main.app-shell", "section.next-workout", "div.next-commands",
                "a.manual-entry.manual-entry-open", "span.manual-entry-what");
        assertThat(Cascade.app().winner(what, "font-weight", Cascade.Context.PHONE).value()).isEqualTo("400");
    }
}
