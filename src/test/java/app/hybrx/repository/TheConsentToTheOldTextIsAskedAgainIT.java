package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Chi ha acconsentito alla lettura dal telefono sul testo di prima lo riconferma, e intanto passi e
 * sonno non vanno al coach (scan S-130).
 *
 * <p>Il testo di prima diceva che passi e sonno «non entrano nel coach AI», e dal 21/09 ci entravano:
 * arrivavano al fornitore del modello contro la frase su cui l'atleta aveva detto sì. L'informativa
 * promette (§12) che un consenso dato a un testo che cambia si chiede di nuovo invece di darlo per
 * rinnovato. Qui una riga com'era prima - senza il testo a cui è stata data - non vale più: la
 * scheda la chiede di nuovo, e il blocco del coach resta vuoto finché l'atleta non risponde. Quando
 * risponde, la prima data resta: è la prova del consenso con cui sono state fatte le letture di prima.
 */
@SpringBootTest
@RequiresDocker
class TheConsentToTheOldTextIsAskedAgainIT extends DatabaseIntegrationTestBase {

    private static final List<String> SCOPES = List.of(
            HealthConsentRepository.STEPS, HealthConsentRepository.WORKOUTS, HealthConsentRepository.SLEEP);

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthConsentRepository consents;
    @Autowired
    private HealthSleepRepository nights;
    @Autowired
    private HealthStepsRepository days;

    @Test
    @DisplayName("un consenso al testo di prima si chiede di nuovo, e fino ad allora passi e sonno restano fuori dal coach")
    void theOldConsentIsAskedAgain() {
        UUID athlete = ItUsers.insert(jdbc, "consenso-testo-vecchio");
        Instant first = Instant.parse("2026-09-22T08:00:00Z");
        // Le righe com'erano prima: un atleta, una lettura, un momento.
        for (String scope : SCOPES) {
            jdbc.update("INSERT INTO health_consents (user_id, scope, granted_at) VALUES (?, ?, ?)",
                    athlete, scope, Timestamp.from(first));
        }
        LocalDate day = LocalDate.parse("2026-09-21");
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, 'HEALTH_CONNECT', ?, 'Europe/Rome', 420, ?)""",
                athlete, day, Timestamp.from(first));
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTH_CONNECT', ?, 'Europe/Rome', 9000, ?)""",
                athlete, day, Timestamp.from(first));

        assertThat(consents.state(athlete).complete())
                .as("la scheda chiede di nuovo il consenso")
                .isFalse();
        assertThat(nights.forTheCoach(athlete)).as("il sonno non va al coach").isEmpty();
        assertThat(days.forTheCoach(athlete)).as("i passi non vanno al coach").isEmpty();
        assertThat(nights.recent(athlete)).as("ma l'atleta li vede ancora").hasSize(1);
        // E il cancello del caricamento non si apre su un consenso al testo di prima: la difesa per una pagina
        // rimasta aperta al cambio del testo, dopo il biglietto (verifiche del taglio 9, M03).
        for (String scope : SCOPES) {
            assertThat(consents.readUnderConsent(athlete, scope, Instant.now()))
                    .as("un caricamento di %s sul testo di prima", scope).isFalse();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ? AND last_read_at IS NOT NULL",
                Integer.class, athlete)).as("e nessuna lettura segnata").isZero();

        Instant again = Instant.parse("2026-09-25T08:00:00Z");
        for (String scope : SCOPES) {
            consents.grant(athlete, scope, again);
        }

        assertThat(consents.state(athlete).complete()).isTrue();
        assertThat(nights.forTheCoach(athlete)).hasSize(1);
        assertThat(days.forTheCoach(athlete)).hasSize(1);
        assertThat(jdbc.queryForList(
                "SELECT granted_at || ' ' || renewed_at FROM health_consents WHERE user_id = ? AND scope = 'sleep'",
                String.class, athlete))
                .as("la prima data resta, e accanto c'è quella della conferma")
                .singleElement().asString()
                .contains("2026-09-22").contains("2026-09-25");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Un dato nuovo non rifà il consenso a tutti (20/10, Davide e Luca: «Se modifichiamo qualcosa [...] e decidiamo di
     * importare nuovi dati per cui l'utente non aveva consentito, allora deve apparire solo ed esclusivamente il pop-up
     * relativo a quei dati»). Il testo 3 aggiunge le calorie, che si chiedono con il popup del telefono: il consenso al
     * testo 2 vale ancora per tutto il resto. Il testo 1 no, perché diceva il falso (S-130).
     */
    @Test
    @DisplayName("un consenso al testo 2 vale ancora: le calorie le chiede il telefono, non un consenso rifatto")
    void theConsentToTextTwoStillCounts() {
        UUID athlete = ItUsers.insert(jdbc, "consenso-testo-due");
        Instant first = Instant.parse("2026-10-01T08:00:00Z");
        for (String scope : SCOPES) {
            jdbc.update("INSERT INTO health_consents (user_id, scope, granted_at, text_version) VALUES (?, ?, ?, 2)",
                    athlete, scope, Timestamp.from(first));
        }
        LocalDate day = LocalDate.parse("2026-10-19");
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTHKIT', ?, 'Europe/Rome', 9000, ?)""",
                athlete, day, Timestamp.from(first));

        assertThat(consents.state(athlete).complete()).as("la scheda non lo chiede di nuovo").isTrue();
        assertThat(consents.state(athlete).asksAgain()).isFalse();
        assertThat(days.forTheCoach(athlete)).as("i passi vanno al coach").hasSize(1);
        for (String scope : SCOPES) {
            assertThat(consents.readUnderConsent(athlete, scope, Instant.now()))
                    .as("un caricamento di %s sul testo 2", scope).isTrue();
        }
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("un consenso nuovo vale subito, e il coach di un altro atleta non vede queste letture")
    void aNewConsentCountsAtOnce() {
        UUID athlete = ItUsers.insert(jdbc, "consenso-testo-nuovo");
        UUID other = ItUsers.insert(jdbc, "consenso-altro");
        Instant now = Instant.parse("2026-09-25T08:00:00Z");
        for (String scope : SCOPES) {
            consents.grant(athlete, scope, now);
            consents.grant(other, scope, now);
        }
        jdbc.update("""
                INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at)
                VALUES (?, 'HEALTHKIT', DATE '2026-09-24', 'Europe/Rome', 400, ?)""",
                athlete, Timestamp.from(now));

        assertThat(consents.state(athlete).complete()).isTrue();
        assertThat(nights.forTheCoach(athlete)).hasSize(1);
        assertThat(nights.forTheCoach(other)).isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }
}
