package app.hybrx.dto;

import java.util.UUID;

import app.hybrx.model.TrainingPlanBlock;

/**
 * Una ripetuta di un blocco come il tracker la disegna (V154): il tempo, la distanza e il recupero scritti, in secondi e
 * metri, e la spunta.
 *
 * @param lap  il giro dell'orologio da cui viene il tempo (V156, «G4» accanto al numero), o null se l'ha scritto l'atleta
 * @param plan il piano della sua serie (V157), o null: allora vale quello del blocco ({@link WorkoutBlockLogView#planOf})
 */
public record WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
        boolean completed, boolean added, Integer lap, TrainingPlanBlock.SetPlan plan) {

    /** Senza un piano suo: le ripetute di prima delle serie, e le viste costruite nelle prove. */
    public WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
            boolean completed, boolean added, Integer lap) {
        this(id, number, timeS, distanceM, recoveryS, completed, added, lap, null);
    }

    /** Senza il giro: le ripetute scritte a mano, e le viste costruite prima dei giri dell'orologio, nelle prove. */
    public WorkoutBlockRepView(UUID id, int number, Integer timeS, Integer distanceM, Integer recoveryS,
            boolean completed, boolean added) {
        this(id, number, timeS, distanceM, recoveryS, completed, added, null);
    }
}
