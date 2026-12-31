package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;
import app.myono.dto.LandingTry;
import app.myono.model.LookStyle;
import app.myono.service.LandingTryout;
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
     * Due piani dal 24/11 (Luca, 23/11: «Premium va via»; DA-FARE §107): il Gratuito e il Pro, in una griglia a due. Il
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

    /** Luca, 02/10: «Landing aggiungi bottone "accedi" con bordo e font color accento». The menu alone hides it from who comes back. */
    @Test
    @DisplayName("on a phone the way in for who has an account is in the bar, beside the menu")
    void whoHasAnAccountFindsTheWayInOnAPhone() throws IOException {
        Cascade css = Cascade.of(SHEET);
        List<El> bar = Cascade.chain("html", "body.lp", "header.lp-nav", "div.lp-nav__inner", "div.lp-nav__cta");
        List<El> signIn = plus(bar, List.of("a.lp-btn"));
        assertThat(css.winner(signIn, "display", Context.PHONE).value()).isEqualTo("inline-flex");
        assertThat(css.winner(signIn, "border-color", Context.PHONE).value()).isEqualTo("var(--accent)");
        assertThat(css.winner(signIn, "color", Context.PHONE).value()).isEqualTo("var(--accent-text)");
        assertThat(css.winner(plus(bar, List.of("a.lp-btn.lp-btn--primary")), "display", Context.PHONE).value())
                .as("the other door is the full button of the opening").isEqualTo("none");
    }

    /** Luca, 08/11: «l'ideale è che ogni sezione che racconta delle informazioni sia su una schermata a parte». */
    @Test
    @DisplayName("on a phone each section that tells something has a screen of its own, the short ones two thirds")
    void aSectionHasAScreenOfItsOwn() throws IOException {
        Cascade css = Cascade.of(SHEET);
        assertThat(css.winner(Cascade.chain("html", "body.lp", "main", "section.lp-section"), "min-height", Context.PHONE).value())
                .isEqualTo("100svh");
        assertThat(css.winner(Cascade.chain("html", "body.lp", "main", "section.lp-section.lp-section--short"), "min-height",
                Context.PHONE).value()).isEqualTo("66svh");
        java.util.regex.Matcher sections = java.util.regex.Pattern.compile("<section class=\"lp-section( lp-section--short)?(?: lp-last)?\" id=\"([\\w-]+)\">")
                .matcher(read(PAGE));
        Map<String, Boolean> isShort = new java.util.LinkedHashMap<>();
        while (sections.find()) {
            isShort.put(sections.group(2), sections.group(1) != null);
        }
        assertThat(isShort).as("why, what it does, for whom, how to start, where it stops, what it costs, the doubts, the way in; the app last")
                .containsExactly(Map.entry("perche", false), Map.entry("prodotto", false), Map.entry("sport", false), Map.entry("come-funziona", false),
                        Map.entry("limiti", false), Map.entry("piani", false), Map.entry("domande", false), Map.entry("accedi", false), Map.entry("app", true));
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
     * <p>The exception is a black shadow. Until 27/12 the background around the screenshots was a second one: the pieces of the
     * app are cut out now, with nothing behind them, and the page shows through.
     */
    @Test
    @DisplayName("the stylesheet takes its colours from the product's tokens")
    void noColoursOfItsOwn() throws IOException {
        String sheet = read(SHEET);

        assertThat(sheet).contains("var(--accent)").contains("var(--ink)").contains("var(--mut)");
        // Not one hex code. The chassis of the phone, which the application does not have, is mixed from the real colours
        // rather than picked by eye, so it follows them if they ever move.
        assertThat(sheet)
                .as("every colour comes from app.css, directly or mixed from it")
                .doesNotContainPattern("#[0-9a-fA-F]{3,8}\\b");
        assertThat(sheet).contains("--lp-scocca: color-mix");

        java.util.regex.Matcher literal = java.util.regex.Pattern
                .compile("(?m)^.*\\brgba?\\(.*$")
                .matcher(sheet.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (literal.find()) {
            assertThat(literal.group())
                    .as("a literal colour is a black shadow, nothing else")
                    .matches(".*rgba\\(0, 0, 0, .*");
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
     * The opening answers with our own script, and the page is whole without it.
     *
     * <p>From 08/11 to 27/12 the opening was a phone with twelve screenshots to swipe, and before that a drawing the sheet moved.
     * Now it is the card of the home, which answers two questions (Luca, 27/12: <i>«Fai tutto ora»</i>). What keeps the old promise
     * is where the script stops.
     *
     * <p><b>Our files, deferred.</b> {@code script-src 'self'}: no library, no CDN, nothing inline - landing.js, and the light
     * under the dots of the ring that the home has too.
     *
     * <p><b>Without it, nothing is half-done.</b> The card stands on its first answer, and the questions are not on the page:
     * a button that answers nothing would be a lie. Asked of the cascade, with and without the class the script puts on
     * {@code <html>}, rather than looked for in the source.
     */
    @Test
    @DisplayName("the opening answers with our own deferred script, and without it the questions are not asked")
    void theOpeningIsOurOwnScriptAndThePageStandsWithoutIt() throws IOException {
        String page = read(PAGE);
        java.util.regex.Matcher tags = java.util.regex.Pattern.compile("<script\\b[^>]*>").matcher(page);
        List<String> scripts = new java.util.ArrayList<>();
        while (tags.find()) {
            scripts.add(tags.group());
        }
        assertThat(scripts)
                .as("our own files, after the page is drawn")
                .containsExactly("<script th:src=\"@{/js/dot-field.js}\" defer>", "<script th:src=\"@{/js/landing.js}\" defer>");

        Cascade css = Cascade.of(SHEET);
        for (String asked : List.of("p.lp-try__hint", "div.lp-try__row")) {
            List<String> ask = List.of("body.lp", "main", "section.lp-hero", "div.lp-wrap.lp-try", "div.lp-try__ask", asked);
            for (Context where : List.of(Context.PHONE_WITHOUT_SCRIPT, new Context(1280, false, false))) {
                assertThat(css.winner(plus(Cascade.chain("html"), ask), "display", where).value())
                        .as("%s is not asked where nothing answers (%s)", asked, where).isEqualTo("none");
            }
            Cascade.Winner here = css.winner(plus(Cascade.chain("html.lp-js"), ask), "display", Context.PHONE);
            assertThat(here == null ? "block" : here.value()).as("%s is asked where something answers", asked).isNotEqualTo("none");
        }

        String script = read(Path.of("src/main/resources/static/js/landing.js"));
        assertThat(script)
                .as("whoever asked for less movement gets the answers at once, and nothing comes in from the side")
                .contains("if (calm.matches) { paint(score); return; }")
                .contains("if (calm.matches) { write(); return; }")
                .contains("if (!calm.matches) { bringThemIn(); }");
    }

    /**
     * Whoever does not touch the card must see it answer all the same (Luca, 27/12: <i>«Metti delle animazioni fisse automatiche
     * così se utente non tocca capisce e vede comunque»</i>). It plays only where movement is welcome and while it is on the
     * screen, in silence for a screen reader. The first touch stops it for good: a choice that changes under the finger is not a
     * choice, and what moves by itself needs a way to be stopped (WCAG 2.2.2).
     */
    @Test
    @DisplayName("the card plays by itself until the first touch, and never where less movement was asked")
    void theCardPlaysUntilSomebodyTouches() throws IOException {
        String script = read(Path.of("src/main/resources/static/js/landing.js")).replaceAll("\\s+", " ");
        assertThat(script)
                .contains("var stopPlaying = calm.matches || !window.IntersectionObserver ? function () {} : playAlone();")
                .as("only while the card is on the screen, and the page in front")
                .contains("if (inSight && !document.hidden) { timer = setTimeout(turn, STEP); }")
                .contains("says.setAttribute('aria-live', 'off'); button.classList.add('is-tapped'); choose(button);")
                .as("a touch stops it before it answers")
                .contains("stopPlaying(); choose(button);")
                .as("nothing is left that could start it again, and the answers are read out loud")
                .contains("return function () { inSight = false; watch.disconnect(); clearTimeout(timer); says.removeAttribute('aria-live'); };")
                .as("the beat of the button ends first, and must not take the mark of the finger with it")
                .contains("if (event.animationName === 'lp-tap') { event.target.classList.remove('is-tapped'); }");
        Cascade.Winner mark = Cascade.of(SHEET).winner(plus(Cascade.chain("html.lp-js"), List.of("body.lp", "main", "section.lp-hero",
                "div.lp-wrap.lp-try", "div.lp-try__ask", "div.lp-try__row", "div", "button.is-tapped")), "animation", Context.PHONE, "::after");
        assertThat(mark).as("the mark of the finger is drawn").isNotNull();
        assertThat(mark.value()).startsWith("lp-tap ");
    }

    /**
     * The nine answers are in the page the server sends, in the visitor's language, and the card stands on the first one: the
     * script reads them from there and knows no rule. They are counted in {@code LandingTryoutTest}.
     */
    @Test
    @DisplayName("the page carries the nine answers, in both languages, and opens on the first")
    void theCardCarriesItsAnswers() {
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            String page = TemplatePages.view("landing", Map.of("card", LandingTryout.card()), locale);
            assertThat(page).as("every word is there").doesNotContain("??");

            String box = TemplatePages.element(page, "class=\"lp-wrap lp-try\"");
            assertThat(box.split("<li ", -1)).as("an answer for each night and calves").hasSize(10);
            assertThat(box.split("aria-pressed=\"true\"", -1)).as("one night and one state of the calves are chosen").hasSize(3);
            assertThat(box.split("aria-pressed=\"false\"", -1)).hasSize(5);

            LandingTry.Answer first = LandingTryout.card().first();
            java.util.regex.Matcher line = java.util.regex.Pattern.compile(
                    "<li data-night=\"FULL\" data-calves=\"FINE\" data-score=\"(\\d+)\" data-band=\"(\\w+)\" data-rest=\"false\"\\s+"
                            + "data-state=\"([^\"]+)\"\\s+data-session=\"([^\"]+)\"\\s+data-minutes=\"([^\"]+)\"\\s+data-says=\"([^\"]+)\"")
                    .matcher(box);
            assertThat(line.find()).as("the first answer, with all it says").isTrue();
            assertThat(line.group(1)).isEqualTo(String.valueOf(first.score()));
            assertThat(line.group(2)).isEqualTo(first.band());
            assertThat(box)
                    .contains("<b data-countup>" + first.score() + "</b>")
                    .contains("<p class=\"gauge-state is-" + first.band() + "\">")
                    .contains("<b>" + line.group(3) + "</b>")
                    .contains("<b>" + line.group(4) + "</b>")
                    .contains("<small>" + line.group(5) + "</small>")
                    .contains("<span>" + line.group(6) + "</span>");
        }
    }

    /**
     * A landing tells a story and leaves the way in along it. On 27/12 the page was seven pictures of the app in two columns, with a
     * button at the top and one at the end: <i>«Non è una landing ma solo una serie di schermate, mancano cta, mancano spiegazioni»</i>.
     */
    @Test
    @DisplayName("the invitation to sign up is at the end of each step of the story, and each moment of the day has its words")
    void theWayInIsAlongTheStory() throws IOException {
        String page = read(PAGE).replaceAll("(?s)<!--.*?-->", "");
        for (String id : List.of("inizio", "perche", "prodotto", "come-funziona", "piani", "accedi")) {
            int from = page.indexOf("id=\"" + id + "\"");
            assertThat(page.substring(from, page.indexOf("</section>", from))).as(id).contains("th:href=\"@{/register}\"");
        }
        for (String moment : page.substring(page.indexOf("id=\"prodotto\""), page.indexOf("id=\"sport\"")).split("<article class=\"lp-moment\">", -1)) {
            if (moment.contains("lp-scene__app")) {
                assertThat(moment).as("the hour, what happens, what Myono does about it, and only then the piece of the app")
                        .containsPattern("(?s)\\.when}.*\\.title}.*\\.text}.*lp-scene__photo.*lp-scene__app");
            }
        }
    }

    /** Swimming left the app on 12/12 and the landing went on naming it, with «seven sports», until 27/12. */
    @Test
    @DisplayName("the sports of the page are the ones an athlete can choose, in both languages, and no other is named")
    void theSportsAreTheOnesOfTheApp() throws IOException {
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            String page = TemplatePages.view("landing", Map.of("card", LandingTryout.card()), locale);
            List<String> named = new java.util.ArrayList<>();
            java.util.regex.Matcher tile = java.util.regex.Pattern.compile("(?s)<li class=\"lp-sport\">\\s*<img [^>]*>\\s*<span>([^<]+)</span>").matcher(page);
            while (tile.find()) {
                named.add(tile.group(1));
            }
            java.util.Properties words = new java.util.Properties();
            try (java.io.Reader bundle = Files.newBufferedReader(Path.of("src/main/resources",
                    locale == Locale.ITALIAN ? "messages_it.properties" : "messages.properties"))) {
                words.load(bundle);
            }
            assertThat(named).containsExactlyInAnyOrderElementsOf(SportType.declarable().stream()
                    .map(sport -> words.getProperty("sport." + sport.name().toLowerCase(Locale.ROOT))).toList());
            assertThat(words.stringPropertyNames().stream().filter(key -> key.startsWith("landing.")).map(words::getProperty))
                    .noneMatch(line -> line.toLowerCase(Locale.ROOT).matches("(?s).*\\b(nuoto|bici|ciclismo|swim\\w*|cycling|bike)\\b.*"));
        }
    }

    /** Whoever signs up is in at once while the day has places (31/12), and the page says what happens past them. */
    @Test
    @DisplayName("the page says that past the day's places the account waits, beside the steps and among the questions")
    void theDaysPlacesAreSaid() {
        for (Map.Entry<Locale, String> said : Map.of(Locale.ITALIAN, "resta in attesa", Locale.ENGLISH, "your account waits").entrySet()) {
            String page = TemplatePages.view("landing", Map.of("card", LandingTryout.card()), said.getKey());
            assertThat(TemplatePages.element(page, "class=\"lp-wrap lp-start\"")).contains(said.getValue());
            assertThat(TemplatePages.element(page, "class=\"lp-questions\"")).contains(said.getValue());
        }
    }

    /**
     * On a phone the button stays at hand between one invitation and the next, and two are never seen together (Luca, 08/11: <i>«Ora la
     * cta è ripetuta troppe volte»</i>): the script shows it only while no other is on the screen, so without the script it is not there.
     */
    @Test
    @DisplayName("the button at the foot is on phones only, with the script, and waits until no other is on the screen")
    void theDoorAtHandIsOneAtATime() throws IOException {
        Cascade css = Cascade.of(SHEET);
        List<String> bar = List.of("body.lp", "div.lp-bar");
        List<El> withScript = plus(Cascade.chain("html.lp-js"), bar);
        assertThat(css.winner(withScript, "display", Context.PHONE).value()).isEqualTo("flex");
        assertThat(css.winner(withScript, "visibility", Context.PHONE).value()).isEqualTo("hidden");
        assertThat(css.winner(plus(Cascade.chain("html.lp-js"), List.of("body.lp", "div.lp-bar.is-here")), "visibility", Context.PHONE).value())
                .isEqualTo("visible");
        assertThat(css.winner(withScript, "display", new Context(1280, false, false)).value()).as("a computer has it in the bar").isEqualTo("none");
        assertThat(css.winner(plus(Cascade.chain("html"), bar), "display", Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
        assertThat(read(Path.of("src/main/resources/static/js/landing.js")))
                .contains("door.classList.toggle('is-here', !onScreen.size);")
                .contains("querySelectorAll('.lp-try, main .btn, .lp-install, .lp-footer')");
    }

    /**
     * The pieces of the app are real, and none is left over. The page of November went on showing screens the app no longer had,
     * and the seventeen files of the old phone would have stayed in the folder with nobody asking for them.
     */
    @Test
    @DisplayName("every picture of the page is in its folder with its size and its words, and the folder holds no other")
    void thePicturesAreTheOnesOfThePage() throws IOException {
        java.util.regex.Matcher pictures = java.util.regex.Pattern.compile(
                "<img (?:class=\"[\\w-]+\" )?th:src=\"@\\{/img/landing/([\\w.-]+)}\" width=\"(\\d+)\" height=\"(\\d+)\" loading=\"lazy\" decoding=\"async\"\\s+"
                        + "(?:th:alt=\"#\\{landing\\.(?:day\\.\\w+|how)\\.alt}\" )?alt=\"\"").matcher(read(PAGE));
        List<String> named = new java.util.ArrayList<>();
        while (pictures.find()) {
            named.add(pictures.group(1));
        }
        assertThat(read(PAGE).split("/img/landing/", -1)).as("no picture escapes the pattern").hasSize(named.size() + 1);
        try (java.util.stream.Stream<Path> files = Files.list(Path.of("src/main/resources/static/img/landing"))) {
            assertThat(files.map(file -> file.getFileName().toString())).containsExactlyInAnyOrderElementsOf(named);
        }
    }

    /**
     * The site is in the style the app opens in. The pages of the law are read from here, and until 27/12 they had no style of
     * their own: beside a landing in Vetro they would have looked like another site.
     */
    @Test
    @DisplayName("the landing and the pages of the law are in Vetro, the style a new athlete finds")
    void theSiteIsInTheStyleOfTheApp() throws IOException {
        String vetro = "data-style=\"" + LookStyle.DEFAULT.id() + "\"";
        assertThat(read(PAGE)).contains(vetro);
        for (String page : List.of("privacy-policy-it", "privacy-policy-en", "terms-it", "terms-en")) {
            assertThat(read(Path.of("src/main/resources/templates/legal", page + ".html"))).as(page).contains(vetro);
        }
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
     * <p>What is worth guarding is where each one is allowed to appear. The mark in the bar does not move (09/11): a logo moving is
     * movement that goes along with the whole page and says nothing. The scroll-driven reveals have to stay inside
     * {@code @supports}, because Safari does not have that timeline yet and the rule that hides a block must never reach a browser
     * that cannot bring it back. And the paid plan is enlarged only where the cards sit side by side:
     * on a phone they stack, and a card wider than its column leaves the page instead of standing out.
     */
    @Test
    @DisplayName("the mark stands still, the reveals are guarded, the paid plan leads")
    void theLandingMovesWhereItShould() throws IOException {
        String sheet = read(SHEET);

        // Il marchio della barra non si muove (Luca, 09/11: «Questo non animarlo»). Chiesto alla cascata.
        Cascade css = Cascade.of(SHEET);
        List<El> bar = Cascade.chain("html", "body.lp", "header.lp-nav", "div.lp-nav__inner", "a.lp-logo", "span.logo-mark");
        assertThat(css.winner(bar, "animation", Context.PHONE)).as("il marchio della barra sta fermo").isNull();

        // Le comparse legate allo scorrimento vivono dentro @supports: dove il browser non le sa
        // fare, la regola non si applica e i blocchi restano visibili.
        int guardia = sheet.indexOf("@supports (animation-timeline: view())");
        assertThat(guardia).as("the scroll-driven reveals are behind a support check").isGreaterThan(0);
        assertThat(sheet.indexOf("animation-timeline: view();"))
                .as("and no use of it escapes that check")
                .isGreaterThan(guardia);

        assertThat(sheet)
                .as("the paid plan is only enlarged where the cards are side by side")
                .contains("@media (min-width: 720px) {\n  .lp-plan--featured { transform: scale(1.045); }");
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
     * its overflow.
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

        // I titoli restano fermi: un titolo che arriva insieme a cio' che introduce fa partire due movimenti nello stesso istante.
        assertThat(script).contains("querySelectorAll('.lp-scene__app, .lp-sports, .lp-steps, .lp-limits, .lp-cards')");
        assertThat(code)
                .as("only whole pieces wait to be scrolled to, never headings")
                .doesNotContainPattern("\\.lp-head\\b[^{]*\\{[^}]*animation-timeline");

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
                .as("the opening clips what it holds without capturing what is inside")
                .contains("overflow: clip;");
    }
}
