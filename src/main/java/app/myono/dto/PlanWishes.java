package app.myono.dto;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.myono.model.SportType;

/**
 * Quello che il riquadro di «Nuovo piano» ha detto della settimana, in un elenco chiuso (05/11, Luca: <i>«deve essere proprio
 * solo un riquadro in cui l'utente può scrivere cose e la creazione del piano le tiene in considerazione»</i>, con gli esempi
 * «domenica sempre corsa, lunedì sempre palestra, mai attività pesanti al giovedì»). Le parole le legge il modello una volta,
 * alla creazione ({@code PlanNoteReader}); il piano tiene solo questo, e lo rispetta a ogni settimana che riscrive.
 *
 * @param off    i giorni in cui ha detto che non si allena: vanno con quelli spuntati in «I giorni in cui non puoi
 *               allenarti», e si salvano lì
 * @param sports la disciplina che vuole in un giorno, fra quelle del piano
 * @param easy   i giorni senza sedute dure
 * @param apart  «mai due sedute uguali di fila» (07/11): la stessa disciplina mai in due giorni consecutivi, come il «Mai» di
 *               «Due attività uguali di fila»; si salva con il piano
 * @param nextWeek «parto dalla prossima settimana» (07/11): il piano comincia il lunedì dopo, come «Inizia lunedì» del modulo;
 *               vale alla creazione e non si salva
 * @param never  the disciplines a weekday must never have (16/12, «Domenica mai palestra» got a gym every Sunday: the reader
 *               could only say «gym on Sunday» or «no training on Sunday»)
 * @param runs   the hard runs the athlete asked for, in the order they take turns (20/12, Luca on 16/12: «alterna una
 *               settimana soglia e una settimana ripetute», and the plan wrote threshold and long runs only); empty when
 *               they said nothing, and the plan keeps its own turns
 */
