package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HeartPreview;
import app.myono.dto.ActivitySummary;
import app.myono.dto.Person;

/**
 * The reads behind another athlete's profile (13/12), on a real PostgreSQL: «Tutti» with every visible athlete and their
 * active followers, a page of the newest workouts, and the heart-rate line of each, only from that athlete's samples.
 */
@SpringBootTest
@RequiresDocker
class ProfileRecapReadsIT extends DatabaseIntegrationTestBase {

    private static final Instant START = Instant.parse("2026-12-10T07:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowRepository follows;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private TelemetryQueryRepository telemetry;

    private UUID activity(UUID athlete, Instant at) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, 'RUNNING', 600)
                """, activity, athlete, activity.toString(), Timestamp.from(at));
        return activity;
    }

    private void heart(UUID activity, UUID athlete, int secondsIn, int hr) {
        jdbc.update("INSERT INTO telemetry_samples (time, activity_id, user_id, hr) VALUES (?, ?, ?, ?)",
                Timestamp.from(START.plusSeconds(secondsIn)), activity, athlete, hr);
    }

    @Test
    @DisplayName("«Tutti» elenca ogni atleta visibile dal più recente, con i suoi follower attivi, senza sé stessi, i bloccati e i sospesi")
    void everyoneWithTheirFollowers() {
        UUID me = ItUsers.insert(jdbc, "all-me");
        UUID anna = ItUsers.insert(jdbc, "all-anna");
        UUID blocker = ItUsers.insert(jdbc, "all-blocker");
        UUID suspended = ItUsers.insert(jdbc, "all-suspended");
        UUID fan = ItUsers.insert(jdbc, "all-fan");
        UUID gone = ItUsers.insert(jdbc, "all-gone");
        follows.follow(fan, anna);
        follows.follow(gone, anna);
        follows.follow(me, anna);
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id IN (?, ?)", suspended, gone);
        follows.block(blocker, me);

        List<Person> everyone = follows.everyone(me, 0, 100_000);

        assertThat(everyone).extracting(Person::id).contains(anna, fan).doesNotContain(me, blocker, suspended, gone);
        assertThat(everyone).filteredOn(p -> p.id().equals(anna)).singleElement().satisfies(p -> {
            assertThat(p.followers()).as("il follower sospeso non si conta").isEqualTo(2);
            assertThat(p.iFollow()).isTrue();
        });
        assertThat(follows.everyone(me, 0, 1)).hasSize(1);

        jdbc.update("UPDATE users SET created_at = ?, display_name = ? WHERE id = ?", java.sql.Timestamp.valueOf("2099-01-01 10:00:00"), "Anna", anna);
        jdbc.update("UPDATE users SET created_at = ?, display_name = ? WHERE id = ?", java.sql.Timestamp.valueOf("2099-01-02 10:00:00"), "Zeno", fan);
        List<UUID> order = follows.everyone(me, 0, 100_000).stream().map(Person::id).toList();
        assertThat(order.indexOf(fan)).as("dall'iscritto più recente (16/12)").isLessThan(order.indexOf(anna));
    }

    @Test
    @DisplayName("una pagina di allenamenti va dal più nuovo, e la linea del battito è solo dei campioni dell'atleta")
    void newestWorkoutsAndTheirHeart() {
        UUID marco = ItUsers.insert(jdbc, "recap-marco");
        UUID other = ItUsers.insert(jdbc, "recap-other");
        UUID old = activity(marco, START.minusSeconds(86_400));
        UUID newer = activity(marco, START);
        UUID silent = activity(marco, START.minusSeconds(3_600));
        for (int s = 0; s < 600; s += 10) {
            heart(newer, marco, s, 120 + s / 10);
            heart(newer, other, s, 200);
        }

        assertThat(activities.findNewestPage(marco, 0, 2)).extracting(ActivitySummary::id).containsExactly(newer, silent);
        assertThat(activities.findNewestPage(marco, 2, 2)).extracting(ActivitySummary::id).containsExactly(old);

        Map<UUID, List<HeartPreview.Slice>> beats = telemetry.heartSlicesOf(marco, List.of(newer, silent, old));

        assertThat(beats).containsOnlyKeys(newer);
        assertThat(beats.get(newer)).hasSize(HeartPreview.POINTS).allSatisfy(s -> assertThat(s.bpm()).isBetween(120.0, 180.0));
        assertThat(telemetry.heartSlicesOf(other, List.of(newer)).get(newer)).as("ognuno legge solo i suoi campioni")
                .allSatisfy(s -> assertThat(s.bpm()).isEqualTo(200.0));
    }
}
