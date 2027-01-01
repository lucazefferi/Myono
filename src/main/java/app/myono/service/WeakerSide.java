package app.myono.service;

import java.util.regex.Pattern;

/**
 * Whether the athlete's words say that one leg is weaker than the other (01/01, Davide wrote that the right leg has to get its strength
 * back, and every exercise was for two legs). The coach reads it too; this is for when it does not. Only the legs, and only
 * strength: a pain in one leg is not a request for single-leg work.
 */
final class WeakerSide {

    private static final String LEG = "(?:gamba|coscia|quadricipite|gluteo|polpaccio|femorale|ginocchio|leg|thigh|quad|glute|calf|hamstring|knee)";
    private static final String ONE_LEG = "(?:" + LEG + "\\s+(?:\\w+\\s+)?(?:destr[ao]|sinistr[ao]|dx|sx)|(?:right|left)\\s+" + LEG
            + "|una\\s+gamba|one\\s+leg)";
    private static final String STRENGTH = "(?:forza|tono|massa|muscolo|forte|debole|rinforz\\w*|indebolit\\w*|atrofi\\w*|ipotrof\\w*"
            + "|squilibri\\w*|strength\\w*|strong\\w*|weak\\w*|imbalance\\w*)";
    /** The two in the same sentence, a few words apart. */
    private static final String NEAR = "(?:[ ,:;'’()-]+[\\p{L}0-9]+){0,5}[ ,:;'’()-]+";
    private static final Pattern WEAKER = Pattern.compile("(?iu)\\b(?:" + STRENGTH + NEAR + ONE_LEG + "|" + ONE_LEG + NEAR + STRENGTH + ")\\b");

    private WeakerSide() {
    }

    static boolean ofTheLegs(String words) {
        return words != null && WEAKER.matcher(words).find();
    }
}
