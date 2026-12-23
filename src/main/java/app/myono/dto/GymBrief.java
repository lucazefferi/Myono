package app.myono.dto;

import java.util.List;

import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;

/**
 * Quello che l'atleta chiede a una scheda di palestra, da qualunque parte lo chieda: il modulo della creazione guidata,
 * la chat, un piano che ha bisogno delle sue palestre, la configurazione iniziale (04/10, Luca: <i>«Myono prima di creare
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
 */
public record GymBrief(int times, boolean oneCard, GymSplit split, int minutes, GymFocus focus, GymPlace place, String words, boolean daysByThePlan, List<String> picked,
        boolean onlyPicked, List<DisciplineMix.Part> beside) implements java.io.Serializable {

    private static final long serialVersionUID = 2L;

    /**
     * Le volte a settimana che si possono chiedere: sette, tutti i giorni (Luca, 14/10, «valori da 1 a 7»). Erano sei,
     * «uno deve restare di riposo», quando i giorni si spuntavano.
     */
    public static final int MOST_DAYS = 7;

    /** Le volte proposte a chi non ne ha dette: tre, la frequenza più comune. */
    public static final int DEFAULT_TIMES = 3;

    /** Le durate fra cui si sceglie: una pastiglia ciascuna. */
    public static final List<Integer> MINUTES = List.of(30, 45, 60, 75, 90);

    /** Quella già scelta quando la pagina si apre: un'ora, la seduta più comune. */
    public static final int DEFAULT_MINUTES = 60;

    /** Quanti esercizi si possono scegliere dal catalogo per una richiesta. */
    public static final int MOST_PICKED = 12;

    /** Senza esercizi scelti: ogni ingresso tranne la creazione guidata. */
    public GymBrief(int times, boolean oneCard, GymSplit split, int minutes, GymFocus focus, GymPlace place,
            String words, boolean daysByThePlan) {
        this(times, oneCard, split, minutes, focus, place, words, daysByThePlan, List.of(), false, List.of());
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
        return new GymBrief(count, false, split, minutes, focus, place, words, true, picked, onlyPicked, beside);
    }

    /** The same, knowing the other sessions of every week of the plan ({@link #beside}). */
    public GymBrief withBeside(List<DisciplineMix.Part> others) {
        return new GymBrief(times, oneCard, split, minutes, focus, place, words, daysByThePlan, picked, onlyPicked, others);
    }

    /** La configurazione iniziale: le volte, la divisione e lo scopo scelti lì. */
    public static GymBrief forOnboarding(int times, GymSplit split, GymFocus focus) {
        return new GymBrief(times, false, split, DEFAULT_MINUTES, focus, null, null, false);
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
                all.length() <= most ? all : all.substring(all.length() - most), daysByThePlan, picked, onlyPicked, beside);
    }

    /** Quante schede si chiedono: una per volta, o una sola. */
    public int cards() {
        return oneCard ? 1 : times;
    }
}
