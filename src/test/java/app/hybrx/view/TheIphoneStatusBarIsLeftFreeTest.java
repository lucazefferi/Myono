package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nell'app su iPhone la barra di Hybrx non finisce sotto l'ora e la batteria (20/10, Luca, con la cattura della prima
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
        }
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .contains("--safe-top: env(safe-area-inset-top, 0px)");
    }
}
