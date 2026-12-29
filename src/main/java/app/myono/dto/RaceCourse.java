package app.myono.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Where a race is and how long it is (29/12, Davide: «sport, eventuale distanza, data, luogo, per il piano e per la card in
 * app»). Every part is optional: a Hyrox has no kilometres to say, and a race of next year may not have its climb yet.
 *
 * @param km    the kilometres, or null
 * @param climb the metres uphill, or null
 * @param place the place as the athlete wrote it, or null
 */
public record RaceCourse(BigDecimal km, Integer climb, String place) implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Nothing said. */
    public static final RaceCourse NONE = new RaceCourse(null, null, null);

    /** The metres uphill: whole, up to thirty thousand. */
    public static final String CLIMB_PATTERN = "30000|[12]?[0-9]{1,4}";

    private static final Pattern KM = Pattern.compile(RaceResultForm.DISTANCE_PATTERN);
    private static final Pattern CLIMB = Pattern.compile(CLIMB_PATTERN);

    /** The columns' own limits: a value out of them is one nobody said. */
    public RaceCourse {
        km = km == null || km.signum() <= 0 || km.compareTo(BigDecimal.valueOf(1000)) > 0 ? null
                : km.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros();
        climb = climb == null || climb <= 0 || climb > 30_000 ? null : climb;
        place = place == null || place.isBlank() ? null : TextLimits.clip(place.strip().replaceAll("\\s+", " "), TextLimits.EVENT_PLACE);
    }

    /** What was typed, or null when a number does not read: the page says so instead of losing it. */
    public static RaceCourse typed(String km, String climb, String place) {
        String far = km == null ? "" : km.strip();
        String up = climb == null ? "" : climb.strip();
        if (far.length() > TextLimits.RESULT_DISTANCE_KM || !far.isEmpty() && !KM.matcher(far).matches()
                || up.length() > TextLimits.EVENT_CLIMB || !up.isEmpty() && !CLIMB.matcher(up).matches()) {
            return null;
        }
        return new RaceCourse(far.isEmpty() ? null : Decimals.parse(far), up.isEmpty() ? null : Integer.valueOf(up), place);
    }

    /** What this one says, and where it says nothing what was there before. */
    public RaceCourse over(RaceCourse before) {
        return new RaceCourse(km != null ? km : before.km, climb != null ? climb : before.climb, place != null ? place : before.place);
    }

    /** «21,097», for its field and its card; null without one. */
    public String kmAsWritten(Locale locale) {
        if (km == null) {
            return null;
        }
        NumberFormat format = NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(3);
        format.setGroupingUsed(false);
        return format.format(km);
    }

    public boolean isEmpty() {
        return km == null && climb == null && place == null;
    }
}