public record PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy, boolean apart,
        boolean nextWeek, Map<DayOfWeek, Set<SportType>> never, List<HardRun> runs) implements java.io.Serializable {

    /** The hard runs an athlete can ask for by name: the four the plan writes for running and trail. */
    public enum HardRun { THRESHOLD, INTERVALS, FARTLEK, HILLS }

    /** A turn is at most four hard runs: «two weeks of threshold, then intervals» is three. */
    public static final int MOST_RUNS = 4;

    /** «RUNS=THRESHOLD,INTERVALS»: the hard runs in their turn, one piece without a day. */
    private static final String RUNS = "RUNS=";

    public static final PlanWishes NONE = new PlanWishes(Set.of(), Map.of(), Set.of());

    /** La parola della colonna per «mai due uguali di fila»: un pezzo senza giorno. */
    private static final String APART = "APART";

    /** Senza le due regole del 07/11: i giorni soltanto, com'era dal 05/11. */
    public PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy) {
        this(off, sports, easy, false, false);
    }

    /** Without the disciplines a day must never have, as before 16/12. */
    public PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy, boolean apart,
            boolean nextWeek) {
        this(off, sports, easy, apart, nextWeek, Map.of());
    }

    /** Without the hard runs asked by name, as before 20/12. */
    public PlanWishes(Set<DayOfWeek> off, Map<DayOfWeek, SportType> sports, Set<DayOfWeek> easy, boolean apart,
            boolean nextWeek, Map<DayOfWeek, Set<SportType>> never) {
        this(off, sports, easy, apart, nextWeek, never, List.of());
    }

    /**
     * These rules and then others, the ones of a second «Cambia qualcosa» (28/12): where they disagree the last word wins.
     *
     * @param on the days the last words gave back («anzi, il giovedì posso»)
     */
    public PlanWishes then(PlanWishes later, Set<DayOfWeek> on) {
        Set<DayOfWeek> no = EnumSet.noneOf(DayOfWeek.class);
        no.addAll(off);
        no.removeAll(on);
        no.removeAll(later.sports.keySet());
        no.addAll(later.off);
        Map<DayOfWeek, SportType> wanted = new EnumMap<>(DayOfWeek.class);
        sports.forEach((day, sport) -> {
            if (!later.never(day, sport)) {
                wanted.put(day, sport);
            }
        });
        wanted.putAll(later.sports);
        Map<DayOfWeek, Set<SportType>> not = new EnumMap<>(DayOfWeek.class);
        for (PlanWishes said : List.of(this, later)) {
            said.never.forEach((day, some) -> not.computeIfAbsent(day, any -> EnumSet.noneOf(SportType.class)).addAll(some));
        }
        later.sports.forEach((day, sport) -> not.getOrDefault(day, EnumSet.noneOf(SportType.class)).remove(sport));
        Set<DayOfWeek> light = EnumSet.noneOf(DayOfWeek.class);
        light.addAll(easy);
        light.addAll(later.easy);
        wanted.keySet().removeAll(no);
        not.keySet().removeAll(no);
        light.removeAll(no);
        return new PlanWishes(no, wanted, light, apart || later.apart, nextWeek || later.nextWeek, not,
                later.runs.isEmpty() ? runs : later.runs);
    }

    /** The same wishes without the hard runs: a race block keeps its own sessions, phase by phase. */
    public PlanWishes withoutRuns() {
        return new PlanWishes(off, sports, easy, apart, nextWeek, never, List.of());
    }

    /** Whether the athlete said this weekday must never have this discipline. */
    public boolean never(DayOfWeek day, SportType sport) {
        Set<SportType> no = never.get(day);
        return no != null && sport != null && no.contains(sport);
    }

    /** Al più sette regole per tipo, e la colonna (V205) le tiene tutte: «SUNDAY=RUNNING;THURSDAY=EASY» sono 30 caratteri. */
    public static final int COLUMN = 200;

    private static final String EASY = "EASY";

    /** «SUNDAY!=STRENGTH»: the discipline that weekday must never have. */
    private static final String NEVER = "!=";

    public PlanWishes {
        off = off == null || off.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(off));
        sports = sports == null || sports.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(sports));
        easy = easy == null || easy.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(easy));
        Map<DayOfWeek, Set<SportType>> kept = new EnumMap<>(DayOfWeek.class);
        if (never != null) {
            never.forEach((day, no) -> {
                if (day != null && no != null && !no.isEmpty()) {
                    kept.put(day, Set.copyOf(EnumSet.copyOf(no)));
                }
            });
        }
        never = Map.copyOf(kept);
        runs = java.util.Collections.unmodifiableList(new ArrayList<>(runs == null ? List.of()
                : runs.stream().filter(java.util.Objects::nonNull).limit(MOST_RUNS).toList()));
    }

    public boolean isEmpty() {
        return off.isEmpty() && sports.isEmpty() && easy.isEmpty() && !apart && !nextWeek && never.isEmpty()
                && runs.isEmpty();
    }

    /** Senza i giorni «no», che stanno nella colonna di sempre: quello che le settimane rileggono dal piano. */
    public PlanWishes withoutOff() {
        return new PlanWishes(Set.of(), sports, easy, apart, nextWeek, never, runs);
    }

    /** The same rules for these days only, all of them days of training. */
    public PlanWishes within(java.util.Collection<DayOfWeek> days) {
        Map<DayOfWeek, SportType> wanted = new EnumMap<>(DayOfWeek.class);
        wanted.putAll(sports);
        wanted.keySet().retainAll(days);
        Map<DayOfWeek, Set<SportType>> not = new EnumMap<>(DayOfWeek.class);
        not.putAll(never);
        not.keySet().retainAll(days);
        Set<DayOfWeek> light = EnumSet.noneOf(DayOfWeek.class);
        light.addAll(easy);
        light.retainAll(days);
        return new PlanWishes(Set.of(), wanted, light, apart, nextWeek, not, runs);
    }

    /** La forma della colonna: «SUNDAY=RUNNING;THURSDAY=EASY», nell'ordine dei giorni; null quando non c'è niente. */
    public String column() {
        StringBuilder text = new StringBuilder();
        // First, so that a long list of days never pushes it out of the column.
        if (!runs.isEmpty()) {
            text.append(RUNS).append(String.join(",", runs.stream().map(HardRun::name).toList()));
        }
        for (DayOfWeek day : DayOfWeek.values()) {
            if (sports.containsKey(day)) {
                text.append(text.isEmpty() ? "" : ";").append(day.name()).append('=').append(sports.get(day).name());
            }
            if (easy.contains(day)) {
                text.append(text.isEmpty() ? "" : ";").append(day.name()).append('=').append(EASY);
            }
            if (never.containsKey(day)) {
                for (SportType sport : EnumSet.copyOf(never.get(day))) {
                    text.append(text.isEmpty() ? "" : ";").append(day.name()).append(NEVER).append(sport.name());
                }
            }
        }
        if (apart) {
            text.append(text.isEmpty() ? "" : ";").append(APART);
        }
        // A rule that does not fit the column is dropped whole, never cut in the middle.
        while (text.length() > COLUMN) {
            text.setLength(Math.max(0, text.lastIndexOf(";")));
        }
        return text.isEmpty() ? null : text.toString();
    }

    /** La colonna riletta; un pezzo che non si legge si salta, come una disciplina che non c'è più. */
    public static PlanWishes read(String stored) {
        if (stored == null || stored.isBlank()) {
            return NONE;
        }
        Map<DayOfWeek, SportType> sports = new EnumMap<>(DayOfWeek.class);
        Set<DayOfWeek> easy = EnumSet.noneOf(DayOfWeek.class);
        Map<DayOfWeek, Set<SportType>> never = new EnumMap<>(DayOfWeek.class);
        List<HardRun> runs = new ArrayList<>();
        boolean apart = false;
        for (String piece : stored.split(";")) {
            if (APART.equals(piece.strip())) {
                apart = true;
                continue;
            }
            if (piece.strip().startsWith(RUNS)) {
                for (String one : piece.strip().substring(RUNS.length()).split(",")) {
                    try {
                        runs.add(HardRun.valueOf(one.strip().toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException unknown) {
                        // a kind of run that is no longer there: the rest of the turn stays
                    }
                }
                continue;
            }
            if (piece.contains(NEVER)) {
                String[] no = piece.split(NEVER, 2);
                DayOfWeek day = day(no[0]);
                try {
                    if (day != null) {
                        never.computeIfAbsent(day, d -> EnumSet.noneOf(SportType.class))
                                .add(SportType.valueOf(no[1].strip().toUpperCase(Locale.ROOT)));
                    }
                } catch (IllegalArgumentException unknown) {
                    // una disciplina che non c'è più: la regola se ne va
                }
                continue;
            }
            String[] pair = piece.split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            DayOfWeek day = day(pair[0]);
            if (day == null) {
                continue;
            }
            String value = pair[1].strip().toUpperCase(Locale.ROOT);
            if (EASY.equals(value)) {
                easy.add(day);
                continue;
            }
            try {
                sports.put(day, SportType.valueOf(value));
            } catch (IllegalArgumentException unknown) {
                // una disciplina che non c'è più: la regola se ne va
            }
        }
        return new PlanWishes(Set.of(), sports, easy, apart, false, never, runs);
    }

    private static DayOfWeek day(String raw) {
        try {
            return DayOfWeek.valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
