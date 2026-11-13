package app.myono.dto;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;
import app.myono.model.SportType;

/**
 * Quello che serve sapere di un atleta per scrivergli la palestra come la scriverebbe un personal trainer: il passo A
 * del piano (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §5.1 e §6). Lo riempie chi ha i dati - il builder, le
 * discipline, il calendario, le abitudini - e lo leggono lo scheletro ({@code GymSkeleton}) e i candidati
 * ({@code GymCandidates}), che non toccano né il database né il modello.
 *
 * @param days           i giorni scelti, in ordine: una scheda per giorno, o una per tutti con {@code oneCard}
 * @param oneCard        una scheda sola per tutti i giorni: sempre total body
 * @param split          la divisione chiesta; {@code COACH_DECIDES} la decide lo scheletro
 * @param minutes        quanto dura una seduta, riscaldamento compreso
 * @param focus          lo scopo; {@code COACH_DECIDES} lo decide {@link #focusDecided}
 * @param experience     l'esperienza in palestra; {@code COACH_DECIDES} la decide {@link #experienceDecided}
 * @param place          dove si allena: un esercizio che vuole di più non si propone
 * @param disciplines    le altre discipline dell'atleta con le sedute a settimana di ognuna (la palestra no): il peso
 *                       di ognuna nella scelta degli esercizi (§5.9)
 * @param goalSport      la disciplina dell'obiettivo o della gara che prepara, o null: due spazi per lei, non uno
 * @param raceSoon       una gara di quella disciplina nei prossimi quattordici giorni: mantenimento (Rønnestad e
 *                       Mujika)
 * @param lightLegsDays  i giorni scelti in cui le gambe pesanti non vanno: il giorno prima delle ripetute o del lungo,
 *                       o accanto a due corse di fila che lasciano dolore (§5.7)
 * @param lowAdherence   l'atleta salta spesso le sedute: più corte, perché la scheda che si fa vale più di quella
 *                       perfetta (ACSM 2026)
 * @param lowRecovery    sonno, stress o fatica bassi nei check-up: una serie in meno sui principali
 * @param excluded       gli id del catalogo da non proporre: le limitazioni e gli infortuni letti al passo B
 * @param avoidOverhead  niente sopra la testa: una spalla da proteggere
 * @param withALoad      gli id che l'atleta ha già fatto con un carico: la continuità vale qualcosa
 * @param preferred      gli id che l'atleta ha chiesto con le sue parole, letti al passo B: vengono prima, a parità
 *                       di schema
 * @param wishes         quello che le sue parole chiedono alla forma della seduta: gli schemi di ogni seduta, quelli
 *                       che vuole di più, quanti esercizi almeno (14/10, {@link GymWishes})
 * @param alongside      la forma delle schede dell'atleta accanto a quelle da scrivere, nell'ordine spuntato: le schede
 *                       che mancano a un piano le completano (03/11, Luca: «hai Gambe → scrive una parte alta»); vuoto
 *                       per il builder, che sceglie le sedute dal loro numero
 */
