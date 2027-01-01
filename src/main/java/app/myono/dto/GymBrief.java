package app.myono.dto;

import java.util.List;

import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;

/**
 * Quello che l'atleta chiede a una scheda di palestra, da qualunque parte lo chieda: il modulo della creazione guidata,
 * la chat, un piano che ha bisogno delle sue palestre (04/10, Luca: <i>«Myono prima di creare
 * la scheda deve raccogliere più dati»</i>; 28/11: <i>«che siano nel form, che siano dalla chat, non cambia nulla»</i>).
 *
 * @param times         quante volte a settimana in palestra, da 1 a {@link #MOST_DAYS}
 * @param oneCard       una scheda sola da ripetere ogni volta, invece di una per volta
 * @param split         come dividere le schede, quando sono più di una
 * @param minutes       quanto dura una seduta, riscaldamento compreso
 * @param focus         a cosa serve la palestra
 * @param place         dove si allena, cioè con che cosa
 * @param words         quello che l'atleta ha scritto o detto sulla scheda, con le sue parole, o null
 * @param daysByThePlan se i giorni li decide un piano: il coach non li sceglie, e le schede escono senza un giorno
 * @param picked        gli id degli esercizi scelti dal catalogo (04/12): ci sono per forza, come quelli nominati
 * @param onlyPicked    «Solo questi esercizi»: le schede sono fatte di quelli e basta; mai senza esercizi scelti
 * @param beside        the other sessions of every week of the plan these cards are for (23/12): three runs, so the coach
 *                      knows whose legs they are; empty outside a plan
 * @param days          what the first cards are about, by the weekday the athlete gave them (29/12): the first card is the first
 *                      day's, and so on; empty when the coach divides the week
 * @param muscles       the muscles the athlete touched on the figure (01/01): more sets for them; empty for the whole body
 * @param before        the catalogue ids of the cards these take the place of, after twelve weeks (01/01); empty otherwise
 */
