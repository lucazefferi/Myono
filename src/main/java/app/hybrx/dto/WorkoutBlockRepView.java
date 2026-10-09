package app.hybrx.dto;

import java.util.UUID;

/**
 * Una ripetuta di un blocco come il tracker la disegna (V154): il tempo, la distanza e il recupero scritti, in secondi e
 * metri, e la spunta. Il piano sta sul blocco ({@link WorkoutBlockLogView}).
 *
 * @param lap il giro dell'orologio da cui viene il tempo (V156, «G4» accanto al numero), o null se l'ha scritto l'atleta
 */
public record WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
        boolean completed, boolean added, Integer lap) {

    /** Senza il giro: le ripetute scritte a mano, e le viste costruite prima dei giri dell'orologio, nelle prove. */
    public WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
            boolean completed, boolean added) {
        this(id, number, timeS, distanceM, recoveryS, completed, added, null);
    }
}
