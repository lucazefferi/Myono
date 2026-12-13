package app.myono.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;

/**
 * Who follows whom, who blocked whom, and the user name and link code people are found by (V286, 13/12).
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
            SELECT u.id, u.profile_code, u.display_name, u.handle,
                   EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.followed_id = u.id) AS i_follow,
                   EXISTS (SELECT 1 FROM follows f WHERE f.user_id = u.id AND f.followed_id = ?) AS follows_me,
                   EXISTS (SELECT 1 FROM follow_blocks b WHERE b.user_id = ? AND b.blocked_id = u.id) AS i_blocked,
                   (SELECT extract(epoch FROM ph.updated_at)::bigint FROM user_photos ph WHERE ph.user_id = u.id) AS photo_at,
            """;

    private final JdbcTemplate jdbc;

    public FollowRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The athlete's own line: user name, link code and the three counts, in one query. */
    public PeopleMe me(UUID viewer) {
        return jdbc.queryForObject("""
                SELECT u.handle, u.profile_code,
                       (SELECT count(*) FROM follows f WHERE f.followed_id = u.id AND EXISTS
                         (SELECT 1 FROM users o WHERE o.id = f.user_id AND o.account_status = 'ACTIVE')) AS followers,
                       (SELECT count(*) FROM follows f WHERE f.user_id = u.id AND EXISTS
                         (SELECT 1 FROM users o WHERE o.id = f.followed_id AND o.account_status = 'ACTIVE')) AS following,
                       (SELECT count(*) FROM follow_blocks b WHERE b.user_id = u.id) AS blocked
                  FROM users u WHERE u.id = ?""",
                (rs, row) -> new PeopleMe(rs.getString("handle"), rs.getString("profile_code"), rs.getInt("followers"),
                        rs.getInt("following"), rs.getInt("blocked")), viewer);
    }

    /**
     * Chooses or changes the athlete's user name, or clears it with null.
     *
     * @return false when somebody else already has it
     */
    public boolean setHandle(UUID viewer, String handle) {
        try {
            jdbc.update("UPDATE users SET handle = ? WHERE id = ?", handle, viewer);
            return true;
        } catch (DuplicateKeyException taken) {
            return false;
        }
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

    /** The people whose user name starts with what was typed, the viewer and the blocked left out. */
    public List<Person> search(UUID viewer, String typed, int most) {
        String prefix = typed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return jdbc.query(PERSON + " NULL::timestamptz AS since FROM users u WHERE u.handle LIKE ? AND u.id <> ? AND "
                + VISIBLE + " ORDER BY u.handle LIMIT ?",
                FollowRepository::person, viewer, viewer, viewer, prefix, viewer, viewer, viewer, most);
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
                rs.getString("handle"), rs.getBoolean("i_follow"), rs.getBoolean("follows_me"),
                rs.getBoolean("i_blocked"), since == null ? null : since.toInstant(),
                rs.getObject("photo_at") == null ? null : rs.getLong("photo_at"));
    }
}
