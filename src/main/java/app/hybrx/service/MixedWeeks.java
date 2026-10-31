package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import app.hybrx.dto.DisciplineMix;
import app.hybrx.service.PlanWriter.Workout;

/**
 * Le settimane di un piano di più discipline: le sedute di ogni disciplina dalla sua regola ({@link PlanWriter}), poi i
 * giorni e chi va in quale giorno, tutte insieme (31/10, Luca: *«il piano deve incastrare tutti con logica, mai ripetute
 * dopo squat pesanti, mai nuoto intenso dopo upper body pesante ecc»*).
 *
 * <p>I giorni sono quelli di {@link ProgrammeWriter#chooseDays} - al centro della settimana, un riposo fra due sedute dove
 * ci sta - e una seduta al giorno. Chi va dove lo decide il costo più basso fra tutte le disposizioni (al più 7! = 5040
 * per settimana), con le regole qui sotto, ognuna con il suo perché. Ogni seduta porta la frase che dice perché sta in quel
 * giorno, quando ce n'è una ({@link Placed#why}). Le regole e i pesi li rivede Davide (DA-FARE §55).
 */
final class MixedWeeks {

    private MixedWeeks() {
    }

    /** Una seduta nel suo giorno, con la chiave del perché o null. */
    record Placed(PlanWriter.Session session, String why) {
    }

    /** Una settimana del piano. */
    record Week(int number, int total, List<Placed> sessions) {
    }

