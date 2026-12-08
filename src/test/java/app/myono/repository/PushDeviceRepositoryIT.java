package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.PushPlatform;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * I telefoni delle notifiche sul PostgreSQL vero (V258, 27/11): un codice è di un atleta solo, e passa a chi entra dopo
 * dallo stesso telefono; l'interruttore spento non manda a nessuno e toglie i telefoni; la cancellazione resta dentro
 * all'atleta; al più cinque telefoni; la pulizia della notte a fette.
 */
@SpringBootTest
@RequiresDocker
class PushDeviceRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PushDeviceRepository devices;

    private UUID first;
    private UUID second;

    private static String apns(int n) {
        return String.format("%064x", n);
    }

    @BeforeEach
    void twoAthletes() {
        jdbc.update("DELETE FROM users");
        first = app.myono.ItUsers.insert(jdbc, "push-uno");
        second = app.myono.ItUsers.insert(jdbc, "push-due");
    }

    @Test
    @DisplayName("acceso di default; un codice passa all'atleta che entra dopo dallo stesso telefono, e il primo non lo riceve più")
    void aPhoneBelongsToWhoeverSignedInLast() {
        assertThat(devices.switchedOn(first)).as("acceso di default (Davide, 27/11)").isTrue();
        devices.register(first, PushPlatform.APNS, apns(1), UUID.randomUUID());
        devices.register(second, PushPlatform.APNS, apns(1), UUID.randomUUID());

        assertThat(devices.devicesOf(first)).isEmpty();
        assertThat(devices.devicesOf(second)).extracting(PushDeviceRepository.Device::token).containsExactly(apns(1));
    }

    @Test
    @DisplayName("spento non si manda, e i telefoni se ne vanno; togliere un telefono di un altro non lo toglie")
    void theSwitchAndOwnership() {
        devices.register(first, PushPlatform.APNS, apns(1), UUID.randomUUID());
        devices.register(second, PushPlatform.FCM, "f".repeat(150), UUID.randomUUID());

        devices.forget(first, "f".repeat(150));
        assertThat(devices.devicesOf(second)).as("il telefono di un altro resta").hasSize(1);

        devices.switchTo(first, false);
        assertThat(devices.switchedOn(first)).isFalse();
        assertThat(devices.devicesOf(first)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_devices WHERE user_id = ?", Integer.class, first)).isZero();
    }

    @Test
    @DisplayName("il cambio della password toglie tutti i telefoni dell'atleta, con l'interruttore com'era, e non quelli di un altro")
    void aPasswordChangeForgetsThePhones() {
        devices.register(first, PushPlatform.APNS, apns(1), UUID.randomUUID());
        devices.register(first, PushPlatform.APNS, apns(2), UUID.randomUUID());
        devices.register(second, PushPlatform.APNS, apns(3), UUID.randomUUID());

        devices.forgetAll(first);

        assertThat(devices.devicesOf(first)).isEmpty();
        assertThat(devices.switchedOn(first)).as("l'interruttore resta acceso").isTrue();
        assertThat(devices.devicesOf(second)).hasSize(1);
    }

    @Test
    @DisplayName("il giro dei messaggi con l'app chiusa: ogni atleta con un telefono una volta, mai spento o sospeso, solo le piattaforme accese")
    void theRoundFindsWhoCanBeNotified() {
        UUID third = app.myono.ItUsers.insert(jdbc, "push-tre");
        devices.register(first, PushPlatform.APNS, apns(1), UUID.randomUUID());
        devices.register(first, PushPlatform.APNS, apns(2), UUID.randomUUID());
        devices.register(second, PushPlatform.FCM, "f".repeat(150), UUID.randomUUID());
        devices.register(third, PushPlatform.APNS, apns(3), UUID.randomUUID());
        devices.switchTo(third, false);
        UUID suspended = app.myono.ItUsers.insert(jdbc, "push-sospeso");
        devices.register(suspended, PushPlatform.APNS, apns(4), UUID.randomUUID());
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", suspended);
        java.util.Set<PushPlatform> both = java.util.EnumSet.allOf(PushPlatform.class);

        assertThat(devices.athletesWithPush(both, 100)).as("due telefoni, un atleta; spento o sospeso, nessuno")
                .containsExactlyInAnyOrder(first, second);
        assertThat(devices.athletesWithPush(java.util.EnumSet.of(PushPlatform.APNS), 100))
                .as("Android senza chiavi: solo chi ha un iPhone").containsExactly(first);
        assertThat(devices.athletesWithPush(both, 1)).hasSize(1);
        assertThat(devices.athletesWithPush(java.util.EnumSet.noneOf(PushPlatform.class), 100)).isEmpty();
    }

    @Test
    @DisplayName("al più cinque telefoni: il sesto toglie quello visto meno di recente")
    void atMostFive() {
        for (int n = 1; n <= 6; n++) {
            devices.register(first, PushPlatform.APNS, apns(n), UUID.randomUUID());
            jdbc.update("UPDATE push_devices SET last_seen_at = now() - make_interval(mins => ?) WHERE token = ?", 10 - n,
                    apns(n));
        }
        devices.register(first, PushPlatform.APNS, apns(7), UUID.randomUUID());
        assertThat(devices.devicesOf(first)).hasSize(PushDeviceRepository.MOST_DEVICES)
                .extracting(PushDeviceRepository.Device::token).doesNotContain(apns(1), apns(2));
    }

    @Test
    @DisplayName("la pulizia della notte toglie i telefoni fermi da prima del limite, a fette; un codice non più valido se ne va")
    void theNightAndGoneTokens() {
        devices.register(first, PushPlatform.APNS, apns(1), UUID.randomUUID());
        devices.register(first, PushPlatform.APNS, apns(2), UUID.randomUUID());
        jdbc.update("UPDATE push_devices SET last_seen_at = now() - interval '61 days' WHERE token = ?", apns(1));

        assertThat(devices.forgetSilentSince(Instant.now().minusSeconds(60L * 86_400), 100)).isEqualTo(1);
        devices.forgetToken(apns(2));
        assertThat(devices.devicesOf(first)).isEmpty();
    }
}
