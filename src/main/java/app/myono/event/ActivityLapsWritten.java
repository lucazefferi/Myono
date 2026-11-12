package app.myono.event;

import java.util.UUID;

/**
 * I giri di un allenamento sono arrivati dopo l'allenamento (09/10): dal telefono, che li scrive in fondo al lotto
 * (fino al 19/10 anche da Strava). Lo ascolta
 * chi li usa per una seduta a blocchi ({@code WatchLaps}); il {@code .FIT} li scrive prima dell'evento dell'allenamento e
 * non ne ha bisogno.
 */
public record ActivityLapsWritten(UUID userId, UUID activityId) {
}
