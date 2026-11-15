package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * La registrazione dal vivo che un atleta ha aperta sul telefono ({@code open_live_recordings}, V234): il poco che il
 * server ne sa prima di «Salva allenamento», per poter dire in chat che è rimasta aperta (Luca, 15/11). Una riga al più
 * per atleta, e l'atleta è in ogni query.
 */
@Repository
public class OpenLiveRecordingRepository {

    /**
     * Una registrazione aperta.
     *
     * @param key              la chiave generata sul telefono a START, la stessa del salvataggio
     * @param sport            lo sport, come lo scrive {@code SportType.id()}
     * @param plannedSessionId la seduta in programma che la pagina aveva nell'indirizzo, o null: non verificata, chi la usa
     *                         la cerca per atleta
     * @param startedAt        START
     */
    public record Open(UUID key, String sport, UUID plannedSessionId, Instant startedAt) {
    }

    private final JdbcTemplate jdbc;

    public OpenLiveRecordingRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Segna la registrazione aperta di questo atleta, al posto di quella che c'era: il telefono ne tiene una sola. La
     * stessa pagina lo ripete a ogni apertura, e ripeterlo non cambia niente (ON CONFLICT: due richieste insieme scrivono
     * una riga).
     */
    public void note(UUID userId, Open open) {
        jdbc.update("""
                INSERT INTO open_live_recordings (user_id, client_key, sport, planned_session_id, started_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE
                   SET client_key = EXCLUDED.client_key, sport = EXCLUDED.sport,
                       planned_session_id = EXCLUDED.planned_session_id, started_at = EXCLUDED.started_at
                """, userId, open.key(), open.sport(), open.plannedSessionId(), Timestamp.from(open.startedAt()));
    }

    /** Toglie la registrazione con questa chiave: salvata o eliminata. Un'altra, aperta dopo, resta. */
    public void forget(UUID userId, UUID key) {
        jdbc.update("DELETE FROM open_live_recordings WHERE user_id = ? AND client_key = ?", userId, key);
    }

    /** La registrazione aperta di questo atleta, se il server ne sa una. */
    public Optional<Open> of(UUID userId) {
        List<Open> found = jdbc.query("""
                SELECT client_key, sport, planned_session_id, started_at
                  FROM open_live_recordings WHERE user_id = ?
                """, (rs, row) -> new Open(rs.getObject("client_key", UUID.class), rs.getString("sport"),
                        rs.getObject("planned_session_id", UUID.class), rs.getTimestamp("started_at").toInstant()),
                userId);
        return found.stream().findFirst();
    }
}
