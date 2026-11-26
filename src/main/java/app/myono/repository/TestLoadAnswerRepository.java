package app.myono.repository;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * La risposta alla proposta dei carichi dal test di forza, per scheda (03/11, V197 `test_load_answers`): data una volta, la
 * proposta non torna su quella scheda. L'atleta nella query, come ovunque.
 */
@Repository
public class TestLoadAnswerRepository {

    private final JdbcTemplate jdbc;

    public TestLoadAnswerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean answered(UUID userId, UUID resultId, UUID planId) {
        Integer found = jdbc.queryForObject("SELECT count(*) FROM test_load_answers WHERE user_id = ? AND result_id = ?"
                + " AND plan_id = ?", Integer.class, userId, resultId, planId);
        return found != null && found > 0;
    }

    /**
     * Le schede per cui l'atleta ha già risposto a questo test, in una query (la carta della Home le guarda tutte): vuoto se non
     * ha risposto per nessuna, e allora la carta può dire «conferma».
     */
    public java.util.Set<UUID> answeredPlans(UUID userId, UUID resultId) {
        return new java.util.HashSet<>(jdbc.queryForList(
                "SELECT plan_id FROM test_load_answers WHERE user_id = ? AND result_id = ?", UUID.class, userId, resultId));
    }

    /** La risposta, una volta sola: un secondo tocco non scrive niente (la chiave è il test e la scheda). */
    public void answer(UUID userId, UUID resultId, UUID planId, boolean applied) {
        jdbc.update("INSERT INTO test_load_answers (result_id, plan_id, user_id, applied) VALUES (?, ?, ?, ?)"
                + " ON CONFLICT DO NOTHING", resultId, planId, userId, applied);
    }
}
