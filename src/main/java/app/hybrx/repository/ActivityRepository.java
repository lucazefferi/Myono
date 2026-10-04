package app.hybrx.repository;



import app.hybrx.model.Activity;
import app.hybrx.model.WorkoutEffectiveness;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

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

    /**
     * Writes the coach's grade for one workout.
     *
     * <p>One column, by id and user. The alternative was loading the row, setting the field and
     * saving it back, which for a detached entity writes every column — so a Strava re-sync that
     * corrected the distance a moment earlier would be quietly undone by a grade arriving late.
     *
     * <p>Transactional here rather than at the caller: the caller deliberately does not hold a
     * transaction across the model call, and a self-invoked {@code @Transactional} method would not
     * be proxied at all.
     *
     * @return 1 when the row was this athlete's and was updated, 0 otherwise
     */
    @Transactional
    @Modifying
    @Query("update Activity a set a.effectiveness = :grade where a.id = :id and a.userId = :userId")
    int recordEffectiveness(@Param("id") UUID id, @Param("userId") UUID userId,
            @Param("grade") WorkoutEffectiveness grade);

    boolean existsByUserIdAndSourceAndExternalId(UUID userId, String source, String externalId);

    /**
     * The companion row for one in-app session, when there is one.
     *
     * <p>Needed to move it: correcting when a session happened has to move the activity built from
     * it, or the workout history and the gym history disagree about the same training. Derived
     * rather than written by hand, so Hibernate validates it at startup instead of at the moment an
     * athlete presses the button.
     */
    java.util.Optional<Activity> findByUserIdAndSourceAndExternalId(
            UUID userId, String source, String externalId);

    /**
     * Whether this provider record was folded into an activity before V88.
     *
     * <p>Only for rows of that time: a merge then kept the second source's id in
     * {@code merged_external_id}. Since V88 a merge is a row of {@code activity_sources}, which the
     * common write ({@code ActivityService}) finds by provider and id before creating anything, and
     * nothing writes this column but a NULL (scan S-021, S-164; giro 5).
     */
    boolean existsByUserIdAndMergedExternalId(UUID userId, String mergedExternalId);

    /**
     * The athlete's activities that started inside a window, oldest first.
     *
     * <p>For the merge that folds two recordings of one workout into a single row. The window is the
     * caller's, because how close counts as "the same session" is a judgement about training, not
     * about storage.
     *
     * <p>Ordered by start time and <em>not</em> by distance from the target instant, which is what
     * this tried to do first: {@code order by abs(extract(epoch from (a.startTime - :around)))} is
     * SQL, not JPQL. Hibernate validates every {@code @Query} while the context is being built, so an
     * invalid one is not a failing query at runtime — it is an application that does not start. It
     * did not start, in production, and no unit test could have said so because they all mock this
     * interface. Picking the nearest candidate is arithmetic and belongs in Java, where it is
     * testable without a database.
     */
    List<Activity> findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
            UUID userId, Instant from, Instant to);

    /**
     * A handful of the athlete's workouts by id, in one read.
     *
     * <p>For the agenda, which shows what was actually recorded beside what was planned: a week of
     * closed sessions each carry the id of the workout that closed them, and looking those up one at
     * a time is a query per row on a page whose whole job is to be scanned. And for the recent imports,
     * which print the day of each imported workout beside the day of its upload.
     *
     * <p>The tenant is in the signature, as everywhere in this package (spec §7.6). {@code
     * findAllById} would answer the same question and would happily return another athlete's
     * workout to anyone who could get an id into the list.
     */
    List<Activity> findByUserIdAndIdIn(UUID userId, java.util.Collection<UUID> ids);

    void deleteByIdAndUserId(UUID id, UUID userId);

    /**
     * Several of this athlete's workouts in one statement, their telemetry and observations going by
     * the cascade. Not the derived {@code deleteBy...}, which reads every row before deleting it: the
     * withdrawal of a whole source is the caller, and that was one read and one delete per workout
     * (scan, giro 4, S-196).
     */
    @Modifying
    @Query("delete from Activity a where a.userId = :userId and a.id in :ids")
    int deleteOwned(@Param("userId") UUID userId, @Param("ids") java.util.Collection<UUID> ids);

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
