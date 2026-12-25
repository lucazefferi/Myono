package app.myono.repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.myono.dto.WorkoutFires;

/**
 * The flames on athletes' workouts (V289, 14/12). A flame is given to a workout the owner did, by whoever may see it (16/12,
 * like Instagram: a follower, or anybody when the owner does not keep their workouts from strangers, and never across a
 * block), and the check is inside the INSERT; the flames of a page are read in one query.
 */
@Repository
public class WorkoutFireRepository {

    private static final String GIVE = """
            INSERT INTO workout_fires (activity_id, owner_id, user_id)
            SELECT a.id, a.user_id, ? FROM activities a
             WHERE a.id = ? AND a.user_id = ? AND a.user_id <> ?
               AND (EXISTS (SELECT 1 FROM follows f WHERE f.user_id = ? AND f.followed_id = a.user_id)
                    OR NOT (SELECT o.workouts_hidden FROM users o WHERE o.id = a.user_id))
               AND NOT EXISTS (SELECT 1 FROM follow_blocks b
                                WHERE (b.user_id = ? AND b.blocked_id = a.user_id)
                                   OR (b.user_id = a.user_id AND b.blocked_id = ?))
            ON CONFLICT DO NOTHING""";

    private static final String TAKE = """
            DELETE FROM workout_fires w USING activities a
             WHERE w.activity_id = ? AND w.user_id = ? AND a.id = w.activity_id AND a.user_id = ?""";

    /*
     * The givers whose account is not active are not counted. A giver blocked by the viewer, or who blocked them, is
     * counted but never named. Names are read one row at a time from users, as FollowRepository does: never a JOIN.
     */
    private static final String OF = """
            WITH given AS (
                SELECT w.activity_id, w.user_id, w.created_at,
                       (SELECT u.display_name FROM users u WHERE u.id = w.user_id) AS name,
                       EXISTS (SELECT 1 FROM follow_blocks b
                                WHERE (b.user_id = ? AND b.blocked_id = w.user_id)
                                   OR (b.user_id = w.user_id AND b.blocked_id = ?)) AS hidden
                  FROM workout_fires w
                 WHERE w.activity_id = ANY(CAST(? AS uuid[]))
                   AND EXISTS (SELECT 1 FROM users o WHERE o.id = w.user_id AND o.account_status = 'ACTIVE'))
            SELECT activity_id, count(*) AS total, bool_or(user_id = ?) AS mine,
                   (array_agg(name ORDER BY created_at DESC, user_id)
                      FILTER (WHERE user_id <> ? AND NOT hidden))[1:2] AS names
              FROM given
             GROUP BY activity_id""";

    private final JdbcTemplate jdbc;

    public WorkoutFireRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The viewer gives a flame to a workout of {@code owner}, if they may see it; false when nothing was written. */
    public boolean give(UUID viewer, UUID owner, UUID activityId) {
        return jdbc.update(GIVE, viewer, activityId, owner, viewer, viewer, viewer, viewer) == 1;
    }

    /** The viewer takes back their flame from a workout of {@code owner}; false when there was none. */
    public boolean take(UUID viewer, UUID owner, UUID activityId) {
        return jdbc.update(TAKE, activityId, viewer, owner) == 1;
    }

    /** Whether the workout is one of {@code owner}'s. */
    public boolean isOf(UUID owner, UUID activityId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM activities WHERE id = ? AND user_id = ?)",
                Boolean.class, activityId, owner));
    }

    /** The flames of each workout, as the viewer sees them; a workout with none is not in the map. */
    public Map<UUID, WorkoutFires> of(UUID viewer, Collection<UUID> activityIds) {
        Map<UUID, WorkoutFires> fires = new HashMap<>();
        if (activityIds == null || activityIds.isEmpty()) {
            return fires;
        }
        jdbc.query(OF, rs -> {
            fires.put(rs.getObject("activity_id", UUID.class),
                    new WorkoutFires(rs.getInt("total"), rs.getBoolean("mine"), names(rs.getArray("names"))));
        }, viewer, viewer, SqlArrays.uuids(activityIds), viewer, viewer);
        return fires;
    }

    private static List<String> names(Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }
        Object[] values = (Object[]) array.getArray();
        ArrayList<String> names = new ArrayList<>();
        for (Object value : values) {
            if (value != null) {
                names.add(value.toString());
            }
        }
        return names;
    }
}
