package app.aicoach.common;

import java.util.UUID;

import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;
import org.springframework.stereotype.Component;

/**
 * Generates the UUID v7 primary keys used across the schema (spec §6.1).
 *
 * <p>Three reasons for this choice over the obvious alternatives:
 *
 * <ul>
 *   <li><b>vs. UUID v4</b> — v7 embeds a timestamp prefix, so values are roughly increasing and
 *       index pages grow by appending instead of fragmenting under random writes. That difference
 *       is measurable on high-insert tables such as telemetry.
 *   <li><b>vs. BIGSERIAL</b> — sequential integers are guessable, which invites IDOR probing.
 *       (Ownership checks remain mandatory regardless; this is defence in depth, not a substitute.)
 *   <li><b>Generated in the app, not the database</b> — the id exists before the INSERT, which is
 *       what makes JDBC batch inserts of telemetry possible at all.
 * </ul>
 */
@Component
public class IdGenerator {

    private final TimeBasedEpochGenerator generator = Generators.timeBasedEpochGenerator();

    public UUID newId() {
        return generator.generate();
    }
}
