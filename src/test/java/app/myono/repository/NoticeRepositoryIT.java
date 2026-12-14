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
import app.myono.dto.Notice;
import app.myono.dto.NoticeCounts;

/**
 * «Notifiche» (14/12) on a real PostgreSQL: the flames on the athlete's workouts and the new followers in one page, newest
 * first and only for {@link NoticeRepository#DAYS} days; whoever is not active or blocked either way is left out; the
 * counts start again from the last opening; and a push's words exist only while the flame or the follow does.
 */
@SpringBootTest
@RequiresDocker
class NoticeRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FollowRepository follows;
    @Autowired private WorkoutFireRepository fires;
    @Autowired private NoticeRepository notices;

    private UUID named(String key, String name) {
        UUID athlete = ItUsers.insert(jdbc, key);
        jdbc.update("UPDATE users SET display_name = ? WHERE id = ?", name, athlete);
        return athlete;
    }

    private UUID workoutOf(UUID athlete, String sport) {
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, ?, 600)
                """, activity, athlete, activity.toString(), Timestamp.from(Instant.parse("2026-12-13T07:00:00Z")), sport);
        return activity;
    }

    private void followAgo(UUID follower, UUID followed, Duration ago) {
        follows.follow(follower, followed);
        jdbc.update("UPDATE follows SET created_at = ? WHERE user_id = ? AND followed_id = ?",
                Timestamp.from(Instant.now().minus(ago)), follower, followed);
    }

    private void flameAgo(UUID giver, UUID owner, UUID activity, Duration ago) {
        fires.give(giver, owner, activity);
        jdbc.update("UPDATE workout_fires SET created_at = ? WHERE user_id = ? AND activity_id = ?",
                Timestamp.from(Instant.now().minus(ago)), giver, activity);
    }

    @Test
    @DisplayName("flame e follow in una pagina, i più recenti prima, con la disciplina; né vecchi, né sospesi, né bloccati")
    void thePage() {
        UUID me = named("notice-me", "Luca");
        UUID anna = named("notice-anna", "Anna");
        UUID marco = named("notice-marco", "Marco");
        UUID old = named("notice-old", "Vecchio");
        UUID gone = named("notice-gone", "Andato");
        UUID blocked = named("notice-blocked", "Bloccato");
        UUID run = workoutOf(me, "RUNNING");

        followAgo(anna, me, Duration.ofHours(5));
        flameAgo(anna, me, run, Duration.ofHours(1));
        followAgo(marco, me, Duration.ofHours(3));
        followAgo(old, me, Duration.ofDays(NoticeRepository.DAYS + 1));
        followAgo(gone, me, Duration.ofHours(2));
        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", gone);
        followAgo(blocked, me, Duration.ofHours(2));
        jdbc.update("INSERT INTO follow_blocks (user_id, blocked_id) VALUES (?, ?)", me, blocked);
        follows.follow(me, anna);

        List<Notice> page = notices.page(me, 0, 10);

        assertThat(page).extracting(notice -> notice.kind() + " " + notice.who().name())
                .containsExactly("FLAME Anna", "FOLLOW Marco", "FOLLOW Anna");
        assertThat(page.get(0).activityId()).isEqualTo(run);
        assertThat(page.get(0).sport()).isEqualTo("RUNNING");
        assertThat(page.get(0).who().iFollow()).as("ricambiata").isTrue();
        assertThat(page.get(1).who().iFollow()).as("non ancora").isFalse();
        assertThat(notices.page(me, 2, 10)).extracting(notice -> notice.who().name()).containsExactly("Anna");
    }

    @Test
    @DisplayName("i numeri della fiammella in alto ripartono da quando la pagina è stata aperta")
    void theCountsStartFromTheLastOpening() {
        UUID me = named("count-me", "Luca");
        UUID anna = named("count-anna", "Anna");
        UUID marco = named("count-marco", "Marco");
        UUID run = workoutOf(me, "STRENGTH");
        followAgo(anna, me, Duration.ofHours(4));
        flameAgo(anna, me, run, Duration.ofHours(3));

        assertThat(notices.counts(me)).isEqualTo(new NoticeCounts(1, 1));
        assertThat(notices.see(me)).as("mai aperta prima").isEmpty();
        assertThat(notices.counts(me)).isEqualTo(NoticeCounts.NONE);

        follows.follow(marco, me);
        assertThat(notices.counts(me)).isEqualTo(new NoticeCounts(0, 1));
        assertThat(notices.see(me)).as("quando era stata aperta").isPresent();
    }

    @Test
    @DisplayName("le parole della notifica ci sono solo finché c'è il flame o il follow, nella lingua di chi la riceve")
    void theWordsOfAPush() {
        UUID me = named("push-me", "Luca");
        UUID anna = named("push-anna", "Anna");
        UUID run = workoutOf(me, "SWIMMING");
        jdbc.update("UPDATE users SET preferred_language = 'en' WHERE id = ?", me);
        follows.follow(anna, me);
        fires.give(anna, me, run);

        assertThat(notices.flameLine(me, anna, run)).contains(new NoticeRepository.PushLine("Anna", "SWIMMING", "en"));
        assertThat(notices.followLine(me, anna)).contains(new NoticeRepository.PushLine("Anna", null, "en"));

        fires.take(anna, me, run);
        follows.unfollow(anna, me);

        assertThat(notices.flameLine(me, anna, run)).isEmpty();
        assertThat(notices.followLine(me, anna)).isEmpty();
    }
}
