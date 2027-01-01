package app.myono.service;

import app.myono.dto.CycleWeek;
import app.myono.dto.PlanWishes;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.dto.PlannedDay;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.CyclePhase;
import app.myono.model.HyroxStation;
import app.myono.model.RaceGoal;
import app.myono.model.RunSession;
import app.myono.model.SessionKind;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Da un blocco di settimane a un programma vero: quanti chilometri, in quali giorni, a che passo.
 *
 * <p><i>"Deve generare un programma di 12 settimane, visionabili una ad una."</i> {@link
 * Periodisation} dice <em>che settimana è</em>; questa classe dice <em>cosa c'è dentro</em>.
 *
 * <p>ANCHE QUESTO È UN CONTO, e per le stesse ragioni. Un modello a cui si chiede dodici settimane di
 * allenamento ne restituisce dodici plausibili — e diverse ogni volta che gliele si richiede, il che
 * rende impossibile la cosa che l'atleta ha chiesto subito dopo: <i>"chiedere feedback all'utente per
 * poter fare modifiche"</i>. Un feedback ha senso solo se, cambiando un ingresso, cambia quello che
 * dipende da quell'ingresso <b>e niente altro</b>. "Troppo volume" deve abbassare i chilometri e
 * lasciare in piedi i giorni, i passi e la forma della periodizzazione; con un rigeneratore
 * stocastico cambia tutto e l'atleta non sa più cosa ha ottenuto.
 *
 * <p>Quello che resta al modello è il giudizio: perché questa settimana è così, cosa guardare, cosa
 * fare se una seduta va storta. Non i numeri.
 *
 * <p>DUE MATEMATICHE, non tre. Maratona e mezza sono la stessa curva con tetti diversi; Hyrox è
 * un'altra materia — <i>"la sfida non è correre 8 km o spingere una slitta, ma correre 1 km a un
 * ritmo dignitoso dopo aver spinto una slitta pesantissima"</i> — e infatti la sua seduta chiave non
 * è un lungo, è {@link SessionKind#COMPROMISED}.
 */
public final class ProgrammeWriter {

    private ProgrammeWriter() {
    }

    // ---------------------------------------------------------------- il volume

    /**
     * Quanto pesa una settimana, come frazione del chilometraggio di partenza.
     *
     * <p>Si parte da 1,00 — cioè <b>da quello che l'atleta ha già fatto</b>, non da quello che
     * dovrebbe fare. È la richiesta nelle sue parole: <i>"il chilometraggio massimo gestito nel mese
     * precedente, per stabilire un punto di partenza sicuro senza impennate"</i>. Una prima settimana
     * più alta del massimo già gestito è la definizione di impennata, e nessun piano che comincia
     * così viene finito.
     *
     * <p>Il picco è a 1,50: una volta e mezza il punto di partenza su un blocco intero. Sembra poco
     * a chi guarda un piano su una rivista, e non lo è: il limite non è quanto si può correre, è
     * quanto si può <em>aggiungere</em> senza rompersi, e il tetto ragionevole sta lì.
     *
     * <p>Nel picco il volume SCENDE mentre l'intensità sale. È la cosa che i piani scritti a mano
     * sbagliano più spesso, perché "picco" suona come "il massimo di tutto".
     *
     * <p>The taper starts at 0.95 (20/12; it was 0.70): about a third below a peak near 1.40, then near half, the
     * guide's -20-30% and -40-50%. From 0.70 the first taper week already took half the volume off.
     */
    private static final Map<CyclePhase, double[]> VOLUME_RAMP = new EnumMap<>(Map.of(
            CyclePhase.BASE, new double[] {1.00, 1.12},
            CyclePhase.BUILD, new double[] {1.15, 1.50},
            CyclePhase.PEAK, new double[] {1.45, 1.25},
            CyclePhase.TAPER, new double[] {0.95, 0.65}));

    /** Una settimana di scarico è poco più di due terzi di quella che sarebbe stata. */
    private static final double DELOAD = .72;

    /**
     * How much a loading week may add to the last one: 10%, the guide's weekly rule (20/12). The ramp alone climbed
     * 1.15 to 1.50 in a four-week build, about 9% a week, but 12% in a three-week one.
     */
    private static final double GROWTH = 1.10;

    /** After a deload the block starts again from the last loading week, not from 10% above it (the guide, §6.1). */
    private static final double AFTER_DELOAD = 1.00;

    /**
     * How much one long run may add to the longest of the last four weeks: 10%, the single-session rule of the guide
     * (Frandsen 2025: longer runs raise overuse injuries), and at least one kilometre, or a 6 km long run never grows.
     */
    static final double LONG_GROWTH = 1.10;

    /** A deload's long run is at most this share of the longest of the last four weeks: a deload long as the peak's is none. */
    private static final double DELOAD_LONG = .80;

    /** The longest long run in minutes, at the long-run pace (the guide's ceiling of duration, 3h00 and 2h30). */
    private static int longestMinutes(RaceGoal goal) {
        return switch (goal) {
            case MARATHON -> 180;
            case HALF_MARATHON -> 150;
            case HYROX -> Integer.MAX_VALUE;
        };
    }

    /** What one week leaves to the next: the rungs, the last loading week and the last long runs (20/12). */
    private static final class Carry {
        private final RaceSessions.Climb climb = new RaceSessions.Climb();
        private final List<HardRun> turn;
        private double lastLoad = -1;
        private boolean afterDeload;
        private final ArrayDeque<BigDecimal> longs = new ArrayDeque<>(4);
        private CyclePhase phase;
        private int loads;

        private Carry(List<HardRun> turn) {
            this.turn = turn;
        }
    }

    // ---------------------------------------------------------------- i passi

    /**
     * I passi, tutti ricavati da un numero solo: il chilometro secco.
     *
     * <p>Un numero e non cinque, perché cinque sono cinque domande a cui un atleta risponde a
     * sentimento e una sola è una cosa che ha davvero corso. Gli scarti sono in secondi al chilometro
     * <em>sopra</em> il chilometro secco, e sono quelli che reggono su tutta la scala: chi fa il
     * chilometro in 3:30 e chi lo fa in 4:45 hanno lo stesso rapporto fra il loro massimale e il loro
     * fondo lento, ed è questo che permette una tabella sola invece di una per fascia.
     *
     * <p>The paces of the quality sessions live with them, in {@link RaceSessions} (20/12).
     */
    private static final int MARATHON_PACE_OVER_FLAT = 70;
    private static final int HALF_PACE_OVER_FLAT = 50;
    private static final int HYROX_RUN_OVER_FLAT = PlanWriter.HYROX_RUN_OVER_FLAT;
    private static final int LONG_OVER_FLAT = 85;
    private static final int EASY_OVER_FLAT = 95;

    /** Il tetto del lungo, per gara. Oltre, si accumulano danni invece che adattamenti. */
    private static int longestRunKm(RaceGoal goal) {
        return switch (goal) {
            case MARATHON -> 32;
            case HALF_MARATHON -> 20;
            case HYROX -> 14;
        };
    }

    /**
     * Quanta parte della settimana se la prende il lungo.
     *
     * <p>Cresce con la fase, e in maratona di quattro punti più che nelle altre due: è la gara in cui
     * il lungo <em>è</em> l'allenamento, e le altre sedute esistono per permettergli di esistere. Su
     * Hyrox il lungo è quasi un contorno, perché la seduta che decide la gara è un'altra.
     */
    private static double longShare(RaceGoal goal, CyclePhase phase) {
        double share = switch (phase) {
            case BASE -> .30;
            case BUILD -> .34;
            case PEAK -> .36;
            case TAPER -> .28;
        };
        return goal == RaceGoal.MARATHON ? share + .04 : share;
    }

    /**
     * Il tetto vero del lungo: mai più di questa frazione della settimana.
     *
     * <p>Serve perché quello che avanza dalla spartizione torna al lungo, e su una settimana da
     * quattro giorni con due occupati "quello che avanza" è tanto: veniva fuori un lungo da 30 km
     * dentro una settimana da 53, cioè il 57%, che è la ricetta per l'infortunio da sovraccarico —
     * <i>"l'ansia numero uno del maratoneta è infortunarsi a un mese dal traguardo"</i>. Oltre questa
     * riga i chilometri si buttano invece di rimetterli addosso all'unica seduta che non li regge:
     * una settimana con pochi giorni disponibili è una settimana che contiene meno, e dirlo è più
     * onesto che far finta di no.
     */
    private static final BigDecimal LONGEST_SHARE_OF_WEEK = new BigDecimal("0.45");

    // ---------------------------------------------------------------- il programma

    /**
     * Le settimane del blocco, riempite.
     *
     * <p>Tutte insieme e non una alla volta: la curva del volume ha bisogno di sapere dov'è il
     * confine della fase per salire da un capo all'altro, e una settimana che non vede le sorelle non
     * può saperlo. È anche la forma che serve alla pagina, che le sfoglia.
     */
    public static List<WeekProgramme> write(RaceGoal goal, List<CycleWeek> block,
            LocalDate raceOn, ProgrammeSetup setup) {
        return write(goal, block, raceOn, setup, PlanWishes.NONE);
    }

    /**
     * Le settimane, con quello che l'atleta ha scritto sotto la proposta del piano (05/11, Luca: «Il nuovo piano deve
     * tenere conto dei giorni no per qualsiasi disciplina»): i giorni «no» sono già fra quelli in cui non può, la disciplina
     * chiesta in un giorno e i giorni senza sedute dure li sistema {@link #wished}. La stessa per il calendario e per la
     * pagina del programma.
     */
    public static List<WeekProgramme> write(RaceGoal goal, List<CycleWeek> block,
            LocalDate raceOn, ProgrammeSetup setup, PlanWishes wishes) {
        return write(goal, block, raceOn, setup, wishes, List.of());
    }

    /** @param turn the hard runs the coach chose for this race ({@link RaceSessions#quality}), or none */
    public static List<WeekProgramme> write(RaceGoal goal, List<CycleWeek> block,
            LocalDate raceOn, ProgrammeSetup setup, PlanWishes wishes, List<HardRun> turn) {
        if (goal == null || block == null || block.isEmpty() || setup == null) {
            return List.of();
        }
        PlanWishes asked = wishes == null ? PlanWishes.NONE : wishes;
        List<WeekProgramme> programme = new ArrayList<>(block.size());
        Carry carry = new Carry(turn == null ? List.of() : List.copyOf(turn));
        for (CycleWeek week : block) {
            WeekProgramme written = wished(writeOne(goal, week, positionInPhase(block, week), raceOn, setup, carry),
                    asked, setup.unavailable());
            WeekProgramme placed = programme.isEmpty() ? written
                    : spacedFrom(programme.get(programme.size() - 1), written, asked.easy());
            programme.add(goal.isEndurance() ? easyNamed(placed, setup) : placed);
        }
        return List.copyOf(programme);
    }

    /**
     * Quanti giorni almeno fra due sedute dure (05/11, Luca, con le ripetute di sabato e quelle di lunedì: «Non ha senso
     * mettere ripetute così vicine tra loro»): due, cioè due giorni interi in mezzo. Fino ad allora ogni settimana sceglieva
     * i suoi giorni da sola, la seduta che si misura nel primo e il lungo nell'ultimo: il lungo della domenica e le ripetute
     * del lunedì dopo, ogni settimana. Una regola di allenamento, confermata da Luca lo stesso giorno: «La distanza di 2 giorni
     * pieni fra 2 sedute dure ci sta».
     */
    static final int HARD_DAYS_APART = 3;

    /** Le sedute dure di un blocco: la seduta che si misura, il lungo, il circuito di Hyrox, la gara. */
    static boolean hard(SessionKind kind) {
        return kind == SessionKind.QUALITY || kind == SessionKind.LONG_RUN || kind == SessionKind.COMPROMISED
                || kind == SessionKind.RACE;
    }

    /**
     * La settimana con la sua seduta dura lontana dall'ultima della settimana prima: se cade a meno di {@link
     * #HARD_DAYS_APART} giorni, si scambia con la prima seduta facile della settimana che sta abbastanza lontana da tutte e
     * due le dure. Se non ce n'è una, la settimana resta com'è: con pochi giorni liberi la vicinanza è il prezzo dei giorni.
     */
    static WeekProgramme spacedFrom(WeekProgramme before, WeekProgramme week) {
        return spacedFrom(before, week, java.util.Set.of());
    }

    /** La stessa, senza portare la seduta dura su un giorno che l'atleta ha voluto senza sedute dure ({@link #wished}). */
    static WeekProgramme spacedFrom(WeekProgramme before, WeekProgramme week, java.util.Set<DayOfWeek> easyDays) {
        LocalDate lastHard = null;
        for (PlannedDay day : before.days()) {
            if (hard(day.kind())) {
                lastHard = day.day();
            }
        }
        if (lastHard == null) {
            return week;
        }
        List<PlannedDay> days = new ArrayList<>(week.days());
        for (int q = 0; q < days.size(); q++) {
            PlannedDay quality = days.get(q);
            if (quality.kind() != SessionKind.QUALITY && quality.kind() != SessionKind.COMPROMISED) {
                continue;
            }
            if (java.time.temporal.ChronoUnit.DAYS.between(lastHard, quality.day()) >= HARD_DAYS_APART) {
                return week;
            }
            for (int e = q + 1; e < days.size(); e++) {
                PlannedDay easy = days.get(e);
                if (easy.isRest() || hard(easy.kind()) || easyDays.contains(easy.day().getDayOfWeek())
                        || java.time.temporal.ChronoUnit.DAYS.between(lastHard, easy.day()) < HARD_DAYS_APART
                        || !farFromTheOthers(days, easy.day(), q, e)) {
                    continue;
                }
                days.set(q, easy.on(quality.day()));
                days.set(e, quality.on(easy.day()));
                return new WeekProgramme(week.week(), week.totalKm(), List.copyOf(days));
            }
            return week;
        }
        return week;
    }

    /**
     * La settimana con quello che l'atleta ha chiesto sotto la proposta del piano ({@link PlanWishes}): prima la disciplina
     * chiesta in un giorno - la sua ultima seduta della settimana, il lungo per la corsa, si scambia con quel giorno - poi i
     * giorni senza sedute dure, dove una dura si scambia con una facile, o con un riposo in un giorno in cui può, che stia
     * lontana dalle altre dure. La settimana della gara resta com'è, e un giorno in cui non può non riceve niente. Quando uno
     * scambio non c'è, la settimana resta com'era: la regola del piano vale più della preferenza.
     */
    static WeekProgramme wished(WeekProgramme week, PlanWishes wishes, java.util.Set<DayOfWeek> unavailable) {
        if (wishes == null || wishes.isEmpty() || week.days().size() != 7
                || week.days().stream().anyMatch(day -> day.kind() == SessionKind.RACE)) {
            return week;
        }
        java.util.Set<DayOfWeek> closed = unavailable == null ? java.util.Set.of() : unavailable;
        List<PlannedDay> days = new ArrayList<>(week.days());
        for (var wish : wishes.sports().entrySet()) {
            int at = wish.getKey().getValue() - 1;
            if (closed.contains(wish.getKey()) || isOf(days.get(at).kind(), wish.getValue())) {
                continue;
            }
            for (int from = days.size() - 1; from >= 0; from--) {
                DayOfWeek fromDay = days.get(from).day().getDayOfWeek();
                if (from != at && isOf(days.get(from).kind(), wish.getValue())
                        && !(wishes.sports().containsKey(fromDay) && isOf(days.get(from).kind(), wishes.sports().get(fromDay)))) {
                    swap(days, at, from);
                    break;
                }
            }
        }
        for (int at = 0; at < days.size(); at++) {
            DayOfWeek atDay = days.get(at).day().getDayOfWeek();
            if (!neverThere(wishes, atDay, days.get(at).kind())) {
                continue;
            }
            // «Domenica mai palestra» (16/12): the session goes to a day that may have it, in exchange for one that may stay.
            for (int other = 0; other < days.size(); other++) {
                PlannedDay there = days.get(other);
                DayOfWeek otherDay = there.day().getDayOfWeek();
                if (other != at && !(there.isRest() && closed.contains(otherDay))
                        && !neverThere(wishes, otherDay, days.get(at).kind())
                        && !neverThere(wishes, atDay, there.kind())) {
                    swap(days, at, other);
                    break;
                }
            }
        }
        for (int at = 0; at < days.size(); at++) {
            if (!wishes.easy().contains(days.get(at).day().getDayOfWeek()) || !hard(days.get(at).kind())) {
                continue;
            }
            int best = -1;
            for (int other = 0; other < days.size(); other++) {
                PlannedDay there = days.get(other);
                DayOfWeek otherDay = there.day().getDayOfWeek();
                boolean wishedThere = wishes.sports().containsKey(otherDay)
                        && isOf(there.kind(), wishes.sports().get(otherDay));
                if (other == at || hard(there.kind()) || wishes.easy().contains(otherDay) || wishedThere
                        || (there.isRest() && closed.contains(otherDay))
                        || !farFromTheOthers(days, there.day(), at, other)) {
                    continue;
                }
                // Prima uno scambio con una seduta (i giorni restano quelli del piano), poi con un riposo.
                if (best < 0 || (days.get(best).isRest() && !there.isRest())) {
                    best = other;
                }
            }
            if (best >= 0) {
                swap(days, at, best);
            }
        }
        return days.equals(week.days()) ? week : new WeekProgramme(week.week(), week.totalKm(), List.copyOf(days));
    }

    /** Whether the athlete said this weekday must never have the discipline of this session. */
    private static boolean neverThere(PlanWishes wishes, DayOfWeek day, SessionKind kind) {
        for (app.myono.model.SportType sport : wishes.never().getOrDefault(day, java.util.Set.of())) {
            if (isOf(kind, sport)) {
                return true;
            }
        }
        return false;
    }

    /** Se una seduta del blocco è di quella disciplina: la corsa per le corse, la palestra, e Hyrox per le stazioni. */
    static boolean isOf(SessionKind kind, app.myono.model.SportType sport) {
        if (kind == null || sport == null) {
            return false;
        }
        return switch (kind) {
            case EASY_RUN, LONG_RUN, QUALITY -> sport == app.myono.model.SportType.RUNNING;
            case COMPROMISED -> sport == app.myono.model.SportType.RUNNING || sport == app.myono.model.SportType.HYROX;
            case METCON -> sport == app.myono.model.SportType.HYROX || sport == app.myono.model.SportType.TRAINING;
            case STRENGTH -> sport == app.myono.model.SportType.STRENGTH;
            case RACE, REST -> false;
        };
    }

    /** Due giorni della settimana si scambiano le sedute, ognuna sul giorno dell'altra. */
    private static void swap(List<PlannedDay> days, int one, int other) {
        PlannedDay first = days.get(one);
        PlannedDay second = days.get(other);
        days.set(one, second.on(first.day()));
        days.set(other, first.on(second.day()));
    }

    /** Se il giorno sta ad almeno {@link #HARD_DAYS_APART} giorni dalle altre dure della settimana. */
    private static boolean farFromTheOthers(List<PlannedDay> days, LocalDate day, int skip, int alsoSkip) {
        for (int i = 0; i < days.size(); i++) {
            if (i != skip && i != alsoSkip && hard(days.get(i).kind())
                    && Math.abs(java.time.temporal.ChronoUnit.DAYS.between(days.get(i).day(), day)) < HARD_DAYS_APART) {
                return false;
            }
        }
        return true;
    }

    /**
     * Dove cade una settimana dentro la sua fase, da 0 (la prima) a 1 (l'ultima).
     *
     * <p>È il numero che fa salire il volume da un capo all'altro della fase invece che a gradini.
     * Una fase di una settimana sola vale 0: sta all'inizio della sua fase, che è anche la fine, e
     * partire dal valore basso è la scelta prudente delle due.
     */
    private static double positionInPhase(List<CycleWeek> block, CycleWeek week) {
        List<CycleWeek> samePhase = block.stream()
                .filter(other -> other.phase() == week.phase())
                .toList();
        if (samePhase.size() <= 1) {
            return 0;
        }
        int index = samePhase.indexOf(week);
        return (double) index / (samePhase.size() - 1);
    }

    /**
     * One week. The volume follows the ramp, but a loading week never adds more than {@link #GROWTH} to the last one,
     * the week after a deload starts again from the last loading week ({@link #AFTER_DELOAD}), and a deload is {@link
     * #DELOAD} of the last loading week.
     */
    private static WeekProgramme writeOne(RaceGoal goal, CycleWeek week, double position,
            LocalDate raceOn, ProgrammeSetup setup, Carry carry) {
        if (week.isRaceWeek() && raceOn != null && week.contains(raceOn)) {
            return raceWeek(week, raceOn, setup);
        }
        if (carry.phase != week.phase()) {
            carry.phase = week.phase();
            carry.loads = 0;
        }
        double[] ramp = VOLUME_RAMP.get(week.phase());
        double factor = ramp[0] + (ramp[1] - ramp[0]) * position;
        if (carry.lastLoad > 0) {
            factor = Math.min(factor, carry.lastLoad * (week.deload() || carry.afterDeload ? AFTER_DELOAD : GROWTH));
        }
        if (week.deload()) {
            factor *= DELOAD;
        } else if (week.phase() != CyclePhase.TAPER) {
            carry.lastLoad = factor;
        }

        BigDecimal weekly = setup.baselineKmPerWeek()
                .multiply(BigDecimal.valueOf(factor))
                .multiply(setup.volumeFactor())
                .setScale(0, RoundingMode.HALF_UP);
        // The week as planned before the athlete's «less volume»: the quality caps read this, so feedback moves km only.
        double planned = setup.baselineKmPerWeek().doubleValue() * factor;

        List<PlannedDay> days = goal.isEndurance()
                ? enduranceWeek(goal, week, weekly, planned, setup, carry)
                : hybridWeek(week, weekly, setup);
        if (!week.deload()) {
            carry.loads++;
        }

        BigDecimal total = days.stream()
                .map(PlannedDay::km)
                .filter(km -> km != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        carry.afterDeload = week.deload();

        return new WeekProgramme(week, total, days);
    }

    // ---------------------------------------------------------------- maratona e mezza

    /** The race pace a flat kilometre is worth, in seconds. */
    static int racePace(RaceGoal goal, int flat) {
        return flat + (goal == RaceGoal.MARATHON ? MARATHON_PACE_OVER_FLAT : HALF_PACE_OVER_FLAT);
    }

    /** The most a target moves the race pace, whatever is asked. */
    private static final double MOST_FASTER = 0.10;

    /**
     * The race pace of a week: with a time to reach (01/01) it goes from what they are worth now to the one of that time, a step
     * a week, and the other paces stay those of their own kilometre, which the running test corrects.
     */
    static int racePaceOf(RaceGoal goal, CycleWeek week, ProgrammeSetup setup) {
        int now = racePace(goal, setup.baselinePaceSecPerKm());
        Integer wanted = setup.targetPaceSecPerKm();
        if (wanted == null) {
            return now;
        }
        if (wanted >= now) {
            return wanted;
        }
        double end = Math.max(wanted, now * (1 - MOST_FASTER));
        double done = week.total() <= 1 ? 1 : (week.number() - 1d) / (week.total() - 1d);
        return (int) Math.round(now + (end - now) * done);
    }

    /**
     * A marathon or half week (20/12): the quality session of the week from {@link RaceSessions}, the long run with a
     * race-pace finish every other loading week of the build and the peak, and easy runs that are not all alike - a
     * shorter recovery run the day after a hard one, one run with strides, and in the build and the peak a medium-long
     * run for who trains on {@link RaceSessions#L3_KM_PER_WEEK} km or more. Which session goes on which day never
     * depends on the kilometres, so «less volume» keeps the days and the sessions.
     */
    private static List<PlannedDay> enduranceWeek(RaceGoal goal, CycleWeek week, BigDecimal weekly, double planned,
            ProgrammeSetup setup, Carry carry) {
        Map<DayOfWeek, SessionKind> slots = place(enduranceShape(setup.usableDays()), setup);

        int flat = setup.baselinePaceSecPerKm();
        int racePace = racePaceOf(goal, week, setup);
        int easyPace = flat + EASY_OVER_FLAT;
        int longPace = flat + LONG_OVER_FLAT;
        int baseline = setup.baselineKmPerWeek().intValue();

        BigDecimal longCeiling = longCeiling(goal, weekly, longPace, carry, week.deload());
        BigDecimal longRun = weekly.multiply(BigDecimal.valueOf(longShare(goal, week.phase())))
                .setScale(0, RoundingMode.HALF_UP)
                .min(longCeiling)
                .max(BigDecimal.valueOf(6));

        RaceSessions.Quality quality = capped(
                RaceSessions.quality(week.phase(), week.deload(), carry.loads, carry.climb, flat, easyPace, carry.turn),
                planned, longRun);
        BigDecimal qualityKm = BigDecimal.valueOf(quality.km()).setScale(1, RoundingMode.HALF_UP);

        Map<DayOfWeek, RunSession> easy = easySessions(slots, week, baseline);
        Split split = split(weekly, longRun, qualityKm, easy, longDayOf(slots), longCeiling, recoveryCap(easyPace));
        longRun = split.longRun();
        carry.longs.addLast(longRun);
        if (carry.longs.size() > 4) {
            carry.longs.removeFirst();
        }
        int finishKm = RaceSessions.finishKm(goal, week.phase(), week.deload(), carry.loads, carry.climb, baseline,
                longRun.intValue());
        int strides = easy.containsValue(RunSession.STRIDES) ? RaceSessions.strides(week.deload(), carry.climb) : 0;

        List<PlannedDay> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = week.monday().plusDays(i);
            SessionKind kind = slots.get(day.getDayOfWeek());
            days.add(switch (kind == null ? SessionKind.REST : kind) {
                case LONG_RUN -> finishKm > 0
                        ? PlannedDay.longWithFinish(day, longRun, longPace, finishKm * 1000, racePace)
                        : PlannedDay.run(day, SessionKind.LONG_RUN, RunSession.LONG, longRun, longPace, null);
                case QUALITY -> PlannedDay.intervals(day, quality.session(), qualityKm, quality.reps(),
                        quality.metres(), quality.pace(), quality.recovery());
                case EASY_RUN -> {
                    RunSession session = easy.get(day.getDayOfWeek());
                    yield PlannedDay.run(day, SessionKind.EASY_RUN, session, split.easy().get(day.getDayOfWeek()),
                            session == RunSession.RECOVERY ? easyPace + RECOVERY_SLOWER : easyPace,
                            session == RunSession.STRIDES ? strides : null);
                }
                case STRENGTH -> PlannedDay.gym(day, SessionKind.STRENGTH, 45);
                default -> PlannedDay.rest(day);
            });
        }
        return List.copyOf(days);
    }

    /** A recovery run is this much slower than an easy one: the guide's «very easy». */
    static final int RECOVERY_SLOWER = 15;

    /** A recovery run lasts 45 minutes at most (the guide: 20-45'). */
    static final int RECOVERY_MINUTES = 45;

    private static BigDecimal recoveryCap(int easyPace) {
        return BigDecimal.valueOf(RECOVERY_MINUTES * 60L / (easyPace + RECOVERY_SLOWER));
    }

    /**
     * The week's easy runs named again on the days where they ended up (20/12): {@link #spacedFrom} and {@link #wished}
     * move a quality session or the long run, and the run after it is not the same day any more. The easy kilometres
     * are the same, handed out again from the longest - a medium-long run, then easy, strides, the eve of the long
     * run, recovery - and a
     * recovery run longer than {@link #RECOVERY_MINUTES} is an easy one.
     */
    static WeekProgramme easyNamed(WeekProgramme week, ProgrammeSetup setup) {
        List<PlannedDay> days = week.days();
        if (days.stream().noneMatch(day -> day.kind() == SessionKind.EASY_RUN && day.hasSession())) {
            return week;
        }
        Map<DayOfWeek, SessionKind> slots = new EnumMap<>(DayOfWeek.class);
        days.stream().filter(day -> !day.isRest()).forEach(day -> slots.put(day.weekday(), day.kind()));
        Map<DayOfWeek, RunSession> named = easySessions(slots, week.week(), setup.baselineKmPerWeek().intValue());
        List<BigDecimal> km = days.stream().filter(day -> day.kind() == SessionKind.EASY_RUN).map(PlannedDay::km)
                .sorted(java.util.Comparator.reverseOrder()).toList();
        Integer strides = days.stream().filter(day -> day.session() == RunSession.STRIDES).map(PlannedDay::reps)
                .findFirst().orElse(null);
        DayOfWeek longDay = longDayOf(slots);
        List<DayOfWeek> order = named.entrySet().stream()
                .sorted(java.util.Comparator.comparingDouble((Map.Entry<DayOfWeek, RunSession> run) ->
                        -weightOn(run, longDay)).thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey)
                .toList();
        int easyPace = setup.baselinePaceSecPerKm() + EASY_OVER_FLAT;
        BigDecimal cap = recoveryCap(easyPace);
        Map<DayOfWeek, PlannedDay> runs = new EnumMap<>(DayOfWeek.class);
        for (int i = 0; i < order.size() && i < km.size(); i++) {
            DayOfWeek day = order.get(i);
            RunSession session = named.get(day);
            if (session == RunSession.RECOVERY && km.get(i).compareTo(cap) > 0) {
                session = RunSession.EASY;
            }
            if (session == RunSession.STRIDES && strides == null) {
                session = RunSession.EASY;
            }
            runs.put(day, PlannedDay.run(week.week().monday().plusDays(day.getValue() - 1), SessionKind.EASY_RUN,
                    session, km.get(i), session == RunSession.RECOVERY ? easyPace + RECOVERY_SLOWER : easyPace,
                    session == RunSession.STRIDES ? strides : null));
        }
        List<PlannedDay> renamed = days.stream().map(day -> runs.getOrDefault(day.weekday(), day)).toList();
        return renamed.equals(days) ? week : new WeekProgramme(week.week(), week.totalKm(), renamed);
    }

    /**
     * The longest the long run may be this week: the race's cap, the share of the week ({@link
     * #LONGEST_SHARE_OF_WEEK}), the guide's duration at the long-run pace, and {@link #LONG_GROWTH} over the longest of
     * the last four weeks; in a deload, {@link #DELOAD_LONG} of it.
     */
    private static BigDecimal longCeiling(RaceGoal goal, BigDecimal weekly, int longPace, Carry carry,
            boolean deload) {
        BigDecimal ceiling = BigDecimal.valueOf(longestRunKm(goal))
                .min(weekly.multiply(LONGEST_SHARE_OF_WEEK).setScale(0, RoundingMode.HALF_UP));
        if (longestMinutes(goal) != Integer.MAX_VALUE) {
            ceiling = ceiling.min(BigDecimal.valueOf(longestMinutes(goal) * 60L / longPace));
        }
        BigDecimal recent = carry.longs.stream().max(BigDecimal::compareTo).orElse(null);
        if (recent != null) {
            BigDecimal grown = recent.multiply(BigDecimal.valueOf(LONG_GROWTH)).setScale(0, RoundingMode.DOWN)
                    .max(recent.add(BigDecimal.ONE));
            ceiling = ceiling.min(grown);
            if (deload) {
                ceiling = ceiling.min(recent.multiply(BigDecimal.valueOf(DELOAD_LONG)).setScale(0, RoundingMode.DOWN));
            }
        }
        return ceiling;
    }

    /**
     * The quality session within the guide's limits (§6.3): threshold work at most 10% of the week and intervals 8%,
     * with a floor of 20 minutes and 3 km, and never longer than the long run. Reps come off, never under {@link
     * RaceSessions.Quality#fewestReps}. Read on the planned week, before «less volume».
     */
    static RaceSessions.Quality capped(RaceSessions.Quality quality, double planned, BigDecimal longRun) {
        double cap = switch (quality.session()) {
            case THRESHOLD -> Math.max(planned * .10, 20 * 60d / quality.pace());
            case INTERVALS -> Math.max(planned * .08, 3);
            default -> Double.MAX_VALUE;
        };
        RaceSessions.Quality kept = quality;
        while (kept.reps() > kept.fewestReps()
                && (kept.workKm() > cap + 1e-9 || kept.km() > longRun.doubleValue())) {
            kept = kept.withReps(kept.reps() - 1);
        }
        return kept;
    }

    /**
     * What each easy run of the week is (20/12). With three easy runs or more, the one the day after the long run is a
     * recovery run, and with four or more also the one after the quality session. In a loading week of the build or
     * the peak, for who trains on {@link RaceSessions#L3_KM_PER_WEEK} km a week or more, the easy run farthest from
     * the long run is a medium-long run: never its eve, since with three easy runs another is always farther. One of
     * those left closes with strides, the one before the quality session when it can be. The rest are easy.
     */
    private static Map<DayOfWeek, RunSession> easySessions(Map<DayOfWeek, SessionKind> slots, CycleWeek week,
            int baseline) {
        Map<DayOfWeek, RunSession> easy = new EnumMap<>(DayOfWeek.class);
        DayOfWeek qualityDay = null;
        DayOfWeek longDay = null;
        for (var slot : slots.entrySet()) {
            if (slot.getValue() == SessionKind.EASY_RUN) {
                easy.put(slot.getKey(), RunSession.EASY);
            } else if (slot.getValue() == SessionKind.QUALITY) {
                qualityDay = slot.getKey();
            } else if (slot.getValue() == SessionKind.LONG_RUN) {
                longDay = slot.getKey();
            }
        }
        // With one or two easy runs they carry the week's volume: neither is short enough to be a recovery run.
        if (easy.size() >= 3 && longDay != null && easy.containsKey(longDay.plus(1))) {
            easy.put(longDay.plus(1), RunSession.RECOVERY);
        }
        if (easy.size() >= 4 && qualityDay != null && easy.containsKey(qualityDay.plus(1))) {
            easy.put(qualityDay.plus(1), RunSession.RECOVERY);
        }
        boolean medium = easy.size() >= 3 && !week.deload() && baseline >= RaceSessions.L3_KM_PER_WEEK
                && (week.phase() == CyclePhase.BUILD || week.phase() == CyclePhase.PEAK);
        if (medium && longDay != null) {
            DayOfWeek from = longDay;
            easy.entrySet().stream().filter(run -> run.getValue() == RunSession.EASY)
                    .map(Map.Entry::getKey)
                    .max(java.util.Comparator.comparingInt((DayOfWeek day) -> apart(day, from))
                            .thenComparing(java.util.Comparator.reverseOrder()))
                    .ifPresent(day -> easy.put(day, RunSession.MEDIUM));
        }
        DayOfWeek strides = qualityDay != null && easy.get(qualityDay.minus(1)) == RunSession.EASY
                ? qualityDay.minus(1)
                : easy.entrySet().stream().filter(run -> run.getValue() == RunSession.EASY)
                        .map(Map.Entry::getKey).findFirst().orElse(null);
        if (strides != null) {
            easy.put(strides, RunSession.STRIDES);
        }
        return easy;
    }

    /** How many days lie between two weekdays, the shorter way round the week. */
    static int apart(DayOfWeek one, DayOfWeek other) {
        int days = Math.abs(one.getValue() - other.getValue());
        return Math.min(days, 7 - days);
    }

    /**
     * Cosa c'è in una settimana, per quanti giorni ci sono.
     *
     * <p>Da due a sette. <i>"Io mi alleno 6 giorni settimanali ad esempio, e chi prepara gare
     * difficilmente sta sotto i 5."</i> Erano da tre a sei, e sbagliavano da tutte e due le parti:
     * tagliavano fuori proprio chi questa pagina la usa davvero, e offrivano un tre che per una
     * maratona è il minimo assoluto.
     *
     * <p>L'ULTIMA DELLA LISTA È SEMPRE LA SEDUTA LUNGA, perché è l'ultima a essere piazzata e finisce
     * nell'ultimo giorno disponibile. Vale anche per la settimana da due, dove di scelte non ce ne
     * sono: si tiene la seduta che si misura e il lungo, e si rinuncia a tutto il resto — con due
     * sedute a settimana un fondo facile in più costerebbe una delle due cose che servono.
     */
    private static List<SessionKind> enduranceShape(int days) {
        return switch (Math.min(7, Math.max(2, days))) {
            case 2 -> List.of(SessionKind.QUALITY, SessionKind.LONG_RUN);
            case 3 -> List.of(SessionKind.QUALITY, SessionKind.EASY_RUN, SessionKind.LONG_RUN);
            case 4 -> List.of(SessionKind.QUALITY, SessionKind.EASY_RUN, SessionKind.STRENGTH,
                    SessionKind.LONG_RUN);
            case 5 -> List.of(SessionKind.QUALITY, SessionKind.EASY_RUN, SessionKind.STRENGTH,
                    SessionKind.EASY_RUN, SessionKind.LONG_RUN);
            case 6 -> List.of(SessionKind.EASY_RUN, SessionKind.QUALITY, SessionKind.EASY_RUN,
                    SessionKind.STRENGTH, SessionKind.EASY_RUN, SessionKind.LONG_RUN);
            // Sette: il giorno in più è un altro fondo facile, non una seconda seduta dura. Chi si
            // allena tutti i giorni lo fa correndo piano il giorno in più, non aggiungendo lavoro.
            default -> List.of(SessionKind.EASY_RUN, SessionKind.QUALITY, SessionKind.EASY_RUN,
                    SessionKind.STRENGTH, SessionKind.EASY_RUN, SessionKind.EASY_RUN,
                    SessionKind.LONG_RUN);
        };
    }

    // ---------------------------------------------------------------- hyrox

    private static List<PlannedDay> hybridWeek(CycleWeek week, BigDecimal weekly,
            ProgrammeSetup setup) {
        Map<DayOfWeek, SessionKind> slots = place(hybridShape(setup.usableDays()), setup);

        int flat = setup.baselinePaceSecPerKm();
        int runPace = flat + HYROX_RUN_OVER_FLAT;
        Intervals compromised = hybridCompromised(week.phase(), runPace).easedIf(week.deload());
        BigDecimal compromisedKm = BigDecimal.valueOf(compromised.totalKm());

        boolean hasLong = slots.containsValue(SessionKind.LONG_RUN);
        BigDecimal longRun = weekly.multiply(BigDecimal.valueOf(longShare(RaceGoal.HYROX, week.phase())))
                .setScale(0, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(longestRunKm(RaceGoal.HYROX)))
                .max(BigDecimal.valueOf(5));

        long easyRuns = slots.values().stream().filter(kind -> kind == SessionKind.EASY_RUN).count();
        Split split = hyroxSplit(weekly, hasLong ? longRun : BigDecimal.ZERO, compromisedKm, easyRuns,
                BigDecimal.valueOf(longestRunKm(RaceGoal.HYROX)));
        longRun = split.longRun();
        BigDecimal perEasy = split.perEasy();

        List<PlannedDay> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = week.monday().plusDays(i);
            SessionKind kind = slots.get(day.getDayOfWeek());
            days.add(switch (kind == null ? SessionKind.REST : kind) {
                case COMPROMISED -> PlannedDay.compromised(day, compromisedKm,
                        compromised.reps(), compromised.metres(), compromised.pace(),
                        compromised.recovery(),
                        HyroxStation.firstOfTheRace(compromised.reps()));
                case LONG_RUN -> PlannedDay.run(day, SessionKind.LONG_RUN, longRun, runPace + 45);
                case EASY_RUN -> PlannedDay.run(day, SessionKind.EASY_RUN, perEasy,
                        flat + EASY_OVER_FLAT);
                case STRENGTH -> PlannedDay.gym(day, SessionKind.STRENGTH, 50);
                case METCON -> PlannedDay.gym(day, SessionKind.METCON, 25);
                default -> PlannedDay.rest(day);
            });
        }
        return List.copyOf(days);
    }

    /**
     * Le frazioni di corsa compromessa, per fase.
     *
     * <p>Otto nel picco non è un numero scelto: è la gara. Ci si arriva da quattro, e il recupero non
     * è un recupero — è la stazione, che è il motivo per cui questa seduta esiste.
     */
    private static Intervals hybridCompromised(CyclePhase phase, int runPace) {
        return switch (phase) {
            case BASE -> new Intervals(4, 1000, runPace, 60);
            case BUILD -> new Intervals(6, 1000, runPace, 60);
            case PEAK -> new Intervals(8, 1000, runPace, 60);
            case TAPER -> new Intervals(4, 1000, runPace + 10, 60);
        };
    }

    private static List<SessionKind> hybridShape(int days) {
        return switch (Math.min(7, Math.max(2, days))) {
            // Con due sedute restano le due che fanno la gara: correre stanchi, e la forza.
            case 2 -> List.of(SessionKind.COMPROMISED, SessionKind.STRENGTH);
            case 3 -> List.of(SessionKind.COMPROMISED, SessionKind.STRENGTH, SessionKind.METCON);
            case 4 -> List.of(SessionKind.COMPROMISED, SessionKind.STRENGTH, SessionKind.METCON,
                    SessionKind.EASY_RUN);
            case 5 -> List.of(SessionKind.STRENGTH, SessionKind.COMPROMISED, SessionKind.STRENGTH,
                    SessionKind.METCON, SessionKind.EASY_RUN);
            case 6 -> List.of(SessionKind.STRENGTH, SessionKind.COMPROMISED, SessionKind.EASY_RUN,
                    SessionKind.STRENGTH, SessionKind.METCON, SessionKind.LONG_RUN);
            // Sette: un fondo facile in più, non una seconda corsa compromessa. Due sedute di corsa
            // compromessa nella stessa settimana sono due settimane di recupero in una.
            default -> List.of(SessionKind.STRENGTH, SessionKind.COMPROMISED, SessionKind.EASY_RUN,
                    SessionKind.STRENGTH, SessionKind.METCON, SessionKind.EASY_RUN,
                    SessionKind.LONG_RUN);
        };
    }

    // ---------------------------------------------------------------- i giorni

    /**
     * In quali giorni cadono le sedute.
     *
     * <p>L'ULTIMA DELLA LISTA VA NELL'ULTIMO GIORNO DISPONIBILE. In entrambe le gare l'ultima voce
     * della forma è la seduta lunga, e la domenica è il giorno in cui la gente ce la fa davvero;
     * riempire dal lunedì in avanti metterebbe il lungo a metà settimana per chi si allena tre
     * volte, che è l'errore più banale possibile in un programma di corsa.
     *
     * <p>UNA TABELLA DI GIORNI E NON UN CONTATORE A PASSO FISSO. La prima stesura riempiva dal fondo
     * saltando un giorno ogni tanto, e con cinque sedute le metteva tutte fra mercoledì e domenica:
     * cinque giorni attaccati e poi due di fila di riposo, cioè la settimana peggiore fra quelle che
     * contengono cinque allenamenti. Il passo fisso non può funzionare, perché la distanza fra le
     * sedute non è costante — con cinque su sette due coppie devono per forza essere attaccate, e
     * quali siano è una scelta, non un resto della divisione.
     *
     * <p>Quando un giorno della tabella è occupato la tabella non serve più, e si torna a
     * distribuire in parti uguali su quelli che restano: è peggio della tabella e meglio di
     * ammucchiare, ed è comunque una settimana che l'atleta ha disegnato dicendo quando non può.
     */
    private static Map<DayOfWeek, SessionKind> place(List<SessionKind> shape,
            ProgrammeSetup setup) {
        List<DayOfWeek> days = chooseDays(shape.size(), setup.unavailable());
        Map<DayOfWeek, SessionKind> slots = new EnumMap<>(DayOfWeek.class);
        for (int i = 0; i < days.size() && i < shape.size(); i++) {
            slots.put(days.get(i), shape.get(i));
        }
        return slots;
    }

    /**
     * I giorni di una settimana con {@code sessions} sedute, saltando quelli che non si possono usare.
     *
     * <p><b>Al centro della settimana, con un giorno di riposo fra due sedute dove ci sta</b> (Luca, 31/10: *«deve ogni
     * volta per quanto possibile smistare i giorni nel centro della settimana con un giorno di riposo tra loro»*). Fino a
     * quel giorno c'era una tabella di giorni preferiti con il lungo la domenica, e con un giorno chiuso le sedute si
     * spargevano dal primo all'ultimo giorno libero: tre sedute di palestra finivano il venerdì, il sabato e la domenica.
     * Ora si provano tutte le scelte possibili fra i giorni liberi (al più 128) e vince quella che costa meno
     * ({@link #cost}): prima i giorni attaccati, poi la distanza dal giovedì, il centro della settimana.
     *
     * <p>Lo usa anche {@link PlanWriter}: la regola dei giorni e' una sola, e due regole metterebbero lo stesso piano in
     * giorni diversi per la stessa persona. L'ordine dei giorni resta quello della settimana: la prima seduta della forma
     * va nel primo giorno scelto, il lungo nell'ultimo.
     */
    static List<DayOfWeek> chooseDays(int sessions, java.util.Set<DayOfWeek> unavailable) {
        List<Integer> free = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            if (!unavailable.contains(DayOfWeek.of(day))) {
                free.add(day);
            }
        }
        int take = Math.min(Math.max(0, sessions), free.size());
        if (take == 0) {
            return List.of();
        }
        int best = -1;
        double bestCost = Double.MAX_VALUE;
        for (int mask = 0; mask < (1 << free.size()); mask++) {
            if (Integer.bitCount(mask) != take) {
                continue;
            }
            List<Integer> days = new ArrayList<>(take);
            for (int i = 0; i < free.size(); i++) {
                if ((mask & (1 << i)) != 0) {
                    days.add(free.get(i));
                }
            }
            double cost = cost(days);
            if (cost < bestCost) {
                bestCost = cost;
                best = mask;
            }
        }
        List<DayOfWeek> chosen = new ArrayList<>(take);
        for (int i = 0; i < free.size(); i++) {
            if ((best & (1 << i)) != 0) {
                chosen.add(DayOfWeek.of(free.get(i)));
            }
        }
        return chosen;
    }

    /** Il giorno al centro della settimana, dal lunedì 1 alla domenica 7: il giovedì. */
    private static final int MIDWEEK = 4;

    /**
     * Quanto costa una scelta di giorni, in ordine dal lunedì: ogni fila di giorni attaccati lunga {@code L} costa 10 per
     * ogni giorno attaccato e 20 per il quadrato di quelli oltre il secondo, cosi' due file da tre costano meno di una da
     * quattro (le sedute stanno larghe quanto si può, {@code ProgrammeWriterTest}); la domenica attaccata al lunedì della
     * settimana dopo 5 (pesa meno: c'è la notte del cambio di settimana); poi la distanza di ogni giorno dal giovedì, e a
     * parità quanto il loro centro si allontana dal giovedì.
     */
    static double cost(List<Integer> days) {
        double cost = 0;
        int run = 1;
        for (int i = 1; i <= days.size(); i++) {
            if (i < days.size() && days.get(i) - days.get(i - 1) == 1) {
                run++;
                continue;
            }
            cost += 10 * (run - 1) + 20 * Math.pow(Math.max(0, run - 2), 2);
            run = 1;
        }
        if (days.size() > 1 && days.get(0) == 1 && days.get(days.size() - 1) == 7) {
            cost += 5;
        }
        double sum = 0;
        for (int day : days) {
            cost += Math.abs(day - MIDWEEK);
            sum += day;
        }
        return cost + Math.abs(sum / days.size() - MIDWEEK) / 10;
    }

    /**
     * Come si spartiscono i chilometri della settimana.
     *
     * <p>IL LUNGO DEVE RESTARE IL PIÙ LUNGO, e la prima stesura non lo garantiva: con quattro sedute
     * c'è un solo fondo facile, e dividendo "quello che avanza" fra un lento solo veniva fuori una
     * settimana con un lento da 17 km e un lungo da 13. Non è un numero brutto, è un piano
     * sbagliato — il lungo è la seduta che prepara la maratona, e una settimana in cui la seduta più
     * lunga è un'altra ha invertito la gerarchia senza dirlo a nessuno.
     *
     * <p>Quindi il fondo facile ha un tetto legato al lungo, e quello che resta fuori torna al lungo
     * fino al suo tetto. Se avanza ancora, si butta: una settimana non si riempie oltre quello che
     * la sua forma può contenere, e insistere vorrebbe dire rimettere i chilometri proprio dove non
     * ci stavano.
     */
    private static Split hyroxSplit(BigDecimal weekly, BigDecimal longRun, BigDecimal fixedKm,
            long easyRuns, BigDecimal longestAllowed) {
        BigDecimal ceilingForLong = longestAllowed.min(
                weekly.multiply(LONGEST_SHARE_OF_WEEK).setScale(0, RoundingMode.HALF_UP));
        if (easyRuns == 0) {
            /*
              Nessun fondo facile: succede nelle settimane da due sedute, dove ci sono solo la
              seduta che si misura e il lungo. Quello che avanza va comunque al lungo, se no una
              settimana da venti chilometri esce con un lungo da sette e una seduta di ripetute da
              otto - cioe' con la seduta piu' lunga che non e' il lungo, il difetto gia' visto una
              volta, in un ramo che allora non passava di qui.
            */
            BigDecimal left = weekly.subtract(longRun).subtract(fixedKm);
            BigDecimal grown = left.signum() > 0 ? longRun.add(left) : longRun;
            return new Split(grown.min(ceilingForLong).max(BigDecimal.ZERO), BigDecimal.ZERO, Map.of());
        }
        BigDecimal left = weekly.subtract(longRun).subtract(fixedKm);
        // Il tetto della gara vale per QUALUNQUE corsa, non solo per quella chiamata "lungo". Senza,
        // una settimana Hyrox da quattro giorni - dove la forma non prevede un lungo e c'e' un solo
        // fondo facile - metteva trentadue chilometri in una sola uscita, cioe' esattamente la
        // distanza che il tetto esiste per vietare. Il vincolo e' sulla seduta, e una seduta non sa
        // come si chiama.
        BigDecimal ceiling = (longRun.signum() > 0
                ? longRun.multiply(EASY_SHARE_OF_LONG).setScale(0, RoundingMode.HALF_UP)
                : weekly).min(longestAllowed);
        BigDecimal perEasy = left.divide(BigDecimal.valueOf(easyRuns), 0, RoundingMode.HALF_UP)
                .max(BigDecimal.valueOf(4))
                .min(ceiling.max(BigDecimal.valueOf(4)));
        BigDecimal spare = left.subtract(perEasy.multiply(BigDecimal.valueOf(easyRuns)));
        BigDecimal grownLong = spare.signum() > 0
                ? longRun.add(spare).min(ceilingForLong)
                : longRun;
        return new Split(grownLong.max(BigDecimal.ZERO), perEasy, Map.of());
    }

    /** Un fondo facile non passa i tre quarti del lungo, se no non è più un fondo facile. */
    private static final BigDecimal EASY_SHARE_OF_LONG = new BigDecimal("0.75");

    /**
     * The marathon and half split (20/12): the easy kilometres shared by weight - a recovery run 0.7, a run with
     * strides 0.9, a medium-long run 1.4, an easy run 1 and 0.8 on the eve of the long run - each between 4 km and three quarters of the long run, a
     * recovery run within {@link #RECOVERY_MINUTES}, and what is left back to the long run up to its ceiling, in whole
     * kilometres, as in {@link #hyroxSplit}.
     */
    private static Split split(BigDecimal weekly, BigDecimal longRun, BigDecimal qualityKm,
            Map<DayOfWeek, RunSession> easy, DayOfWeek longDay, BigDecimal longCeiling, BigDecimal recoveryCap) {
        BigDecimal left = weekly.subtract(longRun).subtract(qualityKm);
        BigDecimal ceilingForLong = longCeiling.max(longRun);
        if (easy.isEmpty()) {
            BigDecimal grown = left.signum() > 0 ? longRun.add(left) : longRun;
            return new Split(grown.min(ceilingForLong).setScale(0, RoundingMode.DOWN), BigDecimal.ZERO, Map.of());
        }
        BigDecimal ceiling = longRun.multiply(EASY_SHARE_OF_LONG).setScale(0, RoundingMode.HALF_UP)
                .max(BigDecimal.valueOf(4));
        Map<DayOfWeek, BigDecimal> km = new EnumMap<>(DayOfWeek.class);
        BigDecimal pool = left.max(BigDecimal.ZERO);
        double weights = easy.entrySet().stream().mapToDouble(run -> weightOn(run, longDay)).sum();
        // Recovery runs first, within their minutes; what they do not take goes to the other easy runs.
        for (var run : easy.entrySet()) {
            if (run.getValue() == RunSession.RECOVERY) {
                km.put(run.getKey(), shareOf(pool, weightOn(run, longDay) / weights, ceiling.min(recoveryCap)));
            }
        }
        BigDecimal rest = pool.subtract(km.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        double others = easy.entrySet().stream().filter(run -> run.getValue() != RunSession.RECOVERY)
                .mapToDouble(run -> weightOn(run, longDay)).sum();
        for (var run : easy.entrySet()) {
            if (run.getValue() != RunSession.RECOVERY) {
                km.put(run.getKey(), shareOf(rest.max(BigDecimal.ZERO), weightOn(run, longDay) / others, ceiling));
            }
        }
        BigDecimal spare = left.subtract(km.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal grown = spare.signum() > 0 ? longRun.add(spare).min(ceilingForLong) : longRun;
        return new Split(grown.setScale(0, RoundingMode.DOWN), BigDecimal.ZERO, km);
    }

    /** An easy run's share of the kilometres, whole, between 4 km and {@code ceiling}. */
    private static BigDecimal shareOf(BigDecimal pool, double share, BigDecimal ceiling) {
        return pool.multiply(BigDecimal.valueOf(share)).setScale(0, RoundingMode.HALF_UP)
                .max(BigDecimal.valueOf(4)).min(ceiling.max(BigDecimal.valueOf(4)));
    }

    /** An easy run's weight on its day: the eve of the long run is lighter, 0.8, so the long run starts fresh. */
    private static double weightOn(Map.Entry<DayOfWeek, RunSession> run, DayOfWeek longDay) {
        boolean eve = longDay != null && run.getKey() == longDay.minus(1) && run.getValue() == RunSession.EASY;
        return eve ? .8 : weightOf(run.getValue());
    }

    private static DayOfWeek longDayOf(Map<DayOfWeek, SessionKind> slots) {
        return slots.entrySet().stream().filter(slot -> slot.getValue() == SessionKind.LONG_RUN)
                .map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private static double weightOf(RunSession session) {
        return switch (session) {
            case RECOVERY -> .7;
            case STRIDES -> .9;
            case MEDIUM -> 1.4;
            default -> 1;
        };
    }

    private record Split(BigDecimal longRun, BigDecimal perEasy, Map<DayOfWeek, BigDecimal> easy) {
        Split {
            easy = easy == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(easy));
        }
    }

    /**
     * La settimana in cui si corre.
     *
     * <p>Due sgambate corte e la gara, il giorno che l'atleta ha segnato — non la domenica, perché
     * le gare non sono tutte di domenica e la data è un dato che l'applicazione ha già. Niente
     * ripetute, niente sala pesi: quello che si poteva guadagnare è guadagnato, e l'unica cosa che
     * si può ancora fare in questa settimana è arrivarci interi.
     *
     * <p>I due giorni prima della gara sono liberi sempre, anche se l'atleta li aveva dichiarati
     * disponibili. È l'unico punto del generatore in cui i giorni dichiarati non comandano, ed è
     * deliberato.
     */
    private static WeekProgramme raceWeek(CycleWeek week, LocalDate raceOn, ProgrammeSetup setup) {
        int flat = setup.baselinePaceSecPerKm();
        List<PlannedDay> days = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            LocalDate day = week.monday().plusDays(i);
            if (day.equals(raceOn)) {
                days.add(new PlannedDay(day, SessionKind.RACE, null, null, null, null, null, null,
                        List.of()));
            } else if (day.isBefore(raceOn.minusDays(2))
                    && !setup.unavailable().contains(day.getDayOfWeek())
                    && (i % 2 == 0)) {
                days.add(PlannedDay.run(day, SessionKind.EASY_RUN, BigDecimal.valueOf(6),
                        flat + EASY_OVER_FLAT));
            } else {
                days.add(PlannedDay.rest(day));
            }
        }
        BigDecimal total = days.stream().map(PlannedDay::km).filter(km -> km != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new WeekProgramme(week, total, List.copyOf(days));
    }

    /**
     * Le ripetute, e quanto misura la seduta intera.
     *
     * <p>Riscaldamento e defaticamento ci sono e valgono due chilometri l'uno: contarli è la
     * differenza fra un totale settimanale che torna e uno che sottostima ogni seduta di quattro
     * chilometri — quattro volte a settimana, per dodici settimane.
     */
    private record Intervals(int reps, int metres, int pace, int recovery) {
        double totalKm() {
            return 4 + reps * metres / 1000d;
        }

        /**
         * Nella settimana di scarico si tolgono due ripetizioni.
         *
         * <p>Scarica anche la seduta che si misura, non solo i chilometri. Su Hyrox era l'unica cosa
         * che rendeva la settimana di scarico visibile: il volume di corsa e' basso e battuto contro
         * il tetto della singola uscita, quindi lo scarico usciva identico alla settimana prima -
         * un'etichetta che diceva "scarico" sopra sette giorni che non scaricavano niente.
         *
         * <p>Il passo resta quello. Uno scarico si fa togliendo lavoro, non rallentandolo: correre
         * piano una seduta di ripetute e' una terza cosa che non allena ne' l'una ne' l'altra.
         */
        Intervals easedIf(boolean deload) {
            return deload ? new Intervals(Math.max(3, reps - 2), metres, pace, recovery) : this;
        }
    }
}
