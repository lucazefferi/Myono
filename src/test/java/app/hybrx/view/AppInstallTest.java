package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * Hybrx installed from the site, and the one file the whole thing hangs on.
 *
 * <p>There is no wrapper and no store: what turns this website into something that sits on a home
 * screen is {@code /manifest.json}. Chrome reads it and, when it is there and complete, offers
 * <i>Install Hybrx</i> — a dialogue with the name and the icon taken from that file. When it is
 * missing, unreadable or short of an icon, Chrome falls back to <i>Create shortcut</i>, where the
 * name is a text box the visitor fills in and the icon is whatever the page happened to have.
 *
 * <p>That is the fault this guards, and it is an invisible one: nothing fails to build, nothing
 * fails to render, and the only symptom is somebody ending up with an application called
 * "hybrx-production" on their phone. So the properties checked here are the ones that decide which
 * of the two dialogues appears, and they are read from the files rather than from comments about
 * them.
 */
class AppInstallTest {

    private static final Path STATIC = Path.of("src/main/resources/static");
    private static final Path MANIFEST = STATIC.resolve("manifest.json");
    private static final Path LANDING = Path.of("src/main/resources/templates/landing.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/app-install.html");
    private static final Path APP_CSS = STATIC.resolve("css/app.css");
    private static final Path LANDING_CSS = STATIC.resolve("css/landing.css");
    private static final Path SECURITY =
            Path.of("src/main/java/app/hybrx/config/SecurityConfig.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static JsonNode manifest() throws IOException {
        return app.hybrx.TestJson.mapper().readTree(MANIFEST.toFile());
    }

    /**
     * The name, which is the whole reason the manifest is here.
     *
     * <p>Asked for in those words: the installed application has to be called Hybrx, and preferably
     * not be renameable. It is not renameable exactly when the name comes from this file — Chrome's
     * install dialogue prints {@code name} and offers no field to change it, while the shortcut
     * dialogue it falls back to without a manifest offers nothing else.
     *
     * <p>Both names are pinned. {@code name} is what the dialogue says; {@code short_name} is what
     * ends up under the icon, and a launcher with room for eight characters shows the second one.
     */
    @Test
    @DisplayName("it installs as Myono, and nobody is asked what to call it")
    void theNameComesFromTheFileAndNotFromATextBox() throws IOException {
        JsonNode manifest = manifest();

        assertThat(manifest.path("name").asString("")).isEqualTo("Myono");
        assertThat(manifest.path("short_name").asString("")).isEqualTo("Myono");
    }

    /**
     * What Chrome weighs before it offers to install anything.
     *
     * <p>A service worker is deliberately not among them, and that is current rather than careless:
     * Chrome dropped it from the installability criteria, and a worker that caches nothing would be
     * a permanently registered script kept for a check nobody makes any more. If that ever comes
     * back, this is the test that should grow a line.
     *
     * <p>{@code display} is the field that decides whether it feels like an application at all.
     * With anything other than standalone or fullscreen the icon opens a browser tab with an
     * address bar across the top, which is the thing it was installed to get away from.
     */
    @Test
    @DisplayName("the manifest carries what Chrome needs before it will offer to install")
    void itMeetsTheInstallabilityCriteria() throws IOException {
        JsonNode manifest = manifest();

        assertThat(manifest.path("display").asString(""))
                .as("a tab with an address bar around it is not an application")
                .isIn("standalone", "fullscreen");
        assertThat(manifest.path("scope").asString("")).isEqualTo("/");
        assertThat(manifest.path("start_url").asString(""))
                .as("inside the scope, or the installed application opens outside itself")
                .startsWith("/");

        List<String> sizes = new ArrayList<>();
        boolean maskable = false;
        for (JsonNode icon : manifest.path("icons")) {
            sizes.add(icon.path("sizes").asString(""));
            maskable |= icon.path("purpose").asString("").contains("maskable");
        }

        assertThat(sizes)
                .as("192 for the launcher and 512 for the splash: without both there is no offer")
                .contains("192x192", "512x512");
        assertThat(maskable)
                .as("Android crops an icon to its own shape, so it needs one drawn to be cropped: "
                        + "given only the rounded tile it cuts the corners off the corners")
                .isTrue();
    }

