package app.myono.service;

import app.myono.dto.CycleWeek;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Il blocco di preparazione, scomposto in settimane, contando a ritroso dal giorno della gara.
 *
 * <p><i>"Inserita la data dell'evento, l'AI scompone i mesi rimanenti in blocchi di periodizzazione
 * (Fase di Base, Costruzione, Picco, Tapering)."</i>
 *
 * <p>QUESTO NON LO FA IL MODELLO, E NON E' UN RISPARMIO: e' la regola di questa applicazione. Una
 * periodizzazione e' aritmetica — quante settimane mancano, quante ne prende lo scarico, dove cade
 * il confine fra due fasi — e un prompt che chiede a un modello di dividere diciassette settimane in
 * quattro blocchi restituisce una divisione plausibile, non la stessa divisione due volte. L'atleta
 * che apre l'applicazione il martedi' e il giovedi' deve leggere lo stesso numero, e il riquadro
 * della settimana e il coach devono dire la stessa cosa. Al modello resta cosa mettere DENTRO una
 * settimana, che e' un giudizio; quale settimana sia, e' un conto.
 *
 * <p>SI CONTA DALLA FINE. Lo scarico di una maratona sono le ultime tre settimane, qualunque sia la
 * lunghezza del blocco: contato dall'inizio, un blocco di dieci settimane e uno di venti
 * finirebbero con scarichi diversi, che e' il modo esatto in cui si arriva stanchi al via. Quindi si
 * parte dal giorno della gara e si risale — scarico, picco, costruzione — e alla base resta quello
 * che avanza. La base e' l'unica fase che puo' essere lunga o corta a seconda di quanto tempo c'e',
 * ed e' giusto cosi': e' l'unica in cui il tempo in piu' si puo' spendere senza rischio.
 *
 * <p>Le settimane sono quelle di {@link TrainingWeek}, da lunedi' a domenica. Non e' un dettaglio: se
 * la "settimana 1" partisse dal giorno dell'iscrizione, le settimane del blocco e quelle della
 * striscia in home sarebbero sfalsate, e la stessa domenica sarebbe la fine di una settimana e la
 * meta' di un'altra.
 */
public final class Periodisation {

    /**
     * Quante settimane vuole lo scarico, per gara.
     *
     * <p>Tre per la maratona e due per la mezza e per Hyrox: non e' simmetria, e' la distanza che
     * decide quanto ci mette un atleta a smaltire il carico. Su Hyrox uno scarico lungo costa piu' di
     * quanto rende, perche' la tolleranza alla corsa compromessa si perde in fretta.
     */
    private static int taperWeeksFor(RaceGoal goal) {
        return goal == RaceGoal.MARATHON ? 3 : 2;
    }

    /** Il picco e' tre settimane per tutte e tre le gare: e' quanto dura, non quanto manca. */
    private static final int PEAK_WEEKS = 3;

    /**
     * Quanta parte di cio' che resta va alla costruzione invece che alla base.
     *
     * <p>Poco piu' della meta'. La costruzione e' la fase in cui si accumula davvero, ed e' quella in
     * cui si guadagna: darle meno della meta' vuol dire arrivare al picco senza averci messo dentro
     * niente. Darle molto di piu' vuol dire cominciare a caricare su un motore che non c'e' ancora, e
     * questa e' la fase in cui la gente si fa male.
     */
    private static final double BUILD_SHARE = .55;

    /**
     * Sotto le tre settimane una fase non puo' avere uno scarico; since 20/12 the shortest cycle with one, and the
     * shortest span of base and build that has one.
     *
     * <p>Una fase di due settimane che ne scarica una ha caricato una settimana sola: non e' una fase
     * di allenamento, e' una settimana con un contorno.
     */
    private static final int SHORTEST_PHASE_WITH_A_DELOAD = 3;

    private Periodisation() {
    }

    /**
     * Il blocco intero, settimana per settimana, dalla prima alla settimana della gara.
     *
     * <p>Lista vuota se la gara e' prima dell'inizio, che e' l'unica combinazione priva di senso.
     * Vuota e non un'eccezione: chi chiama sta disegnando una pagina, e una pagina senza blocco e' una
     * pagina normale — quella che l'applicazione ha sempre mostrato.
     */
    public static List<CycleWeek> of(RaceGoal goal, LocalDate startOn, LocalDate raceOn) {
        if (goal == null) {
            return List.of();
        }
        return of(taperWeeksFor(goal), startOn, raceOn);
    }

