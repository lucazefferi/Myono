package app.hybrx.view;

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

import app.hybrx.dto.AthleteProfile;
import app.hybrx.model.Accent;
import app.hybrx.model.AthleteType;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;

/**
 * Il cassetto, reso dentro al layout vero.
 *
 * <p><b>Chiesto così:</b> un'anteprima del menu con il disegno allegato — <i>«ogni tema deve avere
 * il suo gradiente, e riusa le icone che abbiamo nell'app»</i> — e poi, vista nei sette temi,
 * <i>«fallo»</i>.
 *
 * <p>Reso e non letto: la testata legge il nome e il tipo di atleta dal modello, ogni voce di primo
 * livello porta un'icona del frammento, e una sola chiave o un solo nome d'icona sbagliati sono un
 * errore di resa — che in un layout vuol dire <b>ogni</b> pagina troncata a metà con stato 200.
 * La pagina resa si scrive anche in {@code target/}, per guardarla.
 */
class TheDrawerRendersTest {

    private static final Path OUT = Path.of("target/cassetto");

    @Test
    @DisplayName("il cassetto si rende con il nome, il tipo di atleta e un'icona per ogni voce")
    void theDrawerRenders() throws Exception {
        String html = render(AthleteType.HYBRID, "/planned");
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("cassetto.html"), html);

        String cassetto = html.substring(html.indexOf("<aside class=\"menu-panel\""),
                html.indexOf("</aside>", html.indexOf("<aside class=\"menu-panel\"")));

        assertThat(cassetto)
                .as("la testata: il nome e come l'atleta si definisce, in due parole")
                .contains("menu-who-name\">Luca<")
                .contains("menu-who-kind\">Atleta ibrido<")
                .as("e l'iniziale dentro all'anello")
                .contains("<span>L</span>");
        assertThat(cassetto)
                .as("niente distintivo: gli abbonamenti sono un segnaposto")
                .doesNotContainIgnoringCase("premium");

        int voci = cassetto.split("class=\"menu-top\"", -1).length - 1;
        int icone = cassetto.split("<svg[^>]*class=\"ico", -1).length - 1;
        assertThat(voci).as("le voci di primo livello").isGreaterThanOrEqualTo(12);
        assertThat(icone)
                .as("un'icona per ogni voce di primo livello, piu' la X che chiude")
                .isEqualTo(voci + 1);

        assertThat(html)
                .as("la resa arriva in fondo: un'espressione rotta tronca la pagina con stato 200")
                .contains("</html>");
    }

    /**
     * <b>La foto del profilo nell'anello</b>, e chiesta solo quando il cassetto si apre.
     *
     * <p>Misurato nel browser, perché è lì che si vede: con {@code src} e {@code loading="lazy"}
     * Chrome la chiedeva a ogni pagina — il cassetto chiuso sta a 340 px dallo schermo, dentro al
     * margine con cui carica le immagini pigre — e per chi non ha una foto voleva dire un 404 a ogni
     * pagina. Con {@code data-src} e lo script: zero richieste a cassetto chiuso, una quando si
     * apre; senza foto resta l'iniziale, con la foto la foto. Qui restano i fatti che lo reggono.
     */
    @Test
    @DisplayName("la foto del profilo sta nell'anello, e si chiede solo aprendo il cassetto")
    void thePhotoIsAskedForOnlyWhenTheDrawerOpens() throws Exception {
        String html = render(AthleteType.HYBRID, "/dashboard");
        java.util.regex.Matcher foto = java.util.regex.Pattern
                .compile("<img[^>]*class=\"menu-ring-photo\"[^>]*>").matcher(html);
        assertThat(foto.find()).as("la foto sta nell'anello").isTrue();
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
    }

    @Test
    @DisplayName("chi non ha detto che atleta e', o ha detto «altro», ha solo il nome")
    void noKindNoSecondLine() throws Exception {
        for (AthleteType tipo : new AthleteType[] {null, AthleteType.OTHER}) {
            String html = render(tipo, "/dashboard");
            assertThat(html).contains("menu-who-name\">Luca<").doesNotContain("menu-who-kind");
        }
    }

    private static String render(AthleteType tipo, String currentPath) throws Exception {
        MockServletContext servletContext = new MockServletContext();
        GenericWebApplicationContext spring = new GenericWebApplicationContext(servletContext);
        spring.registerBean("webSecurityExpressionHandler",
                org.springframework.security.web.access.expression.DefaultWebSecurityExpressionHandler.class);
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
            view.render(model(tipo, currentPath), request, response);
            return response.getContentAsString();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static Map<String, Object> model(AthleteType tipo, String currentPath) {
        AthleteProfile profile = new AthleteProfile(
                "Luca", "atleta@example.com", LocalDate.of(1990, 5, 14),
                new BigDecimal("78.5"), new BigDecimal("181"), (short) 190,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, Sex.MALE, Lifestyle.ACTIVE, tipo,
                new BigDecimal("82"), new BigDecimal("38"), null, "Europe/Rome", false);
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
