package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.ActivityQueryRepository.Owned;

/**
 * The feed of the home (14/12), on a real PostgreSQL: «Tutti» has every active athlete who does not hide their workouts
 * and whoever the viewer follows; «Seguiti» only the followed; never the viewer, a block either way, a suspended
 * account or a workout older than the window.
 */
@SpringBootTest
@RequiresDocker
class TheFeedShowsWhoMayBeSeenIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.now();
    private static final Instant SINCE = NOW.minus(Duration.ofDays(14));

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowRepository follows;
    @Autowired private ActivityQueryRepository activities;

    private UUID activity(UUID athlete, Instant at) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, 'RUNNING', 600)
                """, activity, athlete, activity.toString(), Timestamp.from(at));
        return activity;
    }

    private static List<UUID> ids(List<Owned> rows) {
        return rows.stream().map(row -> row.activity().id()).toList();
    }

    @Test
    @DisplayName("«Tutti» e «Seguiti»: chi nasconde resta a chi lo segue, mai sé stessi, i blocchi, i sospesi e i vecchi")
    void whoMayBeSeen() {
        UUID me = ItUsers.insert(jdbc, "feed-me");
        UUID open = ItUsers.insert(jdbc, "feed-open");
        UUID hiddenFollowed = ItUsers.insert(jdbc, "feed-hidden-followed");
        UUID hiddenStranger = ItUsers.insert(jdbc, "feed-hidden-stranger");
        UUID blocker = ItUsers.insert(jdbc, "feed-blocker");
        UUID blocked = ItUsers.insert(jdbc, "feed-blocked");
        UUID suspended = ItUsers.insert(jdbc, "feed-suspended");
        jdbc.update("UPDATE users SET workouts_hidden = true WHERE id IN (?, ?)", hiddenFollowed, hiddenStranger);
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", suspended);
        follows.follow(me, hiddenFollowed);
        follows.follow(me, blocker);
        follows.follow(me, suspended);
        follows.block(blocker, me);
        follows.block(me, blocked);

        UUID mine = activity(me, NOW.minusSeconds(60));
        UUID openRun = activity(open, NOW.minusSeconds(120));
        UUID oldRun = activity(open, SINCE.minusSeconds(3_600));
        UUID followedRun = activity(hiddenFollowed, NOW.minusSeconds(180));
        UUID strangerRun = activity(hiddenStranger, NOW.minusSeconds(240));
        UUID blockerRun = activity(blocker, NOW.minusSeconds(300));
        UUID blockedRun = activity(blocked, NOW.minusSeconds(360));
        UUID suspendedRun = activity(suspended, NOW.minusSeconds(420));

        List<UUID> all = ids(activities.feedPage(me, true, SINCE, 0, 1_000));
        List<UUID> followed = ids(activities.feedPage(me, false, SINCE, 0, 1_000));

        assertThat(all).contains(openRun, followedRun)
                .doesNotContain(mine, oldRun, strangerRun, blockerRun, blockedRun, suspendedRun);
        assertThat(all.indexOf(openRun)).as("il più nuovo prima").isLessThan(all.indexOf(followedRun));
        assertThat(followed).contains(followedRun).doesNotContain(openRun, mine, blockerRun, suspendedRun);
        assertThat(activities.feedPage(me, false, SINCE, 0, 1_000)).filteredOn(row -> row.activity().id().equals(followedRun))
                .singleElement().extracting(Owned::owner).isEqualTo(hiddenFollowed);
    }

    @Test
    @DisplayName("le facce di «Seguiti»: chi segui e si è allenato, l'ultimo ad allenarsi per primo")
    void theStories() {
        UUID me = ItUsers.insert(jdbc, "story-me");
        UUID anna = ItUsers.insert(jdbc, "story-anna");
        UUID luca = ItUsers.insert(jdbc, "story-luca");
        UUID idle = ItUsers.insert(jdbc, "story-idle");
        UUID stranger = ItUsers.insert(jdbc, "story-stranger");
        follows.follow(me, anna);
        follows.follow(me, luca);
        follows.follow(me, idle);
        activity(anna, NOW.minusSeconds(7_200));
        activity(luca, NOW.minusSeconds(60));
        activity(idle, SINCE.minusSeconds(60));
        activity(stranger, NOW.minusSeconds(30));

        assertThat(activities.followedWhoTrained(me, SINCE, 20).keySet()).containsExactly(luca, anna);
        assertThat(activities.followedWhoTrained(me, SINCE, 1).keySet()).containsExactly(luca);
    }
}
