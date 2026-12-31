package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nell'app su iPhone la barra di Myono non finisce sotto l'ora e la batteria (20/10, Luca, con la cattura della prima
 * build di TestFlight: il marchio e il profilo erano sotto la barra di stato).
 *
 * <p>Il contenitore mette la pagina sotto la barra di stato; senza {@code viewport-fit=cover} WebKit da'
 * {@code env(safe-area-inset-top)} a zero, e senza qualcuno che lo usi lo spazio non c'e'. Si chiede alla cascata chi
 * vince sulla barra in alto e sul body delle pagine senza barra: il valore in pixel lo sa solo il telefono.
 */
class TheIphoneStatusBarIsLeftFreeTest {

    @Test
    @DisplayName("il viewport chiede tutto lo schermo, e la barra in alto e le pagine senza barra lasciano lo spazio")
    void theStatusBarIsLeftFree() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/templates/layout.html"), StandardCharsets.UTF_8))
                .contains("viewport-fit=cover");
        Cascade css = Cascade.app();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            Cascade.Winner bar = css.winner(Cascade.chain("html", "body", "nav.top"), "padding-top", where);
            assertThat(bar).as("la barra in alto").isNotNull();
            assertThat(bar.value()).as("la barra in alto").contains("--safe-top");
            Cascade.Winner page = css.winner(Cascade.chain("html", "body.no-chrome"), "padding-top", where);
            assertThat(page).as("una pagina senza barra").isNotNull();
            assertThat(page.value()).contains("--safe-top");
            // 15/12, Luca: «Menu laterale coperto da informazioni dei cell».
            Cascade.Winner drawer = css.winner(Cascade.chain("html", "body", "aside.menu-panel"), "padding-top", where);
            assertThat(drawer).as("il menu laterale").isNotNull();
            assertThat(drawer.value()).as("il menu laterale").contains("--safe-top");
        }
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .contains("--safe-top: env(safe-area-inset-top, 0px)");
    }

    /** The landing and the legal pages have a bar of their own (31/12, Davide: «Accedi» was under the battery). */
    @Test
    @DisplayName("la vetrina e le pagine legali lasciano libera l'ora, e il menu non allunga la barra")
    void theLandingBarClearsTheStatusBar() throws IOException {
        for (String page : List.of("landing", "legal/terms-it", "legal/terms-en", "legal/privacy-policy-it",
                "legal/privacy-policy-en")) {
            assertThat(Files.readString(Path.of("src/main/resources/templates", page + ".html"), StandardCharsets.UTF_8))
                    .as(page).contains("viewport-fit=cover").contains("class=\"lp-nav\"");
        }
        Cascade css = Cascade.ofText(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                + Files.readString(Path.of("src/main/resources/static/css/landing.css"), StandardCharsets.UTF_8));
        List<Cascade.El> bar = Cascade.chain("html", "body.lp", "header.lp-nav");
        assertThat(css.winner(bar, "padding-top", Cascade.Context.PHONE).value()).contains("--safe-top");
        assertThat(css.winner(Cascade.chain("html", "body.lp", "header.lp-nav", "div.lp-nav__inner", "div.lp-nav__cta",
                "label.lp-burger"), "margin-top", Cascade.Context.PHONE).value())
                .as("l'icona del menu è una label, e i margini dei moduli non sono suoi").isEqualTo("0");
    }

    /**
     * The head of the drawer (30/12, Davide: the photo and the X under the clock). In Bento the band climbs behind the
     * status bar and gives the room back in its padding; in Vetro it is a tile, and must not climb at all.
     */
    @Test
    @DisplayName("la testata del menu non finisce sotto l'ora, in Bento e in Vetro")
    void theHeadOfTheDrawerClearsTheStatusBar() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            List<Cascade.El> hero = Cascade.chain("html[data-style=" + style + "]", "body", "aside.menu-panel",
                    "div.menu-hero");
            for (String side : List.of("top", "right")) {
                boolean climbs = css.winner(hero, "margin-" + side, Cascade.Context.PHONE).value().contains("--safe-");
                boolean givesBack = css.winner(hero, "padding-" + side, Cascade.Context.PHONE).value().contains("--safe-");
                assertThat(givesBack).as(style + ", " + side).isEqualTo(climbs);
            }
        }
    }

    /**
     * In orizzontale la tacca sta a sinistra o a destra (23/10, Luca: «sistemala adesso»). La pagina è una colonna di
     * 520 punti in mezzo e non ci arriva; ci arrivano le tre cose larghe quanto lo schermo: il menu laterale, attaccato
     * al bordo destro, la corsa a schermo intero e il foglio dal basso, largo 720 su un telefono di 812.
     */
    @Test
    @DisplayName("in orizzontale il menu, la corsa e il foglio lasciano il posto alla tacca")
    void theNotchIsLeftFreeOnItsSide() throws IOException {
        // Nell'ordine della pagina: app.css, checkin.css, e live.css che la corsa aggiunge in fondo.
        StringBuilder sheets = new StringBuilder();
        for (String sheet : List.of("app.css", "checkin.css", "live.css")) {
            sheets.append(Files.readString(Path.of("src/main/resources/static/css", sheet), StandardCharsets.UTF_8));
        }
        Cascade css = Cascade.ofText(sheets.toString());
        // Un iPhone con la tacca, in orizzontale: 812 punti il mini, 932 il più largo.
        for (Cascade.Context where : List.of(new Cascade.Context(812, true, false),
                new Cascade.Context(932, false, false))) {
            assertThat(css.winner(Cascade.chain("html", "body", "aside.menu-panel"), "padding-right", where).value())
                    .as("il menu").contains("--safe-right");
            for (String side : List.of("left", "right")) {
                Cascade.Winner run = css.winner(
                        Cascade.chain("html", "body", "main.app-shell.live-shell.live-run"), "padding-" + side, where);
                assertThat(run.value()).as("la corsa, " + side).contains("--safe-" + side);
            }
            assertThat(css.winner(Cascade.chain("html", "body", "dialog.checkin-dialog"), "width", where).value())
                    .as("il foglio").contains("--safe-left").contains("--safe-right");
        }
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .contains("--safe-left: env(safe-area-inset-left, 0px)")
                .contains("--safe-right: env(safe-area-inset-right, 0px)");
    }
}
