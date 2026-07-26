package app.koraei.repository;



import app.koraei.model.Activity;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository for {@link Activity}.
 *
 * <p>Every finder takes the user id alongside the activity id. That is a hard rule for
 * tenant-scoped tables (spec §7.6) and an ArchUnit test enforces it: a plain {@code findById} would
 * happily return another athlete's workout to anyone who guessed the identifier, and the whole
 * point is to make that mistake impossible to write by accident rather than something reviewers
 * must remember to catch.
 */
public interface ActivityRepository extends JpaRepository<Activity, UUID> {

    Optional<Activity> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndSourceAndExternalId(UUID userId, String source, String externalId);

    void deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Removes every workout this athlete got from one source.
     *
     * <p>Used when a provider connection is severed: the Strava API Agreement requires all data
     * about an end user to be deleted once they cancel the application's access, so disconnecting
     * has to take the imported activities with it and not only the tokens.
     *
     * <p>Scoped by user *and* source, never by source alone — dropping the tenant here would empty
     * the table for everyone.
     *
     * @return how many were deleted, so the caller can log and report a real number
     */
    long deleteByUserIdAndSource(UUID userId, String source);

    /**
     * Removes one imported workout, identified the way its source names it.
     *
     * <p>Used when a provider says an activity was deleted. The lookup is by external id rather
     * than ours because that is the only identifier the notification carries — and it is scoped by
     * user, so one athlete's deletion can never reach another's row even if two accounts somehow
     * shared an external id.
     *
     * @return how many were deleted: zero is normal, for an activity we never imported
     */
    long deleteByUserIdAndSourceAndExternalId(UUID userId, String source, String externalId);
}
