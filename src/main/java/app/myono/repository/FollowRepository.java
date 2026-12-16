package app.myono.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;

/**
 * Who follows whom, who blocked whom, the name and link code people are found by, and who is new (V286, V287, 13/12).
 *
 * <p>Every query starts from the athlete asking ({@code viewer}): a person is only ever read when their account is
 * active and neither of the two blocked the other, so a blocked athlete cannot find, open or follow the one who blocked
 * them. Nothing here reads a workout: what a follower sees is step 2.
 */
@Repository
public class FollowRepository {

    /** The most people one athlete follows (Luca, 13/12: 500). */
    public static final int MOST_FOLLOWED = 500;


    /** What following came to. */
    public enum Followed {
        FOLLOWED, ALREADY, FULL, NOT_THERE
    }

    private static final String VISIBLE = """
            u.account_status = 'ACTIVE'
            AND NOT EXISTS (SELECT 1 FROM follow_blocks b
                             WHERE (b.user_id = ? AND b.blocked_id = u.id) OR (b.user_id = u.id AND b.blocked_id = ?))""";

    private static final String PERSON = """
            SELECT u.id, u.profile_code, u.display_name,
                   EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.followed_id = u.id) AS i_follow,
                   EXISTS (SELECT 1 FROM follows f WHERE f.user_id = u.id AND f.followed_id = ?) AS follows_me,
                   EXISTS (SELECT 1 FROM follow_blocks b WHERE b.user_id = ? AND b.blocked_id = u.id) AS i_blocked,
                   (SELECT extract(epoch FROM ph.updated_at)::bigint FROM user_photos ph WHERE ph.user_id = u.id) AS photo_at,
                   u.workouts_hidden,
                   (SELECT count(*) FROM follows c WHERE c.followed_id = u.id AND EXISTS
                     (SELECT 1 FROM users o WHERE o.id = c.user_id AND o.account_status = 'ACTIVE')) AS followers,
            """;

    private final JdbcTemplate jdbc;

    public FollowRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The athlete's own line: the name, the link code and the three counts, in one query. */
    public PeopleMe me(UUID viewer) {
        return jdbc.queryForObject("""
                SELECT u.display_name, u.profile_code,
                       (SELECT count(*) FROM follows f WHERE f.followed_id = u.id AND EXISTS
                         (SELECT 1 FROM users o WHERE o.id = f.user_id AND o.account_status = 'ACTIVE')) AS followers,
                       (SELECT count(*) FROM follows f WHERE f.user_id = u.id AND EXISTS
                         (SELECT 1 FROM users o WHERE o.id = f.followed_id AND o.account_status = 'ACTIVE')) AS following,
                       (SELECT count(*) FROM follow_blocks b WHERE b.user_id = u.id) AS blocked
                  FROM users u WHERE u.id = ?""",
                (rs, row) -> new PeopleMe(rs.getString("display_name"), rs.getString("profile_code"), rs.getInt("followers"),
                        rs.getInt("following"), rs.getInt("blocked")), viewer);
    }

    /**
     * Marks the followers as seen now, and says when they had been seen before: whoever followed after that is new on
     * the page being drawn. Empty when the athlete had never opened «Follower».
     */
    public Optional<Instant> seeTheFollowers(UUID viewer) {
        List<Timestamp> before = jdbc.query("""
                UPDATE users u SET followers_seen_at = now()
                  FROM (SELECT followers_seen_at FROM users WHERE id = ?) b
                 WHERE u.id = ?
                RETURNING b.followers_seen_at""", (rs, row) -> rs.getTimestamp(1), viewer, viewer);
        return before.isEmpty() || before.get(0) == null ? Optional.empty() : Optional.of(before.get(0).toInstant());
    }

