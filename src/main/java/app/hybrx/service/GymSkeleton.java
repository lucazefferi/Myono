package app.hybrx.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import app.hybrx.dto.CatalogExercise.Pattern;
import app.hybrx.dto.CatalogExercise.Role;
import app.hybrx.dto.GymNeeds;
import app.hybrx.model.GymExperience;
import app.hybrx.model.GymFocus;
import app.hybrx.model.SportType;

/**
 * Lo scheletro della settimana in palestra, come lo imposta un personal trainer: il passo C del piano (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §5 e §6). Tutto in Java, niente database e niente modello: la divisione dai giorni,
 * gli spazi di ogni seduta per schema di movimento e nell'ordine giusto, serie, ripetizioni e recuperi dalle tabelle,
 * lo spazio della disciplina, le gambe leggere il giorno prima di una seduta dura, e i minuti. Gli esercizi li mettono
 * dopo i candidati ({@link GymCandidates}).
 *
 * <p><b>I numeri sono proposte da confermare con Davide</b> (`docs/lavoro/DA-FARE.md` §33), scritti da Claude dalle
 * fonti del piano su delega di Luca, come le regole dei piani del 03/10. Ognuno sta in una costante o in una tabella
 * qui, con il perché accanto: una regola nuova è una riga qui, non una frase in un prompt.
 */
public final class GymSkeleton {

    private GymSkeleton() {
    }

    /** Il riscaldamento: generale, poi due serie leggere sul primo principale (§5.8). Fuori dagli spazi. */
    static final int WARM_UP_MINUTES = 8;

    /** Quanto dura una serie, recupero escluso: circa quaranta secondi di lavoro (§5.6). */
    static final int WORK_SECONDS = 40;

    /** Gli schemi multiarticolari: i primi due di una seduta sono i principali, gli altri i secondari (§5.4). */
    static final Set<Pattern> COMPOUND = Set.of(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG,
            Pattern.HORIZONTAL_PUSH, Pattern.VERTICAL_PUSH, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PULL,
            Pattern.POWER);

    /** Le sedute: ognuna è una lista di schemi, nell'ordine in cui si fanno (§5.3). */
    public enum Kind {
        FULL_A(Pattern.SQUAT, Pattern.HORIZONTAL_PUSH, Pattern.HINGE, Pattern.VERTICAL_PULL, Pattern.SINGLE_LEG,
                Pattern.CORE),
        FULL_B(Pattern.HINGE, Pattern.VERTICAL_PUSH, Pattern.SQUAT, Pattern.HORIZONTAL_PULL, Pattern.SINGLE_LEG,
                Pattern.CORE),
        FULL_C(Pattern.SINGLE_LEG, Pattern.HORIZONTAL_PUSH, Pattern.HINGE, Pattern.HORIZONTAL_PULL,
                Pattern.SHOULDER_ISOLATION, Pattern.CORE),
        UPPER(Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PUSH, Pattern.VERTICAL_PULL,
                Pattern.BICEPS, Pattern.TRICEPS),
        LOWER(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG, Pattern.KNEE_ISOLATION, Pattern.CALVES, Pattern.CORE),
        PUSH(Pattern.HORIZONTAL_PUSH, Pattern.VERTICAL_PUSH, Pattern.HORIZONTAL_PUSH, Pattern.CHEST_ISOLATION,
                Pattern.SHOULDER_ISOLATION, Pattern.TRICEPS),
        PULL(Pattern.VERTICAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.SHOULDER_ISOLATION,
                Pattern.BICEPS, Pattern.CORE),
        LEGS(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG, Pattern.KNEE_ISOLATION, Pattern.CALVES, Pattern.CORE),
        CHEST(Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PUSH, Pattern.CHEST_ISOLATION, Pattern.TRICEPS,
                Pattern.CORE),
        BACK(Pattern.VERTICAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.BICEPS, Pattern.CORE),
        SHOULDERS(Pattern.VERTICAL_PUSH, Pattern.SHOULDER_ISOLATION, Pattern.SHOULDER_ISOLATION,
                Pattern.SHOULDER_ISOLATION, Pattern.CORE),
        ARMS(Pattern.BICEPS, Pattern.TRICEPS, Pattern.BICEPS, Pattern.TRICEPS, Pattern.CORE);

