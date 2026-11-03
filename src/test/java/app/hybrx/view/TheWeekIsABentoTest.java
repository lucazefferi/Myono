package app.hybrx.view;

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
        assertThat(next).contains("class=\"week-head\"").contains("class=\"week-head-title\"")
                .contains("week-head-month").contains("week-panel-when");
        assertThat(next).as("un'etichetta piccola e una frase, sui due comandi")
                .contains("manual-entry-kicker").contains("manual-entry-what").contains("manual-entry-flag");
    }

    @Test
    @DisplayName("le tessere della settimana hanno il materiale del bento: fianco da due, filo di luce, ombra corta")
    void theTilesShareTheMaterial() throws IOException {
        String css = css();
        int at = css.indexOf(".next-workout .week-head,");
        assertThat(at).as("la testata e' nel gruppo del materiale").isPositive();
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
                .as("la tessera sotto la settimana programma (06/10): la sua parola e' sua, non quella dell'allenamento fatto")
                .contains("home.plan.add=Aggiungi attività");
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
                .contains("padding: 4px 8px;");
        int now = css.indexOf(".week-panel-now .week-panel-name {");
        assertThat(css.substring(now, css.indexOf('}', now))).doesNotContain("padding");
        int cycle = css.indexOf(".week-cycle {");
        assertThat(css.substring(cycle, css.indexOf('}', cycle))).contains("min-height: 64px;");
        assertThat(css).contains(".week-carousel .week-panel > .week-strip { flex: 1 1 auto; }");
    }

    /**
     * La settimana compatta (Luca, 02/11, mock B, e poi: <i>«la pastiglia e l'intervallo delle date formano un blocco unico
     * che deve stare a metà strada tra il titolo sopra e il bordo della scheda inferiore»</i>). Misurato nel browser a 360 e a
     * 402, sulla settimana di oggi, con il titolo a 17: il fondo del titolo a 39 dalla cima della testata, il blocco da 57 a 102, la testata alta
     * 119 (era 131) - 18 punti sopra il blocco e 17 sotto; il centro delle frecce a 80, quello del blocco a 79,5; i giorni
     * 107 (erano 131). Qui i numeri che lo fanno, chiesti alla cascata sulla catena vera.
     */
    @Test
    @DisplayName("la testata compatta: il blocco della settimana a meta' fra titolo e bordo, le frecce sul suo centro")
    void theHeadIsCompact() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> panel = Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-carousel", "div.week-track", "section.week-panel");
        List<Cascade.El> head = with(panel, "div.week-head");
        assertThat(css.winner(head, "padding-top", phone).value()).isEqualTo("8px");
        assertThat(css.winner(head, "padding-bottom", phone).value()).isEqualTo("16px");
        assertThat(css.winner(with(head, "div.week-head-row", "h3.week-head-title"), "font-size", phone).value())
                .as("il titolo che si vede: `.card h3` batteva la regola del titolo, e il 20 del mock non si e' mai visto")
                .isEqualTo("17px");
        List<Cascade.El> when = with(head, "p.week-panel-when");
        assertThat(css.winner(when, "margin-top", phone).value()).isEqualTo("4px");
        assertThat(css.winner(when, "flex-direction", phone).value()).as("la pastiglia sopra, l'intervallo sotto")
                .isEqualTo("column");
        List<Cascade.El> arrow = Cascade.chain("html", "body", "main.app-shell", "section.card.home-section",
                "section.next-workout", "div.week-carousel", "a.week-nav.week-nav-next");
        assertThat(css.winner(arrow, "top", phone).value()).isEqualTo("62px");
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
     * Il coach nell'angolo del piano (Luca, 02/11, mock B): largo il 70% della carta, dietro al contenuto, sfumato in ogni
     * direzione da un'ellisse che ha il centro a tre quarti verso destra.
     */
    @Test
    @DisplayName("il piano ha il coach nell'angolo in alto a destra, dietro al contenuto e sfumato tutto intorno")
    void thePlanHasTheCoach() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> section = Cascade.chain("html", "body", "main.app-shell", "section#sezione-programma.card.home-section");
        assertThat(css.winner(section, "isolation", phone).value()).isEqualTo("isolate");
        java.util.function.Function<String, String> photo = property -> css.winner(section, property, phone, "::before").value();
        assertThat(photo.apply("background")).contains("url('/img/home/piano-cronometro-tavolo.webp')");
        assertThat(photo.apply("position")).isEqualTo("absolute");
        assertThat(photo.apply("top")).isEqualTo("0");
        assertThat(photo.apply("right")).isEqualTo("0");
        assertThat(photo.apply("width")).isEqualTo("70%");
        assertThat(photo.apply("z-index")).isEqualTo("-1");
        assertThat(photo.apply("mask-image"))
                .isEqualTo("radial-gradient(ellipse 62% 70% at 78% 30%, #000 35%, transparent 100%)");
        assertThat(photo.apply("-webkit-mask-image")).isEqualTo(photo.apply("mask-image"));
    }

    /**
     * Luca, 03/11, con la foto di uno stacco da terra e l'angolo in alto a destra di «Attività recenti» cerchiato: <i>«Nella
     * card ultime attività metti questa immagine»</i>; poi, vista con la sfumatura del cronometro: <i>«Non si vede bene il
     * bilanciere sotto, non sfumare l'immagine [...] con lo sfondo, ma crea una sfumatura di nero a scendere in modo da non
     * dover ritagliare l'immagine»</i>. La foto intera, nelle sue proporzioni, con un velo nero che scende e nessuna maschera.
     */
    @Test
    @DisplayName("«Attività recenti» ha lo stacco intero nell'angolo in alto a destra, con il nero da sinistra e dal basso")
    void theRecentActivitiesHaveTheLift() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> recent = Cascade.chain("html", "body", "main.app-shell",
                "section#sezione-allenamenti.card.home-section");
        assertThat(css.winner(recent, "isolation", phone).value()).isEqualTo("isolate");
        java.util.function.Function<String, Cascade.Winner> photo = property -> css.winner(recent, property, phone, "::before");
        // E «Più graduale la sfumatura delle immagini aggiungi gradiente di nero» (stesso giorno): il nero entra da sinistra e
        // sale dal basso sopra la foto, e solo il suo ultimo tratto si scioglie nella carta, perche' il nero non e' la faccia.
        assertThat(photo.apply("background").value())
                .startsWith("linear-gradient(to right, #000 0%")
                .contains("linear-gradient(to bottom, transparent")
                .contains("url('/img/home/attivita-stacco-intero.webp')");
        assertThat(photo.apply("aspect-ratio").value()).as("le proporzioni della foto: niente ritaglio").isEqualTo("2197 / 1536");
        assertThat(photo.apply("mask-composite").value()).isEqualTo("intersect");
        assertThat(photo.apply("-webkit-mask-image").value()).isEqualTo(photo.apply("mask-image").value());
        assertThat(photo.apply("top").value()).isEqualTo("0");
        assertThat(photo.apply("right").value()).isEqualTo("0");
        assertThat(photo.apply("z-index").value()).isEqualTo("-1");
        assertThat(Path.of("src/main/resources/static/img/home/attivita-stacco-intero.webp")).exists();
        assertThat(Path.of("src/main/resources/static/img/home/attivita-stacco-bilanciere.webp")).doesNotExist();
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
