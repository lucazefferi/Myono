package app.koraei.repository;

import app.koraei.dto.AthleteDiscipline;
import app.koraei.model.SportType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The sports an athlete says they train. Every query carries the tenant id. */
@Repository
public class UserDisciplineRepository {

    private final JdbcTemplate jdbc;

    public UserDisciplineRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Everything this athlete selected, in the vocabulary's own order.
     *
     * <p>Ordered by the enum rather than by insertion, so the profile page and the coach's prompt
     * list them the same way every time — a list that reshuffles itself between visits looks like
     * something changed when nothing did.
     */
    public List<AthleteDiscipline> findFor(UUID userId) {
        return jdbc.query("""
                SELECT discipline, weekly_km, weekly_sessions
                FROM user_disciplines
                WHERE user_id = ?
                """, this::map, userId).stream()
                .sorted((a, b) -> a.sport().compareTo(b.sport()))
                .toList();
    }

    /**
     * Replaces the whole selection in one transaction.
     *
     * <p>Delete-then-insert rather than a diff: the form always posts the complete set, the row
     * count is single digits, and working out which rows changed would be more code for no gain.
     * The transaction is what makes it safe — without it, a failure between the two statements
     * would leave an athlete with no disciplines at all rather than their previous ones.
     */
    @Transactional
    public void replaceAll(UUID userId, List<AthleteDiscipline> disciplines) {
        jdbc.update("DELETE FROM user_disciplines WHERE user_id = ?", userId);
        for (AthleteDiscipline discipline : disciplines) {
            jdbc.update("""
                    INSERT INTO user_disciplines (user_id, discipline, weekly_km, weekly_sessions)
                    VALUES (?, ?, ?, ?)
                    """, userId, discipline.sport().id(),
                    discipline.weeklyKm(), discipline.weeklySessions());
        }
    }

    private AthleteDiscipline map(ResultSet rs, int row) throws SQLException {
        // normalize rather than valueOf: a row written before a rename would otherwise throw on
        // read and take the whole profile page down with it.
        return new AthleteDiscipline(
                SportType.normalize(rs.getString("discipline")),
                rs.getBigDecimal("weekly_km"),
                rs.getObject("weekly_sessions", Integer.class));
    }
}
