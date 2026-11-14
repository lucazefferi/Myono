package app.myono.repository;



import app.myono.model.UserAccount;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link UserAccount}.
 *
 * <p>Note that {@code users} is the tenant table itself, not tenant-owned data, so plain
 * {@code findById} is legitimate here — the ArchUnit rule that bans naked {@code findById} applies
 * to tenant-scoped tables (activities, import jobs, chat...), where every lookup must also carry a
 * user id (spec §7.6).
 */
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    /**
     * Looks up an account by email, case-insensitively, matching the {@code lower(email)} unique
     * index so the query uses it.
     */
    @Query("SELECT u FROM UserAccount u WHERE lower(u.email) = lower(:email)")
    Optional<UserAccount> findByEmailIgnoreCase(@Param("email") String email);

    @Query("SELECT count(u) > 0 FROM UserAccount u WHERE lower(u.email) = lower(:email)")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    /**
     * Accounts created after {@code since}, for the platform's ceiling on sign-ups. A scan of the
     * table, which is small and holds one row per person; the ceiling keeps it that way.
     */
    @Query("SELECT count(u) FROM UserAccount u WHERE u.createdAt > :since")
    long countCreatedSince(@Param("since") Instant since);

    /**
     * Opens the AI allowance window - only if none is open at {@code now}.
     *
     * <p>The one writer of the two columns (scan S-101): the entity marks them not updatable, so a
     * save of the account read before the window opened cannot put the old window back. Conditional,
     * so two requests of the same athlete opening it at the same instant open one: the second
     * updates nothing, and reads the first one's with {@link #findAllowanceFrom}.
     *
     * @return 1 when this call opened the window, 0 when one was already open
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE users SET ai_allowance_from = :from, ai_allowance_until = :until
            WHERE id = :id AND (ai_allowance_until IS NULL OR ai_allowance_until <= :now)
            """, nativeQuery = true)
    int openAllowanceWindow(@Param("id") UUID id, @Param("from") java.time.Instant from,
            @Param("until") java.time.Instant until, @Param("now") java.time.Instant now);

    /**
     * Writes the new password hash only over the one that was checked (14/11, revisione del lotto B), and says whether it
     * did. The hashes are computed outside any transaction ({@code UserService.changePassword}); a read of the row and a
     * comparison in Java, under READ COMMITTED, let two changes checked against the same old password both write, and
     * the last one won. Here the second waits on the row, sees the hash the first wrote, and changes nothing.
     *
     * @return 1 when the hash was replaced, 0 when it was no longer the checked one
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "UPDATE users SET password_hash = :replacement WHERE id = :id AND password_hash = :checked",
            nativeQuery = true)
    int replacePasswordHash(@Param("id") UUID id, @Param("checked") String checked,
            @Param("replacement") String replacement);

    /** Where the open window started, as the database holds it - not as a copy in memory remembers it. */
    @Query("SELECT u.aiAllowanceFrom FROM UserAccount u WHERE u.id = :id")
    Optional<java.time.Instant> findAllowanceFrom(@Param("id") UUID id);

    /**
     * Of these accounts, the ones in this state - read by primary key, whatever the table holds.
     * An id that is not returned is an account in another state, or one that no longer exists.
     */
    @Query("SELECT u.id FROM UserAccount u WHERE u.id IN :ids AND u.accountStatus = :status")
    java.util.Set<UUID> findIdsInState(@Param("ids") java.util.Collection<UUID> ids,
            @Param("status") String status);

    /**
     * Deletes the account's row, and says how many went: one, or none when it had already gone.
     *
     * <p>Taglio 9, D8 with the critica, E10 (27/09): two «Elimina l'account» that both passed the
     * password before the first committed both reached the deletion, and the second - after waiting on
     * the row - found none: Hibernate's {@code remove} made that a {@code StaleStateException}, a 500 after a
     * deletion that had worked, and the athlete thought it had not. A counting {@code DELETE} makes it
     * an answer. Every table under {@code users} goes with it by {@code ON DELETE CASCADE}.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = "DELETE FROM users WHERE id = :id", nativeQuery = true)
    int deleteTheAccountRow(@Param("id") UUID id);
}
