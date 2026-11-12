package app.myono.dto;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * I campi del risultato di un test che una gara non ha (03/11, `docs/lavoro/SCHEDE-A-BLOCCHI.md` §3.4): il secondo tempo del
 * nuoto, i 200 m dopo i 400 (minuti e secondi), e le tre alzate del test di forza, chili e ripetizioni della serie migliore.
 * Come {@link RaceResultForm}: tutto testo, con la forma del server; vuoto vuol dire «non l'ha detto», e una forma che non si
 * legge rifiuta il salvataggio intero.
 */
public record TestResultForm(String splitMinutes, String splitSeconds, String squatKg, String squatReps,
        String benchKg, String benchReps, String deadliftKg, String deadliftReps) implements java.io.Serializable {

    /** Il modulo di una gara, o di un test che non chiede niente in più. */
    public static final TestResultForm NONE = new TestResultForm(null, null, null, null, null, null, null, null);

    /** Chili fino a 500, con al più un decimale. */
    public static final String KG_PATTERN = "500([.,]0)?|[1-4]?[0-9]{1,2}([.,][0-9])?";
    /** Ripetizioni da 1 a 30: oltre, il massimale non si stima. */
    public static final String REPS_PATTERN = "30|[12][0-9]|[1-9]";

    private static final Pattern KG = Pattern.compile(KG_PATTERN);
    private static final Pattern REPS = Pattern.compile(REPS_PATTERN);
    private static final Pattern MINUTES = Pattern.compile("[0-9]{1,2}");
    private static final Pattern SECONDS = Pattern.compile(EffectiveTimeForm.SIXTY_PATTERN);

    public boolean readable() {
        return fits(splitMinutes, MINUTES) && fits(splitSeconds, SECONDS)
                && fits(squatKg, KG) && fits(squatReps, REPS) && fits(benchKg, KG) && fits(benchReps, REPS)
                && fits(deadliftKg, KG) && fits(deadliftReps, REPS)
                && kgPositive(squatKg) && kgPositive(benchKg) && kgPositive(deadliftKg);
    }

    /** Il secondo tempo in secondi, o null; minuti e secondi anche uno solo dei due. */
    public Integer secondTime() {
        if (blank(splitMinutes) && blank(splitSeconds)) {
            return null;
        }
        int total = (blank(splitMinutes) ? 0 : Integer.parseInt(splitMinutes)) * 60
                + (blank(splitSeconds) ? 0 : Integer.parseInt(splitSeconds));
        return total < 1 ? null : total;
    }

    public BigDecimal squat() {
        return kg(squatKg);
    }

    public Short squatTimes() {
        return reps(squatReps);
    }

    public BigDecimal bench() {
        return kg(benchKg);
    }

    public Short benchTimes() {
        return reps(benchReps);
    }

    public BigDecimal deadlift() {
        return kg(deadliftKg);
    }

    public Short deadliftTimes() {
        return reps(deadliftReps);
    }

    private static BigDecimal kg(String typed) {
        return blank(typed) ? null : Decimals.parse(typed);
    }

    private static Short reps(String typed) {
        return blank(typed) ? null : Short.valueOf(typed);
    }

    private static boolean kgPositive(String typed) {
        return blank(typed) || Decimals.parse(typed).signum() > 0;
    }

    private static boolean fits(String typed, Pattern form) {
        return blank(typed) || (typed.length() <= TextLimits.RESULT_LIFT && form.matcher(typed).matches());
    }

    private static boolean blank(String typed) {
        return typed == null || typed.isBlank();
    }
}
