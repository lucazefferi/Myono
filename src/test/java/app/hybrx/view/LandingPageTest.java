package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
    private static final Path SECURITY = Path.of("src/main/java/app/hybrx/config/SecurityConfig.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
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
        // The brand mark is the one piece it does share, because there is only one logo.
        assertThat(page).contains("~{fragments/brand :: mark}");
        assertThat(page)
                .as("the product's own palette and type, then the page's own layout on top")
                .contains("@{/css/app.css}")
                .contains("@{/css/landing.css}");
        assertThat(page.indexOf("@{/css/app.css}")).isLessThan(page.indexOf("@{/css/landing.css}"));
    }

    /**
     * Nothing inline, because the policy has no 'unsafe-inline' and never will.
     *
     * <p>A landing page is exactly where one arrives: copied out of a template, an animation pasted
     * from somewhere, a style attribute to nudge one margin. In the browser the rule is simply
     * dropped and the page looks subtly wrong with an error in a console nobody has open.
     */
    @Test
    @DisplayName("no inline style and no script survive on it")
    void nothingInline() throws IOException {
        String page = read(PAGE);

        assertThat(page).doesNotContain("style=\"");
        assertThat(page).doesNotContain("<script");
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
                .contains(".lp-menu-toggle,\n.lp-theme-light { position: absolute; left: -9999px; }");
    }

    /**
     * Not one colour written by hand.
     *
     * <p>The sheet reads the product's tokens, so the day the accent changes the vetrina changes
     * with it. A hex code here is a second brand that drifts from the first one silently.
     */
    @Test
    @DisplayName("the stylesheet takes its colours from the product's tokens")
    void noColoursOfItsOwn() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet).contains("var(--accent)").contains("var(--ink)").contains("var(--mut)");
        // Not one hex code. The two surfaces this page needs and the application does not — the
        // band that sinks below the page, and the chassis of the drawn phone — are mixed from the
        // real background rather than picked by eye, so they follow it if it ever moves.
        assertThat(sheet)
                .as("every colour comes from app.css, directly or mixed from it")
                .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b");
        assertThat(sheet).contains("--lp-fondo: color-mix").contains("--lp-scocca: color-mix");
    }

    /**
     * The colour dots are in the bar, not behind the hamburger.
     *
     * <p>They shipped inside the menu panel, and on a phone that meant only somebody who opened the
     * menu ever saw them. Reported straight back: "altrimenti gli utenti se la perdono". A control
     * whose whole job is to say "this application lets you choose" cannot live behind a tap nobody
     * takes, so it sits outside the panel — and the two buttons went into the panel in its place.
     *
     * <p>Checked by position in the markup rather than by CSS, because that is what actually decides
     * it: the panel is {@code .lp-nav__links}, and anything inside it is hidden until the menu opens.
     */
    @Test
    @DisplayName("the accent picker is outside the collapsing menu panel")
    void theColourIsNeverBehindTheHamburger() throws IOException {
        String page = read(PAGE);

        int panelOpens = page.indexOf("<div class=\"lp-nav__links\">");
        int panelCloses = page.indexOf("</div>", page.indexOf("lp-nav__doors"));
        int picker = page.indexOf("class=\"appearance lp-accent\"");

        assertThat(panelOpens).as("the collapsing panel").isGreaterThan(0);
        assertThat(picker).as("the accent picker").isGreaterThan(0);
        assertThat(picker)
                .as("the picker is inside the panel again, so a phone hides it behind the hamburger")
                .isGreaterThan(panelCloses);
        assertThat(page.indexOf("lp-nav__doors"))
                .as("and the two doors took its place inside the panel")
                .isBetween(panelOpens, picker);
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
        assertThat(read(PAGE)).contains("#{landing.plans.payments}");
    }

    /**
     * The phone animates itself, and costs nothing to do it.
     *
     * <p>Asked for looking at the hero: "riesci a fare un componente che messo al posto di quella IMG
     * statica faccia un'animazione figa? magari usa three JS?" — then, on hearing the price: "se 3js
     * è troppo ovviamente non usarlo".
     *
     * <p>Three things are pinned here, and each is a way the decision could be undone by accident.
     *
     * <p><b>No library, no script.</b> This is the first screen anybody sees, often over a mobile
     * connection, and {@code script-src 'self'} means a library would have to be copied into the
     * repository and served from here — hundreds of kilobytes ahead of anything useful. The drawing
     * was already an SVG; the movement is stylesheet rules.
     *
     * <p><b>One duration.</b> Every part of the sequence runs on the same loop, with its
     * keyframes written as percentages of it. That is what keeps eight independent animations in
     * step with no conductor: give one of them its own duration and the picture comes apart a minute
     * in, which is the kind of fault nobody sees in review because it needs a minute of watching.
     *
     * <p><b>The resting state is the finished state.</b> With animations off — reduced motion, an old
     * browser — the ring must already be at 78 and the week already full. Anybody writing the
     * animation from the empty state instead would ship a landing page whose phone is blank for
     * everyone who asked for less movement.
     */
    @Test
    @DisplayName("the phone animates in CSS alone, on one clock, and rests on the finished picture")
    void thePhoneAnimatesWithoutAScript() throws IOException {
        String page = read(PAGE);
        String sheet = read(SHEET);

        assertThat(page)
                .as("no library was pulled in for it")
                .doesNotContain("three")
                .doesNotContain("<script");

        // Lo stato di riposo e' quello finale: anello disegnato, rullo sull'ultimo numero.
        assertThat(sheet).contains(".lp-phone__ring { stroke-dasharray: 239; stroke-dashoffset: 60; }");
        assertThat(sheet).contains(".lp-phone__roll { transform: translateY(-104px); }");

        // Un solo orologio per tutta la sequenza.
        assertThat(sheet).contains("@media (prefers-reduced-motion: no-preference)");
        String blocco = sheet.substring(sheet.indexOf("@media (prefers-reduced-motion: no-preference)"));
        blocco = blocco.substring(0, blocco.indexOf("\n}"));
        // Letta dal foglio invece che scritta qui: la regola e' "una sola durata", non "tredici
        // secondi", e il numero e' stato gia' cambiato tre volte su richiesta.
        java.util.regex.Matcher orologio =
                java.util.regex.Pattern.compile("lp-anello (\\d+(?:\\.\\d+)?s) ").matcher(blocco);
        assertThat(orologio.find()).as("the ring names the clock the rest must share").isTrue();
        String giro = orologio.group(1);
        for (String parte : new String[] {"lp-anello", "lp-rullo", "lp-compare", "lp-giorno",
                "lp-carta", "lp-scrive", "lp-luce"}) {
            assertThat(blocco)
                    .as(parte + " has to run on the shared " + giro + " clock")
                    .contains(parte + " " + giro);
        }
        assertThat(blocco)
                .as("what starts late holds its first frame, or half the week flashes on at load")
                .contains("animation-fill-mode: backwards;");
    }

    /**
     * The rest of the landing moves too, and none of it costs a request.
     *
     * <p>"Mettila anche sull'anello Hybrx, poi metti anche un effetto sul bottone crea account tipo
     * scanner, in generale metti un po' di animazioni nella landing e poi metti in risalto la card
     * abbonamento a pagamento."
     *
     * <p>What is worth guarding is where each one is allowed to appear. The scanning blade belongs to
     * the two buttons that ask for a sign-up and nowhere else — put it on every filled button and the
     * page flickers, and none of the three says "press me" any more. The scroll-driven reveals have
     * to stay inside {@code @supports}, because Safari does not have that timeline yet and the rule
     * that hides a block must never reach a browser that cannot bring it back. And the paid plan is
     * enlarged only where the cards sit side by side: on a phone they stack, and a card wider than
     * its column leaves the page instead of standing out.
     */
    @Test
    @DisplayName("the mark draws once, two buttons scan, the reveals are guarded, the paid plan leads")
    void theLandingMovesWhereItShould() throws IOException {
        String page = read(PAGE);
        String sheet = read(SHEET);

        assertThat(page.split("lp-btn--scan", -1).length - 1)
                .as("the blade is on the two sign-up buttons only")
                .isEqualTo(2); // l'eroe e il piano Pro, e nessun altro
        assertThat(sheet).contains(".lp-btn--scan { position: relative; overflow: hidden;");

        // La regola e' che il marchio entra una volta e poi sta fermo - un anello che gira per
        // sempre in una barra fissa e' movimento che accompagna tutta la pagina e non dice niente.
        //
        // Non si disegna piu' col tratteggio: l'anello dell'hero e' dentro all'immagine del marchio,
        // quindi lp-marchio - che animava stroke-dashoffset su un <circle> - non aveva piu' niente
        // da animare ed e' andata via con esso. Entra con la stessa dissolvenza di ogni altro blocco
        // della pagina. Quello che va tenuto fermo e' la meta' che conta: una volta, non all'infinito.
        int mark = sheet.lastIndexOf(".lp-hero__mark {");
        assertThat(mark).as("the hero's mark has an entrance of its own").isGreaterThan(0);
        assertThat(sheet)
                .as("and the ring still in the bar keeps the stroke it is drawn with")
                .contains("animation: lp-marchio 1.1s")
                .doesNotContain("lp-marchio 1.1s cubic-bezier(.3, .8, .35, 1) infinite");
        assertThat(sheet.substring(mark, sheet.indexOf('}', mark)))
                .as("it enters once and stops")
                .contains("animation: lp-entra")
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
     * <p>Reported from production with a screenshot of the strip of six words under the hero:
     * "non si vede nemmeno se scrollo verso il basso". They were not too dark — they were frozen.
     * {@code overflow: hidden} makes an element a scroll container, and {@code view()} binds to the
     * nearest scroll container: every reveal inside the hero was measuring a box that never scrolls,
     * so its progress was fixed at whatever it happened to be. Measured in the browser: the same
     * three opacities (0.22 / 0.05 / 0) at scroll 0, 400, 800, 1200 and 2000.
     *
     * <p>And a second screenshot: "è anche decentrata, non deve esserci quello spazio in più a
     * destra". A block waiting to the right of the viewport widens the document — 474 pixels inside
     * a 412-pixel window — so the whole page could be dragged sideways. That has to be clipped
     * before the travel can be lengthened, which is what "le animazioni dei box devono partire da
     * più a destra, quasi fuori campo" asks for.
     *
     * <p>The two are one rule: <b>clip, never hidden</b>. It ends up in the same picture and does
     * not create a scroll container, so no reveal inside it is caught.
     *
     * <p>The travel itself has been all three ways. Forty-two pixels read as a block settling rather
     * than arriving; almost the full width — <i>"ora è troppo accentuato"</i> — made the movement the
     * thing being watched instead of what the block says, on a page that has a dozen of them. It is
     * under a third of a phone screen now. The clip stays either way: two hundred pixels off the
     * right edge still widens the document, just less than five hundred and sixty did.
     */
    @Test
    @DisplayName("the blocks arrive from the right, nothing widens the page, nothing is trapped")
    void theRevealsArriveFromOffScreenAndThePageStaysPut() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet)
                .as("a clear arrival from the right, not a traverse of the whole screen")
                .contains("from { opacity: 0; transform: translateX(min(30vw, 200px)); }");

        // "Le scritte sotto devono essere subito visualizzate, non a scorrimento": la striscia dei
        // sei ambiti sta mezza schermata sotto il bottone, cioe' la si vede senza scorrere.
        assertThat(sheet)
                .as("section headings stay put: they say where you are, and a heading arriving with"
                        + " what it introduces starts two movements at once")
                .doesNotContain(".lp-head, .lp-card");

        assertThat(sheet)
                .as("the strip of six is not among the blocks that wait to be scrolled to")
                .doesNotContain(".lp-split > *, .lp-pillar {")
                .doesNotContain(".lp-pillar:nth-child(3n+2) { animation-range")
                .doesNotContain(".lp-pillar:nth-child(3n) { animation-range");

        assertThat(sheet)
                .as("clipped on <main>: on <body> the overflow propagates to the viewport and one "
                        + "clipped axis against a visible one turns it into a scroll container")
                .contains(".lp main { overflow-x: clip; }");
        assertThat(sheet).doesNotContain("body { overflow");

        // La regola che tiene: l'unico "hidden" rimasto e' su una pillola, dove non si rivela nulla.
        assertThat(sheet.split("overflow: hidden;", -1).length - 1)
                .as("every other box clips instead, so no reveal is ever bound to a box that "
                        + "does not scroll")
                .isEqualTo(1);
        assertThat(sheet).contains(".lp-btn--scan { position: relative; overflow: hidden;");

        int eroe = sheet.indexOf(".lp-hero {");
        assertThat(sheet.substring(eroe, sheet.indexOf("\n}", eroe)))
                .as("the hero holds its glow in without capturing the strip of six words below it")
                .contains("overflow: clip;");
    }
}
