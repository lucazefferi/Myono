package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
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
                byId.put(setId, new SetFields(current.reps(), decimal(value), current.restSeconds()));
            } else {
                byId.put(setId, new SetFields(current.reps(), current.weightKg(), whole(value)));
            }
        }
        return byId;
    }

    /**
     * Le righe di un modulo che manda <b>tre elenchi paralleli</b>: setReps, setWeightKg,
     * setRestSeconds.
     *
     * <p>È l'altra forma con cui le serie arrivano da una pagina, e ha una ragione diversa da quella
     * sopra: qui le righe non esistono ancora, quindi non c'è nessun id con cui nominarle. Nomi
     * piatti e ripetuti perché la stessa richiesta può portare altro — sulla scheda portava l'intero
     * costruttore — e dei nomi annidati si sovrapporrebbero a quella lista.
     *
     * <p>La lunghezza la detta il primo elenco: una riga a cui manca un campo lo legge come vuoto,
     * che è già il significato di un campo lasciato in bianco su quel modulo. Le righe del tutto
     * vuote non si contano, perché un modulo che nasce con una riga sola e non viene toccato non
     * deve creare una serie di niente.
     */
    public static List<SetFields> inParallel(List<String> reps, List<String> weights,
            List<String> rests) {
        if (reps == null) {
            return List.of();
        }
        List<SetFields> rows = new java.util.ArrayList<>(reps.size());
        for (int i = 0; i < reps.size(); i++) {
            SetFields row = new SetFields(text(at(reps, i)), decimal(at(weights, i)),
                    whole(at(rests, i)));
            if (row.reps() != null || row.weightKg() != null || row.restSeconds() != null) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static String at(List<String> values, int index) {
        return values == null || index >= values.size() ? null : values.get(index);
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
        return trimmed.length() <= 20 ? trimmed : trimmed.substring(0, 20);
    }

    /**
     * A weight, or null.
     *
     * <p>Unparseable is null rather than an error. The input is {@code type="number"}, so a browser
     * will not normally send anything else; what does arrive is an empty string when the athlete
     * cleared the field, and "no weight" is exactly what that means — a bodyweight set.
     */
    private static BigDecimal decimal(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static Short whole(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Short.valueOf(value.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
