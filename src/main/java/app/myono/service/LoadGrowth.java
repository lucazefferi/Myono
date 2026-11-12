package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import app.myono.model.SportType;

/**
 * <b>Il carico che cresce</b>, in un piano fatto di schede (DA-FARE §37 L3, decisione 12 dell'08/10): di quanto sale
 * una settimana sulla prima, quando scarica, e che cosa diventa una seduta.
 *
 * <p><b>I numeri sono quelli gia' approvati il 03/10</b> per i piani che scrive Hybrx, e stanno in {@link PlanWriter}:
 * +7% a settimana ({@code IMPROVE_STEP}), blocchi di tre settimane di carico e una di scarico al 65% ({@code DELOAD}),
 * un tetto a +25% sulla prima settimana ({@code IMPROVE_CAP}), +30% per il nuoto ({@code IMPROVE_CAP_SWIM}). Qui si
 * leggono, non si ricopiano: una regola in due posti si allontana. Finche' Davide non li rivede (§37, «Per Davide»).
 * Il mock dell'08/10 scriveva «+5%»: vince la decisione.
 *
 * <p><b>Cosa cresce</b>: la distanza o la durata della seduta, non i blocchi della scheda. La scheda resta la seduta
 * che l'atleta ha scritto («Lungo lento, 16 km»); la seduta della quinta settimana e' «17 km», e la pagina lo dice
 * con il «(+1)». I blocchi si leggono dalla scheda, il totale dalla seduta. <b>La palestra non cresce qui</b>: ha la
 * sua progressione per esercizio ({@code LoadProgression}), e un fattore sui minuti non vorrebbe dire niente.
 *
 * <p>Contato dall'inizio del piano, non dalla fine come i piani verso una gara di Hybrx: un piano «Sempre» non ha una
 * fine da cui contare. Una classe senza database e senza stato: le prove la guardano tutta.
 */
public final class LoadGrowth {

    /** Le settimane di un blocco: tre di carico e una di scarico. */
    public static final int BLOCK_WEEKS = 4;

    /**
     * I due giorni prima della gara si fanno a meta' (decisione 9 dell'08/10: «l'ultima settimana e' di scarico e i due
     * giorni prima facili»). Come i giorni facili prima della gara di {@link PlanWriter}, finche' Davide non li rivede.
     */
    static final double EASY_BEFORE_RACE = 0.5;

    /** Quanti giorni prima della gara cominciano lo scarico e i due facili: la settimana della gara. */
    static final int RACE_WEEK_DAYS = 7;

    private LoadGrowth() {
    }

    /** Se la settimana {@code week} (da 1) e' di scarico: l'ultima di ogni blocco. */
    public static boolean isDeload(int week) {
        return week >= BLOCK_WEEKS && week % BLOCK_WEEKS == 0;
    }

    /**
     * Il fattore della settimana {@code week} (da 1) sulla prima: 1, 1,07, 1,14, poi lo scarico al 65% di quella prima;
     * il blocco dopo riparte dalla seconda settimana di quello prima (1,07), come in {@link PlanWriter}, e sale fino al
     * tetto.
     */
    public static double factor(int week, SportType sport) {
        if (week < 1) {
            return 1.0;
        }
        double cap = sport == SportType.SWIMMING ? PlanWriter.IMPROVE_CAP_SWIM : PlanWriter.IMPROVE_CAP;
        int step = 0;
        double last = 1.0;
        for (int n = 1; n <= week; n++) {
            if (isDeload(n)) {
                if (n == week) {
                    return round(last * PlanWriter.DELOAD);
                }
                step = Math.max(0, step - (BLOCK_WEEKS - 2));
                continue;
            }
            last = round(Math.min(cap, 1 + PlanWriter.IMPROVE_STEP * step));
            step++;
        }
        return last;
    }

