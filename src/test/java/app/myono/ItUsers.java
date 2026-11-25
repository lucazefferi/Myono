package app.myono;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * L'unico modo in cui una prova d'integrazione scrive un utente nel database.
 *
 * <p><b>S-002.</b> Due IT scrivevano l'utente a mano senza {@code health_consent_at}, che è
 * {@code NOT NULL} da V1: fallivano sull'INSERT, prima della query che dovevano provare, e la CI è
 * rimasta rossa per settimane. La correzione del 500 NUMERIC è arrivata in produzione senza la prova
 * su PostgreSQL che il suo commit dichiarava. Un costruttore solo vuol dire che la prossima colonna
 * obbligatoria si aggiunge qui, una volta, e {@code EveryItUsesTheOneUserBuilderTest} rifiuta un
 * INSERT scritto a mano altrove.
 */
public final class ItUsers {

    private ItUsers() {
    }

    /**
     * Un atleta abilitato e con il consenso dato, con un'email unica.
     *
     * <p>Abilitato davvero, {@code ACTIVE}: il default della colonna è {@code PENDING}, e il javadoc
     * lo diceva senza che fosse vero. Contava poco finché nessuna query guardava lo stato; da quando
     * i lavori della notte girano solo sugli account attivi (scan, giro 3, S-171) un atleta
     * {@code PENDING} è uno che la notte non vede.
     */
    public static UUID insert(JdbcTemplate jdbc, String tag) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, display_name, health_consent_at,
                                   account_status, created_at)
                VALUES (?, ?, 'x', 'Atleta', now(), 'ACTIVE', now())
                """, id, tag + "-" + id + "@example.com");
        return id;
    }

    /**
     * Lo stesso atleta, sul Pro: un piano verso una gara è del Pro ({@code PlanFeatures}; del Premium fino al 24/11, che la
     * V250 ha tolto), e un atleta scritto da {@link #insert} è sul Gratuito, il default della colonna. Per le IT che creano un
     * piano gara.
     */
    public static UUID pro(JdbcTemplate jdbc, String tag) {
        UUID id = insert(jdbc, tag);
        jdbc.update("UPDATE users SET plan = 'PRO' WHERE id = ?", id);
        return id;
    }
}
