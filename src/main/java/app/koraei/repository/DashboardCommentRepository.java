package app.koraei.repository;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.dto.BoxExchange;
import app.koraei.model.DashboardBox;
import app.koraei.util.IdGenerator;

/**
 * The coach's comment under each dashboard section, and the day's questions about it.
 *
 * <p>Everything here is scoped to a day as well as to an athlete. A comment written yesterday sits
 * under numbers that have since moved, which is worse than no comment: it reads as current. Asking
 * for today's and getting nothing is what makes the page fetch a fresh one.
 *
 * <p>Every query carries the tenant. There is no method here that can be called without one.
 */
@Repository
public class DashboardCommentRepository {

    private final JdbcTemplate jdbc;
    private final IdGenerator ids;

    public DashboardCommentRepository(JdbcTemplate jdbc, IdGenerator ids) {
        this.jdbc = jdbc;
        this.ids = ids;
    }

    /**
     * Today's comments, in one read.
     *
     * <p>One query for all of them rather than one per box: the dashboard draws every section on
     * every visit, and five round trips to fill in five paragraphs is exactly the kind of per-page
     * cost that made this application feel slow.
     *
     * @param day the athlete's own local date, not the server's
     */
    public Map<DashboardBox, String> findAll(UUID userId, LocalDate day) {
        Map<DashboardBox, String> byBox = new EnumMap<>(DashboardBox.class);
        jdbc.query("SELECT box, comment FROM dashboard_comments WHERE user_id = ? AND day = ?",
                (java.sql.ResultSet rs) -> {
                    // An id no longer in the enum is skipped rather than failing the page. That
                    // happens exactly once: the deploy after a box is removed, with its rows still
                    // in the table.
                    String comment = rs.getString("comment");
                    DashboardBox.fromId(rs.getString("box"))
                            .ifPresent(box -> byBox.put(box, comment));
                }, userId, day);
        return byBox;
    }

    /** Stores today's comment for one box, replacing whatever was there for any earlier day. */
    public void replace(UUID userId, DashboardBox box, LocalDate day, String comment) {
        jdbc.update("""
                INSERT INTO dashboard_comments (user_id, box, comment, day, created_at)
                VALUES (?, ?, ?, ?, now())
                ON CONFLICT (user_id, box) DO UPDATE
                    SET comment = EXCLUDED.comment, day = EXCLUDED.day, created_at = now()
                """, userId, box.id(), comment, day);
    }

    /**
     * The newest exchange under each box today, in one read.
     *
     * <p>The newest, not all of them. A box drawing every question of the day grew by about a
     * hundred pixels each time one was asked, and after four the numbers it was supposed to be
     * commenting on were off the screen. The rest are not lost — they are in the table for the
     * day, and the card is a place to ask one thing and read the answer, not a transcript.
     *
     * <p>{@code DISTINCT ON} does the picking in the database: one row per box, the latest by
     * creation, in a single index scan rather than a query per box or a list filtered in Java.
     */
    public Map<DashboardBox, BoxExchange> latestExchanges(UUID userId, LocalDate day) {
        Map<DashboardBox, BoxExchange> byBox = new EnumMap<>(DashboardBox.class);
        jdbc.query("""
                SELECT DISTINCT ON (box) box, question, answer
                FROM box_questions
                WHERE user_id = ? AND day = ?
                ORDER BY box, created_at DESC
                """,
                (java.sql.ResultSet rs) -> {
                    String question = rs.getString("question");
                    String answer = rs.getString("answer");
                    DashboardBox.fromId(rs.getString("box")).ifPresent(box ->
                            byBox.put(box, new BoxExchange(question, answer)));
                }, userId, day);
        return byBox;
    }

    /** The newest exchange under one box today, or empty when nothing was asked. */
    public Optional<BoxExchange> latestExchange(UUID userId, DashboardBox box, LocalDate day) {
        List<BoxExchange> found = jdbc.query("""
                SELECT question, answer FROM box_questions
                WHERE user_id = ? AND box = ? AND day = ?
                ORDER BY created_at DESC
                LIMIT 1
                """,
                (rs, row) -> new BoxExchange(rs.getString("question"), rs.getString("answer")),
                userId, box.id(), day);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    /** How many questions this athlete has already asked under this box today. */
    public int countToday(UUID userId, DashboardBox box, LocalDate day) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM box_questions WHERE user_id = ? AND box = ? AND day = ?
                """, Integer.class, userId, box.id(), day);
        return count != null ? count : 0;
    }

    /** Records one question and the answer it got. */
    public void addExchange(UUID userId, DashboardBox box, LocalDate day,
            String question, String answer) {
        jdbc.update("""
                INSERT INTO box_questions (id, user_id, box, day, question, answer)
                VALUES (?, ?, ?, ?, ?, ?)
                """, ids.newId(), userId, box.id(), day, question, answer);
    }

    /**
     * Drops this athlete's exchanges from earlier days.
     *
     * <p>Called on the way past, when a new one is written, rather than by a nightly job. The rows
     * are tiny and there is no scheduled sweep to forget to deploy; an account that stops being
     * used stops accumulating them by definition.
     */
    public void forgetBefore(UUID userId, LocalDate day) {
        jdbc.update("DELETE FROM box_questions WHERE user_id = ? AND day < ?", userId, day);
    }
}
