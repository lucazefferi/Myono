package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.controller.AppearanceController;
import app.myono.controller.CurrentAthlete;
import app.myono.controller.LayoutModels;
import app.myono.controller.ThemeAdvice;
import app.myono.dto.AthleteProfile;
import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.exception.NotFoundException;
import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.Role;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.UserService;

/**
 * Lo stile, Bento o Galassia, accanto alla tavolozza (13/11).
 *
 * <p>Luca, 12/11: <i>«imposta un selettore affianco a quello delle palette che permette di passare dallo stile attuale
 * (bento, un pallino color accento pieno) e uno per passare a questo (stile galassia, pallino con alone glow)»</i>. La
 * scelta si salva sull'account, arriva nel tag {@code <html data-style>} di ogni pagina, e il foglio di stile accende
 * Galassia da lì. Ogni pezzo si prova dove si vede: il tag e il selettore sulla pagina resa, il controller su quello che
 * salva, il foglio sul blocco che lo stile accende.
 */
class GalassiaTest {

    private static final CurrentUser LUCA = new CurrentUser(UUID.randomUUID(), "luca@example.com", "Luca", Role.USER);

    /** Una pagina che non c'è: la pagina d'errore porta il layout intero, con gli stessi valori degli advice. */
    @Controller
    static class Nowhere {
        @GetMapping("/non-c-e")
        String nowhere() {
            throw new NotFoundException("nothing here");
        }
    }

    private static AthleteProfile profile(LookStyle style) {
        return new AthleteProfile("Luca", "luca@example.com", LocalDate.of(1990, 5, 14), null, null, null,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, null, null, null, null, null, null, "Europe/Rome",
                false, style);
    }

    private static String page(LookStyle style) throws Exception {
        MvcResult result = MockMvcBuilders.standaloneSetup(new Nowhere())
                .setControllerAdvice(new GlobalMvcExceptionHandler(LayoutModels.of(profile(style), LUCA))).build()
                .perform(MockMvcRequestBuilders.get("/non-c-e")).andReturn();
        return LayoutPages.render(result.getModelAndView().getViewName(),
                new HashMap<>(result.getModelAndView().getModel()), true);
    }

    @Test
    @DisplayName("lo stile dell'atleta e' nel tag html, e chi non ha fatto l'accesso ha Bento")
    void theStyleIsOnTheTag() throws Exception {
        assertThat(page(LookStyle.GALASSIA)).containsPattern("<html[^>]*data-style=\"galassia\"");
        assertThat(page(LookStyle.BENTO)).containsPattern("<html[^>]*data-style=\"bento\"");

        CurrentAthlete nobody = mock(CurrentAthlete.class);
        when(nobody.profile()).thenReturn(Optional.empty());
        assertThat(new ThemeAdvice(nobody, mock(AthleteClock.class), true).currentStyle()).isEqualTo("bento");
        CurrentAthlete luca = mock(CurrentAthlete.class);
        when(luca.profile()).thenReturn(Optional.of(profile(LookStyle.GALASSIA)));
        assertThat(new ThemeAdvice(luca, mock(AthleteClock.class), true).currentStyle()).isEqualTo("galassia");
    }

    @Test
    @DisplayName("il selettore offre i due stili, segna quello in uso e lo dice chiuso con il suo pallino")
    void theSelectorOffersBoth() throws Exception {
        String page = page(LookStyle.GALASSIA);
        Matcher selector = Pattern.compile("(?s)<details class=\"appearance appearance-style\"[^>]*>.*?</details>").matcher(page);
        assertThat(selector.find()).as("il selettore dello stile, accanto a quello della tavolozza").isTrue();
        String html = selector.group();

        assertThat(html).contains("<span class=\"style-dot style-dot-galassia\" aria-hidden=\"true\"></span>");
        for (LookStyle style : LookStyle.values()) {
            assertThat(html).as(style.id()).containsPattern(
                    "<button type=\"submit\" name=\"style\" value=\"" + style.id() + "\"[^>]*class=\"style-choice[^\"]*\"");
        }
        assertThat(html).containsPattern("value=\"galassia\"[^>]*class=\"style-choice is-current\"[^>]*aria-current=\"true\"");
        assertThat(html).doesNotContainPattern("value=\"bento\"[^>]*aria-current");
        assertThat(html).as("lo stesso modulo della tavolozza, verso /appearance").contains("action=\"/appearance\"");
        // I due pannelli stanno nello stesso punto: con lo stesso nome si aprono uno alla volta (revisione del 13/11).
        assertThat(page).contains("<details class=\"appearance\" name=\"appearance\">")
                .contains("<details class=\"appearance appearance-style\" name=\"appearance\">");
    }

