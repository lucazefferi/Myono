package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HealthSleepUpload;
import app.myono.dto.HealthSleepView;
import app.myono.service.HealthSleepService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A night written by hand (V314, 02/01, Davide: «Ho dormito almeno 4 ore, ma [...] ne ha rilevati solo 10 minuti. E mi inquina
 * tutta la condizione»): it wins over the phone's on every read, a later sync does not take it back, and nine minutes read by a
 * phone weigh on nothing.
 */
@SpringBootTest
@RequiresDocker
class ANightWrittenByHandWinsIT extends DatabaseIntegrationTestBase {

    private static final LocalDate TODAY = LocalDate.parse("2027-01-02");
    private static final Instant MORNING = Instant.parse("2027-01-02T07:00:00Z");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private HealthSleepRepository sleep;
    @Autowired
    private HealthConsentRepository consents;
    @Autowired
    private PhoneHistoryRepository history;

    private UUID athlete(String name, boolean consenting) {
        UUID athlete = ItUsers.insert(jdbc, name);
        if (consenting) {
            jdbc.update("INSERT INTO health_consents (user_id, scope, granted_at, text_version) VALUES (?, 'sleep', now(), ?)",
                    athlete, HealthConsentRepository.STILL_VALID_FROM);
        }
        return athlete;
    }

    private void phone(UUID athlete, int minutes, Instant at) {
        sleep.save(athlete, "HEALTH_CONNECT", "Europe/Rome", at, List.of(new HealthSleepUpload.Night(TODAY, minutes,
                List.of(new HealthSleepUpload.Stage("CORE", 315, 324)))));
    }

    @Test
    @DisplayName("nine minutes weigh on nothing; four hours by hand win everywhere, also after a later sync; and back")
    void theHandWins() {
        HealthSleepService service = new HealthSleepService(sleep, consents, true);
        UUID athlete = athlete("sonno-a-mano", true);
        UUID other = athlete("sonno-altro", true);
        phone(athlete, 9, MORNING);
        phone(other, 9, MORNING);
        assertThat(service.nightForTheCondition(athlete, TODAY)).isEmpty();
        assertThat(service.forThePrompt(athlete)).isEmpty();

        assertThat(service.writeByHand(athlete, TODAY, 255, "Europe/Rome", MORNING.plusSeconds(60))).isTrue();
        phone(athlete, 11, MORNING.plusSeconds(7200));

        assertThat(service.nightForTheCondition(athlete, TODAY)).contains(255);
        assertThat(sleep.latest(athlete)).map(HealthSleepView::minutes).contains(255);
        assertThat(sleep.nightsBetween(athlete, TODAY, TODAY)).extracting(HealthSleepView::minutes).containsExactly(255);
        assertThat(sleep.averageSince(athlete, TODAY.minusDays(7)).orElseThrow().minutes()).isEqualTo(255);
        assertThat(service.forThePrompt(athlete)).extracting(HealthSleepView::minutes).containsExactly(255);
        assertThat(sleep.latestStages(athlete)).as("the steps of nine minutes").isEmpty();
        assertThat(sleep.latest(other)).map(HealthSleepView::minutes).as("another athlete's night").contains(9);

        service.writeByHand(athlete, TODAY, 90, "Europe/Rome", MORNING.plusSeconds(8000));
        assertThat(service.nightForTheCondition(athlete, TODAY)).as("written by hand counts whatever it is").contains(90);

        service.forgetByHand(athlete, TODAY);
        assertThat(sleep.latest(athlete)).map(HealthSleepView::minutes).contains(11);
        assertThat(sleep.latestStages(athlete)).isPresent();
    }

    @Test
    @DisplayName("without the consent for the sleep nothing is written")
    void notWithoutTheConsent() {
        UUID athlete = athlete("sonno-senza-consenso", false);

        assertThat(new HealthSleepService(sleep, consents, true).writeByHand(athlete, TODAY, 255, "Europe/Rome", MORNING)).isFalse();
        assertThat(sleep.latest(athlete)).isEmpty();
    }
}
