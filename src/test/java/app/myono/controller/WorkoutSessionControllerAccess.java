package app.myono.controller;

import org.springframework.ui.Model;

/** The package-private helpers of {@link WorkoutSessionController}, for the tests in other packages. */
public final class WorkoutSessionControllerAccess {

    private WorkoutSessionControllerAccess() {
    }

    public static void openMuscleMap(Model model, String mappa) {
        WorkoutSessionController.openMuscleMap(model, mappa);
    }
}
