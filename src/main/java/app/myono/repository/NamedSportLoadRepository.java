package app.myono.repository;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Cosa carica uno sport scritto dall'atleta, letto una volta dal nome ({@code named_sport_loads}, V233). L'atleta è in
 * ogni query: la lettura di un nome è di chi l'ha scritto.
 */
@Repository
public class NamedSportLoadRepository {

    /**
     * Una lettura come sta nel database: i valori sono testo di un elenco chiuso, e li interpreta chi conosce l'elenco
     * ({@code NamedSports}).
     *
     * @param recognised false quando il nome non diceva uno sport: gli altri campi sono vuoti
     * @param byDistance se lo sport si misura in distanza, con il GPS (15/11); falso per un nome non letto
     */
    public record Stored(boolean recognised, String lower, String upper, String core, boolean hard, String effort,
            boolean byDistance) {

        /** Senza la distanza: uno sport che non si misura col GPS, o un nome non letto. */
        public Stored(boolean recognised, String lower, String upper, String core, boolean hard, String effort) {
            this(recognised, lower, upper, core, hard, effort, false);
        }
    }

    private final JdbcTemplate jdbc;

    public NamedSportLoadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Le letture di questo atleta per questi nomi, per chiave: una query per tutti. Un nome mai letto non c'è. */
    public Map<String, Stored> findByUserIdAndNameKeyIn(UUID userId, Collection<String> keys) {
        Map<String, Stored> found = new LinkedHashMap<>();
        String[] wanted = keys.stream().filter(Objects::nonNull).distinct().toArray(String[]::new);
        if (wanted.length == 0) {
            return found;
        }
        jdbc.query("""
                SELECT name_key, recognised, lower_load, upper_load, core_load, hard, effort, by_distance
                  FROM named_sport_loads
                 WHERE user_id = ? AND name_key = ANY(CAST(? AS text[]))
                """, rs -> {
                    found.put(rs.getString("name_key"), new Stored(rs.getBoolean("recognised"),
                            rs.getString("lower_load"), rs.getString("upper_load"), rs.getString("core_load"),
                            rs.getBoolean("hard"), rs.getString("effort"), rs.getBoolean("by_distance")));
                }, userId, wanted);
        return found;
    }

    /**
     * Scrive la lettura di un nome, se non c'è già: due salvataggi dello stesso nome fanno partire due letture, e la
     * seconda non deve urtare l'indice ({@code ON CONFLICT}, la regola di
     * {@code src/main/java/app/myono/repository/CLAUDE.md}). Vince la prima arrivata.
     *
     * @return se è stata scritta adesso
     */
    public boolean writeOnce(UUID userId, String key, Stored read) {
        return jdbc.update("""
                INSERT INTO named_sport_loads (user_id, name_key, recognised, lower_load, upper_load, core_load, hard, effort,
                                               by_distance)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id, name_key) DO NOTHING
                """, userId, key, read.recognised(), read.lower(), read.upper(), read.core(), read.hard(),
                read.effort(), read.byDistance()) == 1;
    }
}
