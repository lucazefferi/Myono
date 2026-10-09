package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La lettura dei numeri di un blocco come li scrive l'atleta: la distanza con la sua unita', il tempo e il recupero
 * con i due punti (V149, DA-FARE §37 L1).
 *
 * <p>La regola della casa per i numeri di un modulo: <b>la forma prima del numero</b>, e un valore che il server non
 * legge rifiuta il salvataggio intero invece di diventare un vuoto che cancella ({@code SetFields}, 26/09). Qui un vuoto
 * e' {@code null} e uno illeggibile o fuori dai limiti lancia {@link Unreadable}, che il servizio trasforma nella
 * frase. I limiti sono quelli del {@code CHECK} di V149.
 */
public final class BlockFields {

    /** La distanza: cifre, con una virgola o un punto e al piu' tre decimali. */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,6}(?:[.,]\\d{1,3})?");
    /** «45», «45:00», «1:05:00». */
    private static final Pattern CLOCK = Pattern.compile("(?:(\\d{1,2}):)?(\\d{1,3})(?::([0-5]\\d))?");

    public static final int MOST_METRES = 100_000;
    public static final int MOST_SECONDS = 36_000;
    public static final int MOST_RECOVERY = 3_600;
    public static final int MOST_REPEATS = 50;

    private BlockFields() {
    }

    /** Un numero che il server non legge, o fuori dai limiti: il blocco si rifiuta, con la frase di questa chiave. */
    public static final class Unreadable extends RuntimeException {
        private final String messageKey;

        public Unreadable(String messageKey) {
            super(messageKey, null, false, false);
            this.messageKey = messageKey;
        }

        public String messageKey() {
            return messageKey;
        }
    }

    /**
     * I metri, da quello che e' scritto e dall'unita' scelta: «2» in chilometri sono 2000, «400» in metri 400, «2,5» in
     * chilometri 2500. Un'unita' che non e' {@code km} e' metri.
     */
    public static Integer metres(String value, String unit) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        if (text.length() > TextLimits.BLOCK_DISTANCE || !NUMBER.matcher(text).matches()) {
            throw new Unreadable("plan.blocks.error.distance");
        }
        BigDecimal number = Decimals.parse(text);
        BigDecimal metres = "km".equals(unit) ? number.multiply(BigDecimal.valueOf(1000)) : number;
        if (metres.signum() <= 0 || metres.compareTo(BigDecimal.valueOf(MOST_METRES)) > 0
                || metres.stripTrailingZeros().scale() > 0) {
            throw new Unreadable("plan.blocks.error.distance");
        }
        return metres.intValueExact();
    }

    /** Il tempo del blocco: un numero solo sono minuti («45»), con i due punti minuti e secondi o ore, minuti e secondi. */
    public static Integer duration(String value) {
        if (value != null && value.strip().length() > TextLimits.BLOCK_DURATION) {
            throw new Unreadable("plan.blocks.error.duration");
        }
        Integer seconds = clockSeconds(value, true, "plan.blocks.error.duration");
        if (seconds != null && seconds > MOST_SECONDS) {
            throw new Unreadable("plan.blocks.error.duration");
        }
        return seconds;
    }

    /** Il recupero fra le ripetizioni: un numero solo sono secondi («90»), con i due punti minuti e secondi («1:30»). */
    public static Integer recovery(String value) {
        if (value != null && value.strip().length() > TextLimits.BLOCK_RECOVERY) {
            throw new Unreadable("plan.blocks.error.recovery");
        }
        Integer seconds = clockSeconds(value, false, "plan.blocks.error.recovery");
        if (seconds != null && seconds > MOST_RECOVERY) {
            throw new Unreadable("plan.blocks.error.recovery");
        }
        return seconds;
    }

    /** Le ripetizioni: vuoto e' una, oltre {@link #MOST_REPEATS} o non un numero si rifiuta. */
    public static short repeats(String value) {
        String text = blankToNull(value);
        if (text == null) {
            return 1;
        }
        if (text.length() > TextLimits.BLOCK_REPEATS || !text.matches("\\d+")) {
            throw new Unreadable("plan.blocks.error.repeats");
        }
        int repeats = Integer.parseInt(text);
        if (repeats < 1 || repeats > MOST_REPEATS) {
            throw new Unreadable("plan.blocks.error.repeats");
        }
        return (short) repeats;
    }

    /**
     * La chiave del nome di un blocco: la stazione di Hyrox, «Corsa» per un lavoro di Hyrox senza stazione, «Ripetute»
     * per un lavoro ripetuto, altrimenti il tipo. Una regola sola per la scheda ({@link PlanBlockView}), «Riordina» e il
     * tracker ({@link WorkoutBlockLogView}).
     */
    public static String titleKey(app.hybrx.model.TrainingPlanBlock.Kind kind, int count,
            app.hybrx.model.HyroxStation station, app.hybrx.model.SportType sport) {
        if (station != null) {
            return "programme.station." + station.messageSuffix();
        }
        if (sport == app.hybrx.model.SportType.HYROX && kind == app.hybrx.model.TrainingPlanBlock.Kind.WORK) {
            return "sport.running";
        }
        if (kind == app.hybrx.model.TrainingPlanBlock.Kind.WORK && count > 1) {
            return "plan.blocks.kind.repeats";
        }
        return "plan.blocks.kind." + kind.name();
    }

    /**
     * La misura di un blocco per il suo nome: «6 × 1000 m», «2 km», «10:00», «5 × 4:00»; vuoto senza misura. Una regola
     * sola per la scheda e per il tracker, come {@link #titleKey}.
     */
    public static String measure(Integer distanceM, Integer durationS, int count) {
        String one;
        if (distanceM != null) {
            one = distanceM >= 1000 && distanceM % 100 == 0 && count == 1
                    ? BigDecimal.valueOf(distanceM).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ',')
                            + " km"
                    : distanceM + " m";
        } else if (durationS != null) {
            one = clock(durationS);
        } else {
            return "";
        }
        return count > 1 ? count + " × " + one : one;
    }

    /** I secondi scritti come si leggono: «45:00», «1:05:00», «1:30»; vuoto per null. */
    public static String clock(Integer seconds) {
        if (seconds == null) {
            return "";
        }
        int hours = seconds / 3600;
        int minutes = seconds % 3600 / 60;
        int rest = seconds % 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, rest) : String.format("%d:%02d", minutes, rest);
    }

    private static Integer clockSeconds(String value, boolean bareIsMinutes, String key) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        Matcher clock = CLOCK.matcher(text);
        if (!clock.matches()) {
            throw new Unreadable(key);
        }
        int seconds;
        if (clock.group(1) == null && clock.group(3) == null) {
            int bare = Integer.parseInt(clock.group(2));
            seconds = bareIsMinutes ? bare * 60 : bare;
        } else if (clock.group(3) == null) {
            // «1:30»: il gruppo delle ore ha preso i minuti, e i «minuti» sono i secondi.
            int secs = Integer.parseInt(clock.group(2));
            if (secs > 59) {
                throw new Unreadable(key);
            }
            seconds = Integer.parseInt(clock.group(1)) * 60 + secs;
        } else {
            int hours = clock.group(1) == null ? 0 : Integer.parseInt(clock.group(1));
            int minutes = Integer.parseInt(clock.group(2));
            if (clock.group(1) != null && minutes > 59) {
                throw new Unreadable(key);
            }
            seconds = hours * 3600 + minutes * 60 + Integer.parseInt(clock.group(3));
        }
        if (seconds <= 0) {
            throw new Unreadable(key);
        }
        return seconds;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
