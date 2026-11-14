package app.myono.repository;

import app.myono.model.NutritionEntry;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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

    /**
     * A span of days, oldest last: one query behind the seven-day history.
     *
     * <p>The rows rather than SQL sums, deliberately. {@code NutritionDay} already knows how to total
     * a day's entries treating a missing macro as unknown, and a second implementation in SQL is how
     * the history and the card come to print different numbers for the same day. Seven days is at
     * most a few hundred short rows.
     */
    List<NutritionEntry> findByUserIdAndLoggedOnBetweenOrderByLoggedOnDesc(
            UUID userId, LocalDate from, LocalDate to);

    /**
     * The last time this athlete logged this exact thing, if they ever did.
     *
     * <p>What makes a repeated meal free. The key is a normalised form of what they typed, so
     * "100g di pasta al ragu" and "100 G  DI PASTA AL RAGU" are the same question — and it is scoped
     * to one athlete, which is not an optimisation but the rule: one athlete's food diary is never
     * read to answer another's.
     *
     * <p>Only entries with calories on them can serve: an entry whose numbers are all null would be
     * "reused" into a row that says nothing.
     */
    @Query("""
            select e from NutritionEntry e
            where e.userId = :userId and e.descriptionKey = :key and e.kcal is not null
            order by e.createdAt desc
            limit 1
            """)
    Optional<NutritionEntry> lastMatching(UUID userId, String key);

    Optional<NutritionEntry> findByIdAndUserId(UUID id, UUID userId);

    /**
     * Quando e' stato registrato l'ultimo pasto dei giorni da {@code from} a {@code to}, o null: il parere del cibo
     * scritto prima non si mostra piu' (DashboardCommentService.stored). L'ora in cui e' stato scritto, non il giorno su
     * cui va: dal 14/11 un pasto si registra anche su un giorno passato, e il parere che leggeva quel giorno non lo
     * descrive piu'. Un solo valore, sull'indice (user_id, logged_on, created_at).
     */
    @Query("""
            select max(e.createdAt) from NutritionEntry e
            where e.userId = :userId and e.loggedOn between :from and :to
            """)
    java.time.Instant lastLoggedBetween(UUID userId, LocalDate from, LocalDate to);
}
