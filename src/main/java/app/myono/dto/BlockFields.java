package app.myono.dto;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La lettura dei numeri di un blocco come li scrive l'atleta: i metri di una serie (e la distanza fatta nel tracker, con la
 * sua unita'), il tempo e il recupero con i due punti, il passo (V149, DA-FARE §37 L1; le serie da V157).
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

    /**
     * «2'», «1'30», «1'30"», con gli apici del telefono (’ ′ ″ ” «s»), oppure «90s», «90"»: minuti con l'apice, secondi
     * con le virgolette o la «s». I due punti restano a {@link #CLOCK}.
     */
    private static final Pattern RECOVERY_MARKS = Pattern.compile(
            "(?:(\\d{1,2})\\s*['’′](?:\\s*(\\d{1,2})\\s*(?:[\"”″s]|''){0,1})?|(\\d{1,4})\\s*(?:[\"”″s]|''|sec))");

    public static final int MOST_METRES = 100_000;
    public static final int MOST_SECONDS = 36_000;
    public static final int MOST_RECOVERY = 3_600;

    /** Il recupero a distanza piu' lungo (V179, {@code chk_training_plan_block_sets_recovery_m}): oltre, e' un blocco di corsa. */
    public static final int MOST_RECOVERY_METRES = 5_000;

    private BlockFields() {
    }

    /** Un numero che il server non legge, o fuori dai limiti: il blocco si rifiuta, con la frase di questa chiave. */
    public static final class Unreadable extends RuntimeException {
        private final String messageKey;
        private final Where where;

        public Unreadable(String messageKey) {
            this(messageKey, null);
        }

        private Unreadable(String messageKey, Where where) {
            super(messageKey, null, false, false);
            this.messageKey = messageKey;
            this.where = where;
        }

        public String messageKey() {
            return messageKey;
        }

        /** Dove: il blocco, la sessione e quello che c'era scritto; null quando non riguarda una sessione. */
        public Where where() {
            return where;
        }

        /** Lo stesso rifiuto, con la sessione e quello che c'era scritto. */
        public Unreadable inSet(int set, String written) {
            String text = written == null ? "" : written.strip();
            // Un passo troppo lungo è lungo: sotto la frase ne bastano le prime parole.
            return new Unreadable(messageKey, new Where(0, set, text.length() > 24 ? text.substring(0, 24) + "…" : text));
        }

        /** Lo stesso rifiuto, con il blocco. */
        public Unreadable inBlock(int block) {
            return where == null ? this : new Unreadable(messageKey, new Where(block, where.set(), where.written()));
        }
    }

    /**
     * Dove un blocco è stato rifiutato: il numero del blocco e della sessione, da uno, e quello che c'era scritto (19/10).
     * La sessione zero è il blocco stesso, non una sua serie: l'esercizio che nomina (V251).
     * Luca, con «Il recupero si scrive in secondi (90)» sopra a quattro recuperi che dicevano 90: la frase non diceva quale
     * campo, e il campo sbagliato poteva essere in un altro blocco. Si scrive sotto la frase, con le parole dell'atleta.
     */
    public record Where(int block, int set, String written) {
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

    /**
     * Il recupero dopo una sessione: un numero solo sono secondi («90»), con i due punti minuti e secondi («1:30»). E come lo
     * scrive chi si allena (19/10): «90s», «90"», «2'», «1'30», «1'30"», con gli apici dritti o quelli che mette il
     * telefono - un recupero rifiutato su un campo che sembrava giusto è peggio di uno letto con un po' di buon senso.
     */
    public static Integer recovery(String value) {
        if (value != null && value.strip().length() > TextLimits.BLOCK_RECOVERY) {
            throw new Unreadable("plan.blocks.error.recovery");
        }
        String text = blankToNull(value);
        if (text != null) {
            Matcher marks = RECOVERY_MARKS.matcher(text.toLowerCase(java.util.Locale.ROOT));
            if (marks.matches()) {
                int seconds = marks.group(1) != null
                        ? Integer.parseInt(marks.group(1)) * 60 + (marks.group(2) == null ? 0 : Integer.parseInt(marks.group(2)))
                        : Integer.parseInt(marks.group(3));
                if ((marks.group(2) != null && Integer.parseInt(marks.group(2)) > 59) || seconds > MOST_RECOVERY) {
                    throw new Unreadable("plan.blocks.error.recovery");
                }
                return seconds;
            }
        }
        Integer seconds = clockSeconds(value, false, "plan.blocks.error.recovery");
        if (seconds != null && seconds > MOST_RECOVERY) {
            throw new Unreadable("plan.blocks.error.recovery");
        }
        return seconds;
    }

    /** Le ripetizioni più alte di una serie di un blocco (V272, {@code chk_training_plan_block_sets_reps}). */
    public static final int MOST_REPS = 999;

    /**
     * Le ripetizioni di una serie (V272): un numero intero da 1 a {@link #MOST_REPS}, «50»; vuoto è null. Si accetta la
     * «x» o «rip» scritta in coda, come la si dice («50 rip»).
     */
    public static Integer reps(String value) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        String number = text.toLowerCase(java.util.Locale.ROOT).replaceFirst("\\s*(x|×|rip\\.?|reps?)$", "");
        if (text.length() > TextLimits.BLOCK_REPS || !number.matches("\\d{1,3}")) {
            throw new Unreadable("plan.blocks.error.reps");
        }
        int reps = Integer.parseInt(number);
        if (reps < 1 || reps > MOST_REPS) {
            throw new Unreadable("plan.blocks.error.reps");
        }
        return reps;
    }

    /**
     * I chili di una serie (V272): la forma del carico della palestra ({@link SetFields#weightKg}, con la virgola, fino a
     * mille); vuoto è null, e una cosa che non si legge rifiuta, come ogni numero di un blocco. Si accetta «kg» in coda.
     */
    public static BigDecimal kilos(String value) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        String number = text.toLowerCase(java.util.Locale.ROOT).replaceFirst("\\s*kg$", "");
        BigDecimal kilos = SetFields.weightKg(number);
        if (kilos == null || kilos.signum() <= 0) {
            throw new Unreadable("plan.blocks.error.kilos");
        }
        return kilos;
    }

    /**
     * Il recupero a distanza (V179): metri interi, «200», fino a {@link #MOST_RECOVERY_METRES}. Si accetta la «m» scritta
     * in coda («200 m»), come la si dice.
     */
    public static Integer recoveryMetres(String value) {
        String text = blankToNull(value);
        if (text == null) {
            return null;
        }
        String number = text.toLowerCase(java.util.Locale.ROOT).replaceFirst("\\s*m$", "");
        if (text.length() > TextLimits.BLOCK_RECOVERY || !number.matches("\\d{1,4}")) {
            throw new Unreadable("plan.blocks.error.recoveryMetres");
        }
        int metres = Integer.parseInt(number);
        if (metres < 1 || metres > MOST_RECOVERY_METRES) {
            throw new Unreadable("plan.blocks.error.recoveryMetres");
        }
        return metres;
    }

    /**
     * La chiave del nome di un blocco: la stazione di Hyrox, «Corsa» per un lavoro di Hyrox senza stazione, «Ripetute»
     * per un lavoro ripetuto, altrimenti il tipo. Una regola sola per la scheda ({@link PlanBlockView}), «Riordina» e il
     * tracker ({@link WorkoutBlockLogView}).
     */
    public static String titleKey(app.myono.model.TrainingPlanBlock.Kind kind, int count,
            app.myono.model.HyroxStation station, app.myono.model.SportType sport) {
        if (station != null) {
            return "programme.station." + station.messageSuffix();
        }
        if (sport == app.myono.model.SportType.HYROX && kind == app.myono.model.TrainingPlanBlock.Kind.WORK) {
            return "sport.running";
        }
        if (kind == app.myono.model.TrainingPlanBlock.Kind.WORK && count > 1) {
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

    /**
     * Le ripetizioni e i chili di una serie come si leggono (V272): «50 × 6 kg», «20 rip.», «152 kg»; null senza nessuno
     * dei due. Una regola sola per la scheda, la seduta e la pagina dal vivo; la pagina della creazione fa lo stesso nello
     * script, dai campi.
     */
    public static String load(Integer reps, BigDecimal weightKg) {
        String kilos = weightKg == null ? null
                : weightKg.stripTrailingZeros().toPlainString().replace('.', ',') + " kg";
        if (reps == null) {
            return kilos;
        }
        return kilos == null ? reps + " rip." : reps + " × " + kilos;
    }

    /** «4:30/km», «1:45/100m», «2:05 /500 m»: il passo con la sua unita'. */
    private static final Pattern PACE = Pattern.compile("(\\d{1,2}):([0-5]\\d)\\s*/\\s*(km|100\\s*m|500\\s*m)",
            Pattern.CASE_INSENSITIVE);
    /** «4:30» da solo: il passo nell'unita' dello sport. */
    private static final Pattern BARE_PACE = Pattern.compile("\\s*(\\d{1,2}):([0-5]\\d)\\s*");

    /** Un passo letto: i secondi, e i metri a cui valgono (mille, cento, cinquecento). */
    public record Pace(int seconds, int metres) {

        /** Lo stesso passo su un'altra misura: un passo al chilometro su una vasca vale per cento metri. */
        public int per(int otherMetres) {
            return Math.round((float) seconds * otherMetres / metres);
        }
    }

    /**
     * Il passo scritto nel campo «Passo» di una serie: «4:30/km», «1:45/100m», «2:05 /500 m», o dal V157 anche «4:30» da
     * solo - la colonna si chiama «Passo», e il mock approvato lo scrive cosi' - che vale nell'unita' dello sport: il
     * chilometro, cento metri nel nuoto, cinquecento agli ergometri. Null per «Z2», «facile» e ogni altra cosa.
     *
     * @param bareMetres i metri a cui vale un passo scritto senza unita'
     */
    public static Pace pace(String target, int bareMetres) {
        if (target == null) {
            return null;
        }
        Matcher bare = BARE_PACE.matcher(target);
        if (bare.matches()) {
            return new Pace(Integer.parseInt(bare.group(1)) * 60 + Integer.parseInt(bare.group(2)), bareMetres);
        }
        Matcher pace = PACE.matcher(target);
        if (!pace.find()) {
            return null;
        }
        String per = pace.group(3).toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        int metres = per.startsWith("100") ? 100 : per.startsWith("500") ? 500 : 1000;
        return new Pace(Integer.parseInt(pace.group(1)) * 60 + Integer.parseInt(pace.group(2)), metres);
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
