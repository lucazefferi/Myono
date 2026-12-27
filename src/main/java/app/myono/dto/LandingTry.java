package app.myono.dto;

import java.util.List;

/**
 * The card of the home that a visitor tries on the landing (27/12, the mock Luca approved: «Fai tutto ora»): how the night went, how
 * the calves are, and the ring, today's session and the silhouette answer as they do in the app. The answers are counted by
 * {@code LandingTryout} with the rules of the app, so the site cannot promise what the app does not do.
 *
 * @param figure  the silhouette: what yesterday's gym left on the arms, and the calves as the app draws a pain
 * @param answers one for each pair of night and calves, the first pair first
 */
public record LandingTry(RecoveryFigure figure, List<Answer> answers) {

    public LandingTry {
        answers = List.copyOf(answers);
    }

    /** How the night went: the name is the suffix of its words. */
    public enum Night { FULL, SHORT, SHORTER }

    /** How the calves are, with the number of the pain. */
    public enum Calves {
        FINE(0), SORE(4), HURTING(7);

        private final int pain;

        Calves(int pain) {
            this.pain = pain;
        }

        public int pain() {
            return pain;
        }
    }

    /**
     * What the card says for one pair.
     *
     * @param band    the band of the condition, as the home names it ({@code ready}, {@code good}, {@code caution})
     * @param points  what the night alone took off the condition
     * @param repeats how many of the intervals are left; 0 when the session is skipped
     * @param minutes how long the session is; 0 when it is skipped
     */
    public record Answer(Night night, Calves calves, int score, String band, int points, int repeats, int minutes) {

        public boolean rest() {
            return repeats == 0;
        }

        /** The suffix of what «Myono dice» says: the calves speak first, then the night. */
        public String says() {
            return calves == Calves.FINE ? "night." + night : "calves." + calves;
        }
    }

    /** What the page shows before anybody touches it. */
    public Answer first() {
        return answers.get(0);
    }

    /** The ring of that first answer: no other answer is higher, so the script only puts lights out. */
    public ConditionDial dial() {
        return new ConditionDial(first().score());
    }

    public Night[] nights() {
        return Night.values();
    }

    public Calves[] pains() {
        return Calves.values();
    }
}