    @Test
    @DisplayName("il controller salva lo stile che riceve, solo quello, e un valore sconosciuto e' Bento")
    void theControllerSavesWhatItReceives() throws Exception {
        UserService users = mock(UserService.class);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(LUCA);
        var mvc = MockMvcBuilders.standaloneSetup(new AppearanceController(users, current)).build();

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("style", "galassia"));
        verify(users).updateAppearance(LUCA.id(), null, LookStyle.GALASSIA);

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("style", "<script>"));
        verify(users).updateAppearance(LUCA.id(), null, LookStyle.BENTO);

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("accent", "neon"));
        verify(users).updateAppearance(LUCA.id(), Accent.NEON, null);
    }

    @Test
    @DisplayName("ogni stile oltre Bento ha il suo blocco nel foglio, e il suo nome e la sua riga nelle due lingue")
    void everyStyleHasItsSheetAndItsWords() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (LookStyle style : LookStyle.values()) {
            if (style != LookStyle.DEFAULT) {
                assertThat(css).as(style.id()).contains(":root[data-style=\"" + style.id() + "\"]");
            }
            for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
                Properties words = new Properties();
                try (InputStream in = Files.newInputStream(Path.of("src/main/resources", bundle))) {
                    words.load(in);
                }
                assertThat(words).as(bundle + " " + style.id())
                        .containsKey("style." + style.id()).containsKey("style." + style.id() + ".hint");
            }
        }
    }

    /**
     * Luca, 13/11: <i>«Myono dice il testo deve essere bianco»</i>. Bianco pieno, non {@code --ink} (#f4f4fa, che tira
     * all'azzurro): chiesto alla cascata, per il testo del consiglio e per il comando che lo apre.
     */
    @Test
    @DisplayName("in Galassia il testo di «Myono dice» è bianco pieno, e «Leggi tutto» pure")
    void myonoSaysIsWhite() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        java.util.List<Cascade.El> box = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell", "section.card",
                "div.box-comment", "div.ai-feedback", "div.ai-feedback-box");
        assertThat(css.winner(box, "color", phone).value()).isEqualTo("#fff");
        java.util.List<Cascade.El> more = new java.util.ArrayList<>(box);
        more.add(Cascade.El.of("details.advice-more"));
        more.add(Cascade.El.of("summary"));
        assertThat(css.winner(more, "color", phone).value()).isEqualTo("#fff");
        // In Bento il riquadro resta pieno nell'accento, con il suo inchiostro.
        java.util.List<Cascade.El> bento = new java.util.ArrayList<>(box);
        bento.set(0, Cascade.El.of("html[data-style=bento]"));
        assertThat(css.winner(bento, "color", phone).value()).isEqualTo("var(--on-accent)");
    }

    /** Il modulo dell'anello in {@code app.js}, senza i commenti: quello che il browser esegue. */
    private static String ringModule() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int start = js.indexOf("L'anello di Galassia: la luce disegnata una volta.");
        assertThat(start).as("il modulo dell'anello").isPositive();
        String module = js.substring(start, js.indexOf("window.myonoAnello", start));
        return module.replaceAll("(?m)//.*$", "").replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /**
     * L'alone dell'anello si disegna anche su iPhone (13/11, Luca dall'app: <i>«Anello non ha proprio nessun alone»</i>). Era
     * fatto con il {@code filter} della tela, che Safari non ha: lì il modulo saltava l'alone, e nel banco con Chromium si
     * vedeva. Ora la sfocatura è fatta a mano sui punti della tela ({@code getImageData}), che c'è in ogni browser; e non con
     * l'ombra della tela ({@code shadowBlur}), che pezzo per pezzo si sommava e faceva l'alone più denso di quello dei pallini.
     */
    @Test
    @DisplayName("l'alone dell'anello è sfocato a mano, che Safari sa fare, e non con il filter, che Safari non ha")
    void theHaloWorksOnSafari() throws IOException {
        assertThat(ringModule()).doesNotContainPattern("\\.filter\\s*=").doesNotContain("'filter' in")
                .doesNotContain("shadowBlur").contains("getImageData").contains("putImageData");
    }

    /**
     * L'alone dell'anello non finisce tagliato dal bordo della tessera (13/11, Luca: <i>«Ancora meno alone, non deve risultare
     * tagliato dal bordo della scheda»</i>). La tessera della condizione ha {@code overflow: hidden}, e fra l'anello e i suoi
     * lati ci sono 12 punti: l'alone ci finiva contro di netto. Ora si somma su una tela sua, che il modulo spegne prima del
     * bordo del primo contenitore che taglia ({@code sfuma}, con {@code destination-in}), stretta di quanto la tela si allarga
     * quando batte ({@code gauge-light}): al picco, altrimenti, l'alone tornava tagliato per mezzo secondo.
     */
    @Test
    @DisplayName("l'alone dell'anello si spegne prima del bordo della tessera")
    void theHaloFadesBeforeTheTileEdge() throws IOException {
        assertThat(ringModule()).contains("destination-in").contains("riquadro(anello)").containsPattern("sfuma\\(m,");

        // La tela batte (gauge-light) e si allarga: la rampa si stringe di tanto, e il numero è quello del foglio.
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        int keyframes = css.indexOf("@keyframes gauge-light {");
        assertThat(keyframes).as("il battito della tela nel foglio").isPositive();
        Matcher beat = Pattern.compile("scale\\((1\\.\\d+)\\)").matcher(css.substring(keyframes, css.indexOf("\n}", keyframes)));
        assertThat(beat.find()).as("il battito della tela nel foglio").isTrue();
        assertThat(ringModule()).contains("var BATTITO = " + beat.group(1) + ";").contains("/ BATTITO");
    }

    /**
     * L'anello ha l'alone dei pallini della settimana (13/11, Luca: <i>«Dai stesso alone dei pallini, identico come estensione
     * e densità»</i>). I numeri stanno in due posti - il box-shadow del pallino nel foglio, e {@code ALONE} nel modulo, che
     * sfoca la tela a mano - e questa prova li tiene al passo: le due ombre del pallino, sfocatura, allargamento e opacità,
     * sono le due luci dell'anello, dipinte nell'ordine del foglio (la prima ombra scritta sta sopra).
     */
    @Test
    @DisplayName("l'alone dell'anello ha la sfocatura, l'allargamento e l'opacità dei pallini della settimana")
    void theRingHasTheHaloOfTheDots() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        Matcher rule = Pattern.compile("\\.tile-week \\.week-col\\.is-past \\{\\s*box-shadow:([^;]*);").matcher(css);
        assertThat(rule.find()).as("l'alone del pallino nel foglio").isTrue();
        Matcher shadow = Pattern.compile("0 0 (\\d+)px (\\d+)(?:px)? color-mix\\(in srgb, var\\(--accent-2\\) (\\d+)%")
                .matcher(rule.group(1));
        java.util.List<String> dots = new java.util.ArrayList<>();
        while (shadow.find()) {
            dots.add(0, "[" + shadow.group(1) + ", " + shadow.group(2) + ", " + Double.parseDouble(shadow.group(3)) / 100 + "]");
        }
        assertThat(dots).as("le ombre del pallino").hasSize(2);

        assertThat(ringModule()).contains("var ALONE = [" + String.join(", ", dots) + "];");
    }
}
