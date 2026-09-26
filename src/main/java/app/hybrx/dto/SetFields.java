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
 * <p><b>A figure the server cannot take is refused, not read as empty</b> (26/09): see
 * {@link #anyUnreadable}. The parse below still reads it as null, and whoever writes has asked
 * first.
 *
 * @param reps        what the athlete typed, free text: "8", "8-10", "cedimento"
 * @param weightKg    null when the field was left empty - a bodyweight set - or holds something
 *                    that is not a load ({@link #weightKg}); the second is refused before writing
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

    /**
     * The shape of a load, written once for the page and the server: from 0 to 1000, with the comma
     * or the point, and at most two decimals - the column is {@code NUMERIC(6,2)}.
     *
     * <p>The field is {@code type="text" inputmode="decimal"} with this as its {@code pattern} (the
     * tracker, the plan's sheet, the guided creation). It was {@code type="number"}, and Chromium
     * drops a comma typed into one: «62,5» became 625, valid and under 1000, and saved itself on
     * the way out of the field (26/09). A browser reads the pattern as the whole value, so it has no
     * anchors; the server matches it whole too. {@code [0-9]} and not {@code \d}, so the attribute
     * reads the same in the page and here.
     */
    public static final String WEIGHT_PATTERN = "1000([.,]0{1,2})?|[0-9]{0,3}([.,][0-9]{1,2})?";

    private static final java.util.regex.Pattern WEIGHT_SHAPE =
            java.util.regex.Pattern.compile(WEIGHT_PATTERN);

    /** The longest rest: an hour, the column's {@code CHECK}, and it fits a smallint. */
    public static final int MAX_REST_SECONDS = 3600;

    /**
     * A weight, or null - for a set of a session and a set of a plan alike.
     *
     * <p>Empty is null, and "no weight" is exactly what that means: a bodyweight set. Anything that
     * is not a load in {@link #WEIGHT_PATTERN} - a word, a negative, more than two decimals, over
     * 1000 - is null too, <b>and a caller never writes that null</b>: it asks
     * {@link #unreadableWeight} first and refuses the whole save. Written as "no load", «5000»
     * wiped the 62,5 a set of the plan had (26/09, {@code TrainingPlanService.refusalOf}), and
     * «1025» - «102,5» with the comma lost - did the same to a set of the workout, sent by the
     * reps field on its way out ({@link #anyUnreadable}). The comma and the point both read, once,
     * here ({@link Decimals#parse}).
     *
     * <p>Out of scale reached the column's {@code CHECK} before scan round 3 (C-01), and the whole
     * exercise answered 500; the bounds are the column's, written once.
     */
    public static BigDecimal weightKg(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String typed = value.strip();
        if (typed.length() > TextLimits.SET_WEIGHT || !WEIGHT_SHAPE.matcher(typed).matches()) {
            return null;
        }
        try {
            BigDecimal parsed = Decimals.parse(typed);
            return parsed.compareTo(MAX_WEIGHT_KG) > 0 ? null : parsed;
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

    /** Something was typed, and it is not a load this server writes. Empty is not unreadable. */
    public static boolean unreadableWeight(String typed) {
        return typed != null && !typed.isBlank() && weightKg(typed) == null;
    }

    /** Something was typed, and it is not a rest this server writes. Empty is not unreadable. */
    public static boolean unreadableRest(String typed) {
        return typed != null && !typed.isBlank() && restSeconds(typed) == null;
    }

    /**
     * Whether any load or rest in a tracker payload is one the server would not write - in which
     * case nothing of the payload is written.
     *
     * <p>The rule of the plan's sheet ({@code TrainingPlanService.refusalOf}), for the workout: a
     * refusal writes nothing, not even the right figures beside the wrong one. Until 26/09 the
     * workout read «1025» as "no load" and wrote it: the load field had {@code hx-validate}, and
     * the reps field beside it did not, so leaving the reps sent the whole form unchecked and the
     * 62,5 of the set became NULL. The premise written on 24/09 (S-159) - "with hx-validate only a
     * request the browser did not send gets here" - was false. Only the fields of this form's own
     * shape are looked at; the rest of the payload is ignored as in {@link #parse}.
     */
    public static boolean anyUnreadable(Map<String, String> payload) {
        if (payload == null) {
            return false;
        }
        for (Map.Entry<String, String> field : payload.entrySet()) {
            String name = field.getKey();
            if (idIn(name) == null) {
                continue;
            }
            if (name.startsWith(WEIGHT) && unreadableWeight(field.getValue())) {
                return true;
            }
            if (name.startsWith(REST) && unreadableRest(field.getValue())) {
                return true;
            }
        }
        return false;
    }
}
