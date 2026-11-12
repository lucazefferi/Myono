package app.myono.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Una scheda e l'inizio della sua seduta finita piu' recente: una riga di {@code WorkoutSessionRepository.lastDoneByPlan},
 * per «Scegli la scheda» (23/10).
 */
public record PlanLastDone(UUID planId, Instant startedAt) {
}
