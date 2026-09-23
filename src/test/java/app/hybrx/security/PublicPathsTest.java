package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The list of paths anybody can reach without signing in, pinned to what it is meant to be.
 *
 * <p>Every other rule in {@code SecurityConfig} is deny-by-default, and deny-by-default is the
 * strong part: a controller added tomorrow is authenticated because nobody said otherwise. The one
 * way past it is this list, and adding a line to it is two seconds of typing that opens a page to
 * the whole internet — which is exactly the kind of change that looks harmless in a diff about
 * something else.
 *
 * <p>So the list is asserted whole rather than checked for anything in particular. Widening it now
 * means editing this test too, in a file whose only subject is what strangers may read, and the
 * reason has to be written down here beside the path.
 *
 * <p>Read from the source rather than from a running application on purpose: {@code WebSecurityIT}
 * proves the rules behave, but it needs Docker and does not run on every build. This one always
 * does.
 */
class PublicPathsTest {

    private static final Path SOURCE =
            Path.of("src/main/java/app/hybrx/config/SecurityConfig.java");

    /**
     * Four kinds of thing, and nothing else.
     *
     * <ul>
     *   <li><b>The way in</b> — {@code /login} and its throttled twin, {@code /register}.
     *   <li><b>The vetrina</b> — {@code /}, plus {@code /privacy-policy} and {@code /terms}, which the
     *       registration form asks people to accept: a consent given against a document behind a
     *       password is not an informed consent, and conditions readable only after signing up are
     *       conditions accepted blind.
     *   <li><b>A machine callback</b> — {@code /webhooks/strava}, which cannot hold a session and is
     *       checked by its subscription id instead.
     *   <li><b>Decoration shipped in the jar</b> — stylesheets, scripts, fonts, artwork, both
     *       favicons, the error pages. Uploads are deliberately absent: those are served per owner by
     *       their own controller.
     *   <li><b>The manifest</b> — {@code /manifest.json}, which the browser fetches without
     *       credentials by specification. Behind the password it would answer with the sign-in page,
     *       the browser would not find a JSON, and it would offer "create a shortcut" with a name
     *       anybody can rewrite — which is the whole thing the manifest exists to avoid. It says the
     *       application's name and icon and nothing about anybody.
     * </ul>
     *
     * <p>Two entries were added with the installable-app work and this list was not: it is the test
     * doing its job. Both are things a browser has to be able to read before there is anyone to
     * authenticate, and neither says anything about an athlete.
     *
     * <p>Two more came with the native container, and they are the same kind of thing again:
     * {@code /.well-known/assetlinks.json} and {@code /apple-app-site-association} are what Android
     * and iOS fetch — without credentials, by specification — to decide whether an https link to
     * this site may be opened by the installed app instead of by the browser. They carry a package
     * name, a team id and a certificate fingerprint, all of which are printed on any copy of the
     * app, and they are what stops a custom scheme any application can register from being the way
     * the Strava authorization comes back. Both answer 404 until there is a signed build to name.
     *
     * <p>And the deploy's healthcheck, {@code /healthz} (S-004): Railway calls it without
     * credentials to decide whether a new deploy may take traffic. It answers «ok» or «unavailable»
     * and nothing else.
     */
    private static final List<String> EXPECTED = List.of(
            "/", "/login", "/login/throttled", "/register", "/privacy-policy",
            "/terms",
            "/webhooks/strava",
            "/css/**", "/js/**", "/vendor/**", "/fonts/**", "/img/**",
            "/manifest.json", "/favicon.ico", "/favicon.svg", "/error/**",
            "/.well-known/assetlinks.json", "/apple-app-site-association",
            "/healthz");

    @Test
    @DisplayName("nothing is public that is not on the list")
    void thePublicSurfaceIsExactlyThis() throws IOException {
        assertThat(permitAllPaths()).containsExactlyInAnyOrderElementsOf(EXPECTED);
    }

    /**
     * And the rule that makes the list meaningful: everything else needs a password.
     *
     * <p>Without this line a future edit could keep the list exactly as it is and still open the
     * application, by changing what happens to the requests that are not on it.
     */
    @Test
    @DisplayName("every other request is authenticated")
    void everythingElseIsClosed() throws IOException {
        assertThat(source()).contains(".anyRequest().authenticated()");
    }

    /**
     * The string literals inside the {@code requestMatchers(...).permitAll()} call.
     *
     * <p>Line comments stripped first, and it is not tidiness. The block is commented - each entry
     * says why it is open - and the comment explaining {@code /manifest.json} quotes the path it is
     * about. Read as code, those quotes are extra public paths: the list came back with
     * "/manifest.json" twice and with "Crea scorciatoia" in it, which is a Chrome menu entry. A
     * guard that reports paths nobody granted is a guard that gets edited until it stops
     * complaining.
     *
     * <p>Line comments only, and never a {@code /*} stripper: {@code "/css/**"} contains the
     * characters that open a block comment, so one would swallow the rest of the list and leave this
     * test looking for a block that is no longer there. Found by writing it that way first.
     */
    private static List<String> permitAllPaths() throws IOException {
        String source = source().replaceAll("(?m)//[^\n]*", "");
        int start = source.indexOf(".requestMatchers(");
        int end = source.indexOf(".permitAll()", start);
        assertThat(start).as("the permitAll block is still where this test looks").isNotNegative();
        assertThat(end).as("the permitAll block is still where this test looks").isGreaterThan(start);

        List<String> paths = new java.util.ArrayList<>();
        Matcher literal = Pattern.compile("\"([^\"]+)\"").matcher(source.substring(start, end));
        while (literal.find()) {
            paths.add(literal.group(1));
        }
        return paths;
    }

    private static String source() throws IOException {
        return Files.readString(SOURCE, StandardCharsets.UTF_8);
    }
}
