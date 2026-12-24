package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.View;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.AthleteType;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;

/**
 * Il cassetto, reso dentro al layout vero, con la foto del profilo in testata.
 *
 * <p>Il cassetto era stato ridisegnato — gradienti, icone, riquadri — e poi è tornato com'era:
 * <i>«annulla tutti i commit grafici sul menu laterale e rimettilo come era prima del redesign,
 * lascia solo la foto profilo a vista»</i>. Resta questa, e resta reso e non letto: la testata legge
 * il nome dal modello, e un'espressione sbagliata in un layout vuol dire ogni pagina troncata a
 * metà con stato 200. La pagina resa si scrive anche in {@code target/}, per guardarla.
 */
class TheDrawerRendersTest {

    private static final Path OUT = Path.of("target/cassetto");

    /**
     * <b>La foto del profilo, e chiesta solo quando il cassetto si apre.</b>
     *
     * <p>Misurato nel browser, perché è lì che si vede: con {@code src} e {@code loading="lazy"}
     * Chrome la chiedeva a ogni pagina — il cassetto chiuso sta dentro al margine con cui carica le
     * immagini pigre — e per chi non ha una foto voleva dire un 404 a ogni pagina. Con
     * {@code data-src} e lo script: zero richieste a cassetto chiuso, una quando si apre; senza foto
     * resta l'iniziale. Qui restano i fatti che lo reggono.
     */
    @Test
    @DisplayName("la foto del profilo sta in testata, e si chiede solo aprendo il cassetto")
    void thePhotoIsAskedForOnlyWhenTheDrawerOpens() throws Exception {
        String html = render(AthleteType.HYBRID, "/planned");
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("cassetto.html"), html);

        String testata = html.substring(html.indexOf("<div class=\"menu-head\">"),
                html.indexOf("</div>", html.indexOf("<div class=\"menu-head\">")));
        assertThat(testata)
                .as("l'iniziale sotto alla foto, che resta quando la foto non c'e'")
                .contains("<span>L</span>")
                .as("e al posto di MENU il nome, solo il nome")
                .containsPattern("class=\"menu-title\">Luca<");

        java.util.regex.Matcher foto = java.util.regex.Pattern
                .compile("<img[^>]*class=\"menu-avatar-photo\"[^>]*>").matcher(testata);
        assertThat(foto.find()).as("la foto sta in testata").isTrue();
        assertThat(foto.group())
                .contains("data-src=\"/profile/photo\"")
                .contains("data-hide-on-error")
                .as("nascosta finche' non e' arrivata")
                .containsPattern("\\shidden[\\s>]")
                .as("e nessun src nella pagina: sarebbe una richiesta a ogni pagina")
                .doesNotContainPattern("\\ssrc=");

        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(js)
                .as("l'immagine che non arriva si toglie, e l'evento si ascolta in cattura")
                .contains("img.matches('img[data-hide-on-error]')")
                .contains("img.hidden = true;\n    }\n  }, true);")
                .as("e la foto si chiede aprendo il cassetto")
                .contains("event.target.id !== 'menu-toggle'")
                .contains("img.src = img.getAttribute('data-src');");

