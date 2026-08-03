package app.koraei.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.koraei.dto.BoxAdvice;
import app.koraei.dto.BoxExchange;
import app.koraei.dto.BoxRecapEntry;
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
     * Every box's advice, in one read, whatever day it was written on.
     *
     * <p>One query rather than one per box: the dashboard draws every section on every visit, and
     * five round trips to fill in five paragraphs is exactly the kind of per-page cost that made
     * this application feel slow.
     *
     * <p>All days, not just today. Whether a comment still answers the question is not the same as
     * whether it was written today — the last session's advice from Tuesday is still right on
     * Wednesday if nothing has been trained since, and the volume chart's is right until the week
     * turns. {@link BoxAdvice} holds what that decision needs.
     */
    public Map<DashboardBox, BoxAdvice> advice(UUID userId) {
        Map<DashboardBox, BoxAdvice> byBox = new EnumMap<>(DashboardBox.class);
        jdbc.query("""
                SELECT box, comment, day, stale, writes_today, created_at, facts_fingerprint
                FROM dashboard_comments WHERE user_id = ?
                """,
                (java.sql.ResultSet rs) -> {
                    // An id no longer in the enum is skipped rather than failing the page. That
                    // happens exactly once: the deploy after a box is removed, with its rows still
                    // in the table.
                    BoxAdvice row = new BoxAdvice(
                            rs.getString("comment"),
                            rs.getTimestamp("created_at").toInstant(),
                            rs.getObject("day", LocalDate.class),
                            rs.getBoolean("stale"),
                            rs.getInt("writes_today"),
                            rs.getString("facts_fingerprint"));
                    DashboardBox.fromId(rs.getString("box")).ifPresent(box -> byBox.put(box, row));
                }, userId);
        return byBox;
    }

    /**
     * Stores freshly written advice for one box.
     *
     * <p>The write is what clears {@code stale} and what counts against the two-a-day: both belong
     * to the same statement, so there is no window in which a comment has been written and not
     * counted. {@code writes_today} restarts whenever the day does, by comparing the row's day with
     * the one being written — no scheduled reset to deploy and nothing to forget.
     */
    public void write(UUID userId, DashboardBox box, LocalDate day, String comment,
            String factsFingerprint) {
        jdbc.update("""
                INSERT INTO dashboard_comments (user_id, box, comment, day, stale, writes_today,
                                                created_at, facts_fingerprint)
                VALUES (?, ?, ?, ?, false, 1, now(), ?)
                ON CONFLICT (user_id, box) DO UPDATE
                    SET comment = EXCLUDED.comment,
                        day = EXCLUDED.day,
                        stale = false,
                        writes_today = CASE WHEN dashboard_comments.day = EXCLUDED.day
                                            THEN dashboard_comments.writes_today + 1 ELSE 1 END,
                        created_at = now(),
                        facts_fingerprint = EXCLUDED.facts_fingerprint
                """, userId, box.id(), comment, day, factsFingerprint);
    }

    /**
     * Marks boxes as answering a question that has moved on.
     *
     * <p>Called when something happens, not when somebody looks: a workout landing, a schedule
     * changing. Rewriting on the spot would spend a completion on advice nobody may ever open,
     * and the athlete would see the same thing either way, because the page is where they would
     * have seen it.
     *
     * <p>A box with no row at all is not marked and does not need to be — no row already means
     * "nothing written yet", which is the same instruction.
     */
    public void markStale(UUID userId, Collection<DashboardBox> boxes) {
        if (boxes.isEmpty()) {
            return;
        }
        String ids = boxes.stream().map(DashboardBox::id)
                .map(id -> "?").collect(Collectors.joining(", "));
        Object[] params = new Object[boxes.size() + 1];
        params[0] = userId;
        int i = 1;
        for (DashboardBox box : boxes) {
            params[i++] = box.id();
        }
        jdbc.update("UPDATE dashboard_comments SET stale = true WHERE user_id = ? AND box IN ("
                + ids + ")", params);
    }

    /**
     * The athlete's recent questions from under the dashboard boxes, newest first.
     *
     * <p>For the chat, which is where these live now. A box shows the coach's advice and nothing
     * else: the answer to a question asked under it appears once, in the reply to asking, and the
     * lasting copy is here — with the section it came from, so the chat can say "from Weekly
     * volume" rather than presenting it as something the athlete typed into the thread.
     *
     * <p>Across days on purpose. This used to be read one day at a time, because the only reader
     * was the box itself and a box is about today; a recap of what you asked that is emptied every
     * midnight is not a recap.
     *
     * <p>A row whose box no longer exists is dropped rather than shown unlabelled — the enum is
     * the closed set, and an id it does not recognise cannot be given a heading.
     */
    public List<BoxRecapEntry> recentExchanges(UUID userId, int limit) {
        return jdbc.query("""
                SELECT box, day, question, answer, created_at
                FROM box_questions
                WHERE user_id = ?
                ORDER BY created_at DESC
                LIMIT ?
                """,
                (rs, row) -> new BoxRecapEntry(
                        DashboardBox.fromId(rs.getString("box")).orElse(null),
                        rs.getTimestamp("created_at").toInstant(),
                        rs.getString("question"),
                        rs.getString("answer")),
                userId, limit).stream().filter(entry -> entry.box() != null).toList();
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
