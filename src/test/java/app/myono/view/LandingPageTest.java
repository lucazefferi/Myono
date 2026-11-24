package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * The public page: what it must say, and what it must not carry.
 *
 * <p>It is the only page in the application written for somebody who is not signed in and does not
 * yet know what any of this is, so the things that matter about it are unlike anything else here:
 * that both ways in are on it, that it does not accidentally become the application's shell, and
 * that a page assembled from marketing copy has not smuggled in an inline style or a script — which
 * the Content-Security-Policy would refuse in the browser and nowhere else.
 */
class LandingPageTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/landing.html");
    private static final Path SHEET = Path.of("src/main/resources/static/css/landing.css");
    private static final Path SECURITY = Path.of("src/main/java/app/myono/config/SecurityConfig.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Due piani dal 24/11 (Luca, 23/11: «Premium va via»; DA-FARE §105): il Gratuito e il Pro, in una griglia a due. Il
     * giorno della modifica avevo cambiato la griglia di un'altra sezione a tre carte, e i piani erano rimasti in tre colonne
     * con la terza vuota: visto solo sulla pagina. Qui si guarda la sezione dei piani, non la pagina intera.
     */
    @Test
    @DisplayName("la sezione dei piani ha due carte, Gratuito e Pro, nella griglia a due, e non nomina il Premium")
    void thePlansAreTwo() throws IOException {
        String page = read(PAGE).replaceAll("(?s)<!--.*?-->", "");
        int from = page.indexOf("id=\"piani\"");
        String plans = page.substring(from, page.indexOf("</section>", from));

        assertThat(plans.split("<article class=\"lp-plan\\b", -1)).as("due carte").hasSize(3);
        assertThat(plans).contains("class=\"lp-cards lp-cards--2\"").doesNotContain("lp-cards--3")
                .contains("landing.plans.free.name").contains("landing.plans.pro.name")
                .doesNotContainIgnoringCase("premium");
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(read(Path.of("src/main/resources", bundle)).lines().filter(line -> line.startsWith("landing.")))
                    .as(bundle).noneMatch(line -> line.toLowerCase(java.util.Locale.ROOT).contains("premium"));
        }
    }

    /** Without this the page is a 302 to the sign-in form and nobody ever reads a word of it. */
    @Test
    @DisplayName("\"/\" is public")
    void theRootIsPermitted() throws IOException {
        assertThat(read(SECURITY)).contains("\"/\", \"/login\"");
    }

    /**
     * Sign in and create an account, both reachable without scrolling to the end.
     *
     * <p>Counted rather than merely found: the bar carries both, and if a redesign ever leaves only
     * one of them the page still "contains" the other somewhere far below.
     */
    @Test
    @DisplayName("both ways in are on the page, and more than once")
    void bothDoorsAreOpen() throws IOException {
        String page = read(PAGE);

        assertThat(page.split("@\\{/login}", -1).length - 1)
                .as("sign in: the bar, the closing block, the footer")
                .isGreaterThanOrEqualTo(3);
        assertThat(page.split("@\\{/register}", -1).length - 1)
                .as("create an account: the bar, the hero, both plans, the closing block, the footer")
                .isGreaterThanOrEqualTo(3);
    }

    /**
     * It is not the application's shell.
     *
     * <p>layout.html draws the top bar, the drawer and the bottom bar, all of which belong to an
     * athlete who is signed in. Rendered around this page they would offer a visitor a menu of
     * screens that would all bounce them to the sign-in form.
     */
    @Test
    @DisplayName("it stands on its own rather than inside the application layout")
    void itDoesNotUseTheAppShell() throws IOException {
        String page = read(PAGE);

        assertThat(page).doesNotContain("~{layout ::");
        // Il marchio viene dal frammento del marchio, come ovunque: dal rebranding (09/11) `mark` e' la parola Myono, e la
        // vetrina, che aveva un suo frammento con il logo nuovo, e' tornata a lui.
        assertThat(page).contains("~{fragments/brand :: mark}").doesNotContain("~{fragments/brand :: myono}");
        assertThat(page)
                .as("the product's own palette and type, then the page's own layout on top")
                .contains("@{/css/app.css}")
                .contains("@{/css/landing.css}");
        assertThat(page.indexOf("@{/css/app.css}")).isLessThan(page.indexOf("@{/css/landing.css}"));
    }

    /**
     * The menu on a phone opens without JavaScript.
     *
     * <p>Same mechanism as the application's drawer, for the same two reasons: the policy forbids
     * inline script, and a menu that waits for a file to arrive over a phone connection is a menu
     * that does not open when somebody first taps it.
     */
    @Test
    @DisplayName("the mobile menu is CSS, and stays reachable by keyboard")
    void theMenuNeedsNoScript() throws IOException {
        assertThat(read(PAGE)).contains("id=\"lp-menu\"");
        assertThat(read(SHEET))
                .contains(".lp-menu-toggle:checked ~ .lp-nav .lp-nav__links")
                // Off-screen, not hidden: a hidden input leaves the tab order with the menu. Two
                // checkboxes share the rule now — the menu and the light theme, which on this page
                // is a checkbox too because there is no profile to write a preference on.
                .contains(".lp-menu-toggle { position: absolute; left: -9999px; }");
    }

    /**
     * Not one colour written by hand, and the one exception named.
     *
     * <p>The sheet reads the product's tokens, so the day the accent changes the vetrina changes
     * with it. A hex code here is a second brand that drifts from the first one silently.
     *
     * <p>The exception is the background around the screenshots inside the phone: they are pictures of
     * the app, and the frame around them has to stay the pictures' background on the day the app's
     * background moves - a token that moves around a picture that does not would draw a border round
     * every screen. So it is written once, as two tokens, and every other literal colour is a black
     * shadow.
     */
    @Test
    @DisplayName("the stylesheet takes its colours from the product's tokens")
    void noColoursOfItsOwn() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet).contains("var(--accent)").contains("var(--ink)").contains("var(--mut)");
        // Not one hex code. The surfaces this page needs and the application does not - the band that
        // sinks below the page, the chassis of the phone - are mixed from the real colours rather than
        // picked by eye, so they follow them if they ever move.
        assertThat(sheet)
                .as("every colour comes from app.css, directly or mixed from it")
                .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b");
        assertThat(sheet).contains("--lp-fondo: color-mix").contains("--lp-scocca: color-mix");

        java.util.regex.Matcher literal = java.util.regex.Pattern
                .compile("(?m)^.*\\brgba?\\(.*$")
                .matcher(sheet.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (literal.find()) {
            assertThat(literal.group())
                    .as("a literal colour is the screenshots' background or a black shadow, nothing else")
                    .matches("\\s*--lp-schermo(-barra)?: rgb\\(.*|.*rgba\\(0, 0, 0, .*");
        }
    }

    /**
     * The vetrina is in the base colours, magenta and cyan, with no palette to pick.
     *
     * <p>From 15/09 to 08/11 the bar carried the row of colour dots, so that a visitor could see the
     * application lets you choose. Luca, 08/11: <i>«Landing limitata ai colori base ciano magenta»</i>. The
     * palettes in app.css switch on {@code :root:has(.accent-pick[value=…]:checked)}, so a page with no
     * dot to tick stays on the base one - for everybody, including an athlete who picked another colour
     * in the app and the cookie that remembers it. The choice is still made, once, on the sign-up form.
     *
     * <p>The two doors stay inside the menu panel on a phone, where they went to make room for the dots.
     */
    @Test
    @DisplayName("the landing keeps the base colours: no palette to pick")
    void theLandingKeepsTheBaseColours() throws IOException {
        String page = read(PAGE).replaceAll("(?s)<!--.*?-->", "");

        assertThat(page)
                .as("no dot to tick, so no :has() in app.css swaps the palette")
                .doesNotContain("accent-choice")
                .doesNotContain("accent-pick")
                .doesNotContain("data-accent");
        assertThat(read(SHEET).replaceAll("(?s)/\\*.*?\\*/", "")).doesNotContain("lp-accent");

        int panelOpens = page.indexOf("<div class=\"lp-nav__links\">");
        assertThat(page.indexOf("lp-nav__doors"))
                .as("the two doors are in the panel that opens on a phone")
                .isGreaterThan(panelOpens)
                .isGreaterThan(0);
    }

    /**
     * The page says something to whoever has just signed out, and nothing to everybody else.
     *
     * <p>Signing out ends on this page rather than on the sign-in form, which is the right
     * destination and a silent one: a button is pressed and a presentation page appears, with no
     * word about whether it worked. The line is what makes it not silent — and it is behind the
     * parameter, because somebody arriving from a search engine has no session to have left.
     */
    @Test
    @DisplayName("the sign-out confirmation appears only for somebody who just signed out")
    void itConfirmsSigningOut() throws IOException {
        String page = read(PAGE);

        assertThat(page).contains("#{auth.loggedOut}");
        assertThat(page)
                .as("shown on the parameter the logout handler redirects with, never unconditionally")
                .contains("th:if=\"${param.loggedOut}\"");
        assertThat(read(SECURITY))
                .as("and that is the parameter logout actually sends")
                .contains(".logoutSuccessUrl(\"/?loggedOut\")");
    }

    /** The honest line about payments, which are placeholders and must not be sold as live. */
    @Test
    @DisplayName("the plans say out loud that payments are not switched on")
    void paymentsAreNotOversold() throws IOException {
        assertThat(read(PAGE))
                .contains("#{landing.plans.payments}")
                .as("and across the three cards, the tape: free during the beta (Luca, 08/11)")
                .contains("th:text=\"#{landing.plans.betaFree}\"");
    }

    /**
     * The phone moves with a script of our own, and the page is whole without it.
     *
     * <p>Until 08/11 the phone in the hero was a drawing animated by the stylesheet alone, and this test
     * kept every script off the page. The new landing has the real app inside a real-looking phone:
     * twelve screens, which a finger on the screen swipes while a finger outside scrolls the page (Luca,
     * 08/11). That needs a script, and what keeps the old promise is where the script stops.
     *
     * <p><b>Our file, deferred.</b> {@code script-src 'self'}: no library, no CDN, nothing inline - one
     * file under /js, which waits for the page to be drawn.
     *
     * <p><b>Without it, nothing is half-done.</b> The resting state is in the stylesheet: the phone
     * tilted, on the home screen, and a screen that does not scroll - with the note saying "swipe the
     * screen" hidden, because without the script it would be a lie. Asked of the cascade, with and
     * without the class the script puts on {@code <html>}, rather than looked for in the source.
     */
    @Test
    @DisplayName("the phone moves with our own deferred script, and the page is whole without it")
    void theFilmIsOurOwnScriptAndThePageStandsWithoutIt() throws IOException {
        String page = read(PAGE);
        String script = read(Path.of("src/main/resources/static/js/landing.js"));

        assertThat(page).as("no library was pulled in for it").doesNotContain("three");
        java.util.regex.Matcher tags = java.util.regex.Pattern.compile("<script\\b[^>]*>").matcher(page);
        java.util.List<String> scripts = new java.util.ArrayList<>();
        while (tags.find()) {
            scripts.add(tags.group());
        }
        assertThat(scripts)
                .as("one script, our own file, after the page is drawn")
                .containsExactly("<script th:src=\"@{/js/landing.js}\" defer>");

        assertThat(script.indexOf("prefers-reduced-motion: reduce"))
                .as("whoever asked for less movement gets the page that needs no script")
                .isBetween(0, script.indexOf("classList.add('lp-js')"));

        Cascade css = Cascade.of(SHEET);
        List<El> without = Cascade.chain("html", "body.lp", "main", "section.lp-hero", "div.lp-film",
                "div.lp-film__pin", "div.lp-film__stage");
        List<El> with = Cascade.chain("html.lp-js", "body.lp", "main", "section.lp-hero", "div.lp-film",
                "div.lp-film__pin", "div.lp-film__stage");
        List<String> view = List.of("div.lp-film__tilt", "div.lp-device", "div.lp-device__screen", "div.lp-device__view");

        assertThat(css.winner(plus(without, view), "overflow-y", Context.PHONE_WITHOUT_SCRIPT))
                .as("without the script the screen does not scroll: it shows the home and stays there")
                .isNull();
        assertThat(css.winner(plus(without, view), "overflow", Context.PHONE_WITHOUT_SCRIPT).value())
                .isEqualTo("clip");
        assertThat(css.winner(plus(with, view), "overflow-y", Context.PHONE).value()).isEqualTo("auto");

        List<String> note = List.of("p.lp-film__note");
        assertThat(css.winner(plus(without, note), "display", Context.PHONE_WITHOUT_SCRIPT).value())
                .as("\"swipe the screen\" is not said where the screen cannot be swiped")
                .isEqualTo("none");
        assertThat(css.winner(plus(with, note), "display", Context.PHONE).value()).isEqualTo("block");
        // E l'invito sopra al telefono, «scorri il telefono per un'anteprima», nemmeno: restava acceso senza lo script e con
        // il movimento ridotto, sopra a uno schermo fermo sulla home (revisione del 09/11).
        List<El> pinWithout = Cascade.chain("html", "body.lp", "main", "section.lp-hero", "div.lp-film", "div.lp-film__pin");
        List<El> pinWith = Cascade.chain("html.lp-js", "body.lp", "main", "section.lp-hero", "div.lp-film", "div.lp-film__pin");
        List<String> hint = List.of("p.lp-film__hint");
        for (Context where : List.of(Context.PHONE_WITHOUT_SCRIPT, new Context(1280, false, true))) {
            assertThat(css.winner(plus(pinWithout, hint), "display", where).value())
                    .as("\"swipe the phone\" is not said where the phone cannot be swiped (%s)", where)
                    .isEqualTo("none");
        }
        assertThat(css.winner(plus(pinWith, hint), "display", Context.PHONE).value()).isEqualTo("block");

        assertThat(css.winner(plus(without, List.of("div.lp-film__tilt", "div.lp-device")), "transform",
                Context.PHONE_WITHOUT_SCRIPT).value())
                .as("at rest the phone is tilted, the picture the page opens on")
                .startsWith("rotateY(");
        int screens = page.indexOf("class=\"lp-device__view\"");
        assertThat(page.substring(screens, page.indexOf("<img", screens) + 80))
                .as("and the screen it rests on is the home")
                .contains("film-home.webp");
    }

    private static List<El> plus(List<El> chain, List<String> more) {
        List<El> out = new java.util.ArrayList<>(chain);
        for (String spec : more) {
            out.add(El.of(spec));
        }
        return out;
    }

    /**
     * The rest of the landing moves too, and none of it costs a request.
     *
     * <p>What is worth guarding is where each one is allowed to appear. The big mark of the hero enters
     * once and then stays still, and the one in the bar does not move at all (09/11): a logo moving in a
     * fixed bar is movement that goes along with the whole page and says nothing. The scroll-driven reveals have to stay inside {@code @supports}, because
     * Safari does not have that timeline yet and the rule that hides a block must never reach a browser
     * that cannot bring it back. And the paid plan is enlarged only where the cards sit side by side:
     * on a phone they stack, and a card wider than its column leaves the page instead of standing out.
     *
     * <p>The scanning blade that crossed the two sign-up buttons left with the landing of 08/11: the
     * approved mock had it switched off, and the movement on the first screen is the phone now.
     */
    @Test
    @DisplayName("the mark enters once, the reveals are guarded, the paid plan leads")
    void theLandingMovesWhereItShould() throws IOException {
        String page = read(PAGE);
        String sheet = read(SHEET);

        assertThat(page).doesNotContain("lp-btn--scan");
        assertThat(sheet).doesNotContain("lp-btn--scan").doesNotContain("lp-scanner");

        // Il marchio grande dell'apertura entra una volta e si ferma; quello della barra non si muove (Luca, 09/11:
        // «Questo non animarlo»). Chiesto alla cascata, sul marchio della barra e su quello dell'apertura.
        Cascade css = Cascade.of(SHEET);
        List<El> bar = Cascade.chain("html", "body.lp", "header.lp-nav", "div.lp-nav__inner", "a.lp-logo", "span.logo-mark");
        assertThat(css.winner(bar, "animation", Context.PHONE)).as("il marchio della barra sta fermo").isNull();
        List<El> hero = Cascade.chain("html", "body.lp", "main", "section.lp-hero", "div.lp-film", "div.lp-film__pin",
                "div.lp-film__copy", "h1.lp-hero__brand", "span.logo-mark");
        assertThat(css.winner(hero, "animation", Context.PHONE).value())
                .as("quello dell'apertura entra una volta e si ferma")
                .contains("lp-entra")
                .contains("both")
                .doesNotContain("infinite");

        // Le comparse legate allo scorrimento vivono dentro @supports: dove il browser non le sa
        // fare, la regola non si applica e i blocchi restano visibili.
        int guardia = sheet.indexOf("@supports (animation-timeline: view())");
        assertThat(guardia).as("the scroll-driven reveals are behind a support check").isGreaterThan(0);
        assertThat(sheet.indexOf("animation-timeline: view();"))
                .as("and no use of it escapes that check")
                .isGreaterThan(guardia);

        assertThat(sheet)
                .as("the paid plan is only enlarged where the cards are side by side")
                .contains("@media (min-width: 720px) {\n  .lp-plan--featured { transform: scale(1.045);");
    }

    /**
     * Where a reveal starts, and the two things that break every reveal at once.
     *
     * <p>Reported from production with a screenshot of the strip of words under the hero:
     * "non si vede nemmeno se scrollo verso il basso". They were not too dark — they were frozen.
     * {@code overflow: hidden} makes an element a scroll container, and {@code view()} binds to the
     * nearest scroll container: every reveal inside the hero was measuring a box that never scrolls,
     * so its progress was fixed at whatever it happened to be. Measured in the browser: the same
     * three opacities (0.22 / 0.05 / 0) at scroll 0, 400, 800, 1200 and 2000.
     *
     * <p>And a second screenshot: "è anche decentrata, non deve esserci quello spazio in più a
     * destra". A block waiting to the right of the viewport widens the document — 474 pixels inside
     * a 412-pixel window — so the whole page could be dragged sideways. That has to be clipped
     * before the travel can be lengthened.
     *
     * <p>The two are one rule: <b>clip, never hidden</b>. It ends up in the same picture and does
     * not create a scroll container, so no reveal is caught. Since 08/11 not one box in the sheet hides
     * its overflow: the phone's screen clips too, and scrolls only when the script makes it.
     *
     * <p>The travel has been forty-two pixels ("si leggono come un assestamento"), almost the full width
     * ("ora è troppo accentuato"), a third of the screen, and since the landing of 08/11 it is the
     * mock's: one value, {@code --lp-arrivo}, read by the stylesheet's reveal and by the script that
     * does the same where it runs. Two copies of the number would be two travels the day one changes.
     */
    @Test
    @DisplayName("the blocks arrive from the right, nothing widens the page, nothing is trapped")
    void theRevealsArriveFromOffScreenAndThePageStaysPut() throws IOException {
        String sheet = read(SHEET);
        String code = sheet.replaceAll("(?s)/\\*.*?\\*/", "");
        String script = read(Path.of("src/main/resources/static/js/landing.js"));

        assertThat(sheet)
                .as("the travel is one value, and the reveal uses it")
                .contains("--lp-arrivo: ")
                .contains("from { opacity: 0; transform: translateX(var(--lp-arrivo)); }");
        assertThat(script)
                .as("and the script reads the same value instead of writing its own")
                .contains("getPropertyValue('--lp-arrivo')");

        // Titoli e striscia sotto l'apertura restano fermi: si vedono senza scorrere, e un titolo che
        // arriva insieme a cio' che introduce fa partire due movimenti nello stesso istante.
        assertThat(script).contains("querySelectorAll('.lp-cards, .lp-steps, .lp-facts')");
        assertThat(code)
                .as("only whole rows of cards wait to be scrolled to, never headings or the strip")
                .doesNotContainPattern("\\.lp-(head|pillars?|eyebrow)\\b[^{]*\\{[^}]*animation-timeline");

        assertThat(sheet)
                .as("clipped on <main>: on <body> the overflow propagates to the viewport and one "
                        + "clipped axis against a visible one turns it into a scroll container")
                .contains(".lp main { overflow-x: clip; }");
        assertThat(code).doesNotContain("body { overflow");
        assertThat(code)
                .as("every box clips instead, so no reveal is ever bound to a box that does not scroll")
                .doesNotContain("overflow: hidden");

        int eroe = sheet.indexOf(".lp-hero {");
        assertThat(sheet.substring(eroe, sheet.indexOf("\n}", eroe)))
                .as("the hero holds the tilted phone in without capturing the strip of words below it")
                .contains("overflow: clip;");
    }
}
