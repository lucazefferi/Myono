package app.koraei.repository;

import app.koraei.model.AthleteGoal;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The goals an athlete has selected. Every query carries the tenant id. */
@Repository
public class UserGoalRepository {

    private final JdbcTemplate jdbc;

    public UserGoalRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Everything this athlete selected, in the vocabulary's own order.
     *
     * <p>Ordered by the enum rather than by insertion, so the page and the coach's prompt list them
     * the same way every time — a list that reshuffles itself between visits looks like something
     * changed when nothing did.
     *
     * <p>A stored value that is no longer in the enum is dropped rather than failing the read. That
     * happens exactly once: the deploy after a goal is removed from the vocabulary, when rows written
     * by the previous version are still in the table.
     */
    public List<AthleteGoal> findFor(UUID userId) {
        return jdbc.queryForList("SELECT goal FROM user_goals WHERE user_id = ?", String.class, userId)
                .stream()
                .map(AthleteGoal::fromId)
                .filter(goal -> goal != null)
                .sorted()
                .toList();
    }

    /**
     * The same selection, with whatever each goal was asked for beside the tick.
     *
     * <p>A second method rather than making {@link #findFor} return these: most callers - the
     * dashboard deciding which cards to show, the goal categories - want the list and nothing more,
     * and three extra columns on every one of those reads would be paid for by all of them.
     */
    public List<SelectedGoal> findDetailedFor(UUID userId) {
        return jdbc.query("""
                SELECT goal, detail_text, detail_count, detail_km
                FROM user_goals WHERE user_id = ?
                """, (rs, row) -> {
                    AthleteGoal goal = AthleteGoal.fromId(rs.getString("goal"));
                    if (goal == null) {
                        return null;
                    }
                    Integer count = (Integer) rs.getObject("detail_count", Integer.class);
                    Integer km = (Integer) rs.getObject("detail_km", Integer.class);
                    return new SelectedGoal(goal, rs.getString("detail_text"), count, km);
                }, userId)
                .stream()
                .filter(row -> row != null)
                .sorted(java.util.Comparator.comparing(SelectedGoal::goal))
                .toList();
    }

    /**
     * A ticked goal and what it carries.
     *
     * @param detailText  the line of text the goal asked for, or null
     * @param obstacles   how many obstacles, for an obstacle race
     * @param distanceKm  how far that race is
     */
    public record SelectedGoal(AthleteGoal goal, String detailText, Integer obstacles,
            Integer distanceKm) {
    }

    /**
     * Replaces the whole selection in one transaction.
     *
     * <p>Delete-then-insert rather than a diff: the form always posts the complete set, the row count
     * is single digits, and working out which rows changed would be more code for no gain. The
     * transaction is what makes it safe — without it, a failure between the two statements would
     * leave an athlete with no goals at all rather than their previous ones.
     */
    @Transactional
    public void replaceAll(UUID userId, List<SelectedGoal> goals) {
        jdbc.update("DELETE FROM user_goals WHERE user_id = ?", userId);
        for (SelectedGoal selected : goals) {
            // Only the fields the goal actually asked for are written. Text typed against a goal
            // and then swapped for another would otherwise be stored against the new one, where
            // nothing renders it and the coach reads it as if it belonged there.
            AthleteGoal goal = selected.goal();
            jdbc.update("""
                    INSERT INTO user_goals (user_id, goal, detail_text, detail_count, detail_km)
                    VALUES (?, ?, ?, ?, ?)
                    """,
                    userId, goal.id(),
                    goal.needsText() ? selected.detailText() : null,
                    goal.needsObstacleCourse() ? selected.obstacles() : null,
                    goal.needsObstacleCourse() ? selected.distanceKm() : null);
        }
    }
}
