package app.myono.dto;

/**
 * The three questions asked before anything is written for an athlete.
 *
 * <p>Asked for in these words: <i>"quando chiedo di crearmi una scheda, un piano alimentare o un
 * piano di allenamento deve SEMPRE esserci tre fasi: 1 campo reale per descrivere che obiettivi hai
 * (domanda del coach 'cosa vorresti ottenere?'), 2 'hai infortuni pregressi o in atto o limitazioni
 * di qualche tipo?' per definire che esercizi dare, 3 'soffro di patologie alimentari, metaboliche,
 * insuliniche o allergie' (importantissimo campo allergie, non vogliamo conseguenze legali per una
 * dieta fatta male)"</i>.
 *
 * <p>All three generators used to work from the profile, the goals and the training history, and
 * nothing else. An injury or an allergy reached them only if the athlete had happened to write it in
 * a note at some point — so a plan could be produced for somebody who had never once been asked
 * whether there was anything about their body or their diet that ought to change it. For a schedule
 * that is a bad plan. For food it is a plan that can put somebody in hospital.
 *
 * <p>The same three answers serve all three surfaces, because they are facts about the athlete and
 * not about one request: a shoulder that will not take an overhead press is the same shoulder whether
 * what is being asked for is a gym schedule, a running week or a day of meals. They are shown
 * pre-filled every time and confirmed rather than retyped — <i>sempre</i> means the questions are
 * always in front of the athlete, not that the answers have to be typed again from nothing.
 *
 * @param intent          what they want out of this plan, in their words
 * @param limitations     injuries past or present, and anything else that rules an exercise out
 * @param dietConditions  food, metabolic or insulin conditions, and above all allergies
 * @param noDietConditions the athlete stating outright that there is nothing to declare about food.
 *     Not the same as an empty {@code dietConditions}, and the distinction is the point: a blank
 *     field is a question nobody answered, and no food plan may be written on the assumption that
 *     silence means "no allergies"
 */
public record AthleteIntake(
        String intent, String limitations, String dietConditions, boolean noDietConditions) implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    /** Longest answer accepted. Long enough for a real history, short enough to bound the prompt. */
    public static final int MAX_LENGTH = TextLimits.INTAKE_TEXT;

    /** Nothing declared and nothing waved away: the state a brand-new account is in. */
    public static AthleteIntake empty() {
        return new AthleteIntake(null, null, null, false);
    }

    /**
     * Whether question 3 has an answer of any kind.
     *
     * <p>Either something written or the explicit "nothing to declare". This is what the food plan
     * refuses to proceed without, and the only place in this application where an empty box stops
     * somebody: a plan for a coeliac written by an application that never asked is the one mistake
     * here with a consequence outside the screen.
     */
    public boolean hasAnsweredAboutFood() {
        return noDietConditions || (dietConditions != null && !dietConditions.isBlank());
    }

    /** Whether anything at all has been declared, which is what decides the reminder on the form. */
    public boolean isEmpty() {
        return blank(intent) && blank(limitations) && !hasAnsweredAboutFood();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
