package app.myono.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.SorenessArea;

/**
 * I DOMS dell'atleta, una riga per zona del check-up (30/11, V267, DA-FARE §115 E): il livello da 1 a 5 detto, e il giorno
 * in cui è stato detto. Il livello di oggi lo calcola Java (un punto in meno al giorno, {@code PainAdaptation.Sore}). Li
 * scrivono il check-up, che li sostituisce tutti, e la chat, una zona alla volta. Ogni lettura e scrittura dentro l'atleta.
 */
@Repository
public class DomsRepository {

    /** Una zona indolenzita: quanto, e da quando. */
    public record Doms(SorenessArea area, int level, LocalDate ratedOn) {
    }

    private final JdbcTemplate jdbc;

    public DomsRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** I DOMS di questo atleta, come sono stati detti. */
    public List<Doms> openFor(UUID userId) {
        return jdbc.query("SELECT area, level, rated_on FROM doms_reports WHERE user_id = ? ORDER BY area",
                (rs, n) -> new Doms(SorenessArea.valueOf(rs.getString(1)), rs.getInt(2), rs.getDate(3).toLocalDate()),
                userId);
    }

    /** Una zona detta in chat: il livello di adesso, da oggi. */
    public void set(UUID userId, SorenessArea area, int level, LocalDate day) {
        jdbc.update("""
                INSERT INTO doms_reports (user_id, area, level, rated_on) VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, area) DO UPDATE SET level = EXCLUDED.level, rated_on = EXCLUDED.rated_on
                """, userId, area.name(), level, Date.valueOf(day));
    }

    /**
     * Il check-up: dice com'è adesso per tutte le zone, quindi le sostituisce tutte - quelle segnate con il suo livello, le
     * altre se ne vanno («a meno che il check-up non dica diversamente», Luca). Un livello da 1, o nessuna zona, le toglie.
     */
    @Transactional
    public void replaceAll(UUID userId, Set<SorenessArea> areas, int level, LocalDate day) {
        jdbc.update("DELETE FROM doms_reports WHERE user_id = ?", userId);
        if (level > 1 && areas != null) {
            areas.forEach(area -> set(userId, area, level, day));
        }
    }
}
