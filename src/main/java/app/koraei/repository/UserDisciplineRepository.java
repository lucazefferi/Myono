package app.koraei.repository;

import app.koraei.dto.AthleteDiscipline;
import app.koraei.model.SportType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
                SELECT discipline, weekly_km, weekly_sessions, same_day_as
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
        /*
          Gli abbinamenti sopravvivono al risalvataggio dell'elenco.

          Le pagine che scrivono le discipline sono tre - obiettivi, primo accesso, il modulo che
          chiede la settimana - e una sola di esse chiede con quale disciplina se ne condivide il
          giorno. Senza questa riga, salvare gli obiettivi cancellerebbe in silenzio un abbinamento
          dichiarato altrove: la forma peggiore di perdita di dati, perche' nessuna schermata dice
          che e' successo.

          Quelli che puntano a una disciplina non piu' selezionata cadono da soli: la mappa e'
          filtrata sulle discipline che restano.
        */
        Map<SportType, SportType> pairing = new EnumMap<>(SportType.class);
        for (AthleteDiscipline stored : findFor(userId)) {
            if (stored.sameDayAs() != null) {
                pairing.put(stored.sport(), stored.sameDayAs());
            }
        }
        Set<SportType> keeping = disciplines.stream()
                .map(AthleteDiscipline::sport)
                .collect(java.util.stream.Collectors.toCollection(() -> EnumSet.noneOf(SportType.class)));

        jdbc.update("DELETE FROM user_disciplines WHERE user_id = ?", userId);
        for (AthleteDiscipline discipline : disciplines) {
            // Quello che la riga porta con se', se lo porta; altrimenti quello che c'era prima.
            SportType partner = discipline.sameDayAs() != null
                    ? discipline.sameDayAs()
                    : pairing.get(discipline.sport());
            if (partner == null || !keeping.contains(partner) || partner == discipline.sport()) {
                partner = null;
            }
            jdbc.update("""
                    INSERT INTO user_disciplines
                        (user_id, discipline, weekly_km, weekly_sessions, same_day_as)
                    VALUES (?, ?, ?, ?, ?)
                    """, userId, discipline.sport().id(),
                    discipline.weeklyKm(), discipline.weeklySessions(),
                    partner == null ? null : partner.id());
        }
    }

    private AthleteDiscipline map(ResultSet rs, int row) throws SQLException {
        // normalize rather than valueOf: a row written before a rename would otherwise throw on
        // read and take the whole profile page down with it.
        String partner = rs.getString("same_day_as");
        return new AthleteDiscipline(
                SportType.normalize(rs.getString("discipline")),
                rs.getBigDecimal("weekly_km"),
                rs.getObject("weekly_sessions", Integer.class),
                partner == null ? null : SportType.normalize(partner));
    }
}
