package app.hybrx.dto;

import java.util.UUID;

/**
 * Una ripetuta di un blocco come il tracker la disegna (V154): il tempo, la distanza e il recupero scritti, in secondi e
 * metri, e la spunta. Il piano sta sul blocco ({@link WorkoutBlockLogView}).
 */
public record WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
        boolean completed, boolean added) {
}