        private final List<Pattern> patterns;

        Kind(Pattern... patterns) {
            this.patterns = List.of(patterns);
        }

        public List<Pattern> patterns() {
            return patterns;
        }
    }

    /**
     * Uno spazio da riempire con un esercizio.
     *
     * @param pattern       lo schema; null per lo spazio della disciplina, che prende qualunque schema la serva
     * @param role          principale, secondario o accessorio: decide serie e ripetizioni, e cosa si toglie per primo
     * @param discipline    la disciplina che lo spazio serve, o null
     * @param sets          le serie
     * @param reps          le ripetizioni come si scrivono sulla scheda («8-12»), per un esercizio che si conta a
     *                      ripetizioni; per gli altri {@link #dose}
     * @param restSeconds   il recupero fra le serie
     * @param lightLegsOnly niente gambe pesanti: il giorno prima di una seduta dura
     */
    public record Slot(Pattern pattern, Role role, SportType discipline, int sets, String reps, int restSeconds,
            boolean lightLegsOnly) {

        /** Quanto si fa in una serie di questo esercizio: ripetizioni, secondi o metri. */
        public String dose(app.hybrx.dto.CatalogExercise exercise) {
            return switch (exercise.dose()) {
                case REPS -> reps;
                case SECONDS -> "30-45\"";
                case METRES -> "20-30 m";
            };
        }

        /**
         * Il tempo che lo spazio prende, in secondi: serie per lavoro più recupero. Nello spazio a una gamba il lavoro di
         * ogni serie conta due volte, una per lato: lo scheletro conta i minuti prima di sapere l'esercizio, e nel
         * catalogo 12 esercizi su 13 di quello schema sono a un lato (05/10, Luca: «scrivila ora»; la rivede Davide).
         */
        int seconds() {
            int work = pattern == Pattern.SINGLE_LEG ? 2 * WORK_SECONDS : WORK_SECONDS;
            return sets * (work + restSeconds);
        }
    }

    /**
     * Una scheda dello scheletro.
     *
     * @param kind  che seduta è
     * @param days  i giorni in cui si fa: uno, o tutti con una scheda sola
     * @param slots gli spazi, nell'ordine in cui si fanno
     */
    public record Card(Kind kind, List<DayOfWeek> days, List<Slot> slots) {
    }

    /**
     * Serie, ripetizioni e recuperi per scopo (§5.5): i principali, e tutto il resto. Un secondario ha le serie dei
     * principali meno una e le ripetizioni degli accessori.
     */
    record Dosage(int mainSets, String mainReps, int mainRest, int otherSets, String otherReps, int otherRest) {
    }

    /** Il principiante, qualunque scopo: 1-3 serie da 8-12, recuperi pieni (ACSM 2009). */
    static final Dosage BEGINNER = new Dosage(3, "8-12", 90, 2, "10-12", 60);

    static Dosage dosage(GymFocus focus, GymExperience experience) {
        if (experience == GymExperience.BEGINNER && focus != GymFocus.COMING_BACK) {
            return BEGINNER;
        }
        return switch (focus) {
            // Carichi pesanti e recuperi lunghi sui principali, pochi accessori (ACSM 2026).
            case STRENGTH -> new Dosage(4, "3-6", 150, 3, "8-10", 75);
            // Piu' volume, ripetizioni medie (Schoenfeld 2017).
            case HYPERTROPHY -> new Dosage(4, "6-10", 105, 3, "10-15", 60);
            // Tenere il muscolo con recuperi corti.
            case FAT_LOSS -> new Dosage(3, "8-12", 60, 3, "12-15", 45);
            // Lontano dal cedimento, il volume si ricostruisce piano.
            case COMING_BACK -> new Dosage(2, "10-12", 75, 2, "12", 60);
            // La palestra al servizio di un altro sport, e Hybrx che decide per chi non ha scelto.
            case CONDITIONING, COACH_DECIDES -> new Dosage(3, "6-10", 75, 2, "10-15", 60);
        };
    }

