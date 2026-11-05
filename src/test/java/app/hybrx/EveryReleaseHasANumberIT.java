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
    @DisplayName("un commit nuovo prende il numero dopo; lo stesso commit ridistribuito ritrova il suo")
    void aNewCommitTakesTheNextNumber() {
        assertThat(running.label()).as("la versione che gira ha gia' il suo numero").matches("v\\d+\\.0");

        ReleaseNumber first = new ReleaseNumber(jdbc, "it-commit-aaaaaaa", build);
        first.register();
        ReleaseNumber again = new ReleaseNumber(jdbc, "it-commit-aaaaaaa", build);
        again.register();
        ReleaseNumber next = new ReleaseNumber(jdbc, "it-commit-bbbbbbb", build);
        next.register();

        assertThat(again.label()).as("lo stesso commit, lo stesso numero").isEqualTo(first.label());
        int a = Integer.parseInt(first.label().substring(1, first.label().indexOf('.')));
        int b = Integer.parseInt(next.label().substring(1, next.label().indexOf('.')));
        assertThat(b).as("un commit nuovo, il numero dopo").isGreaterThan(a);
    }
}
