package app.myono.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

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
 * {@link #anyUnreadable}. The parse below still reads it as null, and whoever writes over a
 * figure has asked first (the exception is in {@link #weightKg}).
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
     * Picks the set fields out of a whole form payload, keyed by set, over what each set had.
     *
     * <p>Everything else in the payload is ignored rather than rejected — the CSRF token and the
     * toggle button's value are in there too, and a parser that objected to them would be a parser
     * that breaks the next time a field is added to the form.
     *
     * <p>A name whose suffix is not a UUID is skipped in silence, and so is a set {@code was} does
     * not know. Neither can come from this form, and the alternative — throwing — turns a crafted
     * request into a stack trace on the athlete's page.
     *
     * <p><b>A field the payload does not carry keeps what the set had</b> (26/09): each set starts
     * from {@code was}, not from three nulls. A request with only {@code weight-<id>} emptied the
     * reps and the rest of that set. The page always sends the three, so it took a request written
     * by hand; an empty field that is sent is still "nothing", and empties.
     *
     * <p>Insertion-ordered, so a log or a test reads the sets in the order the form sent them.
     *
     * @param was the set's figures before this payload, or null for a set that is not there
     */
    public static Map<UUID, SetFields> parse(Map<String, String> payload,
            Function<UUID, SetFields> was) {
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
            SetFields current = byId.containsKey(setId) ? byId.get(setId) : was.apply(setId);
            if (current == null) {
                continue;
            }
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

    /**
     * The heaviest load a set may carry: the ceiling of {@link #WEIGHT_PATTERN}, and the column's
     * {@code CHECK}. No form has a {@code max} any more - the pattern stops the browser - and past
     * the pattern this comparison cannot fire: it stays as the column's bound, written once.
     */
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
     * The shape of a rest, written once for the page and the server: whole seconds from 0 to 3600,
     * digits only - {@link #MAX_REST_SECONDS} spelt as a pattern.
     *
     * <p>The tracker's field is {@code type="text" inputmode="numeric"} with this as its
     * {@code pattern}, like the load (26/09, verifica del server D1). It was {@code type="number"},
     * and there «1,5» became 15 in Chromium with the Italian keyboard - valid, saved on the way out -
     * while «60.0» and «6e1» passed the browser and not {@code Integer.parseInt}, so the whole
     * exercise came back refused over a 60 the athlete could see. Now both sides refuse the same
     * things, and the sentence says what to write.
     */
    public static final String REST_PATTERN = "3600|3[0-5][0-9]{2}|[0-2]{0,1}[0-9]{1,3}";

    private static final java.util.regex.Pattern REST_SHAPE =
            java.util.regex.Pattern.compile(REST_PATTERN);

    /**
     * I recuperi di una scheda, sulla griglia di Luca (02/11: <i>«I rest nelle schede devono sempre andare a intervalli di
     * 30 secondi, da un minimo di 60 a un massimo di</i> [300] <i>secondi»</i>): da {@value #LEAST_GRID_REST} a
     * {@value #MOST_GRID_REST}, ogni {@value #GRID_REST_STEP}. Li scrivono così le schede di Myono ({@code GymCardCheck}, che
     * porta sulla griglia il recupero scritto dal coach) e li propone il campo del recupero della scheda; il server ne legge comunque uno qualunque
     * ({@link #planRest}), perché una scheda fotografata o di prima ne può avere un altro.
     */
    public static final int LEAST_GRID_REST = 60;
    public static final int MOST_GRID_REST = 300;
    public static final int GRID_REST_STEP = 30;

    /** I recuperi della griglia, dal più corto: quelli che il campo propone. */
    public static List<Integer> restGrid() {
        List<Integer> grid = new java.util.ArrayList<>();
        for (int seconds = LEAST_GRID_REST; seconds <= MOST_GRID_REST; seconds += GRID_REST_STEP) {
            grid.add(seconds);
        }
        return List.copyOf(grid);
    }

    /** Il recupero della griglia più vicino, a pari distanza il più lungo: 45 è 60, 75 è 90, 400 è 300. */
    public static int onTheRestGrid(int seconds) {
        int clamped = Math.max(LEAST_GRID_REST, Math.min(MOST_GRID_REST, seconds));
        int steps = Math.round((clamped - LEAST_GRID_REST) / (float) GRID_REST_STEP);
        return LEAST_GRID_REST + steps * GRID_REST_STEP;
    }

    /**
     * The rest of a set of a plan: one rest, or a range written as on the sheet, «90/120» or «90-120», the shorter
     * first (01/11, a tester: «sembra non ci stia il recupero segnato tipo così "90/120"»). The timer starts from the
     * shorter; the session says the range above the box. Only the plan takes a range: the tracker's rest is the one
     * that was taken, one number ({@link #REST_PATTERN}).
     *
     * <p>The separators are outside a character class on purpose: the page's {@code pattern} is compiled with the
     * {@code v} flag, where a {@code /} or a {@code -} inside brackets must be escaped and is otherwise an invalid
     * pattern - which the browser ignores, silently.
     */
    public static final String PLAN_REST_PATTERN =
            "(" + REST_PATTERN + ")( *(/|-) *(" + REST_PATTERN + "))?";

    private static final java.util.regex.Pattern PLAN_REST_SHAPE =
            java.util.regex.Pattern.compile(PLAN_REST_PATTERN);

    /**
     * A rest of a plan: from how long, and up to how long, or null for one rest.
     *
     * @param seconds the rest the timer starts from
     * @param upTo    the longer end of a range, longer than {@code seconds}; null for one rest
     */
    public record Rest(Short seconds, Short upTo) {

        public static final Rest NONE = new Rest(null, null);

        /** As it is written back in a box: «90/120», «90», or empty. */
        public String forInput() {
            return seconds == null ? null : upTo == null ? seconds.toString() : seconds + "/" + upTo;
        }
    }

    /**
     * The rest of a set of a plan as typed ({@link #PLAN_REST_PATTERN}), or null when something was typed that is not
     * one: a range the wrong way round, or out of bounds. Blank is {@link Rest#NONE}. The same range twice is one rest.
     */
    public static Rest planRest(String value) {
        if (value == null || value.isBlank()) {
            return Rest.NONE;
        }
        String typed = value.strip();
        java.util.regex.Matcher shape = PLAN_REST_SHAPE.matcher(typed);
        if (typed.length() > TextLimits.PLAN_SET_REST || !shape.matches()) {
            return null;
        }
        int from = Integer.parseInt(shape.group(1));
        Integer to = shape.group(4) == null ? null : Integer.parseInt(shape.group(4));
        if (from > MAX_REST_SECONDS || (to != null && (to > MAX_REST_SECONDS || to < from))) {
            return null;
        }
        return new Rest((short) from, to == null || to == from ? null : to.shortValue());
    }

    /** Something was typed, and it is not a rest of a plan this server writes. Empty is not unreadable. */
    public static boolean unreadablePlanRest(String typed) {
        return planRest(typed) == null;
    }

    /**
     * A weight, or null - for a set of a session and a set of a plan alike.
     *
     * <p>Empty is null, and "no weight" is exactly what that means: a bodyweight set. Anything that
     * is not a load in {@link #WEIGHT_PATTERN} - a word, a negative, more than two decimals, over
     * 1000 - is null too, <b>and a caller that writes over a load never writes that null</b>: it
     * asks {@link #unreadableWeight} first and refuses the whole save. The one caller that does not
     * ask is the guided creation ({@code TrainingPlanService.createStarted}), which writes a set that
     * did not exist: there the null lands on nothing, and the page's pattern stops it first. Written as "no load", «5000»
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

    /**
     * A rest in seconds, or null: blank, or not whole seconds from 0 to 3600
     * ({@link #REST_PATTERN}). See the weight: the null of something typed is refused first.
     */
    public static Short restSeconds(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String typed = value.strip();
        if (typed.length() > TextLimits.SET_REST || !REST_SHAPE.matcher(typed).matches()) {
            return null;
        }
        int parsed = Integer.parseInt(typed);
        return parsed > MAX_REST_SECONDS ? null : (short) parsed;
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
