package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Sulla home i pasti e i sette giorni stanno in «Dettagli alimentazione»</b> (Luca, 30/09: <i>«queste informazioni chiudile
 * dentro una card espandibile "dettagli alimentazione", [che] ha stesse logiche di quelle dell'allenamento previsto»</i>, con la
 * foto della padella filtrata come quelle degli sport). La carta e' fatta come «In programma · oggi»: l'occhiello, il nome, la V
 * che apre, la foto a destra. Sulla pagina del cibo quelle righe sono la pagina e restano aperte. Vista in Chromium a 390, chiusa
 * e aperta. Gli obiettivi erano nella piega anche loro, fino al 06/10: ora stanno sotto le barre, in vista
 * ({@code TheTargetsAreSetUnderTheBarsTest}).
 */
class TheFoodDetailsFoldOnTheHomeTest {

    @Test
    @DisplayName("sulla home: i pasti, i sette giorni e gli obiettivi nella tessera chiusa «Dettagli alimentazione»; su /diet no")
    void onTheHomeOnly() throws Exception {
        String home = new HomePages().render(Map.of());
        String card = TemplatePages.element(home, "nutrition-details");
        assertThat(card).as("la carta con la padella, che dal 02/11 è la testata").contains("data-photo=\"food\"")
                .contains("Alimentazione").contains("2 pasti").doesNotContain("id=\"pasti\"");
        String fold = TemplatePages.element(home, "<details class=\"nutrition-fold\"");
        assertThat(fold).contains("Dettagli alimentazione").contains("id=\"pasti\"")
                .contains("data-sheet-open=\"settimana\"").contains("data-sheet-open=\"obiettivi\"");
        assertThat(fold.substring(0, fold.indexOf("</summary>"))).as("chiusa: i pasti stanno nella piega")
                .doesNotContain("id=\"pasti\"");
        String diet = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        assertThat(diet).doesNotContain("nutrition-details").doesNotContain("nutrition-fold").contains("id=\"pasti\"");
    }

    @Test
    @DisplayName("la foto della padella c'e', ed e' posata come quelle degli sport")
    void thePhoto() throws Exception {
        assertThat(Path.of("src/main/resources/static/img/home/alimentazione-padella.webp")).exists();
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(css).contains(":is(.week-plan, .today-slide, .post-stock)[data-photo=\"food\"]::before { background-image: url('/img/home/alimentazione-padella.webp');");
    }

    /**
     * <b>Aprendo, la foto non si muove</b> (Luca, 30/09: <i>«quando espandi non devono spostarsi in basso, abbassale leggermente
     * verticalmente (6/8px) e lasciale cosi' anche quando si espande»</i>). Era alta quanto la carta fino a 170 punti, e «cover» la
     * ingrandiva e la spostava con la carta aperta. Misurata in Chromium: carta chiusa 91, foto 89; aperta, la foto resta 89 e nello
     * stesso posto, in tutte e quattro le carte. Dal 03/10 e' alta 125 in ogni carta, la gara compresa: una misura sola, la stessa
     * inquadratura e la stessa sfumatura («le card messe una sopra l'altra non risultino diverse per proporzioni, inquadrature e
     * gradienti»).
     */
    @Test
    @DisplayName("la foto e' alta 125 in ogni carta, con la stessa inquadratura e la stessa sfumatura")
    void thePhotoStaysPut() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        String rule = css.substring(css.indexOf(".week-plan[data-photo]::before {"));
        rule = rule.substring(0, rule.indexOf('}'));
        // Una misura sola per tutte le carte (03/10): 125, la stessa inquadratura e un'ellisse che arriva a zero in fondo.
        assertThat(rule).contains("height: 125px;").doesNotContain("100%, 170px")
                .contains("background-position: right var(--foto-y, 0%);")
                .contains("radial-gradient(ellipse 115% 85% at 100% 15%,");
    }
}
