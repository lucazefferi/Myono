package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Mantieni l'accesso", and the conditions it was allowed in under.
 *
 * <p>Asked for with a condition attached — <i>"attiva 'mantieni l'accesso' ma solo dopo aver
 * verificato che non crei problemi"</i> — so what is pinned here is not that the feature exists but
 * that it is the safe half of a choice Spring offers two answers to.
 *
 * <p>The hash-based scheme needs no table: the cookie carries the username, an expiry and an MD5 of
 * both with a server key. It is also a bearer credential with no way to revoke it — somebody holding
 * the cookie is signed in as that athlete until it expires, and the only cure is changing every
 * password on the platform. On an application holding weights, injuries and heart rates, that is not
 * a trade worth making for convenience.
 *
 * <p>The persistent scheme stores a series and a token per device, rotates the token on every use,
 * and treats a valid series with a stale token as theft — invalidating the series and signing both
 * parties out. Revoking one device is a delete.
 *
 * <p>The behaviour itself was verified in a browser against the running application: a lost session
 * comes back signed in rather than bounced to /login?expired, the three-session limit does not evict
 * the remembered device, the token rotates on every visit, changing the password clears every row,
 * and an unticked box still signs the browser out when its session goes.
 */
class RememberMeTest {

    private static final Path CONFIG = Path.of("src/main/java/app/myono/config/SecurityConfig.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V49__remember_me.sql");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");
    private static final Path USERS = Path.of("src/main/java/app/myono/service/UserService.java");
    private static final Path LOGIN = Path.of("src/main/resources/templates/auth/login.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * The revocable scheme, and not the one that cannot be taken back.
     *
     * <p>Named on the class rather than inferred from behaviour, because the two are configured
     * almost identically and the difference is invisible until somebody needs to sign a stolen device
     * out.
     */
    @Test
    @DisplayName("the tokens are persistent and rotating, never a signed username in a cookie")
    void theSchemeIsTheRevocableOne() throws IOException {
        String config = read(CONFIG);

        assertThat(config)
                .contains("PersistentTokenBasedRememberMeServices")
                .contains("JdbcTokenRepositoryImpl");
        // Comments stripped first: the javadoc on that bean names the call it is avoiding, so a
        // plain doesNotContain over the file matches the explanation and fails on a correct one.
        assertThat(config.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""))
                .as("setCreateTableOnStartup would be a second source of truth about the schema; "
                        + "the table belongs to Flyway")
                .doesNotContain("setCreateTableOnStartup");
        assertThat(read(MIGRATION))
                .contains("CREATE TABLE persistent_logins")
                .contains("series    VARCHAR(64) PRIMARY KEY");
    }

    /**
     * The cookie's name, and the switch that keeps it Secure by default.
     *
     * <p>This test was called "the cookie is HttpOnly, Secure by default and SameSite=Lax" and
     * asserted none of the three: it read the source as text and looked for the name, the secure
     * switch and the logout line. The security audit of September 2026 (M-1) found the SameSite
     * attribute had never been set, and this green test beside it. The three attributes are now
     * asserted in {@code CookieFlagsTest}, by writing the cookie and reading it back — a property
     * observable at runtime is verified at runtime. What is left here is what really is a fact
     * about the source: the name, and that the switch defaults to on.
     */
    @Test
    @DisplayName("the cookie has a name of ours, and Secure is on unless something turns it off")
    void theCookieIsNamedAndSecureByDefault() throws IOException {
        String config = read(CONFIG);
        String properties = read(PROPERTIES);

        assertThat(config).contains("services.setUseSecureCookie(secure)");
        assertThat(properties)
                .as("secure unless something turns it off, never the other way round")
                .contains("app.security.cookie-secure=${COOKIE_SECURE:true}");
        assertThat(config)
                .as("the cookie carries a name of ours, and logout clears that same name")
                .contains("services.setCookieName(GracefulRememberMeServices.COOKIE)")
                .contains(".addLogoutHandler(app.myono.security.SessionTerminator.FORGET_THE_BROWSER)");
        // Il gestore e' uno per il logout e per la cancellazione dell'account (S-178); che tolga
        // davvero i due cookie lo esegue ADeletedAccountLeavesNothingInTheBrowserTest.
        // Il nome del cookie di sessione e' una costante dal 02/10: lo cancella anche StaleVisit, da solo, su una
        // pagina pubblica aperta con un cookie morto (verifica del server del taglio 10, F2).
        assertThat(read(Path.of("src/main/java/app/myono/security/SessionTerminator.java")))
                .contains("SESSION_COOKIE = \"JSESSIONID\";")
                .contains("new CookieClearingLogoutHandler(SESSION_COOKIE,")
                .contains("GracefulRememberMeServices.COOKIE, GracefulRememberMeServices.COOKIE_BEFORE)");
    }

