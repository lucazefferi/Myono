package app.hybrx.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import app.hybrx.model.DailyCheckIn;

/** Persistence boundary for one mutable check-up per athlete-local waking day. */
public interface DailyCheckInRepository extends Repository<DailyCheckIn, DailyCheckIn.Key> {

    Optional<DailyCheckIn> findByKeyUserIdAndKeyCheckInDate(UUID userId, LocalDate checkInDate);

    @Query(value = """
            SELECT *
            FROM daily_check_ins
            WHERE user_id = :userId
              AND check_in_date BETWEEN :startDate AND :endDate
            ORDER BY check_in_date ASC
            """, nativeQuery = true)
    List<DailyCheckIn> findHistory(
            @Param("userId") UUID userId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query(value = """
            SELECT *
            FROM daily_check_ins
            WHERE user_id = :userId
            ORDER BY updated_at DESC, check_in_date DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<DailyCheckIn> findLatestByUserId(@Param("userId") UUID userId);

    /**
     * Writes the five ratings and the areas of one day: the row for a new day, the numbers of an
     * existing one. <b>Not the words</b>: a new row starts without them and an existing one keeps its
     * own, and {@link #writeFeedback} writes them under the lock this statement takes (taglio 7, D9 b).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO daily_check_ins (
                user_id,
                check_in_date,
                sleep_quality,
                fatigue_level,
                soreness_level,
                stress_level,
                motivation_level,
                soreness_areas_mask,
                feedback,
                created_at,
                updated_at)
            VALUES (
                :userId,
                :day,
                CAST(:sleepQuality AS smallint),
                CAST(:fatigueLevel AS smallint),
                CAST(:sorenessLevel AS smallint),
                CAST(:stressLevel AS smallint),
                CAST(:motivationLevel AS smallint),
                :areasMask,
                NULL,
                NOW(),
                NOW())
            ON CONFLICT (user_id, check_in_date) DO UPDATE SET
                sleep_quality = EXCLUDED.sleep_quality,
                fatigue_level = EXCLUDED.fatigue_level,
                soreness_level = EXCLUDED.soreness_level,
                stress_level = EXCLUDED.stress_level,
                motivation_level = EXCLUDED.motivation_level,
                soreness_areas_mask = EXCLUDED.soreness_areas_mask,
                updated_at = NOW()
            """, nativeQuery = true)
    int upsert(
            @Param("userId") UUID userId,
            @Param("day") LocalDate day,
            @Param("sleepQuality") int sleepQuality,
            @Param("fatigueLevel") int fatigueLevel,
            @Param("sorenessLevel") int sorenessLevel,
            @Param("stressLevel") int stressLevel,
            @Param("motivationLevel") int motivationLevel,
            @Param("areasMask") int areasMask);

    /**
     * The athlete's words for one day, <b>only when they are not the ones already there</b>: the
     * number of rows changed says whether there is anything new to read for notes.
     *
     * <p>After {@link #upsert}, in the same transaction: the row is locked, so a second save of the
     * same words - a double tap without the script, two tabs - waits for the first to commit and then
     * changes nothing. Reading the row before the upsert did not hold: in READ COMMITTED two
     * overlapping saves both read the old row, and both paid (critica del server al piano, E3).
     * {@code CAST} because a null parameter has no type PostgreSQL can infer.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE daily_check_ins
            SET feedback = CAST(:feedback AS text), updated_at = NOW()
            WHERE user_id = :userId
              AND check_in_date = :day
              AND feedback IS DISTINCT FROM CAST(:feedback AS text)
            """, nativeQuery = true)
    int writeFeedback(@Param("userId") UUID userId, @Param("day") LocalDate day,
            @Param("feedback") String feedback);
}
