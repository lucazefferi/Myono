package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.service.ReleaseNumber;

/**
 * <b>Ogni versione che parte ha un numero, e lo stesso commit tiene il suo</b> (Luca, 04/11: «Ogni push che aggiorna una
 * versione deve aggiornare anche quel numero»). Sul database vero: l'{@code ON CONFLICT} e la sequenza di V202 sono quello
 * che conta, e un mock del JdbcTemplate li salterebbe.
 */
@SpringBootTest
@RequiresDocker
class EveryReleaseHasANumberIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectProvider<org.springframework.boot.info.BuildProperties> build;
    @Autowired private ReleaseNumber running;

    @Test
    @DisplayName("tre cifre: una piccola sale l'ultima, una grande quella in mezzo, una maggiore la prima; lo stesso commit ritrova il suo")
    void threeNumbers() {
        assertThat(running.label()).as("la versione che gira ha gia' il suo numero").matches("v\\d+\\.\\d+\\.\\d+");

        ReleaseNumber big = release("it-commit-aaaaaaa", "Una cosa nuova\n\nVersione: grande\n");
        ReleaseNumber small = release("it-commit-bbbbbbb", "Una correzione");
        ReleaseNumber again = release("it-commit-bbbbbbb", "Una correzione");
        ReleaseNumber smaller = release("it-commit-ccccccc", "Un'altra correzione");
        ReleaseNumber bigger = release("it-commit-ddddddd", "Un'altra cosa nuova\n\nversione: GRANDE");
        ReleaseNumber biggest = release("it-commit-eeeeeee", "Hybrx 2\n\nVersione: maggiore");

        String[] at = big.label().substring(1).split("\\.");
        int major = Integer.parseInt(at[0]);
        int minor = Integer.parseInt(at[1]);
        assertThat(big.label()).as("Luca, 07/11: «portiamolo formato a es: v1.8.9»").endsWith(".0");
        assertThat(small.label()).isEqualTo("v" + major + "." + minor + ".1");
        assertThat(again.label()).as("lo stesso commit, lo stesso numero").isEqualTo(small.label());
        assertThat(smaller.label()).isEqualTo("v" + major + "." + minor + ".2");
        assertThat(bigger.label()).isEqualTo("v" + major + "." + (minor + 1) + ".0");
        assertThat(biggest.label()).isEqualTo("v" + (major + 1) + ".0.0");
    }

    /** V215: le righe di prima si leggono con i punti in mezzo, «v18.9» diventa «v1.8.9». */
    @Test
    @DisplayName("la versione di prima si legge con tre cifre: v18.9 diventa v1.8.9")
    void theOldNumberGetsItsDots() {
        jdbc.update("CREATE TABLE it_old_releases (major INTEGER, minor INTEGER, patch INTEGER)");
        jdbc.update("INSERT INTO it_old_releases (major, minor) VALUES (18, 9), (5, 0)");
        String sql;
        try {
            sql = new String(getClass().getResourceAsStream("/db/migration/V215__three_numbers_in_the_version.sql")
                    .readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
        String update = sql.substring(sql.indexOf("UPDATE app_releases")).replace("app_releases", "it_old_releases");
        jdbc.update(update.substring(0, update.indexOf(';')));
        assertThat(jdbc.queryForList("SELECT 'v' || major || '.' || minor || '.' || patch FROM it_old_releases ORDER BY 1",
                String.class)).containsExactly("v0.5.0", "v1.8.9");
        jdbc.update("DROP TABLE it_old_releases");
    }

    private ReleaseNumber release(String commit, String message) {
        ReleaseNumber one = new ReleaseNumber(jdbc, commit, message, build);
        one.register();
        return one;
    }
}
