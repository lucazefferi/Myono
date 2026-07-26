package app.koraei.activity.repository;

import app.koraei.activity.model.Activity;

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
}
