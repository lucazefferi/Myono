package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.repository.AgreementRepository;
import app.myono.service.TesterAgreements;
import app.myono.service.TesterAgreements.Card;
import app.myono.service.TesterAgreements.Outcome;

/**
 * Il percorso del test su PostgreSQL (07/11, V214): le card si accettano in ordine, una riga per card e versione, il doppio
 * tocco ne scrive una, l'ultima versione di una card è quella letta, e il percorso finito tiene il momento della prima volta
 * con la versione accanto. Solo le righe dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class TheTesterPathIT extends DatabaseIntegrationTestBase {

    private static final Instant MORNING = Instant.parse("2026-11-07T09:42:00Z");
    private static final java.time.LocalDate TODAY = java.time.LocalDate.of(2026, 11, 7);
    private static final TesterAgreements.Identity WHO = new TesterAgreements.Identity("Davide", "Rossi",
            java.time.LocalDate.of(1991, 2, 3));

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TesterAgreements path;
    @Autowired private AgreementRepository agreements;

    @Test
    @DisplayName("in ordine fino in fondo: quattro righe, il momento e la versione in users, e nient'altro di nessun altro")
    void theWholePath() {
        UUID athlete = ItUsers.insert(jdbc, "percorso");
        UUID other = ItUsers.insert(jdbc, "percorso-altro");

        assertThat(path.firstMissing(athlete)).contains(Card.NDA);
        assertThat(path.accept(athlete, Card.NDA, true, true, WHO, TODAY, MORNING)).isEqualTo(Outcome.NEXT);
        agreements.accept(athlete, "NDA", Card.NDA.version(), MORNING.plusSeconds(60),
                new AgreementRepository.Identity("Davide", "Rossi", java.time.LocalDate.of(1991, 2, 3)));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agreements WHERE user_id = ?", Integer.class, athlete))
                .as("il doppio tocco scrive una riga").isEqualTo(1);
        assertThat(path.accept(athlete, Card.DAILY, false, false, WHO, TODAY, MORNING)).isEqualTo(Outcome.NEXT);
        assertThat(path.accept(athlete, Card.REPORT, false, false, WHO, TODAY, MORNING)).isEqualTo(Outcome.NEXT);
        assertThat(path.accept(athlete, Card.SHARE, true, false, WHO, TODAY, MORNING)).isEqualTo(Outcome.DONE);

        assertThat(path.firstMissing(athlete)).isEmpty();
        assertThat(path.finishedAt(athlete)).contains(MORNING);
        assertThat(jdbc.queryForObject("SELECT tester_terms_version FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo(TesterAgreements.VERSION);
        agreements.finish(athlete, "v9", MORNING.plusSeconds(3600));
        assertThat(path.finishedAt(athlete)).as("la prima volta resta").contains(MORNING);

        int next = Card.NDA.version() + 1;
        agreements.accept(athlete, "NDA", next, MORNING.plusSeconds(7200),
                new AgreementRepository.Identity("Davide", "Rossi", java.time.LocalDate.of(1991, 2, 3)));
        assertThat(agreements.accepted(athlete).get("NDA").version()).as("l'ultima versione").isEqualTo(next);
        assertThat(path.firstMissing(other)).as("l'altro atleta non ha accettato niente").contains(Card.NDA);
        assertThat(path.identity(athlete)).get().extracting(TesterAgreements.Identity::lastName).isEqualTo("Rossi");
    }

    /**
     * Chi aveva accettato tutto nella versione 1 rifirma l'NDA della 2 (09/11, il nome nuovo): il cancello lo riporta lì, e
     * firmata il percorso è chiuso nella versione di adesso, con il momento della prima volta.
     */
    @Test
    @DisplayName("tutto accettato nella versione 1: si rifirma l'NDA, e il percorso torna chiuso nella versione di adesso")
    void theOldNdaIsSignedAgain() {
        UUID athlete = ItUsers.insert(jdbc, "rifirma");
        for (Card card : Card.values()) {
            agreements.accept(athlete, card.name(), 1, MORNING,
                    card == Card.NDA ? new AgreementRepository.Identity("Davide", "Rossi",
                            java.time.LocalDate.of(1991, 2, 3)) : null);
        }
        agreements.finish(athlete, "v1", MORNING);

        assertThat(path.firstMissing(athlete)).contains(Card.NDA);
        assertThat(path.accept(athlete, Card.NDA, true, true, WHO, TODAY, MORNING.plusSeconds(86_400)))
                .isEqualTo(Outcome.DONE);
        assertThat(path.firstMissing(athlete)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agreements WHERE user_id = ? AND kind = 'NDA'", Integer.class,
                athlete)).as("la versione 1 resta, accanto alla 2").isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT tester_terms_version FROM users WHERE id = ?", String.class, athlete))
                .isEqualTo(TesterAgreements.VERSION);
        assertThat(path.finishedAt(athlete)).as("la prima volta resta").contains(MORNING);
    }

    @Test
    @DisplayName("cancellato l'account, la prova resta con email, nome e data; dieci anni dopo la toglie la pulizia")
    void theProofOutlivesTheAccount() {
        UUID athlete = ItUsers.insert(jdbc, "prova-resta");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        path.accept(athlete, Card.NDA, true, true, WHO, TODAY, MORNING);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);

        var kept = jdbc.queryForMap("SELECT user_id, email, first_name, last_name, birth_date, version FROM agreements"
                + " WHERE email = ?", email);
        assertThat(kept.get("user_id")).as("l'account non c'è più").isNull();
        assertThat(kept.get("first_name")).isEqualTo("Davide");
        assertThat(kept.get("birth_date").toString()).isEqualTo("1991-02-03");

        assertThat(agreements.deleteOrphansAcceptedBefore(MORNING, 100)).as("prima dei dieci anni resta").isZero();
        assertThat(agreements.deleteOrphansAcceptedBefore(MORNING.plusSeconds(1), 100)).isEqualTo(1);
    }
}
