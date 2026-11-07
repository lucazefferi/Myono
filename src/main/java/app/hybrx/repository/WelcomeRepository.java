package app.hybrx.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * La carta di benvenuto della home (V217): se si vede ancora, e se l'account c'era prima di lei. L'atleta è in ogni query.
 *
 * <p>JDBC e non l'entità dell'account, come {@link PlanNudgeRepository}: le colonne le scrivono dei gesti soli, e un
 * {@code UPDATE} loro non passa da {@code UserAccount}, che la home e il profilo salvano da altri gesti.
 */
@Repository
public class WelcomeRepository {

    private final JdbcTemplate jdbc;

    public WelcomeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * La carta ancora da mostrare, con chi era già iscritto: vuoto se è sparita o se l'account non c'è.
     *
     * @return {@code true} per un account di prima della carta, che può dire «L'ho già fatto»
     */
    public Optional<Boolean> pending(UUID userId) {
        return jdbc.query("SELECT welcome_was_member FROM users WHERE id = ? AND welcome_done_at IS NULL",
                (rs, n) -> rs.getBoolean(1), userId).stream().findFirst();
    }

    /** La carta sparisce per sempre; la prima volta sola, così l'istante resta quello del primo gesto. */
    public void done(UUID userId) {
        jdbc.update("UPDATE users SET welcome_done_at = now() WHERE id = ? AND welcome_done_at IS NULL", userId);
    }
}