public record GymNeeds(List<DayOfWeek> days, boolean oneCard, GymSplit split, int minutes, GymFocus focus,
        GymExperience experience, GymPlace place, Map<SportType, Integer> disciplines, SportType goalSport,
        boolean raceSoon, Set<DayOfWeek> lightLegsDays, boolean lowAdherence, boolean lowRecovery,
        Set<String> excluded, boolean avoidOverhead, Set<String> withALoad, Set<String> preferred, GymWishes wishes,
        List<app.myono.service.SessionLoads.Shape> alongside) {

    /** Le discipline che la palestra non serve: la palestra stessa, e quelle senza un contenuto. */
    private static final Set<SportType> NOT_SERVED = Set.of(SportType.STRENGTH, SportType.TRAINING, SportType.OTHER);

    /** Chi corre da tre sedute a settimana in su: mai un giorno di sole gambe pesanti (Wilson 2012). */
    public static final int RUNNER_SESSIONS = 3;

    public GymNeeds {
        days = days == null ? List.of() : List.copyOf(days);
        disciplines = disciplines == null ? Map.of() : Map.copyOf(disciplines);
        lightLegsDays = lightLegsDays == null ? Set.of() : Set.copyOf(lightLegsDays);
        excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
        withALoad = withALoad == null ? Set.of() : Set.copyOf(withALoad);
        preferred = preferred == null ? Set.of() : Set.copyOf(preferred);
        split = split == null ? GymSplit.COACH_DECIDES : split;
        focus = focus == null ? GymFocus.COACH_DECIDES : focus;
        experience = experience == null ? GymExperience.COACH_DECIDES : experience;
        place = place == null ? GymPlace.FULL_GYM : place;
        wishes = wishes == null ? GymWishes.NONE : wishes;
        alongside = alongside == null ? List.of()
                : alongside.stream().filter(java.util.Objects::nonNull).toList();
        alongside = alongside == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(alongside));
    }

    /** Senza schede dell'atleta accanto: il builder, e chi costruiva i bisogni prima del 03/11. */
    public GymNeeds(List<DayOfWeek> days, boolean oneCard, GymSplit split, int minutes, GymFocus focus,
            GymExperience experience, GymPlace place, Map<SportType, Integer> disciplines, SportType goalSport,
            boolean raceSoon, Set<DayOfWeek> lightLegsDays, boolean lowAdherence, boolean lowRecovery,
            Set<String> excluded, boolean avoidOverhead, Set<String> withALoad, Set<String> preferred,
            GymWishes wishes) {
        this(days, oneCard, split, minutes, focus, experience, place, disciplines, goalSport, raceSoon, lightLegsDays,
                lowAdherence, lowRecovery, excluded, avoidOverhead, withALoad, preferred, wishes, List.of());
    }

    /**
     * Gli stessi bisogni, accanto alle schede dell'atleta di queste forme: le schede da scrivere le completano
     * ({@code GymSkeleton.complementing}).
     */
    public GymNeeds alongside(List<app.myono.service.SessionLoads.Shape> shapes) {
        return new GymNeeds(days, oneCard, split, minutes, focus, experience, place, disciplines, goalSport, raceSoon,
                lightLegsDays, lowAdherence, lowRecovery, excluded, avoidOverhead, withALoad, preferred, wishes, shapes);
    }

    /** Senza richieste sulla forma della seduta: chi costruisce i bisogni prima di leggere le parole, e le prove. */
    public GymNeeds(List<DayOfWeek> days, boolean oneCard, GymSplit split, int minutes, GymFocus focus,
            GymExperience experience, GymPlace place, Map<SportType, Integer> disciplines, SportType goalSport,
            boolean raceSoon, Set<DayOfWeek> lightLegsDays, boolean lowAdherence, boolean lowRecovery,
            Set<String> excluded, boolean avoidOverhead, Set<String> withALoad, Set<String> preferred) {
        this(days, oneCard, split, minutes, focus, experience, place, disciplines, goalSport, raceSoon, lightLegsDays,
                lowAdherence, lowRecovery, excluded, avoidOverhead, withALoad, preferred, GymWishes.NONE);
    }

    /**
     * Gli stessi bisogni, con quello che le parole dell'atleta escludono e chiedono (il passo B,
     * {@code GymWordsReader}): sommati a quelli che c'erano, mai al loro posto.
     */
    public GymNeeds withWords(Set<String> moreExcluded, boolean overhead, Set<String> morePreferred) {
        return withWords(moreExcluded, overhead, morePreferred, wishes);
    }

    /** Gli stessi, e anche quello che le parole chiedono alla forma della seduta ({@link GymWishes}), al posto di prima. */
    public GymNeeds withWords(Set<String> moreExcluded, boolean overhead, Set<String> morePreferred,
            GymWishes askedShape) {
        Set<String> allExcluded = new java.util.HashSet<>(excluded);
        allExcluded.addAll(moreExcluded);
        Set<String> allPreferred = new java.util.HashSet<>(preferred);
        allPreferred.addAll(morePreferred);
        return new GymNeeds(days, oneCard, split, minutes, focus, experience, place, disciplines, goalSport, raceSoon,
                lightLegsDays, lowAdherence, lowRecovery, allExcluded, avoidOverhead || overhead, withALoad,
                allPreferred, askedShape, alongside);
    }

    /**
     * Lo scopo, quando l'atleta l'ha lasciato a Hybrx: chi fa un altro sport si allena per quello (condizione), chi
     * fa solo palestra per la massa, la richiesta più comune.
     */
    public GymFocus focusDecided() {
        if (focus != GymFocus.COACH_DECIDES) {
            return focus;
        }
        return goalSport != null || !disciplines.isEmpty() ? GymFocus.CONDITIONING : GymFocus.HYPERTROPHY;
    }

    /** L'esperienza, quando l'atleta l'ha lasciata a Hybrx: con dei carichi già scritti non è un principiante. */
    public GymExperience experienceDecided() {
        if (experience != GymExperience.COACH_DECIDES) {
            return experience;
        }
        return withALoad.isEmpty() ? GymExperience.BEGINNER : GymExperience.UNDER_TWO_YEARS;
    }

    /** Le sedute di corsa a settimana, strada e trail insieme. */
    public int runningSessions() {
        return disciplines.getOrDefault(SportType.RUNNING, 0) + disciplines.getOrDefault(SportType.TRAIL, 0);
    }

    /**
     * La disciplina che la palestra serve per prima: quella dell'obiettivo, o quella con più sedute; null per chi fa
     * solo palestra.
     */
    public SportType mainDiscipline() {
        if (goalSport != null) {
            return goalSport;
        }
        return disciplines.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue() > 0)
                .filter(entry -> !NOT_SERVED.contains(entry.getKey()))
                .max(Map.Entry.<SportType, Integer>comparingByValue()
                        .thenComparing(entry -> entry.getKey().name(), java.util.Comparator.reverseOrder()))
                .map(Map.Entry::getKey)
                .orElse(null);
    }
}
