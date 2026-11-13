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

    /**
     * L'alone dell'anello si disegna anche su iPhone (13/11, Luca dall'app: <i>«Anello non ha proprio nessun alone»</i>). Era
     * fatto con il {@code filter} della tela, che Safari non ha: lì il modulo saltava l'alone, e nel banco con Chromium si
     * vedeva. Ora è l'ombra della tela ({@code shadowBlur}), che c'è in ogni browser. Il fatto è del sorgente - una
     * proprietà che non deve comparire - e la ricerca sta dentro al modulo dell'anello, senza i commenti.
     */
    @Test
    @DisplayName("l'alone dell'anello è l'ombra della tela, che Safari ha, e non il filter, che Safari non ha")
    void theHaloWorksOnSafari() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int start = js.indexOf("L'anello di Galassia: la luce disegnata una volta.");
        assertThat(start).as("il modulo dell'anello").isPositive();
        String module = js.substring(start, js.indexOf("window.myonoAnello", start));
        String code = module.replaceAll("(?m)//.*$", "").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(code).doesNotContainPattern("\\.filter\\s*=").doesNotContain("'filter' in")
                .contains("shadowBlur").contains("shadowColor");
    }

    /**
     * L'alone dell'anello non finisce tagliato dal bordo della tessera (13/11, Luca: <i>«Ancora meno alone, non deve risultare
     * tagliato dal bordo della scheda»</i>). La tessera della condizione ha {@code overflow: hidden}, e fra l'anello e i suoi
     * lati ci sono 12 punti: una sfocatura di 48 ci finiva contro di netto. Ora l'alone si somma su una tela sua, che il modulo
     * spegne prima del bordo del primo contenitore che taglia ({@code sfuma}, con {@code destination-in}); e nessuna passata
     * sfoca più di 20 punti, l'alone «ancora meno» di quel giorno.
     */
    @Test
    @DisplayName("l'alone dell'anello si spegne prima del bordo della tessera, e nessuna passata sfoca più di 20")
    void theHaloFadesBeforeTheTileEdge() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int start = js.indexOf("L'anello di Galassia: la luce disegnata una volta.");
        String module = js.substring(start, js.indexOf("window.myonoAnello", start));
        String code = module.replaceAll("(?m)//.*$", "").replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(code).contains("destination-in").contains("riquadro(anello)").containsPattern("sfuma\\(m,");

        java.util.regex.Matcher passes = java.util.regex.Pattern.compile("\\[(\\[\\d+, [\\d.]+\\](?:, \\[\\d+, [\\d.]+\\])*)\\]\\.forEach")
                .matcher(code);
        assertThat(passes.find()).as("le passate dell'alone").isTrue();
        java.util.regex.Matcher blur = java.util.regex.Pattern.compile("\\[(\\d+),").matcher(passes.group(1));
        while (blur.find()) {
            assertThat(Integer.parseInt(blur.group(1))).as("la sfocatura di una passata").isLessThanOrEqualTo(20);
        }
    }
}
