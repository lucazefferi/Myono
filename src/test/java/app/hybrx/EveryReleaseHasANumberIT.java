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
    @DisplayName("una modifica piccola sale dopo il punto, una grande prima e torna a .0; lo stesso commit ritrova il suo numero")
    void aSmallChangeMovesThePoint() {
        assertThat(running.label()).as("la versione che gira ha gia' il suo numero").matches("v\\d+\\.\\d+");

        ReleaseNumber big = release("it-commit-aaaaaaa", "Una cosa nuova\n\nVersione: grande\n");
        ReleaseNumber small = release("it-commit-bbbbbbb", "Una correzione");
        ReleaseNumber again = release("it-commit-bbbbbbb", "Una correzione");
        ReleaseNumber smaller = release("it-commit-ccccccc", "Un'altra correzione");
        ReleaseNumber bigger = release("it-commit-ddddddd", "Un'altra cosa nuova\n\nversione: GRANDE");

        int major = Integer.parseInt(big.label().substring(1, big.label().indexOf('.')));
        assertThat(big.label()).as("Luca, 05/11: «Si implementa i numeri dopo il . Per piccole modifiche»").endsWith(".0");
        assertThat(small.label()).isEqualTo("v" + major + ".1");
        assertThat(again.label()).as("lo stesso commit, lo stesso numero").isEqualTo(small.label());
        assertThat(smaller.label()).isEqualTo("v" + major + ".2");
        assertThat(bigger.label()).isEqualTo("v" + (major + 1) + ".0");
    }

    private ReleaseNumber release(String commit, String message) {
        ReleaseNumber one = new ReleaseNumber(jdbc, commit, message, build);
        one.register();
        return one;
    }
}
