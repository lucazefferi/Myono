package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * I conti di una scheda a blocchi: quanti blocchi, quanti chilometri, quanti minuti (DA-FARE §37 L1, «il riassunto
 * calcolato in Java»). Li calcola Java, non il modello e non il template: «6 blocchi · 10,4 km · ~55 min».
 *
 * <p>I minuti si dicono solo quando si sanno per <b>ogni</b> serie di ogni blocco (V157): una serie a tempo si conta, una
 * a distanza si conta se il suo passo e' un passo («4:38/km», «1:45/100m», o «4:38» da solo, {@link BlockFields#pace}), e il suo recupero si aggiunge. Una serie a
 * distanza senza passo, o una stazione senza tempo, e i minuti non si dicono: un totale fatto di quello che si sa
 * sembrerebbe la seduta intera e non lo e'. Lo stesso un recupero a distanza (V179): i suoi metri si contano nei
 * chilometri, ma quanto dura una camminata da 200 metri la scheda non lo dice, e i minuti non si dicono.
 *
 * @param blocks  quanti blocchi
 * @param metres  i metri di tutte le serie; zero se nessuna ha una distanza
 * @param seconds i secondi della seduta, o null quando un blocco non si sa ({@link BlockSummary})
 */
public record BlockSummary(int blocks, int metres, Integer seconds) {

    /** I conti delle serie di una scheda di questo sport: un passo scritto da solo vale nell'unita' dello sport. */
    public static BlockSummary of(List<PlanBlockView> blocks, app.myono.model.SportType sport) {
        int metres = 0;
        Integer seconds = 0;
        for (PlanBlockView block : blocks) {
            for (PlanBlockView.SetView set : block.sets()) {
                if (set.distanceM() != null) {
                    metres += set.distanceM();
                }
                if (set.recoveryM() != null) {
                    metres += set.recoveryM();
                }
                Integer one = secondsOf(set, bareMetres(block, sport));
                if (one == null || seconds == null || set.recoveryM() != null) {
                    seconds = null;
                    continue;
                }
                seconds += one + (set.recoveryS() == null ? 0 : set.recoveryS());
            }
        }
        return new BlockSummary(blocks.size(), metres, blocks.isEmpty() ? null : seconds);
    }

    /** Il tempo di una serie, o null quando non si sa: il suo tempo, o i suoi metri al suo passo. */
    static Integer secondsOf(PlanBlockView.SetView set, int bareMetres) {
        if (set.durationS() != null) {
            return set.durationS();
        }
        BlockFields.Pace pace = BlockFields.pace(set.target(), bareMetres);
        if (set.distanceM() == null || pace == null) {
            return null;
        }
        return (int) Math.round((double) set.distanceM() * pace.seconds() / pace.metres());
    }

    /** A quanti metri vale un passo scritto senza unita': cento nel nuoto, cinquecento allo SkiErg e al vogatore. */
    private static int bareMetres(PlanBlockView block, app.myono.model.SportType sport) {
        if (block.station() == app.myono.model.HyroxStation.SKI_ERG
                || block.station() == app.myono.model.HyroxStation.ROWING) {
            return 500;
        }
        return sport == app.myono.model.SportType.SWIMMING ? 100 : 1000;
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
