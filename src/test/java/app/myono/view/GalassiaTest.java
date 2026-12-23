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
    @DisplayName("lo stile dell'atleta e' nel tag html, e chi non ha fatto l'accesso ha Vetro (dal 23/12)")
    void theStyleIsOnTheTag() throws Exception {
        assertThat(page(LookStyle.GALASSIA)).containsPattern("<html[^>]*data-style=\"galassia\"");
        assertThat(page(LookStyle.BENTO)).containsPattern("<html[^>]*data-style=\"bento\"");

        CurrentAthlete nobody = mock(CurrentAthlete.class);
        when(nobody.profile()).thenReturn(Optional.empty());
        assertThat(new ThemeAdvice(nobody, mock(AthleteClock.class)).currentStyle()).as("Vetro for all since 23/12").isEqualTo("galassia");
        CurrentAthlete luca = mock(CurrentAthlete.class);
        when(luca.profile()).thenReturn(Optional.of(profile(LookStyle.BENTO)));
        assertThat(new ThemeAdvice(luca, mock(AthleteClock.class)).currentStyle()).as("the one chosen").isEqualTo("bento");
    }

    @Test
    @DisplayName("i due stili stanno nel pannello della tavolozza, un tondo solo, e quello in uso è segnato")
    void theSelectorOffersBoth() throws Exception {
        String page = page(LookStyle.GALASSIA);
        Matcher selector = Pattern.compile("(?s)<details class=\"appearance\">.*?</details>").matcher(page);
        assertThat(selector.find()).as("il tondo dell'aspetto").isTrue();
        String html = selector.group();

        for (LookStyle style : LookStyle.values()) {
            assertThat(html).as(style.id()).containsPattern(
                    "<button type=\"submit\" name=\"style\" value=\"" + style.id() + "\"[^>]*class=\"style-choice[^\"]*\"");
        }
        assertThat(html).containsPattern("value=\"galassia\"[^>]*class=\"style-choice is-current\"[^>]*aria-current=\"true\"");
        assertThat(html).doesNotContainPattern("value=\"bento\"[^>]*aria-current");
        assertThat(html).as("i colori e gli stili, nello stesso modulo verso /appearance")
                .containsPattern("(?s)<form class=\"appearance-panel\"[^>]*action=\"/appearance\".*name=\"accent\".*name=\"style\".*</form>");
        // 10/12, Luca: «bottone tema bento e galassia sta dentro a quello della palette».
        assertThat(page.split("<details class=\"appearance", -1)).as("un controllo solo per l'aspetto").hasSize(2);
    }

    @Test
    @DisplayName("il controller salva lo stile che riceve, solo quello, e un valore sconosciuto e' Galassia (dal 28/11)")
    void theControllerSavesWhatItReceives() throws Exception {
        UserService users = mock(UserService.class);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(LUCA);
        var mvc = MockMvcBuilders.standaloneSetup(new AppearanceController(users, current)).build();

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("style", "galassia"));
        verify(users).updateAppearance(LUCA.id(), null, LookStyle.GALASSIA);

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("style", "bento"));
        verify(users).updateAppearance(LUCA.id(), null, LookStyle.BENTO);

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("style", "<script>"));
        verify(users, org.mockito.Mockito.times(2)).updateAppearance(LUCA.id(), null, LookStyle.DEFAULT);

        mvc.perform(MockMvcRequestBuilders.post("/appearance").param("accent", "neon"));
        verify(users).updateAppearance(LUCA.id(), Accent.NEON, null);
    }

    @Test
    @DisplayName("ogni stile oltre Bento ha il suo blocco nel foglio, e il suo nome e la sua riga nelle due lingue")
    void everyStyleHasItsSheetAndItsWords() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        for (LookStyle style : LookStyle.values()) {
            // Bento è il foglio di base, senza un blocco suo; ogni altro stile ha il suo (anche ora che Vetro è il predefinito).
            if (style != LookStyle.BENTO) {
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
        // Since 15/12 Bento is the Galassia of the mocks: the box is white there too.
        java.util.List<Cascade.El> bento = new java.util.ArrayList<>(box);
        bento.set(0, Cascade.El.of("html[data-style=bento]"));
        assertThat(css.winner(bento, "color", phone).value()).isEqualTo("#fff");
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
     * Il vetro dei pieni (14/11, Luca: <i>«fai un effetto vetro col colore corrispondente con alone solo del colore
     * corrispondente»</i>, poi <i>«Vetro sì tutti i bottoni, anche i quadratini»</i>). In Galassia ogni pieno legge il suo colore
     * da {@code --vetro} - lo sfondo, il bordo e l'alone - e l'inchiostro torna bianco; chiesto alla cascata per ognuno, con il
     * colore giusto. Lo spento resta quello di tutti, e Bento resta pieno.
     */
    @Test
    @DisplayName("in Galassia ogni pieno è vetro nel suo colore con l'alone di quel colore; lo spento resta spento, Bento pieno")
    void theFillsAreGlass() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        String root = "html[data-style=galassia]";
        java.util.Map<String, java.util.List<Cascade.El>> fills = new java.util.LinkedHashMap<>();
        fills.put("var(--accent)", Cascade.chain(root, "body", "main.app-shell", "section.card", "button.btn.btn-primary"));
        fills.put("var(--danger)", Cascade.chain(root, "body", "dialog.confirm-dialog", "form.confirm-form",
                "div.confirm-actions", "button.btn.btn-danger"));
        fills.put("var(--accent-2)", Cascade.chain(root, "body", "main.app-shell", "div.next-commands",
                "a.manual-entry.manual-entry-open", "span.manual-entry-plus"));
        java.util.List<Cascade.El> nutrition = Cascade.chain(root, "body", "main.app-shell", "section.nutrition-today",
                "div.nutrition-actions");
        java.util.List<Cascade.El> meal = new java.util.ArrayList<>(nutrition);
        meal.add(Cascade.El.of("div.meal-log"));
        java.util.List<Cascade.El> ask = new java.util.ArrayList<>(nutrition);
        ask.add(Cascade.El.of("div.nutrition-ask"));
        for (java.util.Map.Entry<String, java.util.List<Cascade.El>> fill : fills.entrySet()) {
            assertGlass(css, fill.getValue(), fill.getKey(), phone);
            assertThat(css.winner(fill.getValue(), "color", phone).value()).as("l'inchiostro sul vetro").isEqualTo("var(--on-vetro)");
        }
        // The word on a fill is the other colour of the palette (20/12, Luca: «tutti bottoni color accento devono contenere
        // scritta in color dettaglio e viceversa»); white only on the fixed colours.
        assertThat(css.winner(fills.get("var(--accent)"), "--on-vetro", phone).value()).isEqualTo("var(--on-accent-fill)");
        assertThat(css.winner(fills.get("var(--accent-2)"), "--on-vetro", phone).value()).isEqualTo("var(--on-detail-fill)");
        assertThat(css.winner(ask, "--on-vetro", phone).value()).isEqualTo("var(--on-detail-fill)");
        assertThat(css.winner(fills.get("var(--danger)"), "--on-vetro", phone).value()).isEqualTo("#fff");
        assertGlass(css, meal, "var(--accent)", phone);
        assertGlass(css, ask, "var(--accent-2)", phone);
        // «Aggiungi un esercizio» del tracker e «Aggiungi esercizio» della scheda (14/11): erano rimasti rosa pieni.
        java.util.List<Cascade.El> add = Cascade.chain(root, "body", "main.app-shell", "div#workout-tracker",
                "form.plan-add-new", "button.plan-new.plan-add-open");
        assertGlass(css, add, "var(--accent)", phone);
        assertThat(css.winner(add, "--on-vetro", phone).value()).as("l'inchiostro sul vetro").isEqualTo("var(--on-accent-fill)");
        assertThat(css.winner(Cascade.chain(root, "body", "main.app-shell", "div.next-commands",
                "a.manual-entry.manual-entry-open", "span.manual-entry-plus.manual-entry-flag"), "--vetro", phone).value())
                .as("la bandierina resta nell'accento").isEqualTo("var(--accent)");

        // Lo spento è quello di tutti: un vetro acceso su un bottone che non si preme direbbe il contrario.
        assertThat(css.winner(Cascade.chain(root, "body", "main.app-shell", "section.card", "button.btn.btn-primary[disabled]"),
                "background", phone).value()).isEqualTo("var(--surface-2)");
        // Since 15/12 Bento is the Galassia of the mocks: its fills are glass too.
        assertGlass(css, Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "section.card",
                "button.btn.btn-primary"), "var(--accent)", phone);
    }

    private static void assertGlass(Cascade css, java.util.List<Cascade.El> chain, String colour, Cascade.Context phone) {
        String where = chain.get(chain.size() - 1).toString();
        assertThat(css.winner(chain, "--vetro", phone).value()).as(where + ": il colore del vetro").isEqualTo(colour);
        // Dal 16/12 lucido ma liscio (Luca: «non bombato», «riflesso netto»): il riflesso finisce di colpo a metà, e niente
        // bagliori ad angolo; il bordo è nel colore.
        assertThat(css.winner(chain, "background", phone).value()).as(where + ": il vetro").contains("var(--vetro)")
                .contains("49%, transparent 50%").doesNotContain("radial-gradient");
        // Dal 19/12 saturo (Luca, sul magenta: «sembra solo uva», poi il 3a): il colore si scurisce nel nero, mai nel blu
        // della pagina, che lo spegneva; il riflesso è leggero.
        assertThat(css.winner(chain, "background", phone).value()).as(where + ": il colore pieno, scurito nel nero")
                .contains("color-mix(in oklch, var(--vetro) 78%, black)").doesNotContain("rgb(12 13 24")
                .contains("rgb(255 255 255 / .14)");
        assertThat(css.winner(chain, "border", phone).value()).as(where + ": il bordo del suo colore").contains("var(--vetro)");
        assertThat(css.winner(chain, "box-shadow", phone).value()).as(where + ": l'alone del suo colore solo")
                .contains("color-mix(in srgb, var(--vetro)").doesNotContain("var(--accent").doesNotContain("var(--danger");
    }

    /**
     * Il box del cibo in Galassia (01/12, il mock approvato): la barra delle calorie effettive va dal dettaglio all'accento, e
     * i tre anelli dei macro hanno l'alone del loro colore - la luce che dal 14/11 aveva l'anello delle calorie accanto al
     * numero (Luca: <i>«con aloni come anello condizione»</i>), andato con il mock. In Bento la barra e gli archi sono pieni e
     * senza alone.
     */
    @Test
    @DisplayName("in Galassia la barra delle calorie va dal dettaglio all'accento e gli anelli dei macro hanno l'alone, anche nel nuovo Bento")
    void theCalorieRingGlows() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = new Cascade.Context(390, true, false);
        java.util.List<Cascade.El> arc = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell",
                "section.nutrition-today", "ul.macro-rings", "li.macro-ring.macro-carbs", "span.macro-ring-dial", "svg");
        // Sull'SVG intero, non sull'arco: Safari su iPhone non disegna un filtro su un pezzo dentro un SVG (01/12).
        assertThat(css.winner(arc, "filter", phone).value()).contains("var(--macro)");
        java.util.List<Cascade.El> fill = Cascade.chain("html[data-style=galassia]", "body", "main.app-shell",
                "section.nutrition-today", "div.nutrition-head", "div.nutrition-progress", "span.nutrition-progress-track",
                "span.macro-fill.fill-50");
        // Dal 01/12 la barra è un'onda: il colore sta in --bar, e lo prende l'onda (LE BARRE A ONDA).
        assertThat(css.winner(fill, "--bar", phone).value()).contains("var(--accent-2)").contains("var(--accent)");
        java.util.List<Cascade.El> bento = new java.util.ArrayList<>(arc);
        bento.set(0, Cascade.El.of("html[data-style=bento]"));
        // Since 15/12 Bento is the Galassia of the mocks: the same halo and the same bar.
        assertThat(css.winner(bento, "filter", phone).value()).contains("var(--macro)");
        java.util.List<Cascade.El> bentoFill = new java.util.ArrayList<>(fill);
        bentoFill.set(0, Cascade.El.of("html[data-style=bento]"));
        assertThat(css.winner(bentoFill, "--bar", phone).value()).contains("var(--accent-2)").contains("var(--accent)");
    }
}