public record GymBrief(int times, boolean oneCard, GymSplit split, int minutes, GymFocus focus, GymPlace place, String words, boolean daysByThePlan, List<String> picked,
        boolean onlyPicked, List<DisciplineMix.Part> beside, java.util.Map<java.time.DayOfWeek, String> days,
        List<CatalogExercise.Muscle> muscles, List<String> before) implements java.io.Serializable {

    private static final long serialVersionUID = 3L;

    /**
     * Le volte a settimana che si possono chiedere: sette, tutti i giorni (Luca, 14/10, «valori da 1 a 7»). Erano sei,
     * «uno deve restare di riposo», quando i giorni si spuntavano.
     */
    public static final int MOST_DAYS = 7;

    /** Le volte proposte a chi non ne ha dette: tre, la frequenza più comune. */
    public static final int DEFAULT_TIMES = 3;

    /** Le durate fra cui si sceglie: una pastiglia ciascuna. */
    public static final List<Integer> MINUTES = List.of(30, 45, 60, 75, 90, 105, 120);

    /** One of the lengths, as a form sends it, or null: Myono chooses. */
    public static Integer minutesFrom(String typed) {
        return typed == null ? null : MINUTES.stream().filter(one -> one.toString().equals(typed.strip())).findFirst().orElse(null);
    }

    /** Quella già scelta quando la pagina si apre: un'ora, la seduta più comune. */
    public static final int DEFAULT_MINUTES = 60;

    /** Quanti esercizi si possono scegliere dal catalogo per una richiesta. */
    public static final int MOST_PICKED = 12;

    /** Senza esercizi scelti: ogni ingresso tranne la creazione guidata. */
    public GymBrief(int times, boolean oneCard, GymSplit split, int minutes, GymFocus focus, GymPlace place,
            String words, boolean daysByThePlan) {
        this(times, oneCard, split, minutes, focus, place, words, daysByThePlan, List.of(), false, List.of(), null, null, null);
    }

    /** Le volte dentro ai limiti, e le scelte mancanti lasciate al coach: chi chiama non deve ricordarselo. */
    public GymBrief {
        times = Math.max(1, Math.min(MOST_DAYS, times));
        split = split == null ? GymSplit.COACH_DECIDES : split;
        focus = focus == null ? GymFocus.COACH_DECIDES : focus;
        place = place == null ? GymPlace.FULL_GYM : place;
        minutes = MINUTES.contains(minutes) ? minutes : DEFAULT_MINUTES;
        words = words == null || words.isBlank() ? null : words.strip();
        picked = picked == null ? List.of() : List.copyOf(picked.stream()
                .filter(id -> id != null && app.myono.service.ExerciseCatalog.ID.matcher(id).matches())
                .distinct().limit(MOST_PICKED).toList());
        onlyPicked = onlyPicked && !picked.isEmpty();
        beside = beside == null ? List.of() : List.copyOf(beside);
        muscles = muscles == null ? List.of() : List.copyOf(muscles.stream().distinct().toList());
        before = before == null ? List.of() : List.copyOf(before.stream().distinct().toList());
        days = java.util.Collections.unmodifiableMap(new GymDays(null, days, null).asked());
    }

    /** Quello che l'atleta ha chiesto in chat: le volte, e il resto solo se l'ha detto. */
    public static GymBrief fromChat(int times, Integer minutes, GymPlace place, String words) {
        return new GymBrief(times, false, null, minutes == null ? DEFAULT_MINUTES : minutes, null, place, words, false);
    }

    /** Le palestre che mancano a un piano: i giorni li decide il piano. */
    public static GymBrief forAPlan(int times) {
        return new GymBrief(times, false, null, DEFAULT_MINUTES, null, null, null, true);
    }

    /**
     * Le palestre che mancano a un piano, con quello che l'atleta ha chiesto nel suo modulo (30/11, Luca: «non ti permette
     * di specificare cosa vuoi dalla scheda, come invece fa il builder»): le scelte di questo brief, le volte e i giorni del
     * piano. Una scheda per volta: con «Una sola» il piano avrebbe una palestra senza scheda.
     */
    public GymBrief forThePlan(int count) {
        return new GymBrief(count, false, split, minutes, focus, place, words, true, picked, onlyPicked, beside, days, muscles, before);
    }

    /** The same, with what the first cards are about ({@link #days}). */
    public GymBrief withDays(java.util.Map<java.time.DayOfWeek, String> asked) {
        return new GymBrief(times, oneCard, split, minutes, focus, place, words, daysByThePlan, picked, onlyPicked, beside, asked, muscles, before);
    }

    /** The same, knowing the other sessions of every week of the plan ({@link #beside}). */
    public GymBrief withBeside(List<DisciplineMix.Part> others) {
        return new GymBrief(times, oneCard, split, minutes, focus, place, words, daysByThePlan, picked, onlyPicked, others, days, muscles, before);
    }

    /**
     * Lo stesso brief, con le parole scritte sotto la proposta dopo quelle del modulo (04/12): la proposta rifatta le legge
     * tutte, e una seconda modifica tiene la prima. Al più il doppio della casella del modulo: il resto, il più vecchio,
     * cade.
     */
    public GymBrief withMoreWords(String more) {
        if (more == null || more.isBlank()) {
            return this;
        }
        String all = words == null ? more.strip() : words + "\n" + more.strip();
        int most = 2 * TextLimits.GYM_PREFERENCES;
        return new GymBrief(times, oneCard, split, minutes, focus, place,
                all.length() <= most ? all : all.substring(all.length() - most), daysByThePlan, picked, onlyPicked, beside, days, muscles, before);
    }

    /** The same, for these muscles ({@link #muscles}). */
    public GymBrief focusedOn(List<CatalogExercise.Muscle> touched) {
        return new GymBrief(times, oneCard, split, minutes, focus, place, words, daysByThePlan, picked, onlyPicked, beside, days,
                touched, before);
    }

    /** The same, in the place of cards made of these exercises. */
    public GymBrief after(List<String> exercises) {
        return new GymBrief(times, oneCard, split, minutes, focus, place, words, daysByThePlan, picked, onlyPicked, beside, days,
                muscles, exercises);
    }

    /** The longest {@link #column} there is, with room: every muscle touched. */
    public static final int COLUMN = 400;

    /** What the plan after this one asks again: what the gym is for, the minutes, the split, the place and the muscles. */
    public String column() {
        return String.join("|", focus.name(), String.valueOf(minutes), split.name(), place.name(),
                muscles.stream().map(Enum::name).collect(java.util.stream.Collectors.joining(",")));
    }

    /** What {@link #column} wrote, or null: nothing written, or by a version that said it in another way. */
    public static GymBrief read(String stored) {
        String[] parts = stored == null ? new String[0] : stored.split("\\|", -1);
        if (parts.length != 5) {
            return null;
        }
        try {
            return new GymBrief(1, false, GymSplit.valueOf(parts[2]), Integer.parseInt(parts[1]), GymFocus.valueOf(parts[0]),
                    GymPlace.valueOf(parts[3]), null, true).focusedOn(CatalogExercise.Muscle.named(List.of(parts[4].split(","))));
        } catch (IllegalArgumentException older) {
            return null;
        }
    }

    /** About how many exercises a session of these minutes has: what the slider says, and what the coach is told (01/01). */
    public static int exercisesIn(int minutes) {
        return minutes <= 30 ? 3 : minutes / 15 + 2;
    }

    /** Quante schede si chiedono: una per volta, o una sola. */
    public int cards() {
        return oneCard ? 1 : times;
    }
}
