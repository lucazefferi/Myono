package app.myono.repository;

import app.myono.dto.AthleteDiscipline;
import app.myono.model.SportType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
     * Il passo dichiarato dopo un test (03/11, la proposta del passo nuovo con «Applica»): il chilometro secco della corsa, o
     * il passo sui 100 m del nuoto. Solo la riga della disciplina, solo quella colonna.
     *
     * @return quante righe ha cambiato: 0 se l'atleta non ha quella disciplina
     */
    public int setPace(UUID userId, app.myono.model.SportType sport, int seconds) {
        // Due istruzioni intere, non una colonna incollata: il testo resta una costante (13/11, SpotBugs).
        String sql = sport == app.myono.model.SportType.SWIMMING
                ? "UPDATE user_disciplines SET pace_100m_s = ? WHERE user_id = ? AND discipline = ?"
                : "UPDATE user_disciplines SET pace_1k_s_km = ? WHERE user_id = ? AND discipline = ?";
        return jdbc.update(sql, seconds, userId, sport.name());
    }

    /**
     * I due passi della corsa scritti in «Nuovo piano» (26/11): il chilometro secco e i 5 km, sulla corsa e sul trail che
     * l'atleta ha. Un passo non scritto resta com'era.
     *
     * @return quante righe ha cambiato: 0 se l'atleta non corre
     */
    public int setRunPaces(UUID userId, Integer oneKm, Integer fiveKm) {
        return jdbc.update("""
                UPDATE user_disciplines
                   SET pace_1k_s_km = COALESCE(?, pace_1k_s_km), pace_5k_s_km = COALESCE(?, pace_5k_s_km)
                 WHERE user_id = ? AND discipline IN ('RUNNING', 'TRAIL')
                """, oneKm, fiveKm, userId);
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
                SELECT discipline, weekly_km, weekly_sessions,
                       years_training, pace_1k_s_km, pace_5k_s_km, best_squat_kg, best_bench_kg,
                       pace_100m_s, hyrox_full_s, hyrox_half_s, skill_level, experience, sport_name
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
     *
     * @param asked what the saving page asked for: there an empty field clears the stored value,
     *     elsewhere it leaves it alone
     */
    @Transactional
    public void replaceAll(UUID userId, List<AthleteDiscipline> disciplines, LocalDate weekMonday,
            AthleteDiscipline.Asked asked) {
        // Prima della cancellazione, o i valori di prima non ci sono piu' da tenere da parte.
        freezeThisWeek(userId, weekMonday, disciplines);
        /*
          Il livello sopravvive al risalvataggio dell'elenco dove la pagina non lo chiede.

          Le pagine che scrivono le discipline sono due - obiettivi e primo accesso - e solo il primo
          accesso chiede il livello: senza questa mappa, salvare gli obiettivi cancellerebbe in
          silenzio gli anni, il passo e i massimali dichiarati altrove - la forma peggiore di perdita
          di dati, perche' nessuna schermata dice che e' successo.

          Dove lo chiede, invece, un vuoto e' una risposta: svuotare il livello lo svuota. Ricadere
          anche li' sul valore di prima voleva dire non poterlo togliere mai (scan S-148).
        */
        Map<SportType, AthleteDiscipline.Level> declared = new EnumMap<>(SportType.class);
        for (AthleteDiscipline stored : findFor(userId)) {
            if (stored.level().saysAnything()) {
                declared.put(stored.sport(), stored.level());
            }
        }

        jdbc.update("DELETE FROM user_disciplines WHERE user_id = ?", userId);
        for (AthleteDiscipline discipline : disciplines) {
            AthleteDiscipline.Level level = discipline.level().saysAnything()
                    || asked == AthleteDiscipline.Asked.LEVEL
                    ? discipline.level()
                    : declared.getOrDefault(discipline.sport(), AthleteDiscipline.Level.NOTHING_DECLARED);
            jdbc.update("""
                    INSERT INTO user_disciplines
                        (user_id, discipline, weekly_km, weekly_sessions,
                         years_training, pace_1k_s_km, pace_5k_s_km, best_squat_kg, best_bench_kg,
                         pace_100m_s, hyrox_full_s, hyrox_half_s, skill_level, experience, sport_name)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, userId, discipline.sport().id(),
                    discipline.weeklyKm(), discipline.weeklySessions(),
                    level.yearsTraining(), level.paceOneKm(), level.paceFiveKm(),
                    level.bestSquatKg(), level.bestBenchKg(), level.paceHundredM(), level.hyroxFull(),
                    level.hyroxHalf(), level.skill() == null ? null : level.skill().name(),
                    level.experience() == null ? null : level.experience().name(), discipline.ownName());
        }
    }

    /**
     * I bersagli di PRIMA, tenuti da parte quando cambiano a settimana iniziata.
     *
     * <p><b>Il difetto.</b> <i>"Oggi ho cambiato i miei obiettivi durante la pianificazione della
     * settimana prossima, aumentando a 3 sedute di camminata, e lui lo ha applicato anche alla
     * settimana passata seppure quella era pianificata con due camminate. Le modifiche agli
     * obiettivi non devono essere retroattive."</i>
     *
     * <p>Questa tabella tiene un solo valore per disciplina — quello di adesso — e la settimana in
     * corso ci veniva giudicata contro. Alzare la camminata da due a tre trasformava un "manca una
     * camminata" in "mancano due camminate" su una settimana quasi finita, pianificata con due.
     *
     * <p><b>Si scrive solo quando qualcosa cambia davvero</b>, e solo la prima volta nella
     * settimana. Nessuna riga per una settimana vuol dire che nessuno ha toccato niente, e allora i
     * valori in vigore sono quelli correnti: chi non cambia mai i suoi obiettivi — quasi tutti — non
     * si porta dietro nemmeno una riga. E il secondo cambio della stessa settimana trova lo scatto
     * gia' li' e non lo tocca, perche' i bersagli di una settimana sono quelli del suo lunedi', non
     * quelli dell'ultima volta che si e' cambiato idea dentro di essa.
     *
     * <p>Il confronto e' sui due numeri e basta. Risalvare l'elenco senza toccarli — cosa che
     * succede a ogni salvataggio della pagina obiettivi e del modulo della settimana — non deve
     * congelare niente, o il primo salvataggio innocuo fisserebbe la settimana e i cambi veri dopo
     * di esso non verrebbero piu' scritti.
     */
    private void freezeThisWeek(UUID userId, LocalDate weekMonday,
            List<AthleteDiscipline> incoming) {

        if (weekMonday == null) {
            return;
        }
        List<AthleteDiscipline> before = findFor(userId);
        if (before.isEmpty() || !targetsDiffer(before, incoming)) {
            return;
        }
        Integer already = jdbc.queryForObject(
                "SELECT count(*) FROM week_targets WHERE user_id = ? AND week_monday = ?",
                Integer.class, userId, java.sql.Date.valueOf(weekMonday));
        if (already != null && already > 0) {
            return;
        }
        for (AthleteDiscipline discipline : before) {
            jdbc.update("""
                    INSERT INTO week_targets
                        (user_id, week_monday, discipline, weekly_km, weekly_sessions)
                    VALUES (?, ?, ?, ?, ?)
                    """, userId, java.sql.Date.valueOf(weekMonday), discipline.sport().id(),
                    discipline.weeklyKm(), discipline.weeklySessions());
        }
    }

    /** Vero quando almeno un bersaglio settimanale non e' piu' quello di prima. */
    private static boolean targetsDiffer(List<AthleteDiscipline> before,
            List<AthleteDiscipline> after) {

        Map<SportType, AthleteDiscipline> now = new EnumMap<>(SportType.class);
        after.forEach(discipline -> now.put(discipline.sport(), discipline));

        // Una disciplina tolta e' un cambio quanto un numero diverso: la settimana in corso la
        // chiedeva ancora.
        if (before.size() != now.size()) {
            return true;
        }
        for (AthleteDiscipline was : before) {
            AthleteDiscipline is = now.get(was.sport());
            if (is == null
                    || !java.util.Objects.equals(was.weeklySessions(), is.weeklySessions())
                    || compareKm(was.weeklyKm(), is.weeklyKm()) != 0) {
                return true;
            }
        }
        return false;
    }

    /** Due distanze, confrontate per valore: 15 e 15.00 sono lo stesso bersaglio. */
    private static int compareKm(java.math.BigDecimal was, java.math.BigDecimal is) {
        if (was == null || is == null) {
            return was == is ? 0 : 1;
        }
        return was.compareTo(is);
    }

    /**
     * Le discipline come erano all'inizio di una settimana, per giudicare quella settimana.
     *
     * <p>Lo scatto se c'e', quello che vale adesso se non c'e'. Nessuno scatto vuol dire che in
     * quella settimana nessuno ha cambiato niente, quindi i valori correnti <em>sono</em> quelli con
     * cui e' stata pianificata.
     *
     * <p><b>Il livello invece viene dalla disciplina di adesso</b>, con un {@code LEFT JOIN}: è
     * dell'atleta, non della settimana. Mancava (S-037): il mapper, condiviso con {@link #findFor},
     * legge anche le colonne del livello, e questa query non le selezionava. Appena un atleta
     * cambiava i bersagli a metà settimana, ogni lettura della settimana falliva e la home rispondeva
     * 500 fino al lunedì. {@code SharedMappersReadWhatTheQuerySelectsTest} lo rifiuta per ogni mapper
     * condiviso.
     */
    public List<AthleteDiscipline> findForWeek(UUID userId, LocalDate weekMonday) {
        List<AthleteDiscipline> frozen = jdbc.query("""
                SELECT wt.discipline, wt.weekly_km, wt.weekly_sessions,
                       ud.years_training, ud.pace_1k_s_km, ud.pace_5k_s_km,
                       ud.best_squat_kg, ud.best_bench_kg,
                       ud.pace_100m_s, ud.hyrox_full_s, ud.hyrox_half_s, ud.skill_level, ud.experience, ud.sport_name
                FROM week_targets wt
                LEFT JOIN user_disciplines ud
                       ON ud.user_id = wt.user_id AND ud.discipline = wt.discipline
                WHERE wt.user_id = ? AND wt.week_monday = ?
                """, this::map, userId, java.sql.Date.valueOf(weekMonday));
        return frozen.isEmpty() ? findFor(userId)
                : frozen.stream().sorted((a, b) -> a.sport().compareTo(b.sport())).toList();
    }

    private AthleteDiscipline map(ResultSet rs, int row) throws SQLException {
        // normalize rather than valueOf: a row written before a rename would otherwise throw on
        // read and take the whole profile page down with it.
        return new AthleteDiscipline(
                SportType.normalize(rs.getString("discipline")),
                rs.getBigDecimal("weekly_km"),
                rs.getObject("weekly_sessions", Integer.class),
                new AthleteDiscipline.Level(
                        rs.getObject("years_training", Integer.class),
                        rs.getObject("pace_1k_s_km", Integer.class),
                        rs.getObject("pace_5k_s_km", Integer.class),
                        rs.getBigDecimal("best_squat_kg"),
                        rs.getBigDecimal("best_bench_kg"),
                        rs.getObject("pace_100m_s", Integer.class),
                        rs.getObject("hyrox_full_s", Integer.class),
                        rs.getObject("hyrox_half_s", Integer.class),
                        app.myono.model.SkillLevel.fromForm(rs.getString("skill_level")),
                        app.myono.model.Experience.fromForm(rs.getString("experience"))),
                rs.getString("sport_name"));
    }
}
