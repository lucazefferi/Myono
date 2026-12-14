package app.myono.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.Notice;
import app.myono.dto.NoticeCounts;
import app.myono.dto.Person;

/**
 * «Notifiche» (14/12): the flames given to the athlete's workouts and the new followers, read from their indexes
 * ({@code idx_workout_fires_owner}, {@code idx_follows_followed}) in one query, over the last {@link #DAYS} days. Whoever is
 * not active, or blocked either way, is left out. Names are read from users with the follows' {@code FROM users u JOIN}
 * shape, never the other way round.
 */
@Repository
public class NoticeRepository {

    /** How far back «Notifiche» goes (Luca, 14/12: «2 ok»). */
    public static final int DAYS = 30;

    private static final String SHOWN = """
            u.account_status = 'ACTIVE'
            AND NOT EXISTS (SELECT 1 FROM follow_blocks b
                             WHERE (b.user_id = ? AND b.blocked_id = u.id) OR (b.user_id = u.id AND b.blocked_id = ?))""";

    private static final String PAGE = """
            WITH n AS (
                SELECT 'FLAME' AS kind, w.user_id AS who, w.activity_id AS activity,
                       (SELECT a.sport_type FROM activities a WHERE a.id = w.activity_id) AS sport, w.created_at AS at
                  FROM workout_fires w
                 WHERE w.owner_id = ? AND w.user_id <> ? AND w.created_at > now() - make_interval(days => ?)
                UNION ALL
                SELECT 'FOLLOW', f.user_id, NULL::uuid, NULL::varchar, f.created_at
                  FROM follows f
                 WHERE f.followed_id = ? AND f.created_at > now() - make_interval(days => ?))
            SELECT n.kind, n.activity, n.sport, n.at, u.id, u.profile_code, u.display_name,
                   EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.followed_id = u.id) AS i_follow,
                   (SELECT extract(epoch FROM ph.updated_at)::bigint FROM user_photos ph WHERE ph.user_id = u.id) AS photo_at
              FROM users u
              JOIN n ON n.who = u.id
             WHERE""" + " " + SHOWN + " ORDER BY n.at DESC, n.kind, u.id OFFSET ? LIMIT ?";

    private static final String COUNTS = """
            WITH s AS (
                SELECT GREATEST(COALESCE(notices_seen_at, '-infinity'), now() - make_interval(days => ?)) AS since
                  FROM users WHERE id = ?)
            SELECT (SELECT count(*) FROM workout_fires w, s
                     WHERE w.owner_id = ? AND w.user_id <> ? AND w.created_at > s.since
                       AND EXISTS (SELECT 1 FROM users u WHERE u.id = w.user_id AND""" + " " + SHOWN + """
            )) AS flames,
                   (SELECT count(*) FROM follows f, s
                     WHERE f.followed_id = ? AND f.created_at > s.since
                       AND EXISTS (SELECT 1 FROM users u WHERE u.id = f.user_id AND""" + " " + SHOWN + """
            )) AS followers""";

    private static final String SEE = """
            UPDATE users u SET notices_seen_at = now()
              FROM (SELECT notices_seen_at FROM users WHERE id = ?) b
             WHERE u.id = ?
            RETURNING b.notices_seen_at""";

    /* What a push says: the giver's name and the discipline of the workout, only while the flame is there. */
    private static final String FLAME_LINE = """
            SELECT (SELECT u.display_name FROM users u WHERE u.id = w.user_id) AS name,
                   (SELECT a.sport_type FROM activities a WHERE a.id = w.activity_id) AS sport,
                   (SELECT o.preferred_language FROM users o WHERE o.id = w.owner_id) AS language
              FROM workout_fires w
             WHERE w.owner_id = ? AND w.user_id = ? AND w.activity_id = ?""";

    private static final String FOLLOW_LINE = """
            SELECT (SELECT u.display_name FROM users u WHERE u.id = f.user_id) AS name, NULL AS sport,
                   (SELECT o.preferred_language FROM users o WHERE o.id = f.followed_id) AS language
              FROM follows f
             WHERE f.followed_id = ? AND f.user_id = ?""";

    /** The words of a push: who, the discipline (null for a follow) and the language of whoever receives it. */
    public record PushLine(String name, String sport, String language) {
    }

    private final JdbcTemplate jdbc;

    public NoticeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** One page of the notices, newest first. */
    public List<Notice> page(UUID viewer, int offset, int most) {
        return jdbc.query(PAGE, NoticeRepository::notice, viewer, viewer, DAYS, viewer, DAYS, viewer, viewer, viewer,
                offset, most);
    }

    /** The new flames and followers since the page was last opened, within the {@link #DAYS} days it shows. */
    public NoticeCounts counts(UUID viewer) {
        List<NoticeCounts> counts = jdbc.query(COUNTS,
                (rs, row) -> new NoticeCounts(rs.getInt("flames"), rs.getInt("followers")),
                DAYS, viewer, viewer, viewer, viewer, viewer, viewer, viewer, viewer);
        return counts.isEmpty() ? NoticeCounts.NONE : counts.get(0);
    }

    /** Marks the notices as seen now, and says when they had been seen before; empty when the page was never opened. */
    public Optional<Instant> see(UUID viewer) {
        List<Timestamp> before = jdbc.query(SEE, (rs, row) -> rs.getTimestamp(1), viewer, viewer);
        return before.isEmpty() || before.get(0) == null ? Optional.empty() : Optional.of(before.get(0).toInstant());
    }

    /** The words of the push for a flame, if it is still there. */
    public Optional<PushLine> flameLine(UUID owner, UUID giver, UUID activityId) {
        return jdbc.query(FLAME_LINE, NoticeRepository::line, owner, giver, activityId).stream().findFirst();
    }

    /** The words of the push for a follow, if it is still there. */
    public Optional<PushLine> followLine(UUID followed, UUID follower) {
        return jdbc.query(FOLLOW_LINE, NoticeRepository::line, followed, follower).stream().findFirst();
    }

    private static PushLine line(ResultSet rs, int row) throws SQLException {
        return new PushLine(rs.getString("name"), rs.getString("sport"), rs.getString("language"));
    }

    private static Notice notice(ResultSet rs, int row) throws SQLException {
        Person who = new Person(rs.getObject("id", UUID.class), rs.getString("profile_code"), rs.getString("display_name"),
                rs.getBoolean("i_follow"), false, false, null,
                rs.getObject("photo_at") == null ? null : rs.getLong("photo_at"), 0);
        return new Notice(Notice.Kind.valueOf(rs.getString("kind")), who, rs.getObject("activity", UUID.class),
                rs.getString("sport"), rs.getTimestamp("at").toInstant(), false);
    }
}