    /**
     * Lo stesso blocco per una gara che non e' maratona, mezza o Hyrox, con lo scarico che chiede chi
     * chiama: {@link PlanWriter} ne usa una settimana sola, quella della gara (DECISIONI 2026-10-03 (33)).
     */
    static List<CycleWeek> of(int taperWeeks, LocalDate startOn, LocalDate raceOn) {
        if (startOn == null || raceOn == null || raceOn.isBefore(startOn)) {
            return List.of();
        }

        TrainingWeek first = TrainingWeek.containing(startOn);
        TrainingWeek last = TrainingWeek.containing(raceOn);
        int total = (int) ChronoUnit.WEEKS.between(first.monday(), last.monday()) + 1;

        int taper = share(taperWeeks, total, 4);
        int peak = share(PEAK_WEEKS, total - taper, 3);
        int left = total - taper - peak;
        int build = (int) Math.round(left * BUILD_SHARE);
        int base = left - build;

        List<CycleWeek> weeks = new ArrayList<>(total);
        LocalDate monday = first.monday();
        for (int number = 1; number <= total; number++) {
            CyclePhase phase = phaseOf(number, base, build, peak);
            weeks.add(new CycleWeek(number, total, phase,
                    isDeload(number, phase, base, build),
                    monday, monday.plusDays(6)));
            monday = monday.plusWeeks(1);
        }
        return List.copyOf(weeks);
    }

    /** Dove cade una settimana, date le lunghezze delle prime tre fasi. */
    private static CyclePhase phaseOf(int number, int base, int build, int peak) {
        if (number <= base) {
            return CyclePhase.BASE;
        }
        if (number <= base + build) {
            return CyclePhase.BUILD;
        }
        if (number <= base + build + peak) {
            return CyclePhase.PEAK;
        }
        return CyclePhase.TAPER;
    }

    /**
     * Whether a week of the base or the build is a deload: every three or four weeks, and always the last week before
     * the peak (20/12, the guide's 3:1 and 2:1 cycles).
     *
     * <p>Until then only the last week of the base and the last of the build were deloads, so a 20-week marathon ran
     * seven loading weeks in a row - the guide allows four at most. The base and the build are now one span cut into
     * cycles of three or four weeks, the shorter first, each closed by a deload: twelve weeks still deload on 3 and
     * 6, and «Settimana 4 di 12: Accumulo volume» is still a loading week. A span of five is one cycle (four loads
     * and a deload): cut in two, it would end with one loading week and a deload. Below three weeks there is none.
     *
     * <p>Nel picco e nello scarico non ce n'e' nessuno: il primo e' troppo corto per spezzarlo, il secondo e' gia'
     * tutto una discesa.
     */
    private static boolean isDeload(int number, CyclePhase phase, int base, int build) {
        int span = base + build;
        if ((phase != CyclePhase.BASE && phase != CyclePhase.BUILD) || span < SHORTEST_PHASE_WITH_A_DELOAD) {
            return false;
        }
        int cycles = (span + LONGEST_CYCLE - 1) / LONGEST_CYCLE;
        while (cycles > 1 && span / cycles < SHORTEST_PHASE_WITH_A_DELOAD) {
            cycles--;
        }
        // Cycles as even as they can be, the shorter first: the ends of the cycles are the deloads.
        int end = 0;
        for (int cycle = 0; cycle < cycles; cycle++) {
            end += span / cycles + (cycle >= cycles - span % cycles ? 1 : 0);
            if (number == end) {
                return true;
            }
        }
        return false;
    }

    /** The longest cycle: three loading weeks and a deload. */
    private static final int LONGEST_CYCLE = 4;

    /**
     * Quante settimane puo' prendersi una fase che ne vorrebbe {@code wanted}, su un blocco lungo
     * {@code available}.
     *
     * <p>Il divisore e' il freno: una fase non puo' prendersi piu' di un {@code slice}-esimo di cio'
     * che c'e'. Serve per i blocchi corti — chi si iscrive a una maratona fra cinque settimane non ha
     * tre settimane di scarico da spendere, ne ha una, e il resto lo deve allenare. Senza il freno, un
     * blocco corto sarebbe quasi tutto rifinitura di un lavoro mai fatto.
     */
    private static int share(int wanted, int available, int slice) {
        if (available <= 0) {
            return 0;
        }
        return Math.min(wanted, Math.max(1, available / slice));
    }

    /** La settimana del blocco in cui cade un giorno, se il blocco ne contiene una. */
    public static java.util.Optional<CycleWeek> weekOn(List<CycleWeek> block, LocalDate day) {
        if (block.isEmpty() || day == null) {
            return java.util.Optional.empty();
        }
        return block.stream().filter(week -> week.contains(day)).findFirst();
    }
}
