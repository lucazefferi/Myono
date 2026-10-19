package app.hybrx.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Una serie di un esercizio che in una seduta finita ha preso il posto di una voce della scheda (19/10): una riga di
 * {@code WorkoutSessionRepository#pastSwapsOfPlan}. Chi le legge le raggruppa per voce e per esercizio, e tiene la seduta
 * più recente ({@code WorkoutSessionService#pastSwaps}).
 */
public record PastSwapSet(UUID planExerciseId, String exerciseName, String catalogId, UUID sessionId,
        Instant startedAt, UUID exerciseLogId, short position, String reps, BigDecimal weightKg, Short restSeconds,
        boolean completed) {
}
