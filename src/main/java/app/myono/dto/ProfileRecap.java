package app.myono.dto;

import java.util.List;

/**
 * What a follower sees on another athlete's profile (13/12, Luca: «cliccando immagine profilo di un utente si veda un
 * recap dei suoi ultimi allenamenti [...] Anche dati come età e discipline che fa»): the age, the disciplines they declared,
 * and their newest workouts as the home's folded rows: the sport, the day, the muscle map for the gym and the heart-rate
 * line for the rest (the card's {@code heart}, the home's own preview). No numbers since 13/12 (Luca: «dati troppo
 * specifici»). Never the body, the resting heart, the notes or the coach.
 *
 * @param visible  whether the viewer may see the training at all: a follower can, anybody else sees only the face
 * @param age      the age in years, or null when the birth date is not known
 * @param sports   the declared disciplines, as {@code SportType} names, in the order they were declared
 * @param workouts the newest workouts, newest first, at most {@link #SHOWN}
 * @param more     whether there are older ones behind «Tutti gli allenamenti»
 */
public record ProfileRecap(boolean visible, Integer age, List<String> sports, List<LastSessionCard> workouts,
        boolean more) {

    /** How many workouts the profile shows before «Tutti gli allenamenti». */
    public static final int SHOWN = 5;

    public ProfileRecap {
        sports = List.copyOf(sports);
        workouts = List.copyOf(workouts);
    }

    /** What somebody who does not follow the athlete sees: the face, and nothing of the training. */
    public static ProfileRecap hidden() {
        return new ProfileRecap(false, null, List.of(), List.of(), false);
    }
}
