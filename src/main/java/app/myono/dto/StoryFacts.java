package app.myono.dto;

import java.util.UUID;

/**
 * The handful of figures a shareable card puts on a photograph, for one workout of either kind.
 *
 * <p>Deliberately not {@link ActivityDetail} and deliberately not {@link WorkoutSessionView}. Those
 * two are what a <em>page</em> reads: the first carries power, cadence, elevation and the
 * heart-rate zones; the second carries every set of every exercise with its notes. A card shows at
 * most four numbers, and loading a whole set log in order to print "24" is the kind of slowness
 * that only shows up on the account that has been training for a year.
 *
 * <p>Nulls are expected rather than exceptional: a gym session has no pace, a walk may have no
 * calories, and the card draws the columns it actually has.
 *
 * @param activityId       the workout the card is about, whichever id arrived: a row of the history passes the id of
 *                         the session behind it, and a record belongs to the workout (10/10)
 * @param gym              which of the two kinds this is, and therefore which figures the card
 *                         shows — a gym session gets time, sets and the volume it lifted,
 *                         everything else gets distance, time and pace, and the calories in the
 *                         column one of those leaves free (15/11). A session of another sport
 *                         - a live run, a block schedule - is everything else (10/10)
 * @param distanceMeters   distance, where the workout has one
 * @param durationSeconds  elapsed seconds, pauses included: the figure the athlete watched climb
 * @param paceSecondsPerKm the <b>measured</b> average pace, never distance divided by duration. The
 *                         duration above is elapsed and the pace is measured moving, so that
 *                         division produces a figure that appears nowhere else in the application —
 *                         it once told an athlete they had raced at 5:11 when they had run 4:49
 * @param calories         energy spent; present for a gym session too, because finishing a workout
 *                         in the application writes a companion activity row carrying an estimate
 *                         (see {@code InAppWorkoutHistory})
 * @param setsDone         sets actually completed, gym only
 * @param exercisesDone    the exercises with at least one completed set, gym only: the Racing card says them (22/12)
 * @param volumeKg         the volume («Tonnellaggio» on the cards until 22/12): as read, reps × load on the ticked sets
 *                         only, rounded to the kilo; {@code StoryCardService} puts the muscle map's volume in its place
 *                         when the workout has a map (23/12). Zero for whatever is not a session, and zero is not a column
 */
public record StoryFacts(
        UUID activityId,
        boolean gym,
        Double distanceMeters,
        Integer durationSeconds,
        Double paceSecondsPerKm,
        Integer calories,
        Integer setsDone,
        Integer exercisesDone,
        Integer volumeKg) {

    /** The same facts with another volume: the muscle map's, when the workout has one. */
    public StoryFacts withVolume(Integer kilos) {
        return new StoryFacts(activityId, gym, distanceMeters, durationSeconds, paceSecondsPerKm, calories, setsDone,
                exercisesDone, kilos);
    }
}
