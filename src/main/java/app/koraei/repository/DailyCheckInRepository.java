package app.koraei.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import app.koraei.model.DailyCheckIn;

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
                :feedback,
                NOW(),
                NOW())
            ON CONFLICT (user_id, check_in_date) DO UPDATE SET
                sleep_quality = EXCLUDED.sleep_quality,
                fatigue_level = EXCLUDED.fatigue_level,
                soreness_level = EXCLUDED.soreness_level,
                stress_level = EXCLUDED.stress_level,
                motivation_level = EXCLUDED.motivation_level,
                soreness_areas_mask = EXCLUDED.soreness_areas_mask,
                feedback = EXCLUDED.feedback,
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
            @Param("areasMask") int areasMask,
            @Param("feedback") String feedback);

    /** Backward-compatible boundary for callers that do not carry optional feedback. */
    default int upsert(
            UUID userId,
            LocalDate day,
            int sleepQuality,
            int fatigueLevel,
            int sorenessLevel,
            int stressLevel,
            int motivationLevel,
            int areasMask) {
        return upsert(
                userId,
                day,
                sleepQuality,
                fatigueLevel,
                sorenessLevel,
                stressLevel,
                motivationLevel,
                areasMask,
                null);
    }
}
