package app.koraei.repository;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.model.DashboardBox;

/** The stored AI comments, one per dashboard section per athlete. Every query carries the tenant. */
@Repository
public class DashboardCommentRepository {

    private final JdbcTemplate jdbc;

    public DashboardCommentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Everything this athlete has asked for, in one read.
     *
     * <p>One query for all four rather than one per box: the dashboard draws every section on every
     * visit, and four round trips to fill in four paragraphs is exactly the kind of per-page cost
     * that made this application feel slow.
     */
    public Map<DashboardBox, String> findAll(UUID userId) {
        Map<DashboardBox, String> byBox = new EnumMap<>(DashboardBox.class);
        jdbc.query("SELECT box, comment FROM dashboard_comments WHERE user_id = ?",
                (java.sql.ResultSet rs) -> {
                    // An id no longer in the enum is skipped rather than failing the page. That
                    // happens exactly once: the deploy after a box is removed, with its rows still
                    // in the table.
                    String comment = rs.getString("comment");
                    DashboardBox.fromId(rs.getString("box"))
                            .ifPresent(box -> byBox.put(box, comment));
                }, userId);
        return byBox;
    }

    /** Stores the newest comment for one box, replacing the previous one. */
    public void replace(UUID userId, DashboardBox box, String comment) {
        jdbc.update("""
                INSERT INTO dashboard_comments (user_id, box, comment, created_at)
                VALUES (?, ?, ?, now())
                ON CONFLICT (user_id, box) DO UPDATE
                    SET comment = EXCLUDED.comment, created_at = now()
                """, userId, box.id(), comment);
    }
}
