package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.repository.AgreementRepository;
import app.hybrx.service.TesterAgreements;
import app.hybrx.service.TesterAgreements.Card;
import app.hybrx.service.TesterAgreements.Outcome;

/**
 * Il percorso del test su PostgreSQL (07/11, V214): le card si accettano in ordine, una riga per card e versione, il doppio
 * tocco ne scrive una, l'ultima versione di una card è quella letta, e il percorso finito tiene il momento della prima volta
 * con la versione accanto. Solo le righe dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class TheTesterPathIT extends DatabaseIntegrationTestBase {

    private static final Instant MORNING = Instant.parse("2026-11-07T09:42:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TesterAgreements path;
    @Autowired private AgreementRepository agreements;

    @Test
    @DisplayName("in ordine fino in fondo: quattro righe, il momento e la versione in users, e nient'altro di nessun altro")
    void theWholePath() {
        UUID athlete = ItUsers.insert(jdbc, "percorso");
        UUID other = ItUsers.insert(jdbc, "percorso-altro");

        assertThat(path.firstMissing(athlete)).contains(Card.NDA);
        assertThat(path.accept(athlete, Card.NDA, true, true, MORNING)).isEqualTo(Outcome.NEXT);
        agreements.accept(athlete, "NDA", 1, MORNING.plusSeconds(60));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agreements WHERE user_id = ?", Integer.class, athlete))
                .as("il doppio tocco scrive una riga").isEqualTo(1);
        assertThat(path.accept(athlete, Card.DAILY, false, false, MORNING)).isEqualTo(Outcome.NEXT);
        assertThat(path.accept(athlete, Card.REPORT, false, false, MORNING)).isEqualTo(Outcome.NEXT);
        assertThat(path.accept(athlete, Card.SHARE, true, false, MORNING)).isEqualTo(Outcome.DONE);

        assertThat(path.firstMissing(athlete)).isEmpty();
        assertThat(path.finishedAt(athlete)).contains(MORNING);
        assertThat(jdbc.queryForObject("SELECT tester_terms_version FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo(TesterAgreements.VERSION);
        agreements.finish(athlete, "v2", MORNING.plusSeconds(3600));
        assertThat(path.finishedAt(athlete)).as("la prima volta resta").contains(MORNING);

        agreements.accept(athlete, "NDA", 2, MORNING.plusSeconds(7200));
        assertThat(agreements.accepted(athlete).get("NDA").version()).as("l'ultima versione").isEqualTo(2);
        assertThat(path.firstMissing(other)).as("l'altro atleta non ha accettato niente").contains(Card.NDA);
    }
}
