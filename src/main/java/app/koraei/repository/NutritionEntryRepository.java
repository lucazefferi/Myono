package app.koraei.repository;

import app.koraei.model.NutritionEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * One athlete's logged meals.
 *
 * <p>Every finder takes the tenant id — there is deliberately no way to fetch an entry by its id
 * alone, which is what makes it impossible to read or delete somebody else's meal without having
 * proved who is asking (spec §7.6).
 */
public interface NutritionEntryRepository extends JpaRepository<NutritionEntry, UUID> {

    /** One day, newest first: the only read the card makes. */
    List<NutritionEntry> findByUserIdAndLoggedOnOrderByCreatedAtDesc(UUID userId, LocalDate day);

    /** How many entries the athlete has logged today, for the per-day ceiling. */
    long countByUserIdAndLoggedOn(UUID userId, LocalDate day);

    Optional<NutritionEntry> findByIdAndUserId(UUID id, UUID userId);
}
