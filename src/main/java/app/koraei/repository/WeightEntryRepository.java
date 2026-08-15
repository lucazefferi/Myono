package app.koraei.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import app.koraei.model.WeightEntry;

/**
 * One athlete's weigh-ins.
 *
 * <p>Every finder carries the tenant id, like the rest of them: there is no way to read a weight
 * without having proved whose it is (spec §7.6). Here the id is half the primary key, so the rule
 * costs nothing — a naked {@code findById} would need the day as well and would still be safe, and it
 * is left out anyway so the shape of this interface matches every other one.
 */
public interface WeightEntryRepository extends JpaRepository<WeightEntry, WeightEntry.Key> {

    /** Today's reading, when there is one — the row a new weigh-in replaces. */
    Optional<WeightEntry> findByKeyUserIdAndKeyWeighedOn(UUID userId, LocalDate day);

    /** A span, newest first: the chart and the trend both read this. */
    List<WeightEntry> findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
            UUID userId, LocalDate from);

    /** The latest reading whatever its date, for an athlete who has not weighed in for months. */
    Optional<WeightEntry> findFirstByKeyUserIdOrderByKeyWeighedOnDesc(UUID userId);

    /** Everything, for the data export and the account deletion. */
    List<WeightEntry> findByKeyUserIdOrderByKeyWeighedOnDesc(UUID userId);
}
