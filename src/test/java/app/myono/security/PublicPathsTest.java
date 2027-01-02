package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
            Path.of("src/main/java/app/myono/config/SecurityConfig.java");

    /**
     * Four kinds of thing, and nothing else.
     *
     * <ul>
     *   <li><b>The way in</b> — {@code /login} and its throttled twin, {@code /register}.
     *   <li><b>The vetrina</b> — {@code /}, plus {@code /privacy-policy} and {@code /terms}, which the
     *       registration form asks people to accept: a consent given against a document behind a
     *       password is not an informed consent, and conditions readable only after signing up are
     *       conditions accepted blind.
     *   <li><b>Decoration shipped in the jar</b> — stylesheets, scripts, fonts, artwork, the
     *       favicon the browser asks for by name ({@code /favicon.ico}; the others live in {@code /img}),
     *       the error pages. Uploads are deliberately absent: those are served per owner by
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
     * <p>Until 19/10 there were three more: an outside provider's webhook, and the two files Android and iOS read
     * to let the installed app open that provider's authorization return. They went with it (DECISIONI 2026-10-19 (9)).
     * The iOS one came back on 22/11 for the passwords only ({@code AppAssociationController}, §92): Apple fetches it
     * without credentials, by specification, and it names the app, which is printed on any copy of it.
     *
     * <p>{@code /guida/iphone} and {@code /guida/android} since 31/12: how the app is installed, read from the invitation and
     * from the sign-up, by whoever has not signed in. Two fixed pages, with nothing of anybody.
     *
     * <p>{@code /login/refused} and {@code /register/expired} since 14/11: where a refused sign-in and a refused
     * sign-up are drawn again, from a forward of the refused request - no redirect and no session. Both answer a
     * {@code POST} only, and a {@code POST} that is not a forward still needs its token.
     *
     * <p>And the deploy's healthcheck (S-004): Railway calls it without credentials to decide whether a
     * new deploy may take traffic. Since 12/11 it is Actuator's {@code /actuator/health/readiness}, in
     * place of our own {@code /healthz}; with it {@code /actuator/health} and {@code /actuator/health/liveness},
     * the three pages Fedelix opens too. Each answers the status and nothing else, and nothing else under
     * {@code /actuator} is open ({@code TheHealthPageSaysOnlyUpIT}).
     */
    private static final List<String> EXPECTED = List.of(
            "/", "/login", "/login/throttled", "/login/refused", "/register", "/register/expired", "/privacy-policy",
            "/terms", "/assistenza", "/guida/iphone", "/guida/android",
            "/css/**", "/js/**", "/vendor/**", "/fonts/**", "/img/**", "/audio/**",
            "/manifest*.json", "/favicon.ico", "/error/**",
            "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness",
            "/.well-known/apple-app-site-association");

    /**
     * The list is a constant since taglio 10 (27/09): {@code StaleVisit} reads it too, to send a visit with a
     * dead cookie back to the same public page. So the list is asserted as the running code holds it, and the
     * rule below that it is the one - and the only one - handed to {@code permitAll()}.
     */
    @Test
    @DisplayName("nothing is public that is not on the list")
    void thePublicSurfaceIsExactlyThis() {
        assertThat(app.myono.config.SecurityConfig.PUBLIC_PAGES).containsExactlyInAnyOrderElementsOf(EXPECTED);
    }

    /**
     * The one {@code permitAll()} of the application's chain is the list above, and nothing added to it: the
     * whole rule, comments and spaces taken out, is the list and then «everything else signs in». Looking only
     * for the list's line left a second {@code .requestMatchers("/memory/**").permitAll()} beside it green on
     * the whole suite (verifica delle prove del taglio 10, S9); {@code WebSecurityIT} asks the running chain
     * the same thing, one page at a time.
     */
    @Test
    @DisplayName("the list is what permitAll opens, and the only thing")
    void theListIsWhatPermitAllOpens() throws IOException {
        String source = source().replaceAll("(?m)//[^\n]*", "").replaceAll("\\s+", "");
        assertThat(source).contains(".authorizeHttpRequests(auth->auth"
                + ".requestMatchers(PUBLIC_PAGES.toArray(String[]::new)).permitAll()"
                + ".anyRequest().authenticated())");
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

    private static String source() throws IOException {
        return Files.readString(SOURCE, StandardCharsets.UTF_8);
    }
}