    /**
     * There is no key to configure, and that is the fix rather than an omission.
     *
     * <p>The property was mandatory for about an hour and took production down: no default, Railway
     * deploys from main on push, and the application refused to start before anybody could set the
     * variable. It was then made optional. Now it is gone entirely, because an optional variable
     * that changes nothing is still one more thing somebody has to read about before deploying.
     *
     * <p>What made it removable is the scheme. Where the cookie is a signed username the key is what
     * makes it unforgeable and every instance must agree on it; here the cookie is a series and a
     * token checked against a row, and the key never leaves the process. It is generated per
     * instance from SecureRandom, and a remembered device survives a restart that generates a new
     * one — checked in a browser, not assumed.
     */
    @Test
    @DisplayName("nothing about remember-me is configurable, and nothing needs to be")
    void thereIsNoKeyToSet() throws IOException {
        String properties = read(PROPERTIES);
        String config = read(CONFIG);

        assertThat(properties)
                .as("no property, so no environment variable and no deployment step")
                .doesNotContain("remember-me-key");
        assertThat(read(Path.of("OPERAZIONI.md")))
                .as("and nothing left in the guide telling somebody to set one")
                .doesNotContain("REMEMBER_ME_KEY");
        assertThat(config).contains("private static String rememberMeKey()");
        // 32 byte casuali, nuovi a ogni avvio: provato chiamandola, non leggendo la riga (13/11: la riga è cambiata, da
        // un SecureRandom creato per un valore solo a Randomness, e la proprietà è la stessa).
        try {
            java.lang.reflect.Method key = app.myono.config.SecurityConfig.class.getDeclaredMethod("rememberMeKey");
            key.setAccessible(true);
            String first = (String) key.invoke(null);
            String second = (String) key.invoke(null);
            assertThat(java.util.Base64.getDecoder().decode(first)).as("256 bit").hasSize(32);
            assertThat(first).as("generata ogni volta, non scritta").isNotEqualTo(second);
        } catch (ReflectiveOperationException unreachable) {
            throw new AssertionError(unreachable);
        }
        assertThat(config)
                .as("the generated value is what the service is built with")
                .contains("rememberMeServices(rememberMeKey(), days, secure, users, tokens)")
                .contains("new GracefulRememberMeServices(key, users, tokens)");
    }

    /**
     * And no property may be mandatory without a default — bar the datasource, named here one line
     * at a time.
     *
     * <p>The general form of the outage rather than the specific one. A placeholder with no fallback
     * is an application that will not start until somebody sets a variable, and on a deployment that
     * ships from main on push, "somebody sets a variable" happens after the deploy, not before it.
     *
     * <p>Anything that genuinely cannot run without a value should start, log what is missing and
     * turn that feature off — which is what every other optional integration here already does.
     *
     * <p><b>The datasource is the exception, and it is the one case where that rule had nothing to
     * offer.</b> The three lines carried {@code localhost:5432} as their default until 2026-09-17,
     * and that default was never the safety net this test is about: on Railway it names a database
     * that is not there, so a missing {@code DB_URL} was already a deploy that came up dead — with a
     * connection error rather than a configuration one, which is the worse of the two to read. What
     * it did do was let the wrong profile start against whatever happened to be listening on the
     * developer's own 5432. And there is no feature to switch off when the database is absent, so
     * "start, log it and carry on without that part" means nothing here.
     *
     * <p>Spelled out one property at a time rather than as a {@code spring.datasource.} prefix,
     * because an exception described by a pattern is one the next person widens by arguing that
     * their variable is essential too. Every one of them will be. This rule was written with
     * production down.
     */
    @Test
    @DisplayName("no configuration placeholder can stop the application from starting, bar the datasource")
    void nothingIsMandatoryWithoutADefault() throws IOException {
        java.util.regex.Matcher missing = java.util.regex.Pattern
                .compile("^([\\w.\\-]+)=\\$\\{([A-Za-z_][A-Za-z0-9_]*)\\}\\s*$",
                        java.util.regex.Pattern.MULTILINE)
                .matcher(read(PROPERTIES));

        java.util.List<String> allowed = java.util.List.of(
                "spring.datasource.url", "spring.datasource.username", "spring.datasource.password");

        java.util.List<String> fatal = new java.util.ArrayList<>();
        while (missing.find()) {
            if (!allowed.contains(missing.group(1))) {
                fatal.add(missing.group(1) + " needs " + missing.group(2));
            }
        }
        assertThat(fatal)
                .as("each of these refuses to start until an environment variable is set")
                .isEmpty();
    }

    /**
     * Changing a password signs every remembered device out.
     *
     * <p>The one rule that makes the feature answerable. Somebody changes their password because they
     * think the account is not theirs alone any more; a remembered cookie that survived it would be
     * the intruder still signed in while the owner believes they have shut the door.
     */
    @Test
    @DisplayName("a password change revokes every remembered device")
    void changingThePasswordRevokesDevices() throws IOException {
        String users = read(USERS);

        assertThat(users).contains("rememberedDevices.removeUserTokens(account.getEmail());");
        // Scoped to the password change: the account deletion revokes too, earlier in the file, and
        // a search from the top would find that one and say nothing about this one.
        int changed = users.indexOf("account.setPasswordHash(passwordEncoder.encode(newPassword));");
        assertThat(changed).isGreaterThan(0);
        assertThat(users.indexOf("rememberedDevices.removeUserTokens(", changed))
                .as("and it happens with the change, not somewhere that might not be reached")
                .isGreaterThan(changed);
    }

    /** And the control is real now, rather than a disabled placeholder with "presto" beside it. */
    @Test
    @DisplayName("the checkbox is live and nothing is left of the placeholder")
    void theControlIsLive() throws IOException {
        String login = read(LOGIN);

        assertThat(login).contains("<input type=\"checkbox\" id=\"remember-me\" name=\"remember-me\"");
        assertThat(login).doesNotContain("disabled").doesNotContain("upcoming");
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(read(Path.of("src/main/resources/" + bundle)))
                    .as("%s no longer promises it is coming", bundle)
                    .doesNotContain("login.rememberMe.soon");
        }
        assertThat(read(Path.of("src/main/resources/static/css/app.css")))
                .as("and the styles that dimmed it are gone with it")
                .doesNotContain(".upcoming-tag");
    }
}