    /**
     * Every icon the manifest promises is a real PNG of the size it claims.
     *
     * <p>A path that answers 404 does not make the manifest invalid — it makes it valid and
     * useless. Chrome accepts the file, finds no icon it can fetch, and drops back to the shortcut
     * dialogue.
     *
     * <p>The dimensions are read out of the PNG header rather than trusted from the file name,
     * because {@code sizes} is a string somebody types and a launcher scales whatever it is handed:
     * a 192 drawing advertised as 512 is a blurry icon and nothing else complains about it.
     */
    @Test
    @DisplayName("each icon exists, is a PNG, and is the size the manifest says it is")
    void theIconsAreOnDiskAndTheRightSize() throws IOException {
        JsonNode icons = manifest().path("icons");
        assertThat(icons).isNotEmpty();

        for (JsonNode icon : icons) {
            String src = icon.path("src").asString("");
            Path file = STATIC.resolve(src.substring(1));

            assertThat(file).as(src + " is promised by the manifest").exists();

            byte[] bytes = Files.readAllBytes(file);
            assertThat(bytes[0] & 0xff).as(src + " starts with the PNG signature").isEqualTo(0x89);
            assertThat(new String(bytes, 1, 3, StandardCharsets.US_ASCII)).isEqualTo("PNG");

            // Width and height are the first two fields of IHDR: eight bytes of signature, four of
            // chunk length, four of chunk type, then the two.
            ByteBuffer header = ByteBuffer.wrap(bytes, 16, 8);
            assertThat(header.getInt() + "x" + header.getInt())
                    .as(src + " is drawn at the size the manifest advertises")
                    .isEqualTo(icon.path("sizes").asString(""));
        }
    }

    /**
     * The manifest is fetched without credentials, so it has to be public.
     *
     * <p>This is the failure that looks like nothing at all. Left behind authentication the request
     * is answered with a redirect to the sign-in page, the browser receives HTML where it asked for
     * JSON, and it does what it does with no manifest at all. Every other test here would still
     * pass.
     */
    @Test
    @DisplayName("the manifest and the icons are reachable without signing in")
    void nothingTheBrowserNeedsIsBehindAPassword() throws IOException {
        String security = read(SECURITY);

        assertThat(security).contains("\"/manifest.json\"");
        assertThat(security)
                .as("the icons live in /img, which was already public")
                .contains("\"/img/**\"");
        assertThat(security)
                .as("the browser asks for /favicon.ico by itself, and was answered with the login page"
                        + " when a favicon was not public (the SVG one, until 22/10)")
                .contains("\"/favicon.ico\"");
    }