    /** Che giorno e' rispetto alla gara: la settimana prima scarica, i due giorni prima sono facili, la gara e' sua. */
    public enum RaceDay {
        /** Lontano dalla gara, o senza una gara: il carico della settimana. */
        NORMAL,
        /** Nei sette giorni prima: lo scarico ({@link PlanWriter#DELOAD}). */
        TAPER,
        /** Due giorni prima e il giorno prima: meta' del lavoro. */
        EASY,
        /** La gara: nessuna seduta, e' gia' sul calendario come data. */
        RACE
    }

    /** Cosa e' {@code day} per un piano che finisce con la gara {@code raceDay}, o con nessuna (null). */
    public static RaceDay raceDay(java.time.LocalDate day, java.time.LocalDate raceDay) {
        if (raceDay == null || day.isAfter(raceDay)) {
            return RaceDay.NORMAL;
        }
        long before = java.time.temporal.ChronoUnit.DAYS.between(day, raceDay);
        if (before == 0) {
            return RaceDay.RACE;
        }
        if (before <= 2) {
            return RaceDay.EASY;
        }
        return before < RACE_WEEK_DAYS ? RaceDay.TAPER : RaceDay.NORMAL;
    }

    /**
     * Il fattore di un giorno verso la gara, sulla seduta della scheda: lo scarico e i giorni facili prevalgono sulla
     * crescita della settimana. Il giorno della gara non ha seduta, e chi chiama non la scrive.
     */
    public static double raceFactor(RaceDay day) {
        return switch (day) {
            case TAPER -> PlanWriter.DELOAD;
            case EASY -> EASY_BEFORE_RACE;
            case NORMAL, RACE -> 1.0;
        };
    }

    /**
     * Una seduta di una scheda nella sua settimana: la distanza e i minuti della scheda per il fattore, arrotondati per
     * unita' - i chilometri al mezzo chilometro (al centinaio di metri sotto i cinque, e in vasca), i minuti a cinque - e
     * quanto sono cambiati, per il «(+1)». La palestra torna com'e'.
     *
     * @param metres  la distanza della scheda, o null
     * @param minutes i minuti della scheda, o null
     */
    public static Grown grow(SportType sport, Integer metres, Integer minutes, double factor) {
        if (sport == null || !sport.usesBlocks() || factor == 1.0) {
            return new Grown(metres, minutes, 0, 0);
        }
        Integer grownMetres = metres == null ? null : roundMetres(sport, metres * factor);
        Integer grownMinutes = minutes == null ? null : (int) Math.max(5, Math.round(minutes * factor / 5) * 5);
        return new Grown(grownMetres, grownMinutes,
                metres == null ? 0 : grownMetres - metres,
                minutes == null ? 0 : grownMinutes - minutes);
    }

    /**
     * La seduta cresciuta.
     *
     * @param metresDelta  quanto e' cambiata la distanza, in metri (negativo in uno scarico)
     * @param minutesDelta quanto sono cambiati i minuti
     */
    public record Grown(Integer metres, Integer minutes, int metresDelta, int minutesDelta) {

        /** La distanza in chilometri, per la colonna della seduta; null se non c'e'. */
        public BigDecimal km() {
            return metres == null ? null : BigDecimal.valueOf(metres, 3).stripTrailingZeros();
        }

        /** Il «(+1)» della pagina, nell'unita' della seduta: i chilometri se ha una distanza, se no i minuti. */
        public String delta() {
            if (metres != null && metresDelta != 0) {
                String km = BigDecimal.valueOf(Math.abs(metresDelta), 3).stripTrailingZeros().toPlainString()
                        .replace('.', ',');
                return (metresDelta > 0 ? "+" : "−") + km;
            }
            if (metres == null && minutes != null && minutesDelta != 0) {
                return (minutesDelta > 0 ? "+" : "−") + Math.abs(minutesDelta) + "′";
            }
            return null;
        }
    }

    private static int roundMetres(SportType sport, double metres) {
        int unit = sport == SportType.SWIMMING || metres < 5000 ? 100 : 500;
        return (int) Math.max(unit, Math.round(metres / unit) * unit);
    }

    private static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}
