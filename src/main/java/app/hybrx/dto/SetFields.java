package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the athlete typed into one exercise's sets, read out of a flat form payload.
 *
 * <p>The tracker posts one form per exercise, not one per set — reported with a screenshot of three
 * "SALVA" buttons stacked down a single exercise. The fields therefore arrive together, named
 * {@code reps-<setId>}, {@code weight-<setId>} and {@code rest-<setId>}.
 *
 * <p><b>Named by id rather than sent as three parallel lists.</b> The list form is the obvious one
 * and it is the fragile one: a browser leaves out a control it considers absent, the three lists come
 * back different lengths, and every value after the gap lands on the wrong set — writing 90 kg onto a
 * set nobody touched, with nothing on screen to say so. With the id inside the name there is nothing
 * to line up and nothing to get out of step.
 *
 * <p>A record rather than a Map of Maps because the three fields of a set belong together, and
 * because "the reps of the set whose id is this" is a sentence a reader should not have to assemble
 * from two lookups.
 *
 * @param reps        what the athlete typed, free text: "8", "8-10", "cedimento"
 * @param weightKg    null when the field was left empty or holds something that is not a number
 * @param restSeconds null on the same terms
 */
public record SetFields(String reps, BigDecimal weightKg, Short restSeconds) {

    private static final String REPS = "reps-";
    private static final String WEIGHT = "weight-";
    private static final String REST = "rest-";

    /**
     * Picks the set fields out of a whole form payload, keyed by set.
     *
     * <p>Everything else in the payload is ignored rather than rejected — the CSRF token and the
     * toggle button's value are in there too, and a parser that objected to them would be a parser
     * that breaks the next time a field is added to the form.
     *
     * <p>A name whose suffix is not a UUID is skipped in silence. It cannot come from this form, and
     * the alternative — throwing — turns a crafted request into a stack trace on the athlete's page.
     *
     * <p>Insertion-ordered, so a log or a test reads the sets in the order the form sent them.
     */
    public static Map<UUID, SetFields> parse(Map<String, String> payload) {
        Map<UUID, SetFields> byId = new LinkedHashMap<>();
        if (payload == null) {
            return byId;
        }
        for (Map.Entry<String, String> field : payload.entrySet()) {
            String name = field.getKey();
            UUID setId = idIn(name);
            if (setId == null) {
                continue;
            }
            SetFields current = byId.getOrDefault(setId, new SetFields(null, null, null));
            String value = field.getValue();
            if (name.startsWith(REPS)) {
                byId.put(setId, new SetFields(text(value), current.weightKg(), current.restSeconds()));
            } else if (name.startsWith(WEIGHT)) {
                byId.put(setId, new SetFields(current.reps(), weightKg(value), current.restSeconds()));
            } else {
                byId.put(setId, new SetFields(current.reps(), current.weightKg(), restSeconds(value)));
            }
        }
        return byId;
    }

    /** The set id in a field name, or null when the name is not one of ours. */
    private static UUID idIn(String name) {
        String suffix = null;
        if (name.startsWith(REPS)) {
            suffix = name.substring(REPS.length());
        } else if (name.startsWith(WEIGHT)) {
            suffix = name.substring(WEIGHT.length());
        } else if (name.startsWith(REST)) {
            suffix = name.substring(REST.length());
        }
        if (suffix == null) {
            return null;
        }
        try {
            return UUID.fromString(suffix);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    private static String text(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= TextLimits.SET_REPS
                ? trimmed : trimmed.substring(0, TextLimits.SET_REPS);
    }

    /** The heaviest load a set may carry: the form's own max, and the column's {@code CHECK}. */
    public static final BigDecimal MAX_WEIGHT_KG = new BigDecimal("1000");

    /** The longest rest: an hour, the column's {@code CHECK}, and it fits a smallint. */
    public static final int MAX_REST_SECONDS = 3600;

    /**
     * A weight, or null - for a set of a session and a set of a plan alike.
     *
     * <p>Unparseable is null rather than an error. The input is {@code type="number"}, so a browser
     * will not normally send anything else; what does arrive is an empty string when the athlete
     * cleared the field, and "no weight" is exactly what that means — a bodyweight set. The plan
     * builder's numbers arrive as strings for the same reason - a half-typed value cannot fail the
     * whole save with a 400 - but there a non-blank value this reads as null refuses the whole
     * save instead ({@code TrainingPlanService.refusalOf}): written as "no load", «5000» wiped the
     * 62,5 the set had (26/09).
     *
     * <p><b>And out of scale is null too.</b> The weight of a session's set saves itself when the
     * field is left, and that request starts from the {@code <input>}: the browser checks
     * {@code min} and {@code max} only when it submits a form. «102,5» typed as «1025» reached the
     * column, its {@code CHECK} refused it, and the whole exercise answered 500 - silently, and no
     * set of it saved while the number stayed there (scan round 3, C-01). The plan builder already
     * had these bounds; they are written once, here.
     */
    public static BigDecimal weightKg(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            BigDecimal parsed = Decimals.parse(value);
            return parsed.signum() < 0 || parsed.compareTo(MAX_WEIGHT_KG) > 0 ? null : parsed;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** A rest in seconds, or null: blank, unreadable, negative or over the hour. See the weight. */
    public static Short restSeconds(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.strip());
            return parsed < 0 || parsed > MAX_REST_SECONDS ? null : (short) parsed;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