        assertThat(html)
                .as("la resa arriva in fondo: un'espressione rotta tronca la pagina con stato 200")
                .contains("</html>");
    }

    /**
     * <b>E le icone accanto alle voci</b>: <i>«lascia le icone a lato delle voci nel menu
     * laterale»</i>. Una per ogni voce di primo livello, dal frammento delle icone: un nome d'icona
     * sbagliato non rende niente, e il conto qui non torna.
     */
    @Test
    @DisplayName("ogni voce di primo livello ha la sua icona")
    void everyTopEntryHasItsIcon() throws Exception {
        String html = render(AthleteType.HYBRID, "/dashboard");
        String cassetto = html.substring(html.indexOf("<aside class=\"menu-panel\""),
                html.indexOf("</aside>", html.indexOf("<aside class=\"menu-panel\"")));
        int voci = cassetto.split("class=\"menu-top[\" ]", -1).length - 1;
        // The stars are a span of three drawings since 15/12 (NoDrawingAnimatesInsideTest): the span is the icon.
        int icone = cassetto.split("<(?:svg|span)[^>]*class=\"ico[\" ]", -1).length - 1;
        // Sette dal 25/10: la home e i sei gruppi (TheDrawerHasTheMockGroupsTest); erano nove dal 30/09 (la home, cinque
        // gruppi e tre voci di sistema), undici dal taglio 9. Un pavimento: una voce in piu' non fa rosso.
        assertThat(voci).isGreaterThanOrEqualTo(7);
        assertThat(icone).as("una per voce, piu' la X che chiude").isEqualTo(voci + 1);
    }

    /**
     * 15/12, Luca: «nel menu laterale di un utente che non ha spese admin ecc stia tutto in una schermata». Inside the app
     * there is nothing to install: neither the install steps nor the separator above them are drawn.
     */
    @Test
    @DisplayName("nell'app il menu non disegna il promemoria per installarla, né il filo sopra")
    void theAppDrawerLeavesOutTheInstallSteps() throws Exception {
        String inApp = drawerOf(render(AthleteType.HYBRID, "/dashboard", true));
        assertThat(inApp).doesNotContain("class=\"menu-install\"").doesNotContain("class=\"menu-sep\"")
                .contains("class=\"menu-foot\"");
        String inBrowser = drawerOf(render(AthleteType.HYBRID, "/dashboard", false));
        assertThat(inBrowser).contains("class=\"menu-install\"").contains("class=\"menu-sep\"");
    }

    private static String drawerOf(String html) {
        int from = html.indexOf("<aside class=\"menu-panel\"");
        return html.substring(from, html.indexOf("</aside>", from));
    }

    /**
     * 23/12, Luca: «Con menu laterale aperto non devo poter interagire con gli elementi sotto, se ora tocco chiedi a myono
     * mentre menù è aperto mi apre tastiera sopra al menu».
     */
    @Test
    @DisplayName("with the drawer open the page under it takes no finger, and a field being written loses its keyboard")
    void nothingUnderTheOpenDrawerIsTouched() throws Exception {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).contains("\nbody:has(> .menu-toggle:checked) > :is(main, nav.top, .site-footer, .bottom-bar)"
                + " { pointer-events: none; }");

        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        int opened = script.indexOf("event.target.id !== 'menu-toggle' || !event.target.checked");
        assertThat(script.substring(opened, opened + 700)).contains("var writing = document.activeElement;")
                .contains("!writing.closest('.menu-panel')").contains("writing.blur();");
    }

    private static String render(AthleteType tipo, String currentPath) throws Exception {
        return render(tipo, currentPath, false);
    }

    private static String render(AthleteType tipo, String currentPath, boolean nativeApp) throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        spring.registerBean("webSecurityExpressionHandler",
                WebExpressions.class);
        spring.refresh();
        servletContext.setAttribute(
                org.springframework.web.context.WebApplicationContext
                        .ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, spring);

        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);
        engine.addDialect(new SpringSecurityDialect());

        ThymeleafViewResolver views = new ThymeleafViewResolver();
        views.setTemplateEngine(engine);
        views.setApplicationContext(spring);
        views.setCharacterEncoding("UTF-8");

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("atleta@example.com", "n/a",
                        AuthorityUtils.createAuthorityList("ROLE_USER")));
        try {
            View view = views.resolveViewName("banco/cassetto", Locale.ITALIAN);
            MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
            MockHttpServletResponse response = new MockHttpServletResponse();
            Map<String, Object> model = model(tipo, currentPath);
            model.put("nativeApp", nativeApp);
            view.render(model, request, response);
            return response.getContentAsString();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static Map<String, Object> model(AthleteType tipo, String currentPath) {
        AthleteProfile profile = new AthleteProfile(
                "Luca Rossi", "atleta@example.com", LocalDate.of(1990, 5, 14),
                new BigDecimal("78.5"), new BigDecimal("181"), (short) 190,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, Sex.MALE, Lifestyle.ACTIVE, tipo,
                new BigDecimal("82"), new BigDecimal("38"), null, "Europe/Rome", false, app.myono.model.LookStyle.BENTO, false);
        Map<String, Object> model = new HashMap<>();
        model.put("athlete", profile);
        model.put("currentPath", currentPath);
        model.put("theme", "dark");
        model.put("accent", "pink");
        model.put("accents", List.of(Accent.values()));
        model.put("setupBanners", List.of());
        return model;
    }
}
