package app.hybrx.repository;



import app.hybrx.model.UserAccount;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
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
     * Of these accounts, the ones in this state - read by primary key, whatever the table holds.
     * An id that is not returned is an account in another state, or one that no longer exists.
     */
    @Query("SELECT u.id FROM UserAccount u WHERE u.id IN :ids AND u.accountStatus = :status")
    java.util.Set<UUID> findIdsInState(@Param("ids") java.util.Collection<UUID> ids,
            @Param("status") String status);
}