    /**
     * Ogni icona che una pagina nomina c'è, è un PNG, ed è della misura che dice.
     *
     * <p>Il 22/10 le icone sono cambiate tutte insieme (l'anello, {@code tools/build-icons.py}) e con il nome, perché sotto
     * {@code /img} un'immagine resta in cache un anno: un collegamento rimasto al nome vecchio è un file che non c'è più,
     * e la scheda del browser resta senza favicon senza un errore da nessuna parte. Le favicon delle due teste e l'icona
     * di iOS, che il manifest non copre. Dal 09/11 la favicon e' quella della tavolozza ({@code th:href}): qui si guarda
     * quella scritta per chi arriva senza (la rosa), e {@code BrandLookTest} che ce ne sia una per ogni tavolozza.
     */
    @Test
    @DisplayName("ogni favicon e l'icona di iOS che le pagine nominano esistono, e sono della misura detta")
    void everyLinkedIconIsOnDisk() throws IOException {
        java.util.regex.Pattern icon = java.util.regex.Pattern.compile(
                "<link rel=\"icon\" href=\"(/[^\"]+)\"(?: th:href=\"[^\"]*\")? type=\"image/png\" sizes=\"(\\d+x\\d+)\">");
        // Ogni testa che ne ha: il guscio, la vetrina, e le pagine legali, che hanno una testa loro.
        List<Path> heads;
        try (java.util.stream.Stream<Path> files = Files.walk(Path.of("src/main/resources/templates"))) {
            heads = files.filter(file -> file.toString().endsWith(".html")).filter(file -> {
                try {
                    return read(file).contains("rel=\"icon\"");
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }).toList();
        }
        assertThat(heads).as("the shell, the vetrina and the four legal pages").hasSizeGreaterThanOrEqualTo(6);
        for (Path page : heads) {
            java.util.regex.Matcher link = icon.matcher(read(page));
            int found = 0;
            while (link.find()) {
                found++;
                assertThat(pngSize(STATIC.resolve(link.group(1).substring(1))))
                        .as(page.getFileName() + " links " + link.group(1)).isEqualTo(link.group(2));
            }
            assertThat(found).as(page.getFileName() + " has its favicons").isGreaterThanOrEqualTo(2);
        }
        java.util.regex.Matcher apple = java.util.regex.Pattern
                .compile("rel=\"apple-touch-icon\" th:href=\"@\\{(/[^}]+)}\"").matcher(read(FRAGMENT));
        assertThat(apple.find()).as("the iOS icon is named in the fragment").isTrue();
        assertThat(pngSize(STATIC.resolve(apple.group(1).substring(1))))
                .as("iOS draws a 180 point icon on a home screen").isEqualTo("180x180");
    }

    /** La misura di un PNG, dalla sua intestazione: «192x192». */
    private static String pngSize(Path file) throws IOException {
        assertThat(file).exists();
        byte[] bytes = Files.readAllBytes(file);
        assertThat(new String(bytes, 1, 3, StandardCharsets.US_ASCII)).as(file + " is a PNG").isEqualTo("PNG");
        ByteBuffer header = ByteBuffer.wrap(bytes, 16, 8);
        return header.getInt() + "x" + header.getInt();
    }

    /**
     * Both pages declare it, and neither keeps its own copy of the tags.
     *
     * <p>The browser makes the offer about the page being looked at, so a manifest on only one of
     * the two would be an application installable from the shop window but not from inside itself,
     * or the other way round. One fragment for the ordinary reason: the day the icon is redrawn
     * there is one file to edit.
     */
    @Test
    @DisplayName("the vetrina and the application both declare the manifest, from one fragment")
    void everyPageOffersIt() throws IOException {
        for (Path page : List.of(LANDING, LAYOUT)) {
            assertThat(read(page))
                    .as(page.getFileName() + " declares the manifest")
                    .contains("~{fragments/app-install :: appHead}");
        }

        assertThat(read(FRAGMENT))
                // The two call sites above and in the drawer name these; a fragment renamed on one
                // side alone is a 500 on every page, and nothing else here would notice.
                .contains("th:fragment=\"appHead\"")
                .contains("th:fragment=\"steps\"")
                .contains("rel=\"manifest\"")
                // iOS reads none of the manifest: the home-screen icon and the name under it come
                // from these two, and without the first it saves a screenshot of the page instead.
                .contains("rel=\"apple-touch-icon\"")
                .contains("name=\"apple-mobile-web-app-title\" content=\"Myono\"");
    }

    /**
     * The fragments are asked to render, because reading them was not enough.
     *
     * <p>They shipped named {@code head}, and every page in the application answered 500:
     * <i>"specifies synthetic (unnamed) parameters, but the resolved fragment does not match a
     * fragment signature"</i>. A markup selector with no prefix does not only look for a
     * {@code th:fragment} — it also matches an <b>element of that name</b> — so {@code head} found
     * the {@code <head>} tag wrapped around the declaration, which carries no signature and so had
     * nowhere to put the parameter. Every file-reading test above passed on that markup.
     *
     * <p>So this one processes them. It is the engine the application uses, wired by hand rather
     * than booted: the templates resolve off the classpath, a string resolver stands in for the two
     * {@code <head>}s that call the fragment, an empty Spring context gives SpEL somewhere to
     * evaluate, and a mock exchange gives {@code @{/manifest.json}} a context path to be relative
     * to. No database, so it runs with the rest of these rather than behind Docker.
     */
    @Test
    @DisplayName("both fragments resolve")
    void theFragmentsActuallyRender() {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setCheckExistence(true);
        templates.setOrder(1);

        StringTemplateResolver host = new StringTemplateResolver();
        host.setTemplateMode(TemplateMode.HTML);
        host.setOrder(2);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        SpringTemplateEngine engine = new SpringTemplateEngine();
        // I dizionari veri, come nell'app (spring.messages.basename=messages): le righe si leggono come le legge chi visita.
        org.springframework.context.support.ResourceBundleMessageSource dictionaries =
                new org.springframework.context.support.ResourceBundleMessageSource();
        dictionaries.setBasename("messages");
        dictionaries.setDefaultEncoding("UTF-8");
        dictionaries.setFallbackToSystemLocale(false);
        engine.setTemplateEngineMessageSource(dictionaries);
        engine.addTemplateResolver(templates);
        engine.addTemplateResolver(host);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        String call = "<th:block th:replace=\"~{fragments/app-install :: appHead}\"></th:block>";
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        // Outside Spring MVC nothing puts this in the model, and SpEL has nowhere to evaluate without it.
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));