    /**
     * The person behind a shared link, as the viewer may see them: empty when the code is nobody's, the account is not
     * active, or the person blocked the viewer. A person the viewer blocked is found, so the viewer can unblock them.
     */
    public Optional<Person> byCode(UUID viewer, String code) {
        return jdbc.query(PERSON + """
                   NULL::timestamptz AS since
                  FROM users u
                 WHERE u.profile_code = ? AND u.account_status = 'ACTIVE'
                   AND NOT EXISTS (SELECT 1 FROM follow_blocks b WHERE b.user_id = u.id AND b.blocked_id = ?)""",
                FollowRepository::person, viewer, viewer, viewer, code, viewer).stream().findFirst();
    }

    /**
     * The people whose name, the one they signed up with, holds what was typed, the viewer and the blocked left out.
     * {@code typed} is already folded ({@link #folded}): the name is folded the same way here, case and accents aside.
     * No index: a substring needs a scan, and a thousand names under a limit is nothing.
     */
    public List<Person> search(UUID viewer, String typed, int most) {
        String inside = "%" + typed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return jdbc.query(PERSON + " NULL::timestamptz AS since FROM users u WHERE translate(lower(u.display_name), '"
                + ACCENTED + "', '" + PLAIN + "') LIKE ? AND u.id <> ? AND " + VISIBLE + " ORDER BY u.display_name, u.id LIMIT ?",
                FollowRepository::person, viewer, viewer, viewer, inside, viewer, viewer, viewer, most);
    }

    /**
     * Every athlete the viewer may see, one page from the newest sign-up (Luca, 13/12: «la ricerca deve far vedere tutti
     * gli utenti, bottone "tutti"»; 16/12: «in ordine cronologico da più recente»), the viewer and the blocked left out.
     */
    public List<Person> everyone(UUID viewer, int offset, int most) {
        return jdbc.query(PERSON + " NULL::timestamptz AS since FROM users u WHERE u.id <> ? AND " + VISIBLE
                + " ORDER BY u.created_at DESC, u.id OFFSET ? LIMIT ?",
                FollowRepository::person, viewer, viewer, viewer, viewer, viewer, viewer, offset, most);
    }

    /** The accented letters a name folds, one to one with {@link #PLAIN}, the same in SQL and in {@link #folded}. */
    static final String ACCENTED = "àáâäãåèéêëìíîïòóôöõùúûüýÿñç";

    /** What each letter of {@link #ACCENTED} becomes. */
    static final String PLAIN = "aaaaaaeeeeiiiiooooouuuuyync";

    /** A name as the search compares it: lowercase, the accents of {@link #ACCENTED} taken off, spaces made one. */
    public static String folded(String text) {
        String lower = text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (char c : lower.toCharArray()) {
            int at = ACCENTED.indexOf(c);
            out.append(at < 0 ? c : PLAIN.charAt(at));
        }
        return out.toString();
    }

    /** Who follows the viewer, newest first, one page. */
    public List<Person> followers(UUID viewer, int offset, int most) {
        return jdbc.query(PERSON + """
                   x.created_at AS since
                  FROM users u
                  JOIN follows x ON x.user_id = u.id AND x.followed_id = ?
                 WHERE""" + " " + VISIBLE + " ORDER BY x.created_at DESC, u.id OFFSET ? LIMIT ?",
                FollowRepository::person, viewer, viewer, viewer, viewer, viewer, viewer, offset, most);
    }

    /** Who the viewer follows, newest first, one page. */
    public List<Person> following(UUID viewer, int offset, int most) {
        return jdbc.query(PERSON + """
                   x.created_at AS since
                  FROM users u
                  JOIN follows x ON x.followed_id = u.id AND x.user_id = ?
                 WHERE""" + " " + VISIBLE + " ORDER BY x.created_at DESC, u.id OFFSET ? LIMIT ?",
                FollowRepository::person, viewer, viewer, viewer, viewer, viewer, viewer, offset, most);
    }

    /** The people the viewer blocked, newest first. */
    public List<Person> blocked(UUID viewer, int most) {
        return jdbc.query(PERSON + """
                   x.created_at AS since
                  FROM users u
                  JOIN follow_blocks x ON x.blocked_id = u.id AND x.user_id = ?
                 ORDER BY x.created_at DESC, u.id LIMIT ?""",
                FollowRepository::person, viewer, viewer, viewer, viewer, most);
    }