    /** Le schede della settimana per questo atleta. */
    public static List<Card> of(GymNeeds needs) {
        List<DayOfWeek> days = needs.days().isEmpty() ? List.of(DayOfWeek.MONDAY) : needs.days();
        List<Card> cards = new ArrayList<>();
        if (needs.oneCard()) {
            // Una scheda per tutti i giorni: leggera se uno solo dei suoi giorni lo chiede, perche' e' la stessa.
            boolean light = days.stream().anyMatch(needs.lightLegsDays()::contains);
            cards.add(new Card(Kind.FULL_A, days, slots(Kind.FULL_A, needs, light)));
            return cards;
        }
        List<Kind> kinds = kinds(needs, days.size());
        for (int i = 0; i < days.size(); i++) {
            DayOfWeek day = days.get(i);
            Kind kind = kinds.get(i);
            cards.add(new Card(kind, List.of(day), slots(kind, needs, needs.lightLegsDays().contains(day))));
        }
        return cards;
    }

    /**
     * La divisione (§5.2). Quella scelta dall'atleta si rispetta; quando decide Hybrx, dai giorni, dall'esperienza e
     * dallo scopo - e chi corre da tre volte a settimana non ha mai un giorno di sole gambe.
     */
    static List<Kind> kinds(GymNeeds needs, int count) {
        List<Kind> cycle = switch (needs.split()) {
            case FULL_BODY -> List.of(Kind.FULL_A, Kind.FULL_B, Kind.FULL_C);
            case UPPER_LOWER -> List.of(Kind.UPPER, Kind.LOWER);
            case PUSH_PULL_LEGS -> List.of(Kind.PUSH, Kind.PULL, Kind.LEGS);
            case BY_MUSCLE_GROUP -> List.of(Kind.CHEST, Kind.BACK, Kind.LEGS, Kind.SHOULDERS, Kind.ARMS);
            case COACH_DECIDES -> decided(needs, count);
        };
        List<Kind> kinds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            kinds.add(cycle.get(i % cycle.size()));
        }
        return kinds;
    }

    private static List<Kind> decided(GymNeeds needs, int count) {
        boolean beginner = needs.experienceDecided() == GymExperience.BEGINNER;
        boolean runner = needs.runningSessions() >= GymNeeds.RUNNER_SESSIONS;
        boolean mass = needs.focusDecided() == GymFocus.HYPERTROPHY;
        return switch (count) {
            case 1 -> List.of(Kind.FULL_A);
            case 2 -> List.of(Kind.FULL_A, Kind.FULL_B);
            case 3 -> mass && !beginner && !runner ? List.of(Kind.PUSH, Kind.PULL, Kind.LEGS)
                    : List.of(Kind.FULL_A, Kind.FULL_B, Kind.FULL_C);
            case 4 -> List.of(Kind.UPPER, Kind.LOWER, Kind.UPPER, Kind.LOWER);
            case 5 -> beginner || runner ? List.of(Kind.UPPER, Kind.LOWER, Kind.FULL_A, Kind.UPPER, Kind.LOWER)
                    : List.of(Kind.UPPER, Kind.LOWER, Kind.PUSH, Kind.PULL, Kind.LEGS);
            default -> runner ? List.of(Kind.UPPER, Kind.LOWER, Kind.FULL_A, Kind.UPPER, Kind.LOWER, Kind.FULL_B)
                    : List.of(Kind.PUSH, Kind.PULL, Kind.LEGS);
        };
    }

    /**
     * Gli spazi di una seduta: gli schemi del tipo, con il ruolo dal loro posto; lo spazio della disciplina dopo i
     * multiarticolari e prima del core (due se l'obiettivo è quello sport); le serie dallo scopo, una in meno sui
     * principali vicino alla gara o con un recupero basso; un accessorio in meno a chi salta spesso o vicino alla
     * gara; e i minuti, togliendo prima gli accessori e mai un principale.
     */
    static List<Slot> slots(Kind kind, GymNeeds needs, boolean light) {
        Dosage dosage = dosage(needs.focusDecided(), needs.experienceDecided());
        int mainSets = dosage.mainSets() - (needs.raceSoon() || needs.lowRecovery() ? 1 : 0);
        mainSets = Math.max(2, mainSets);
        List<Slot> slots = new ArrayList<>();
        int compounds = 0;
        // Una spalla da proteggere non cambia lo scheletro: i candidati tolgono quello che va sopra la testa, e lo
        // schema che resta senza candidati prende il posto del suo vicino (GymCandidates.INSTEAD).
        for (Pattern pattern : kind.patterns()) {
            Role role;
            if (COMPOUND.contains(pattern)) {
                role = compounds < 2 ? Role.MAIN : Role.ASSISTANCE;
                compounds++;
            } else {
                role = Role.ACCESSORY;
            }
            slots.add(slot(pattern, role, null, dosage, mainSets, light));
        }

        SportType discipline = needs.mainDiscipline();
        if (discipline != null) {
            int at = slots.size();
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).pattern() == Pattern.CORE) {
                    at = i;
                    break;
                }
            }
            int howMany = discipline == needs.goalSport() ? 2 : 1;
            for (int i = 0; i < howMany; i++) {
                slots.add(at, slot(null, Role.ACCESSORY, discipline, dosage, mainSets, light));
            }
        }

        if (needs.lowAdherence() || needs.raceSoon()) {
            dropOneAccessory(slots);
        }
        int budget = Math.max(0, needs.minutes() - WARM_UP_MINUTES) * 60;
        while (slots.stream().mapToInt(Slot::seconds).sum() > budget && dropOneAccessory(slots)) {
            // Toglie dal fondo finche' la seduta sta nei minuti.
        }
        return List.copyOf(slots);
    }

    private static Slot slot(Pattern pattern, Role role, SportType discipline, Dosage dosage, int mainSets,
            boolean light) {
        return switch (role) {
            case MAIN -> new Slot(pattern, role, discipline, mainSets, dosage.mainReps(), dosage.mainRest(), light);
            case ASSISTANCE -> new Slot(pattern, role, discipline, Math.max(2, mainSets - 1), dosage.otherReps(),
                    dosage.otherRest(), light);
            case ACCESSORY -> new Slot(pattern, role, discipline, dosage.otherSets(), dosage.otherReps(),
                    dosage.otherRest(), light);
        };
    }

    /**
     * Toglie lo spazio che pesa meno: l'ultimo accessorio che non è il core né della disciplina; poi il secondo della
     * disciplina, se ce ne sono due; poi il core; poi l'ultimo secondario; poi l'ultimo della disciplina. Un
     * principale mai. Chi prepara una gara tiene il suo sport fino in fondo.
     *
     * @return false quando non resta niente da togliere
     */
    static boolean dropOneAccessory(List<Slot> slots) {
        long sports = slots.stream().filter(slot -> slot.discipline() != null).count();
        java.util.function.Predicate<Slot> plain = slot -> slot.role() == Role.ACCESSORY && slot.discipline() == null
                && slot.pattern() != Pattern.CORE;
        java.util.function.Predicate<Slot> secondSport = slot -> slot.discipline() != null && sports > 1;
        java.util.function.Predicate<Slot> core = slot -> slot.pattern() == Pattern.CORE;
        java.util.function.Predicate<Slot> assistance = slot -> slot.role() == Role.ASSISTANCE;
        java.util.function.Predicate<Slot> sport = slot -> slot.discipline() != null;
        for (java.util.function.Predicate<Slot> which : List.of(plain, secondSport, core, assistance, sport)) {
            for (int i = slots.size() - 1; i >= 0; i--) {
                if (which.test(slots.get(i))) {
                    slots.remove(i);
                    return true;
                }
            }
        }
        return false;
    }
}
