package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.PushPlatform;

/**
 * I telefoni a cui Myono manda le notifiche dei messaggi del coach (V258, 27/11), e l'interruttore dell'atleta.
 *
 * <p><b>Un codice, un telefono, un atleta.</b> Il codice che Apple o Google danno all'app è unico nella tabella: se sullo
 * stesso telefono entra un altro atleta, la riga passa a lui ({@link #register}). Così nessuno riceve i messaggi di un
 * altro, anche quando l'uscita del primo non ha tolto il telefono. Ogni lettura e ogni cancellazione nomina l'atleta, tranne
 * quella che toglie un codice che Apple o Google dicono non più valido ({@link #forgetToken}): quel codice non è più di
 * nessuno.
 */
@Repository
public class PushDeviceRepository {

    /** I telefoni di un atleta, al più: il sesto toglie quello visto meno di recente. */
    public static final int MOST_DEVICES = 5;

    /** Un telefono a cui mandare. */
    public record Device(PushPlatform platform, String token) {
    }

    private final JdbcTemplate jdbc;

    public PushDeviceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Registra il telefono per l'atleta, o lo passa a lui se era di un altro, e tiene al più {@value #MOST_DEVICES}
     * telefoni per atleta. Due richieste insieme non fanno due righe: lo dice l'indice unico (ON CONFLICT).
     */
    @Transactional
    public void register(UUID userId, PushPlatform platform, String token, UUID id) {
        jdbc.update("""
                INSERT INTO push_devices (id, user_id, platform, token)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (token) DO UPDATE
                   SET user_id = EXCLUDED.user_id, platform = EXCLUDED.platform, last_seen_at = now()
                """, id, userId, platform.name(), token);
        jdbc.update("""
                DELETE FROM push_devices
                 WHERE user_id = ?
                   AND id NOT IN (SELECT id FROM push_devices WHERE user_id = ?
                                  ORDER BY last_seen_at DESC, id LIMIT ?)
                """, userId, userId, MOST_DEVICES);
    }

    /** I telefoni dell'atleta, solo se l'interruttore è acceso: spento, nessuno. */
    public List<Device> devicesOf(UUID userId) {
        return jdbc.query("""
                SELECT d.platform, d.token
                  FROM push_devices d
                 WHERE d.user_id = ?
                   AND EXISTS (SELECT 1 FROM users u WHERE u.id = ? AND u.coach_push)
                 ORDER BY d.last_seen_at DESC, d.id
                 LIMIT ?
                """, (rs, row) -> new Device(PushPlatform.valueOf(rs.getString("platform")), rs.getString("token")),
                userId, userId, MOST_DEVICES);
    }

    /**
     * Gli atleti con almeno un telefono di una di queste piattaforme e l'interruttore acceso, con l'account attivo, con una
     * query sola (08/12, {@code CoachNudgeRound}): quelli per cui un messaggio del coach scritto con l'app chiusa diventa una
     * notifica. Un account sospeso tiene i telefoni, e qui non entra (come in {@code findEngagedSince}, S-171). Al più
     * {@code most}, i telefoni visti più di recente prima.
     */
    public List<UUID> athletesWithPush(Collection<PushPlatform> platforms, int most) {
        if (platforms.isEmpty()) {
            return List.of();
        }
        String[] names = platforms.stream().map(PushPlatform::name).toArray(String[]::new);
        return jdbc.queryForList("""
                SELECT d.user_id
                  FROM push_devices d
                 WHERE d.platform = ANY(CAST(? AS text[]))
                   AND EXISTS (SELECT 1 FROM users u
                                WHERE u.id = d.user_id AND u.coach_push AND u.account_status = 'ACTIVE')
                 GROUP BY d.user_id
                 ORDER BY max(d.last_seen_at) DESC, d.user_id
                 LIMIT ?
                """, UUID.class, names, most);
    }

    /** Toglie il telefono di questo atleta (l'uscita, o la pagina che lo chiede); un codice di un altro non si tocca. */
    public void forget(UUID userId, String token) {
        jdbc.update("DELETE FROM push_devices WHERE user_id = ? AND token = ?", userId, token);
    }

    /** Toglie un codice che Apple o Google dicono non più valido: non è più di nessuno. */
    public void forgetToken(String token) {
        jdbc.update("DELETE FROM push_devices WHERE token = ?", token);
    }

    /** Se l'interruttore dell'atleta è acceso. */
    public boolean switchedOn(UUID userId) {
        return !jdbc.queryForList("SELECT coach_push FROM users WHERE id = ? AND coach_push", Boolean.class, userId)
                .isEmpty();
    }

    /** Toglie tutti i telefoni dell'atleta, con l'interruttore com'è: chi ha cambiato la password li richiede aprendo l'app. */
    public void forgetAll(UUID userId) {
        jdbc.update("DELETE FROM push_devices WHERE user_id = ?", userId);
    }

    /** Accende o spegne l'interruttore; spento, i telefoni dell'atleta se ne vanno tutti. */
    @Transactional
    public void switchTo(UUID userId, boolean on) {
        jdbc.update("UPDATE users SET coach_push = ? WHERE id = ?", on, userId);
        if (!on) {
            jdbc.update("DELETE FROM push_devices WHERE user_id = ?", userId);
        }
    }

    /**
     * La pulizia della notte, a fette: i telefoni che non hanno aperto l'app da prima di {@code before}.
     *
     * @return quante righe sono andate, per sapere se c'è un'altra fetta
     */
    public int forgetSilentSince(Instant before, int slice) {
        return jdbc.update("""
                DELETE FROM push_devices
                 WHERE id IN (SELECT id FROM push_devices WHERE last_seen_at < ? ORDER BY last_seen_at LIMIT ?)
                """, Timestamp.from(before), slice);
    }
}
