package app.koraei.dto;

import java.util.Locale;
import java.util.Map;

/**
 * Which colour a discipline gets in the charts, when it is not one the athlete declared.
 *
 * <p>Reported from a screenshot of the seven-day chart: a 1,7 km walk on the Monday was drawn in the
 * accent colour, which is the colour running has, under a legend naming only <i>Corsa</i> and
 * <i>Pesi</i>. So a walk to the shops read as a short run. Davide: <i>"la camminata non deve essere
 * letta come corsa"</i>.
 *
 * <p>The cause was the default rather than the palette. Colours are handed out by position in the
 * list of declared disciplines, and anything not on that list fell through to zero — which means
 * "this athlete has one discipline, use their accent". A walk is not their discipline and must not
 * wear its colour.
 *
 * <p>So the incidental disciplines get colours of their own, fixed by sport rather than by position:
 * a walk is always the same yellow, wherever it appears and whatever else the athlete trains. Fixed
 * matters because these turn up irregularly — a walk one week and not the next — and a colour handed
 * out by position would move between visits.
 *
 * <p>Anything else unnamed here keeps the old fallback. Two sports are what the reported screenshot
 * and a runclub's week actually contain, and inventing a colour for every sport nobody trains would
 * be a palette written for a case that does not exist.
 */
final class SportColour {

    /**
     * The disciplines that carry a colour of their own.
     *
     * <p>Walking and hiking, because those are the two that show up in a runner's week without being
     * training — the commute, the dog, a Sunday on a path. Both in the same family so that a long
     * walk and a hike read as relatives rather than as two unrelated things.
     */
    private static final Map<String, String> OWN = Map.of(
            "walking", "vol-walking",
            "hiking", "vol-hiking");

    private SportColour() {
    }

    /**
     * The class for a discipline that is not one of the athlete's declared ones, or null when it has
     * no colour of its own and the positional palette should decide.
     *
     * @param sportSuffix the lower-cased sport id, which is also the message-key suffix
     */
    static String incidental(String sportSuffix) {
        if (sportSuffix == null) {
            return null;
        }
        return OWN.get(sportSuffix.toLowerCase(Locale.ROOT));
    }
}