    /** Il giorno dopo pesa sulle gambe: la palestra pesante (intera o di gambe) e i circuiti, che le caricano. */
    static final Set<Workout> HEAVY_LEGS = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_LOWER, Workout.GYM_TEST,
            Workout.GYM_LEGS,
            Workout.HYB_STRENGTH, Workout.HYB_METCON, Workout.HYB_COMPROMISED, Workout.HYB_WOD, Workout.HYB_TEST);

    /** Il giorno dopo pesa su spalle e braccia: la palestra pesante (intera o di busto) o di volume, che non è solo gambe. */
    static final Set<Workout> HEAVY_UPPER = EnumSet.of(Workout.GYM_HEAVY, Workout.GYM_HEAVY_UPPER, Workout.GYM_TEST,
            Workout.GYM_VOLUME, Workout.HYB_STRENGTH);

    /** Le sedute che chiedono gambe fresche: le ripetute, la soglia, il lungo, le salite. */
    static final Set<Workout> WANTS_FRESH_LEGS = EnumSet.of(Workout.RUN_INTERVALS, Workout.RUN_THRESHOLD,
            Workout.RUN_PROGRESSIVE, Workout.RUN_TEST, Workout.RUN_LONG, Workout.HIKE_HILLS, Workout.HIKE_LONG,
            Workout.HIKE_TEST, Workout.WALK_BRISK);

    /** Il nuoto intenso: a ritmo, veloce, il test, e il lungo. */
    static final Set<Workout> INTENSE_SWIM = EnumSet.of(Workout.SWIM_PACE, Workout.SWIM_SPEED, Workout.SWIM_TEST,
            Workout.SWIM_LONG);

    /** Le ripetute o il lungo il giorno dopo gambe pesanti: la regola di Luca, la più cara. */
    static final double FRESH_LEGS_AFTER_HEAVY = 30;
    /** Il nuoto intenso il giorno dopo la palestra pesante sopra: la seconda regola di Luca. */
    static final double SWIM_AFTER_UPPER = 30;
    /** Due sedute dure di fila, di qualunque disciplina. */
    static final double HARD_AFTER_HARD = 15;
    /** La stessa disciplina due giorni di fila: si preferisce alternare. */
    static final double SAME_SPORT_IN_A_ROW = 4;
    /**
     * Lo stesso distretto pesante due giorni di fila (31/10): fra due sedute pesanti dello stesso gruppo muscolare servono
     * 48 ore (ACSM, «Progression models in resistance training», 2009). Come due sedute dure di fila e un poco di più,
     * perché qui è lo stesso muscolo.
     */
    static final double SAME_REGION_HEAVY_AGAIN = 20;
    /** La palestra pesante verso l'inizio e il lungo verso la fine: mezzo punto per giorno di distanza. */
    static final double PER_DAY_OUT_OF_PLACE = 0.5;

    /**
     * Le settimane del piano, dalla prima all'ultima.
     *
     * @param base lo stesso di un piano di una disciplina: lo scopo, le date, i giorni «no» e quelli di altri piani
     */
    static List<Week> write(PlanWriter.Spec base, DisciplineMix mix) {
        if (base == null || mix == null || mix.parts().isEmpty()) {
            return List.of();
        }
        List<List<PlanWriter.Week>> byDiscipline = new ArrayList<>();
        for (DisciplineMix.Part part : mix.parts()) {
            PlanWriter.Spec one = new PlanWriter.Spec(base.purpose(), part.sport(), null, base.planStart(),
                    base.writeFrom(), base.end(), base.raceDay(), Math.max(2, part.times()), Set.of(), Set.of(),
                    base.weeklyKm(), base.flatPace(), base.novice());
            byDiscipline.add(PlanWriter.writeFor(one, part.times()));
        }
        List<Week> weeks = new ArrayList<>();
        int count = byDiscipline.stream().mapToInt(List::size).min().orElse(0);
        for (int w = 0; w < count; w++) {
            List<PlanWriter.Session> sessions = new ArrayList<>();
            PlanWriter.Week first = byDiscipline.get(0).get(w);
            for (List<PlanWriter.Week> discipline : byDiscipline) {
                sessions.addAll(discipline.get(w).sessions());
            }
            sessions = split(sessions);
            LocalDate monday = sessions.isEmpty() ? null : sessions.get(0).day().with(DayOfWeek.MONDAY);
            weeks.add(new Week(first.number(), first.total(),
                    monday == null ? List.of() : place(base, monday, sessions)));
        }
        return List.copyOf(weeks);
    }

    /**
     * La palestra pesante divisa fra gambe e busto (31/10, Luca: «la palestra pesante va divisa»). In un piano con altre
     * discipline una seduta pesante intera stanca insieme le gambe della corsa e le spalle del nuoto: divisa, le gambe
     * pesanti vanno lontano dalla corsa di qualità e il busto lontano dal nuoto duro. Con due sedute di palestra o più la
     * prima pesante diventa di gambe e la seconda di busto (lo schema sopra/sotto, il più usato con l'allenamento
     * concorrente); con una sola resta intera, perché dividerla vorrebbe dire allenare ogni distretto una settimana su due.
     */
    static List<PlanWriter.Session> split(List<PlanWriter.Session> sessions) {
        List<PlanWriter.Session> gym = sessions.stream()
                .filter(one -> one.sport() == app.hybrx.model.SportType.STRENGTH).toList();
        PlanWriter.Session heavy = gym.stream().filter(one -> one.workout() == Workout.GYM_HEAVY).findFirst().orElse(null);
        PlanWriter.Session other = gym.stream()
                .filter(one -> one.workout() == Workout.GYM_VOLUME || one.workout() == Workout.GYM_ACCESSORY)
                .findFirst().orElse(null);
        if (heavy == null || other == null) {
            return sessions;
        }
        List<PlanWriter.Session> out = new ArrayList<>();
        for (PlanWriter.Session one : sessions) {
            Workout as = one == heavy ? Workout.GYM_HEAVY_LOWER : one == other ? Workout.GYM_HEAVY_UPPER : one.workout();
            // Gli argomenti di chi diventa: minuti e serie della seduta pesante, che sono le stesse della chiave nuova.
            List<Object> args = one == other ? heavy.args() : one.args();
            out.add(as == one.workout() ? one
                    : new PlanWriter.Session(one.day(), one.sport(), one.kind(), as, one.km(), heavy.minutes(), args));
        }
        return out;
    }

    /** I giorni della settimana e chi va dove. */
    private static List<Placed> place(PlanWriter.Spec base, LocalDate monday, List<PlanWriter.Session> sessions) {
        Set<DayOfWeek> blocked = EnumSet.noneOf(DayOfWeek.class);
        blocked.addAll(base.unavailable() == null ? Set.of() : base.unavailable());
        LocalDate from = base.writeFrom() == null ? base.planStart() : base.writeFrom();
        Set<LocalDate> taken = base.taken() == null ? Set.of() : base.taken();
        for (int i = 0; i < 7; i++) {
            LocalDate day = monday.plusDays(i);
            boolean nearTheRace = base.raceDay() != null && !day.isBefore(base.raceDay().minusDays(2))
                    && !day.isAfter(base.raceDay());
            if (day.isBefore(from) || day.isAfter(base.end()) || taken.contains(day) || nearTheRace) {
                blocked.add(day.getDayOfWeek());
            }
        }
        List<DayOfWeek> days = ProgrammeWriter.chooseDays(sessions.size(), blocked);
        // Meno giorni che sedute: restano fuori le ultime, cioè le più leggere di ogni disciplina (PlanWriter le mette
        // in coda), cominciando dalla disciplina che ne ha di più.
        List<PlanWriter.Session> kept = trimmed(sessions, days.size());
        int[] order = best(kept, days);
        List<Placed> placed = new ArrayList<>();
        PlanWriter.Session[] onDay = new PlanWriter.Session[8];
        for (int i = 0; i < kept.size(); i++) {
            onDay[days.get(order[i]).getValue()] = kept.get(i);
        }
        for (int d = 1; d <= 7; d++) {
            if (onDay[d] == null) {
                continue;
            }
            PlanWriter.Session one = onDay[d];
            LocalDate day = monday.plusDays(d - 1L);
            PlanWriter.Session moved = new PlanWriter.Session(day, one.sport(), one.kind(), one.workout(), one.km(),
                    one.minutes(), one.args());
            placed.add(new Placed(moved, why(onDay, d)));
        }
        return List.copyOf(placed);
    }

    private static List<PlanWriter.Session> trimmed(List<PlanWriter.Session> sessions, int room) {
        List<PlanWriter.Session> kept = new ArrayList<>(sessions);
        while (kept.size() > room) {
            PlanWriter.Session drop = null;
            long most = -1;
            for (PlanWriter.Session one : kept) {
                long same = kept.stream().filter(other -> other.sport() == one.sport()).count();
                if (same >= most) {
                    most = same;
                    drop = one;
                }
            }
            kept.remove(drop);
        }
        return kept;
    }

    /** La disposizione che costa meno: l'indice del giorno di ogni seduta. A parità, la prima trovata. */
    private static int[] best(List<PlanWriter.Session> sessions, List<DayOfWeek> days) {
        int n = sessions.size();
        int[] current = new int[n];
        for (int i = 0; i < n; i++) {
            current[i] = i;
        }
        int[] best = current.clone();
        double bestCost = Double.MAX_VALUE;
        do {
            double cost = cost(sessions, days, current);
            if (cost < bestCost) {
                bestCost = cost;
                best = current.clone();
            }
        } while (next(current));
        return best;
    }

    /** La permutazione successiva in ordine lessicografico, o falso all'ultima. */
    private static boolean next(int[] a) {
        int i = a.length - 2;
        while (i >= 0 && a[i] >= a[i + 1]) {
            i--;
        }
        if (i < 0) {
            return false;
        }
        int j = a.length - 1;
        while (a[j] <= a[i]) {
            j--;
        }
        int swap = a[i];
        a[i] = a[j];
        a[j] = swap;
        for (int l = i + 1, r = a.length - 1; l < r; l++, r--) {
            swap = a[l];
            a[l] = a[r];
            a[r] = swap;
        }
        return true;
    }

    /** Quanto costa una disposizione: le regole di carico fra giorni di fila, poi dove stanno le sedute nella settimana. */
    static double cost(List<PlanWriter.Session> sessions, List<DayOfWeek> days, int[] order) {
        Workout[] onDay = new Workout[9];
        app.hybrx.model.SportType[] sportOn = new app.hybrx.model.SportType[9];
        double cost = 0;
        for (int i = 0; i < sessions.size(); i++) {
            int d = days.get(order[i]).getValue();
            onDay[d] = sessions.get(i).workout();
            sportOn[d] = sessions.get(i).sport();
            Workout w = sessions.get(i).workout();
            if (HEAVY_LEGS.contains(w) || HEAVY_UPPER.contains(w)) {
                cost += PER_DAY_OUT_OF_PLACE * (d - 1);
            }
            if (w == Workout.RUN_LONG || w == Workout.SWIM_LONG || w == Workout.HIKE_LONG || w == Workout.WALK_LONG) {
                cost += PER_DAY_OUT_OF_PLACE * (7 - d);
            }
        }
        for (int d = 2; d <= 7; d++) {
            Workout before = onDay[d - 1];
            Workout today = onDay[d];
            if (before == null || today == null) {
                continue;
            }
            if (HEAVY_LEGS.contains(before) && WANTS_FRESH_LEGS.contains(today)) {
                cost += FRESH_LEGS_AFTER_HEAVY;
            }
            if (HEAVY_UPPER.contains(before) && INTENSE_SWIM.contains(today)) {
                cost += SWIM_AFTER_UPPER;
            }
            if (before.hard() && today.hard()) {
                cost += HARD_AFTER_HARD;
            }
            if ((HEAVY_LEGS.contains(before) && HEAVY_LEGS.contains(today))
                    || (HEAVY_UPPER.contains(before) && HEAVY_UPPER.contains(today))) {
                cost += SAME_REGION_HEAVY_AGAIN;
            }
            if (sportOn[d - 1] == sportOn[d]) {
                cost += SAME_SPORT_IN_A_ROW;
            }
        }
        return cost;
    }

    /** Perché la seduta del giorno {@code d} sta lì: la chiave della frase, o null quando non c'è niente da dire. */
    private static String why(PlanWriter.Session[] onDay, int d) {
        Workout today = onDay[d].workout();
        Workout before = d > 1 && onDay[d - 1] != null ? onDay[d - 1].workout() : null;
        int first = 1;
        while (first <= 7 && onDay[first] == null) {
            first++;
        }
        if (HEAVY_LEGS.contains(today) && d == first) {
            return "mixedPlan.why.heavyFirst";
        }
        if (before != null && HEAVY_LEGS.contains(before) && !WANTS_FRESH_LEGS.contains(today) && !today.hard()) {
            return "mixedPlan.why.afterLegs";
        }
        if (before != null && HEAVY_UPPER.contains(before) && onDay[d].sport() == app.hybrx.model.SportType.SWIMMING) {
            return "mixedPlan.why.afterUpper";
        }
        // «Arriva fresca» solo quando un riposo la separa da una seduta pesante: detta su ogni seduta dura, dopo un giorno
        // vuoto qualunque, era la stessa frase su tutto il piano (visto con l'utente di prova, 31/10).
        Workout twoBefore = d > 2 && onDay[d - 2] != null ? onDay[d - 2].workout() : null;
        if ((today.hard() || WANTS_FRESH_LEGS.contains(today)) && before == null && twoBefore != null
                && (twoBefore.hard() || HEAVY_LEGS.contains(twoBefore))) {
            return "mixedPlan.why.fresh";
        }
        return null;
    }
}