        assertThat(engine.process(call, context))
                .as("the manifest is the tag the whole feature hangs on")
                .contains("rel=\"manifest\"")
                .contains("rel=\"apple-touch-icon\"")
                .contains("content=\"Myono\"");

        String steps = engine.process(
                "<ul><th:block th:replace=\"~{fragments/app-install :: steps}\"></th:block></ul>",
                context);
        assertThat(steps.split("<li", -1).length - 1)
                .as("one line per browser that can install this")
                .isEqualTo(3);
        // Il nome che Chrome scrive nella voce «Installa …»: quello dell'app nel menu, quello nuovo sulla vetrina, che va
        // online insieme al cambio di nome (08/11). E l'apostrofo della frase sopravvive al parametro (MessageFormat).
        assertThat(steps).contains("«Installa Hybrx»").contains("l&#39;icona di installazione");
        assertThat(engine.process(
                "<ul><th:block th:replace=\"~{fragments/app-install :: steps(installAs='Myono')}\"></th:block></ul>", context))
                .contains("«Installa Myono»")
                .doesNotContain("Hybrx");
    }

    /**
     * The button on the public page, and the promise it does not make.
     *
     * <p>It opens three lines rather than starting a download, because there is nothing to
     * download. Being a {@code <details>} is the load-bearing part: the page's one script moves the
     * phone at the top and may not run at all (reduced motion, a slow connection), so a button that
     * needed a script in order to do anything would be a button that sometimes does nothing.
     */
    @Test
    @DisplayName("the vetrina has the install section, and it still needs no script")
    void theDownloadButtonIsOnThePublicPage() throws IOException {
        String page = read(LANDING);

        assertThat(page).contains("id=\"app\"").contains("#{install.cta}");
        assertThat(page)
                .as("the button is the summary that opens the instructions")
                .contains("<details class=\"lp-install__how\">");
        assertThat(page)
                .as("said once, in the fragment the drawer reads too - with the new name, since this page goes out with it")
                .contains("~{fragments/app-install :: steps(installAs='Myono')}");
        int section = page.indexOf("id=\"app\"");
        assertThat(page.substring(section, page.indexOf("</section>", section)))
                .as("the install section opens and closes without a script")
                .doesNotContain("<script")
                .doesNotContain("data-");
        assertThat(read(LANDING_CSS)).contains("@media (display-mode: standalone)");
    }

    /**
     * The reminder in the drawer, and the two things that keep it honest.
     *
     * <p>It is not one of the sixteen destinations, and carries no {@code th:href} to become one:
     * the page that explains this is the vetrina, and the vetrina sends anybody who is already
     * signed in on to the dashboard — which is everybody who can open this menu. So the
     * explanation comes down inside the drawer instead, written out rather than folded behind a
     * control: {@link SideMenuTest} keeps anything in here from expanding in place, and three short
     * lines take less room than the button that would hide them.
     *
     * <p>And it takes itself away once it has been acted on. Inside the installed application
     * {@code display-mode} is {@code standalone}, and a reminder to install something already
     * installed is the kind of notice people learn to stop reading.
     */
    @Test
    @DisplayName("the drawer reminds you it can be installed, and stops once it is")
    void theDrawerCarriesTheReminder() throws IOException {
        String layout = read(LAYOUT);
        String drawer = layout.substring(
                layout.indexOf("<aside class=\"menu-panel\""), layout.indexOf("</aside>"));

        assertThat(drawer).contains("<div class=\"menu-install\">").contains("#{menu.install}");
        assertThat(drawer)
                .as("the same three lines the vetrina shows, not a second copy of them")
                .contains("~{fragments/app-install :: steps}");
        assertThat(drawer)
                .as("a notice rather than one more destination")
                .doesNotContain("<a class=\"menu-install\"");
        // Il cassetto adesso ha dei gruppi che si aprono - l'atleta li ha chiesti, e SideMenuTest
        // dice a quali condizioni reggono. Questo promemoria non e' uno di quelli: sta sotto
        // l'ultimo filo, col piede del menu, e resta una riga aperta che si legge e basta.
        assertThat(drawer.substring(drawer.lastIndexOf("<span class=\"menu-sep\">")))
                .as("il promemoria non si piega: e' una notizia, non un gruppo")
                .doesNotContain("<details");

        String sheet = read(APP_CSS);
        int standalone = sheet.indexOf("@media (display-mode: standalone)");
        assertThat(standalone).as("the reminder bows out once the app is installed").isGreaterThan(0);
        assertThat(sheet.substring(standalone, sheet.indexOf("\n}", standalone)))
                .contains(".menu-install");
    }
}
