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
     * Replaces the whole selection in one transaction.
     *
     * <p>Delete-then-insert rather than a diff: the form always posts the complete set, the row count
     * is single digits, and working out which rows changed would be more code for no gain. The
     * transaction is what makes it safe — without it, a failure between the two statements would
     * leave an athlete with no goals at all rather than their previous ones.
     */
    @Transactional
    public void replaceAll(UUID userId, List<AthleteGoal> goals) {
        jdbc.update("DELETE FROM user_goals WHERE user_id = ?", userId);
        for (AthleteGoal goal : goals) {
            jdbc.update("INSERT INTO user_goals (user_id, goal) VALUES (?, ?)", userId, goal.id());
        }
    }
}
