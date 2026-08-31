package app.hybrx.repository;

import app.hybrx.model.BetaAccess;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The closed beta's list of addresses.
 *
 * <p>Every lookup is by the normalised address — see {@link BetaAccess#normalise} — so there is no
 * "ignore case" variant here on purpose: a caller that has not normalised is a caller that would ask
 * the wrong question, and a second method would let it.
 */
public interface BetaAccessRepository extends JpaRepository<BetaAccess, UUID> {

    Optional<BetaAccess> findByEmail(String email);

    void deleteByEmail(String email);
}