    /**
     * The viewer follows the person, without asking, in one statement: not past {@link #MOST_FOLLOWED}, not a person
     * either of the two blocked, not an account that is not active.
     */
    public Followed follow(UUID viewer, UUID person) {
        int written = jdbc.update("""
                INSERT INTO follows (user_id, followed_id)
                SELECT ?, u.id FROM users u
                 WHERE u.id = ? AND u.id <> ? AND""" + " " + VISIBLE + """

                   AND (SELECT count(*) FROM follows WHERE user_id = ?) < ?
                ON CONFLICT DO NOTHING""", viewer, person, viewer, viewer, viewer, viewer, MOST_FOLLOWED);
        if (written == 1) {
            return Followed.FOLLOWED;
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM follows WHERE user_id = ? AND followed_id = ?)", Boolean.class,
                viewer, person))) {
            return Followed.ALREADY;
        }
        Integer count = jdbc.queryForObject("SELECT count(*) FROM follows WHERE user_id = ?", Integer.class, viewer);
        return count != null && count >= MOST_FOLLOWED ? Followed.FULL : Followed.NOT_THERE;
    }

    /**
     * The people of a page of the feed (14/12), as the viewer may see them: the same rule as every other read here, so an
     * id of somebody blocked or no longer active simply does not come back. One query for the page.
     */
    public List<Person> people(UUID viewer, java.util.Collection<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return jdbc.query(PERSON + " NULL::timestamptz AS since FROM users u WHERE u.id = ANY(CAST(? AS uuid[])) AND "
                + VISIBLE, FollowRepository::person, viewer, viewer, viewer, SqlArrays.uuids(ids), viewer, viewer);
    }

    /** Whether the athlete keeps their workouts from whoever does not follow them (V290, 14/12). */
    public boolean hidesWorkouts(UUID viewer) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT workouts_hidden FROM users WHERE id = ?", Boolean.class,
                viewer));
    }

    /** «Nascondi i miei allenamenti a chi non mi segue», switched on or off. */
    public void hideWorkouts(UUID viewer, boolean hidden) {
        jdbc.update("UPDATE users SET workouts_hidden = ? WHERE id = ?", hidden, viewer);
    }

    /** The viewer stops following the person. */
    public void unfollow(UUID viewer, UUID person) {
        jdbc.update("DELETE FROM follows WHERE user_id = ? AND followed_id = ?", viewer, person);
    }

    /** The person stops following the viewer: the viewer removed them. */
    public void removeFollower(UUID viewer, UUID person) {
        jdbc.update("DELETE FROM follows WHERE user_id = ? AND followed_id = ?", person, viewer);
    }

    /** The viewer blocks the person: the follows go in both directions, and the block stays until undone. */
    public void block(UUID viewer, UUID person) {
        if (viewer.equals(person)) {
            return;
        }
        jdbc.update("DELETE FROM follows WHERE (user_id = ? AND followed_id = ?) OR (user_id = ? AND followed_id = ?)",
                viewer, person, person, viewer);
        jdbc.update("""
                INSERT INTO follow_blocks (user_id, blocked_id) SELECT ?, id FROM users WHERE id = ?
                ON CONFLICT DO NOTHING""", viewer, person);
    }

    /** The viewer unblocks the person. Nothing comes back: they follow each other again only if they choose to. */
    public void unblock(UUID viewer, UUID person) {
        jdbc.update("DELETE FROM follow_blocks WHERE user_id = ? AND blocked_id = ?", viewer, person);
    }

    private static Person person(ResultSet rs, int row) throws SQLException {
        Timestamp since = rs.getTimestamp("since");
        return new Person(rs.getObject("id", UUID.class), rs.getString("profile_code"), rs.getString("display_name"),
                rs.getBoolean("i_follow"), rs.getBoolean("follows_me"),
                rs.getBoolean("i_blocked"), since == null ? null : since.toInstant(),
                rs.getObject("photo_at") == null ? null : rs.getLong("photo_at"), rs.getInt("followers"),
                rs.getBoolean("workouts_hidden"));
    }
}
