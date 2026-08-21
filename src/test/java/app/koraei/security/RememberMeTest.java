package app.koraei.security;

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

    private static final Path CONFIG = Path.of("src/main/java/app/koraei/config/SecurityConfig.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V49__remember_me.sql");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");
    private static final Path USERS = Path.of("src/main/java/app/koraei/service/UserService.java");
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
     * The cookie is a credential and is dressed as one.
     *
     * <p>HttpOnly so no script can read it, Secure so it never crosses plain HTTP, SameSite=Lax so
     * another site cannot spend it on the athlete's behalf. Secure is a property rather than a
     * constant only because the local build has no TLS to be secure over; production leaves it true.
     */
    @Test
    @DisplayName("the cookie is HttpOnly, Secure by default and SameSite=Lax")
    void theCookieIsProtected() throws IOException {
        String config = read(CONFIG);
        String properties = read(PROPERTIES);

        assertThat(config).contains("services.setUseSecureCookie(secure)");
        assertThat(properties)
                .as("secure unless something turns it off, never the other way round")
                .contains("app.security.cookie-secure=${COOKIE_SECURE:true}");
        assertThat(config)
                .as("the cookie carries a name of ours, and logout clears that same name")
                .contains("services.setCookieName(\"koraei-remember\")")
                .contains(".deleteCookies(\"JSESSIONID\", \"koraei-remember\")");
    }

    /**
     * The signing key is a secret, and there is no default to fall back to.
     *
     * <p>A key checked into a repository is a key anybody can read, and with it a forged cookie for
     * any account. Refusing to start without one is the honest failure: a silently unsigned
     * remember-me is worse than none.
     */
    @Test
    @DisplayName("the key comes from the environment with no fallback")
    void theKeyIsASecret() throws IOException {
        String properties = read(PROPERTIES);

        assertThat(properties).contains("app.security.remember-me-key=${REMEMBER_ME_KEY}");
        assertThat(properties)
                .as("a default here would be a published key")
                .doesNotContain("REMEMBER_ME_KEY:");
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
        assertThat(users.indexOf("account.setPasswordHash(passwordEncoder.encode(newPassword));"))
                .as("and it happens with the change, not somewhere that might not be reached")
                .isLessThan(users.indexOf("rememberedDevices.removeUserTokens("));
    }

    /** And the control is real now, rather than a disabled placeholder with "presto" beside it. */
    @Test
    @DisplayName("the checkbox is live and nothing is left of the placeholder")
    void theControlIsLive() throws IOException {
        String login = read(LOGIN);

        assertThat(login).contains("<input type=\"checkbox\" id=\"remember-me\" name=\"remember-me\">");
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
