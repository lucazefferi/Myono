package app.myono.service;

import java.util.Set;

import app.myono.model.Experience;
import app.myono.model.GymFocus;
import app.myono.model.SportType;

/**
 * The method a week of gym cards follows, chosen by Java from the athlete's level in the gym, their goal, the minutes of a
 * session and the other sports they train, as the gym module's table says (MODULO-PALESTRA §11; 21/12, Luca: «stessa logica
 * deve esserci anche in palestra»). Said to the coach before the cards are designed, and shown in «Cosa ho capito».
 */
public enum GymMethod {

    /** L0-L1, coming back, over 60: simple progression, full body, the easy variants. */
    LINEAR("SIMPLE PROGRESSION - full body, unless another rule keeps the legs out of a card, never out of the week; the same movements come back"
            + " in the week (a press, a row, a hinge), each card with its own easy variant; reps climb to the top of the range"
            + " before the load."),

    /** Another endurance sport: concurrent training. */
    CONCURRENT("CONCURRENT - they train an endurance sport too. The legs, in one or two cards of the week, never in none: few heavy"
            + " fundamentals, 3-4 x 4-6, far from failure (2-4 in reserve), and what that sport needs, the quadriceps as much as"
            + " the glutes and the hamstrings. The upper body as for who only trains in the gym, by the goal they chose: chest,"
            + " back, shoulders and arms, at least as many exercises in the week as the legs."),

    /** Short sessions: antagonist supersets. */
    SUPERSETS("ANTAGONIST SUPERSETS - the session is short: pair a push with a pull (bench and row), one after the other,"
            + " with the rest after the pair, and say so in the note of the first."),

    /** L3+ who want strength: blocks, this one a strength block. */
    BLOCKS("BLOCKS - this is a strength block: low ranges and the most specific variants on the main lifts, a close variant"
            + " of the same lift when it comes back in the week, few accessories."),

    /** L2-L3 for mass, and the default from a year of practice: daily undulating. */
    UNDULATING("DAILY UNDULATING - the same movement with a different range in two cards of the week (for example"
            + " 4 x 4-6 in one and 3 x 8-12 in the other), with the variants changing between them.");

    /** Up to this many minutes a session is short, and trains in supersets. */
    static final int SHORT_SESSION = 45;

    /** The sports that make the gym concurrent training. */
    static final Set<SportType> ENDURANCE = Set.of(SportType.RUNNING, SportType.TRAIL, SportType.CYCLING,
            SportType.SWIMMING, SportType.HYROX, SportType.OCR);

    /** The ones of them that load the legs: with one the legs are in few cards of the week ({@link GymCardCheck}, 23/12). */
    static final Set<SportType> OF_THE_LEGS = ENDURANCE.stream().filter(sport -> sport != SportType.SWIMMING)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    private final String instruction;

    GymMethod(String instruction) {
        this.instruction = instruction;
    }

    /** The message key of the line in «Cosa ho capito». */
    public String key() {
        return "trainingPlan.method.gym." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** What the coach is told, before the cards. */
    String promptLine() {
        return "\nTHE METHOD Myono chose for these cards (the gym module's table of methods, from their level, goal,"
                + " time and sports) - build the cards by it, inside the rules: " + instruction + "\n";
    }

    /**
     * The method for this athlete.
     *
     * @param band      how long they have been in the gym, or null when not said
     * @param focus     what the cards are for
     * @param minutes   how long a session lasts
     * @param sports    the other disciplines they train
     * @param over60    whether they are 60 or older
     */
    public static GymMethod of(Experience band, GymFocus focus, int minutes, Set<SportType> sports, boolean over60) {
        if (band == null || band.isNew() || focus == GymFocus.COMING_BACK || over60) {
            return LINEAR;
        }
        if (focus == GymFocus.CONDITIONING || (sports != null && sports.stream().anyMatch(ENDURANCE::contains))) {
            return CONCURRENT;
        }
        if (minutes <= SHORT_SESSION) {
            return SUPERSETS;
        }
        if (focus == GymFocus.STRENGTH && (band == Experience.TWO_TO_FOUR || band == Experience.OVER_FIVE)) {
            return BLOCKS;
        }
        return UNDULATING;
    }
}
