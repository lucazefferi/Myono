package app.hybrx.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;

import app.hybrx.dto.BlockFields;
import app.hybrx.dto.PlanBlocksForm;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.HyroxStation;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * Legge i blocchi di una seduta dalla risposta del modello a una foto, e rifiuta tutto il resto (09/10).
 *
 * <p>Il gemello di {@link GymExercisesJson} per le schede a blocchi: la foto di un foglio di ripetute, di un
 * allenamento in vasca o di una simulazione Hyrox diventa la pagina dei blocchi riempita, <b>non salvata</b> - i campi
 * li legge {@link BlockFields} al salvataggio, come se li avesse scritti l'atleta. Qui si scrivono come li scriverebbe
 * lui: i metri in chilometri con la virgola da mille in su, i tempi con i due punti.
 *
 * <p><b>Tutto quello che arriva e' da non credere</b>: testo generato da una foto che puo' averla scritta chiunque.
 * Un tipo che non c'e' e' un blocco di lavoro, un numero fuori misura non si scrive, un blocco con una distanza e un
 * tempo tiene la distanza (la pagina ne accetta uno), la stazione vale solo su una scheda Hyrox, un blocco senza
 * niente si butta, e al piu' {@link TrainingPlan#MOST_BLOCKS} blocchi, come la pagina.
 */
final class BlocksJson {

    private BlocksJson() {
    }

    /**
     * La scheda letta: il nome e i blocchi, senza id.
     *
     * @param root la risposta intera, {@code {"name":..., "blocks":[...]}}
     * @param sport lo sport scelto al primo passo: la foto non lo decide
     * @return il modulo della pagina, con nessun blocco quando non si e' letto niente di usabile
     */
    static PlanBlocksForm read(JsonNode root, SportType sport) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setSport(sport.id());
        form.setName(text(root.path("name"), TextLimits.PLAN_NAME));
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        for (JsonNode node : root.path("blocks")) {
            if (rows.size() >= TrainingPlan.MOST_BLOCKS) {
                break;
            }
            PlanBlocksForm.BlockRow row = row(node, sport);
            if (row != null) {
                rows.add(row);
            }
        }
        form.setBlocks(rows);
        return form;
    }

    private static PlanBlocksForm.BlockRow row(JsonNode node, SportType sport) {
        Integer metres = whole(node.path("distanceM"), 1, BlockFields.MOST_METRES);
        Integer seconds = metres != null ? null : whole(node.path("durationS"), 1, BlockFields.MOST_SECONDS);
        String target = text(node.path("target"), TextLimits.BLOCK_TARGET);
        String station = sport == SportType.HYROX ? station(node.path("station")) : null;
        if (metres == null && seconds == null && target == null && station == null) {
            return null;
        }
        PlanBlocksForm.BlockRow row = new PlanBlocksForm.BlockRow();
        row.setKind(kind(node.path("kind")).name());
        Integer repeats = whole(node.path("repeats"), 1, BlockFields.MOST_REPEATS);
        row.setRepeats(String.valueOf(repeats == null ? 1 : repeats));
        row.setUnit(metres != null && metres < 1000 ? "m" : "km");
        row.setDistance(metres == null ? null : distance(metres));
        row.setDuration(seconds == null ? null : BlockFields.clock(seconds));
        row.setTarget(target);
        Integer recovery = whole(node.path("recoveryS"), 1, BlockFields.MOST_RECOVERY);
        row.setRecovery(recovery == null ? null : BlockFields.clock(recovery));
        row.setStation(station);
        return row;
    }

    /** «2» per 2000, «2,5» per 2500, «400» per 400: come lo scrive chi compila la pagina. */
    private static String distance(int metres) {
        if (metres < 1000) {
            return String.valueOf(metres);
        }
        return BigDecimal.valueOf(metres).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ',');
    }

    private static Kind kind(JsonNode node) {
        String value = node.isTextual() ? node.asText().strip().toUpperCase(Locale.ROOT) : "";
        for (Kind kind : Kind.values()) {
            if (kind.name().equals(value)) {
                return kind;
            }
        }
        return Kind.WORK;
    }

    private static String station(JsonNode node) {
        String value = node.isTextual() ? node.asText().strip().toUpperCase(Locale.ROOT) : "";
        for (HyroxStation station : HyroxStation.values()) {
            if (station.name().equals(value)) {
                return station.name();
            }
        }
        return null;
    }

    /** Un numero intero dentro i limiti, o null: un decimale si arrotonda, una parola no. */
    private static Integer whole(JsonNode node, int least, int most) {
        if (!node.isNumber()) {
            return null;
        }
        long value = Math.round(node.asDouble());
        return value < least || value > most ? null : (int) value;
    }

    /** Ripulito e tagliato alla misura della casella; null per quello che non e' testo usabile. */
    private static String text(JsonNode node, int most) {
        if (!node.isTextual()) {
            return null;
        }
        String clean = AiPhotoRules.sanitize(node.asText());
        if (clean.isEmpty()) {
            return null;
        }
        return clean.length() > most ? clean.substring(0, most).strip() : clean;
    }
}
