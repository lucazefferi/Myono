package app.hybrx.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * When an athlete agreed to let this application read one kind of health data, and that they did.
 *
 * <p>The page has always had a checkbox, and a checkbox is a thing the sender controls: it decided
 * whether a button was enabled and never reached the server, so an upload was accepted whether or
 * not it had ever been ticked and afterwards nobody could say when the athlete had agreed.
 * Article 7(1) asks the controller to be able to demonstrate consent, and these are article 9 data.
 *
 * <p>So the assertion travels with the upload, the server refuses without it, and what is kept is
 * the smallest thing that answers the question: an athlete, a scope, a moment. Erasing that source
 * deletes the row — withdrawal has to be as easy as giving, and here it is the same button.
 *
 * <p>Every query names the athlete, like the other forty-three.
 */
@Repository
public class HealthConsentRepository {

    /** The two kinds of reading an athlete can agree to, separately. */
    public static final String STEPS = "steps";
    public static final String WORKOUTS = "workouts";

    private final JdbcTemplate jdbc;

    public HealthConsentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Records the consent, or refreshes the moment it was last confirmed. */
    public void record(UUID userId, String scope, Instant when) {
        jdbc.update("""
                INSERT INTO health_consents (user_id, scope, granted_at) VALUES (?, ?, ?)
                ON CONFLICT (user_id, scope) DO UPDATE SET granted_at = EXCLUDED.granted_at
                """, userId, scope(scope), java.sql.Timestamp.from(when));
    }

    public boolean has(UUID userId, String scope) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM health_consents WHERE user_id = ? AND scope = ?)",
                Boolean.class, userId, scope(scope));
        return Boolean.TRUE.equals(exists);
    }

    /** Withdrawal. Called by the same request that erases the data read under it. */
    public void revoke(UUID userId, String scope) {
        jdbc.update("DELETE FROM health_consents WHERE user_id = ? AND scope = ?",
                userId, scope(scope));
    }

    private static String scope(String raw) {
        if (!STEPS.equals(raw) && !WORKOUTS.equals(raw)) {
            throw new IllegalArgumentException("Unknown health consent scope");
        }
        return raw;
    }
}
