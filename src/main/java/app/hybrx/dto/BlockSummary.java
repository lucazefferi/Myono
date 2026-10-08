package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * I conti di una scheda a blocchi: quanti blocchi, quanti chilometri, quanti minuti (DA-FARE §37 L1, «il riassunto
 * calcolato in Java»). Li calcola Java, non il modello e non il template: «6 blocchi · 10,4 km · ~55 min».
 *
 * <p>I minuti si dicono solo quando si sanno per <b>ogni</b> blocco: un blocco a tempo si conta, uno a distanza si conta
 * se il bersaglio e' un passo («4:38/km», «1:45/100m»), e il recupero fra le ripetizioni si aggiunge. Un blocco a
 * distanza senza passo, o una stazione senza tempo, e i minuti non si dicono: un totale fatto di quello che si sa
 * sembrerebbe la seduta intera e non lo e'.
 *
 * @param blocks  quanti blocchi
 * @param metres  i metri di tutti i blocchi, ripetizioni comprese; zero se nessun blocco ha una distanza
 * @param seconds i secondi della seduta, o null quando un blocco non si sa ({@link BlockSummary})
 */
public record BlockSummary(int blocks, int metres, Integer seconds) {

    /** «4:38/km», «4:38 /km», «1:45/100m», «1:45 / 100 m». */
    private static final Pattern PACE = Pattern.compile("(\\d{1,2}):([0-5]\\d)\\s*/\\s*(km|100\\s*m)",
            Pattern.CASE_INSENSITIVE);

    public static BlockSummary of(List<PlanBlockView> blocks) {
        int metres = 0;
        Integer seconds = 0;
        for (PlanBlockView block : blocks) {
            int repeats = Math.max(1, block.repeats());
            if (block.distanceM() != null) {
                metres += repeats * block.distanceM();
            }
            Integer one = secondsOf(block);
            if (one == null || seconds == null) {
                seconds = null;
                continue;
            }
            seconds += repeats * one;
            if (block.recoveryS() != null) {
                seconds += (repeats - 1) * block.recoveryS();
            }
        }
        return new BlockSummary(blocks.size(), metres, blocks.isEmpty() ? null : seconds);
    }

    /** Il tempo di una ripetizione del blocco, o null quando non si sa. */
    static Integer secondsOf(PlanBlockView block) {
        if (block.durationS() != null) {
            return block.durationS();
        }
        if (block.distanceM() == null || block.target() == null) {
            return null;
        }
        Matcher pace = PACE.matcher(block.target());
        if (!pace.find()) {
            return null;
        }
        int perUnit = Integer.parseInt(pace.group(1)) * 60 + Integer.parseInt(pace.group(2));
        int unit = pace.group(3).toLowerCase(java.util.Locale.ROOT).startsWith("km") ? 1000 : 100;
        return (int) Math.round((double) block.distanceM() * perUnit / unit);
    }

    /** I chilometri con un decimale, o null quando nessun blocco ha una distanza. */
    public BigDecimal km() {
        return metres == 0 ? null : BigDecimal.valueOf(metres).divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP);
    }

    /** I minuti arrotondati, o null quando non si sanno. */
    public Integer minutes() {
        return seconds == null ? null : (int) Math.round(seconds / 60.0);
    }
}
