package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

import app.myono.dto.CycleWeek;
import app.myono.dto.PlanWishes;
import app.myono.model.CyclePhase;
import app.myono.model.PlanPurpose;
import app.myono.model.SessionKind;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;

/**
 * Le settimane di un piano che non e' un blocco verso maratona, mezza o Hyrox: un rientro da un
 * infortunio, un rientro a un'attivita', migliorare in uno sport, una gara di un'altra distanza.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«quando approvo un piano non mi deve chiedere di proporre una
 * settimana, di programmare una settimana, ma deve gia' creare tutte le settimane, poi gli allenamenti
 * [...] con le varie discipline per ogni allenamento e la spiegazione di cosa deve fare ogni
 * allenamento»</i>, e poi: <i>«decidi tutto tu in base alle regole sportive migliori»</i>. Le regole sono
 * scritte in {@code docs/DECISIONI.md} (2026-10-03 (33)) con il perche' di ognuna; qui c'e' il conto.
 *
 * <p><b>Un conto e non il modello</b>, per le ragioni di {@link ProgrammeWriter}: lo stesso piano deve
 * uscire uguale due volte, e un cambio di un ingresso deve cambiare quello che ne dipende e nient'altro.
 * Niente qui costa una chiamata.
 *
 * <p><b>Tre forme di settimana, una mano sola.</b> Una disciplina di resistenza o la palestra (la qualita'
 * in testa, il lungo in fondo), le discipline ibride (forza, corsa sotto fatica, circuito), e uno sport
 * che non e' una disciplina di Myono, che si gioca per conto suo e che il piano sostiene con forza,
 * condizionamento e mobilita'. Cosa cambia fra uno scopo e l'altro e' la curva del volume, quante sedute
 * dure, e i test.
 */
public final class PlanWriter {

    private PlanWriter() {
    }

    // ---------------------------------------------------------------- i numeri delle regole
    // The numbers of the climb and of the deload: LoadGrowth reads them too, for the plans made of cards.

    /**
     * How much an improving plan climbs in a month, peak to peak (01/01, Davide: «il volume deve crescere del massimo 10% al
     * mese, suddiviso in settimane»). It was 7% a week: 14% in the first month.
     */
    static final double IMPROVE_MONTH = 0.10;

    /** The weeks that month is counted on: three of load and a deload. */
    static final int MONTH_WEEKS = 4;

    /** The ceiling on the first week: three months of climb, the length of a plan. A longer one holds there. */
    static final double IMPROVE_CAP = 1.33;

    /** Lo scarico toglie un terzo del volume e tiene l'intensita'. */
    static final double DELOAD = 0.65;

    /**
     * Ogni quante settimane, almeno, un piano per migliorare rifa' il test, nello scarico: il risultato conferma, alza o
     * abbassa i passi (Luca, 03/11). Sei, il minimo delle 6-8 settimane che servono perche' il test misuri qualcosa.
     */
    static final int TEST_EVERY_WEEKS = 6;

    /** Mai piu' del 10% da una settimana di carico alla successiva, in nessun piano. */
    static final double MOST_WEEKLY_RISE = 1.10;

    /** Da dove riparte chi torna dopo una pausa, e da dove chi torna da un infortunio. */
    static final double ACTIVITY_RETURN_START = 0.60;
    static final double INJURY_RETURN_START = 0.40;

    /** Lo scarico di un rientro e' piu' leggero: il carico e' gia' basso. */
    static final double RETURN_DELOAD = 0.80;

    /** Sotto questa frazione del volume pieno, chi torna da un infortunio fa le sedute dolci. */
    static final double GENTLE_BELOW = 0.80;

    /** Una gara di un'altra distanza: una settimana di scarico, quella della gara. */
    static final int OTHER_RACE_TAPER_WEEKS = 1;

    /**
     * I passi delle sedute di corsa, in secondi sopra il chilometro secco dell'atleta: il lento, il lungo, la soglia, le
     * ripetute e la fine del progressivo. Li leggono anche i modelli delle schede di Myono ({@code ScheduleTemplates}),
     * cosi' una ripetuta ha lo stesso passo nel piano e nella scheda.
     */
    static final int EASY_OFFSET = 95;
    static final int LONG_OFFSET = 85;
    static final int THRESHOLD_OFFSET = 25;
    static final int INTERVALS_OFFSET = 10;
    static final int PROGRESSIVE_END_OFFSET = 55;
    /** The fast minute of a fartlek: a little quicker than the threshold (16/12). */
    static final int FARTLEK_OFFSET = 15;

    /**
     * The long run of a running plan never lasts longer than this at its pace (20/12, the running guide); it grows like a
     * race block's, {@link ProgrammeWriter#LONG_GROWTH} over the longest of the last four weeks.
     */
    static final int LONGEST_LONG_MINUTES = 150;

    /**
     * The guide's minutes by level (28/12), L1, L2, L3 and L4-L5 ({@link #level}): the longest long run of a plan to improve
     * - towards a race it is {@link #LONGEST_LONG_MINUTES} - and the easy run of who runs once a week.
     */
    private static final int[] LONG_MINUTES = {75, 100, 120, LONGEST_LONG_MINUTES};
    private static final int[] EASY_MINUTES = {40, 50, 60, 75};
    private static final int[] LEVEL_KM = {20, 35, 55};

    /** The most the long run weighs in the week: with two runs it cannot be less than half (28/12). */
    static final double LONG_SHARE_OF_TWO = 0.65;
    static final double LONG_SHARE = 0.50;

    /** The first long run of who runs once a week, on the kilometres they run in it. */
    static final double ONLY_LONG_SHARE = 0.80;

    /** A deload's long run, on the last one of the loading weeks. */
    static final double LONG_DELOAD = 0.70;

    /** The quicker end of a {@link Workout#RUN_LONG_BUILD}, on the whole run. */
    static final double LONG_BUILD_SHARE = 0.25;

    /** A medium-long run weighs this many easy runs, below the long one (20/12, the guide). */
    static final double MEDIUM_SHARE = 1.3;

    /**
     * The run-walk of a return from an injury, one rung each gentle loading week (20/12): minutes of running, of walking,
     * reps. Until then the rung followed the week's volume alone, so the first two weeks were the same 10×(1'+1').
     */
    static final int[][] RUN_WALK_LADDER = {{8, 1, 1}, {7, 2, 1}, {6, 3, 1}, {5, 4, 1}, {4, 5, 1}, {3, 8, 1}, {2, 12, 1}};

    /**
     * I cento metri in vasca di chi non li ha detti (DA-FARE §60): lo stesso ripiego dei modelli delle schede
     * ({@code ScheduleTemplates}) e della ricalibrazione del test ({@code TestCalibration}), che leggono questo.
     */
    static final int SWIM_PACE_IF_UNSAID = 120;

    /**
     * I passi del nuoto, in secondi sui 100 m rispetto al passo dichiarato dell'atleta (V190, «Cosa alleni»): l'aerobico, il
     * lungo, le 100 a ritmo e le 50 veloci (sui 100 m, la 50 ne fa la metà). Li leggono anche i modelli delle schede e la
     * ricalibrazione del test di nuoto, cosi' una 100 a ritmo ha lo stesso tempo nel piano, nella scheda e nel test.
     * Fino al 24/11 le sedute di nuoto del piano non avevano tempi: un nuotatore da 1:45 e uno da 2:30 leggevano la stessa
     * seduta (DA-FARE §60).
     */
    static final int SWIM_EASY_OFFSET = 10;
    static final int SWIM_LONG_OFFSET = 15;
    static final int SWIM_PACE_OFFSET = -5;
    static final int SWIM_SPEED_OFFSET = -15;

    /**
     * Quanto del tempo di un Hyrox e' corsa (DA-FARE §60): meta', il resto sono le stazioni e i cambi. Dal miglior tempo
     * dichiarato si ricava il passo della corsa di gara, che e' quello della corsa sotto fatica: 1:25:00 su 8 km di corsa
     * fa 5:19 al km. Il mezzo Hyrox ha 4 km. Senza un tempo resta il chilometro secco piu' {@link #HYROX_RUN_OVER_FLAT}.
     */
    static final double HYROX_RUN_SHARE = 0.50;
    static final int HYROX_FULL_KM = 8;
    static final int HYROX_HALF_KM = 4;
    static final int HYROX_RUN_OVER_FLAT = 40;

    /**
     * Quanto lavoro ha un circuito o un WOD di CrossFit e OCR secondo il livello dichiarato (V190): un principiante ne fa un
     * quinto di meno, un avanzato un quinto di piu'; intermedio, o non detto, come prima del 24/11 (DA-FARE §60).
     */
    static final double SKILL_BEGINNER = 0.80;
    static final double SKILL_ADVANCED = 1.20;

    // ---------------------------------------------------------------- ingressi e uscite

    /**
     * Il livello che l'atleta ha dichiarato nelle discipline che non sono la corsa (V190, «Cosa alleni»; DA-FARE §60), per
     * tutte le discipline di un piano: un piano misto ha il nuoto, l'Hyrox e il CrossFit nello stesso piano.
     *
     * @param swimHundred  il passo sui 100 m del nuoto, in secondi, o null
     * @param hyroxRunPace il passo della corsa di gara dell'Hyrox, ricavato dal tempo dichiarato ({@link #hyroxRunPace}), o null
     * @param skills       il livello dichiarato di CrossFit e OCR, per disciplina; chi non l'ha detto non c'e'
     */
    public record Levels(Integer swimHundred, Integer hyroxRunPace, Map<SportType, SkillLevel> skills,
            app.myono.model.Experience running) {

        /** Nessun livello detto: le sedute come prima del 24/11, il nuoto con il ripiego. */
        public static final Levels NONE = new Levels(null, null, Map.of());

        public Levels {
            skills = skills == null ? Map.of() : Map.copyOf(skills);
        }

        /** The levels before the running band (16/12). */
        public Levels(Integer swimHundred, Integer hyroxRunPace, Map<SportType, SkillLevel> skills) {
            this(swimHundred, hyroxRunPace, skills, null);
        }

        /** Il passo sui 100 m da usare: quello detto, o il ripiego. */
        int swim() {
            return swimHundred != null && swimHundred > 0 ? swimHundred : SWIM_PACE_IF_UNSAID;
        }

        /** Quanto pesa il lavoro di un circuito o di un WOD in {@code sport}: un quinto in meno, in piu', o uguale. */
        double skillFactor(SportType sport) {
            SkillLevel skill = sport == null ? null : skills.get(sport);
            return skill == SkillLevel.BEGINNER ? SKILL_BEGINNER : skill == SkillLevel.ADVANCED ? SKILL_ADVANCED : 1.0;
        }
    }

    /**
     * The distance of the running test (16/12, Luca: «esordiente e principiante 2,5 k corsa, gli altri 5k»): 2.5 km under a
     * year of running, 5 km from a year on. Without the band, the week: under 15 km 2.5, otherwise 5 (until 16/12 it was 3
     * or 5, from the week alone).
     */
    public static BigDecimal runTestKm(app.myono.model.Experience running, BigDecimal weeklyKm) {
        boolean shortTest = running != null ? running.isNew() : weeklyKm != null && weeklyKm.doubleValue() < 15;
        return shortTest ? new BigDecimal("2.5") : BigDecimal.valueOf(5);
    }

    /**
     * Il passo della corsa di gara dell'Hyrox, in secondi al km, dal miglior tempo dichiarato ({@link #HYROX_RUN_SHARE}):
     * l'intero se c'e', se no il mezzo; null senza nessuno dei due.
     */
    public static Integer hyroxRunPace(Integer fullSeconds, Integer halfSeconds) {
        if (fullSeconds != null && fullSeconds > 0) {
            return (int) Math.round(fullSeconds * HYROX_RUN_SHARE / HYROX_FULL_KM);
        }
        if (halfSeconds != null && halfSeconds > 0) {
            return (int) Math.round(halfSeconds * HYROX_RUN_SHARE / HYROX_HALF_KM);
        }
        return null;
    }

    /**
     * Sotto quale tempo un atleta di Hyrox e' avanzato, e sotto quale intermedio (DA-FARE §108): 1:15:00 e 1:40:00 sulla
     * gara intera, 36:00 e 48:00 sul mezzo. L'Hyrox non ha un livello a parole come CrossFit e OCR (V190): ha il tempo, e la
     * versione di un allenamento del catalogo ({@code WorkoutCatalog}) si sceglie da li'. Numeri da confermare con Davide.
     */
    static final int HYROX_ADVANCED_UNDER_S = 75 * 60;
    static final int HYROX_INTERMEDIATE_UNDER_S = 100 * 60;
    static final int HYROX_HALF_ADVANCED_UNDER_S = 36 * 60;
    static final int HYROX_HALF_INTERMEDIATE_UNDER_S = 48 * 60;

    /**
     * Il livello di un atleta di Hyrox dal miglior tempo dichiarato: l'intero se c'e', se no il mezzo. Senza un tempo
     * decide da quanto si allena: almeno un anno e' intermedio, meno - o non detto - principiante, la scelta prudente. Mai
     * avanzato senza un tempo che lo dica.
     *
     * @param yearsTraining da quanti anni si allena nella disciplina, o null
     */
    public static SkillLevel hyroxLevel(Integer fullSeconds, Integer halfSeconds, Integer yearsTraining) {
        if (fullSeconds != null && fullSeconds > 0) {
            return fullSeconds < HYROX_ADVANCED_UNDER_S ? SkillLevel.ADVANCED
                    : fullSeconds < HYROX_INTERMEDIATE_UNDER_S ? SkillLevel.INTERMEDIATE : SkillLevel.BEGINNER;
        }
        if (halfSeconds != null && halfSeconds > 0) {
            return halfSeconds < HYROX_HALF_ADVANCED_UNDER_S ? SkillLevel.ADVANCED
                    : halfSeconds < HYROX_HALF_INTERMEDIATE_UNDER_S ? SkillLevel.INTERMEDIATE : SkillLevel.BEGINNER;
        }
        return yearsTraining != null && yearsTraining >= 1 ? SkillLevel.INTERMEDIATE : SkillLevel.BEGINNER;
    }

    /**
     * Il piano come lo legge il generatore, con i ripieghi gia' applicati da chi chiama.
     *
     * @param discipline la disciplina del piano, o null per uno sport che non e' di Myono
     * @param family la famiglia di quello sport, quando la disciplina non c'e'
     * @param planStart il giorno da cui le settimane si contano
     * @param writeFrom il primo giorno che si scrive: oggi, quando si riscrive un piano gia' cominciato
     * @param end l'ultimo giorno del piano
     * @param raceDay il giorno della gara, per lo scopo «Gara»; null altrimenti
     * @param taken i giorni che hanno gia' le sedute di un altro piano aperto
     * @param weeklyKm i chilometri della settimana piu' alta, per corsa, cammino in montagna e ibridi
     * @param flatPace il chilometro secco, in secondi
     * @param novice meno di un anno di allenamento nella disciplina
     * @param tested le settimane (il loro lunedì) in cui il test di uno sport del piano c'è già stato, prima di
     *               {@code writeFrom} o con un risultato: riscrivere quella settimana non lo rimette ({@link #roles})
     * @param levels il livello dichiarato nel nuoto, nell'Hyrox, nel CrossFit e nell'OCR (DA-FARE §60); mai null
     * @param hardRuns the hard runs the athlete asked for in the plan's box, in their turn ({@link #hardRunsOf}); empty for
     *                 the plan's own turns ({@link #RUN_Q1_TURNS})
     */
    public record Spec(PlanPurpose purpose, SportType discipline, Family family, LocalDate planStart,
            LocalDate writeFrom, LocalDate end, LocalDate raceDay, int sessionsPerWeek,
            Set<DayOfWeek> unavailable, Set<LocalDate> taken, BigDecimal weeklyKm, int flatPace,
            boolean novice, Map<SportType, Set<LocalDate>> tested, Levels levels, List<Workout> hardRuns) {

        public Spec {
            levels = levels == null ? Levels.NONE : levels;
            hardRuns = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(hardRuns == null ? List.of()
                    : hardRuns.stream().filter(HARD_RUNS::contains).toList()));
            tested = tested == null ? Map.of() : Map.copyOf(tested);
            taken = taken == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(taken));
            unavailable = unavailable == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(unavailable));
        }

        /** Un piano che non ha ancora fatto nessun test. */
        public Spec(PlanPurpose purpose, SportType discipline, Family family, LocalDate planStart,
                LocalDate writeFrom, LocalDate end, LocalDate raceDay, int sessionsPerWeek,
                Set<DayOfWeek> unavailable, Set<LocalDate> taken, BigDecimal weeklyKm, int flatPace,
                boolean novice) {
            this(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable, taken,
                    weeklyKm, flatPace, novice, Map.of(), Levels.NONE);
        }

        /** Un piano che sa dei test ma non dei livelli delle altre discipline. */
        public Spec(PlanPurpose purpose, SportType discipline, Family family, LocalDate planStart,
                LocalDate writeFrom, LocalDate end, LocalDate raceDay, int sessionsPerWeek,
                Set<DayOfWeek> unavailable, Set<LocalDate> taken, BigDecimal weeklyKm, int flatPace,
                boolean novice, Map<SportType, Set<LocalDate>> tested) {
            this(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable, taken,
                    weeklyKm, flatPace, novice, tested, Levels.NONE);
        }

        /** Without the hard runs asked by name, as before 20/12. */
        public Spec(PlanPurpose purpose, SportType discipline, Family family, LocalDate planStart,
                LocalDate writeFrom, LocalDate end, LocalDate raceDay, int sessionsPerWeek,
                Set<DayOfWeek> unavailable, Set<LocalDate> taken, BigDecimal weeklyKm, int flatPace,
                boolean novice, Map<SportType, Set<LocalDate>> tested, Levels levels) {
            this(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable, taken,
                    weeklyKm, flatPace, novice, tested, levels, List.of());
        }

        /** Lo stesso piano, sapendo in quali settimane i test ci sono già stati. */
        public Spec withTested(Map<SportType, Set<LocalDate>> weeks) {
            return new Spec(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable,
                    taken, weeklyKm, flatPace, novice, weeks, levels, hardRuns);
        }

        /** Lo stesso piano, con il livello delle altre discipline (DA-FARE §60). */
        public Spec withLevels(Levels declared) {
            return new Spec(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable,
                    taken, weeklyKm, flatPace, novice, tested, declared, hardRuns);
        }

        /** The same plan, with the hard runs the athlete asked for in the box, in their turn. */
        public Spec withHardRuns(List<Workout> asked) {
            return new Spec(purpose, discipline, family, planStart, writeFrom, end, raceDay, sessionsPerWeek, unavailable,
                    taken, weeklyKm, flatPace, novice, tested, levels, asked);
        }

        /** Se il test di {@code sport} nella settimana di {@code monday} c'è già stato. */
        boolean testedIn(SportType sport, LocalDate monday) {
            return tested.getOrDefault(sport, Set.of()).contains(monday);
        }
    }

    /** Una settimana scritta: il suo numero, che settimana e', e le sedute. */
    public record Week(int number, int total, Load load, List<Session> sessions) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Week {
            sessions = sessions == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sessions));
        }
    }

    /**
     * Una seduta: il giorno, la disciplina, cosa e', e i numeri che il testo della spiegazione usa.
     *
     * @param args       gli argomenti della chiave {@code planWorkout.*}, nell'ordine in cui il testo li usa
     * @param load       cosa carica davvero, quando si sa: una scheda dell'atleta o una seduta scritta a mano
     *                   ({@link SessionLoads}); null per una seduta del generatore, che si legge dal suo {@code workout}
     * @param scheduleId la scheda della seduta, o null (DA-FARE §65: il piano che usa le schede dell'atleta)
     */
    public record Session(LocalDate day, SportType sport, SessionKind kind, Workout workout,
            BigDecimal km, Integer minutes, List<Object> args, SessionLoads.Load load, java.util.UUID scheduleId) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Session {
            args = args == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(args));
        }

        /** Una seduta del generatore: niente carico letto, niente scheda. */
        public Session(LocalDate day, SportType sport, SessionKind kind, Workout workout, BigDecimal km, Integer minutes,
                List<Object> args) {
            this(day, sport, kind, workout, km, minutes, args, null, null);
        }

        /** The same easy run, longer or shorter: its kilometres are the first thing its sentence says. */
        Session withKm(BigDecimal other) {
            List<Object> said = new ArrayList<>(args);
            said.set(0, other);
            return new Session(day, sport, kind, workout, other, minutes, said, load, scheduleId);
        }

        /** La stessa seduta in un altro giorno. */
        Session on(LocalDate other) {
            return new Session(other, sport, kind, workout, km, minutes, args, load, scheduleId);
        }
    }

    /**
     * Che settimana e'. {@code START_TEST} e' la prima di ogni piano, con il test come prima seduta (dal 03/11 sempre, fuori
     * che nel rientro da un infortunio e quando la prima settimana e' gia' lo scarico verso la gara). {@code DELOAD_TEST} e'
     * uno scarico con il test: l'ultima settimana, e dal 03/11 anche uno scarico in mezzo al piano ogni {@link
     * #TEST_EVERY_WEEKS} settimane almeno (era {@code FINAL_TEST}, solo in fondo).
     */
    public enum Load {
        START_TEST, LOAD, DELOAD, DELOAD_TEST, TAPER, RACE_WEEK
    }

    // ---------------------------------------------------------------- gli sport che non sono discipline

    /**
     * Le famiglie degli sport che si giocano per conto loro, e che il piano sostiene.
     *
     * <p>Un elenco chiuso di parole, in italiano e in inglese: lo sport lo scrive l'atleta, e il modo di
     * leggerlo deve essere lo stesso ogni volta. Quello che non si riconosce va a {@link #ENDURANCE}: la
     * forza e il condizionamento di resistenza sono il sostegno che fa meno danni a uno sport sconosciuto.
     */
    public enum Family {
        RACKET("tennis", "padel", "squash", "badminton", "ping pong", "tennistavolo", "pickleball"),
        TEAM("calcio", "calcetto", "football", "soccer", "basket", "pallacanestro", "rugby", "pallavolo",
                "volley", "hockey", "pallamano", "handball", "futsal", "baseball", "softball", "pallanuoto",
                "waterpolo"),
        COMBAT("boxe", "boxing", "kickboxing", "muay thai", "mma", "judo", "karate", "taekwondo", "lotta",
                "wrestling", "jiu jitsu", "bjj", "scherma", "fencing", "krav maga"),
        MOUNTAIN("arrampicata", "climbing", "boulder", "alpinismo", "ferrata", "montagna", "trekking"),
        ENDURANCE("ciclismo", "bici", "cycling", "mtb", "canottaggio", "rowing", "canoa", "kayak", "sci",
                "triathlon", "duathlon", "pattinaggio", "skating");

        private final List<String> words;

        Family(String... words) {
            this.words = List.of(words);
        }

        /** La famiglia di uno sport scritto a mano. Mai null. */
        public static Family of(String written) {
            if (written == null || written.isBlank()) {
                return ENDURANCE;
            }
            String plain = Normalizer.normalize(written, Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "")
                    .toLowerCase(Locale.ROOT);
            for (Family family : values()) {
                for (String word : family.words) {
                    if (plain.contains(word)) {
                        return family;
                    }
                }
            }
            return ENDURANCE;
        }

        public String messageSuffix() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    // ---------------------------------------------------------------- le sedute

    /**
     * Le sedute che il generatore sa scrivere. Ognuna ha una chiave {@code planWorkout.*} con il titolo,
     * i numeri e la spiegazione di cosa fare, in tutte e due le lingue.
     *
     * <p>{@code sport} nullo vuol dire «la disciplina del piano»: un circuito in un piano Hyrox e' Hyrox, in
     * un piano CrossFit e' CrossFit. {@code hard} dice quali sedute non vanno in due giorni di fila.
     */
    public enum Workout {
        RUN_EASY(SportType.RUNNING, SessionKind.EASY_RUN, false),
        RUN_LONG(SportType.RUNNING, SessionKind.LONG_RUN, false),
        RUN_THRESHOLD(SportType.RUNNING, SessionKind.QUALITY, true),
        RUN_INTERVALS(SportType.RUNNING, SessionKind.QUALITY, true),
        RUN_PROGRESSIVE(SportType.RUNNING, SessionKind.QUALITY, true),
        RUN_WALK(SportType.RUNNING, SessionKind.EASY_RUN, false),
        RUN_TEST(SportType.RUNNING, SessionKind.QUALITY, true),
        /** Changes of pace, one minute fast and one easy (16/12, the run's rotation). */
        RUN_FARTLEK(SportType.RUNNING, SessionKind.QUALITY, true),
        /** Short hill repeats (16/12, the run's rotation). */
        RUN_HILLS(SportType.RUNNING, SessionKind.QUALITY, true),
        /** An easy run closed by strides (16/12): every other week in place of the first easy run. */
        RUN_STRIDES(SportType.RUNNING, SessionKind.EASY_RUN, false),
        /** A very easy run, the day after the long one: race blocks, and running plans from six runs a week (20/12). */
        RUN_RECOVERY(SportType.RUNNING, SessionKind.EASY_RUN, false),
        /** The week's second longest run, easy: race blocks, and running plans from 40 km a week (20/12). */
        RUN_MEDIUM(SportType.RUNNING, SessionKind.EASY_RUN, false),
        /** The long run with its last kilometres at race pace: marathon and half blocks only (20/12). */
        RUN_LONG_FINISH(SportType.RUNNING, SessionKind.LONG_RUN, false),
        /**
         * The long run whose last quarter is quicker (28/12, the guide's «lungo con variazioni»): it takes turns with the
         * steady one in a plan to improve or towards a race. «Tutte le settimane sono identiche»: until then every long run
         * was the same run.
         */
        RUN_LONG_BUILD(SportType.RUNNING, SessionKind.LONG_RUN, false),
        RUN_STRENGTH(SportType.STRENGTH, SessionKind.STRENGTH, false),
        SWIM_EASY(SportType.SWIMMING, null, false),
        SWIM_LONG(SportType.SWIMMING, null, false),
        SWIM_PACE(SportType.SWIMMING, SessionKind.QUALITY, true),
        SWIM_SPEED(SportType.SWIMMING, SessionKind.QUALITY, true),
        SWIM_TECHNIQUE(SportType.SWIMMING, null, false),
        SWIM_TEST(SportType.SWIMMING, SessionKind.QUALITY, true),
        GYM_HEAVY(SportType.STRENGTH, SessionKind.STRENGTH, true),
        /** La seduta pesante di gambe, e quella di busto: la pesante divisa nei piani di più discipline (31/10, MixedWeeks). */
        GYM_HEAVY_LOWER(SportType.STRENGTH, SessionKind.STRENGTH, true),
        GYM_HEAVY_UPPER(SportType.STRENGTH, SessionKind.STRENGTH, true),
        GYM_VOLUME(SportType.STRENGTH, SessionKind.STRENGTH, false),
        GYM_ACCESSORY(SportType.STRENGTH, SessionKind.STRENGTH, false),
        GYM_LIGHT(SportType.STRENGTH, SessionKind.STRENGTH, false),
        GYM_TEST(SportType.STRENGTH, SessionKind.STRENGTH, true),
        GYM_REHAB(SportType.STRENGTH, SessionKind.STRENGTH, false),
        GYM_LEGS(SportType.STRENGTH, SessionKind.STRENGTH, false),
        WALK_EASY(SportType.WALKING, null, false),
        WALK_LONG(SportType.WALKING, null, false),
        WALK_BRISK(SportType.WALKING, SessionKind.QUALITY, true),
        WALK_TEST(SportType.WALKING, SessionKind.QUALITY, true),
        HIKE_EASY(SportType.HIKING, null, false),
        HIKE_LONG(SportType.HIKING, null, false),
        HIKE_HILLS(SportType.HIKING, SessionKind.QUALITY, true),
        HIKE_TEST(SportType.HIKING, SessionKind.QUALITY, true),
        HYB_STRENGTH(SportType.STRENGTH, SessionKind.STRENGTH, false),
        HYB_METCON(null, SessionKind.METCON, true),
        HYB_COMPROMISED(null, SessionKind.COMPROMISED, true),
        HYB_WOD(null, SessionKind.METCON, true),
        HYB_AEROBIC(null, null, false),
        HYB_TEST(null, SessionKind.METCON, true),
        SUPPORT_POWER(SportType.STRENGTH, SessionKind.STRENGTH, false),
        SUPPORT_MOBILITY(SportType.TRAINING, null, false),
        /** Il test di chi fa un altro sport di resistenza (03/11): venti minuti a tutta nel suo sport. */
        OTHER_TEST(SportType.TRAINING, SessionKind.QUALITY, true),
        PRE_RACE(null, null, false),
        /**
         * A session of the written sport itself (12/12): Myono does not write it, it counts it. Last with SUPPORT_RUN: their
         * notes open on a placeholder, and PlannedSessionCards.read tries the workouts in order.
         */
        OTHER_OWN(SportType.OTHER, null, false),
        /** The run that prepares a written sport (12/12): changes of pace for a match, hills for the mountain. */
        SUPPORT_RUN(SportType.RUNNING, SessionKind.QUALITY, true);

        private final SportType sport;
        private final SessionKind kind;
        private final boolean hard;

        Workout(SportType sport, SessionKind kind, boolean hard) {
            this.sport = sport;
            this.kind = kind;
            this.hard = hard;
        }

        public SessionKind kind() {
            return kind;
        }

        public boolean hard() {
            return hard;
        }

        /**
         * The sport of the session: its own, or the plan's. The runs of a trail plan are trail (29/12: they were written as road,
         * and the plan said «Corsa»); its test stays on the road, where a time over a distance says something.
         */
        SportType sportIn(SportType planDiscipline) {
            if (sport == SportType.RUNNING && planDiscipline == SportType.TRAIL && this != RUN_TEST) {
                return SportType.TRAIL;
            }
            if (sport != null) {
                return sport;
            }
            return planDiscipline != null ? planDiscipline : SportType.TRAINING;
        }

        /** {@code planWorkout.run_easy} e le sue sorelle. */
        public String messageSuffix() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Il posto di una seduta nella settimana, prima di sapere quale seduta e'. */
    private enum Role {
        TEST(0), OWN(1), Q1(1), SOFT(1), LONG(2), PRE_RACE(2), STRENGTH(3), REHAB(3), POWER(3),
        RUN(4), Q2(5), EASY(6), STRIDES(6), RECOVERY(6), MEDIUM(6), MOBILITY(7);

        /** Chi resta quando i giorni liberi sono meno delle sedute: prima i numeri bassi. */
        private final int keep;

        Role(int keep) {
            this.keep = keep;
        }
    }

    /**
     * Una settimana prima di avere le sedute: quanto pesa e cosa le e' concesso.
     *
     * @param quality quante sedute dure, da 0 a 2
     * @param soft se la seduta dura e' quella morbida di un rientro
     * @param level quanto sono lunghe le sedute dure, da 0 a 2, fuori dalla corsa: la corsa sale a gradini ({@link #coached})
     * @param gentle le sedute dolci di chi torna da un infortunio (cammino e corsa, tecnica)
     * @param rehab quante sedute di rinforzo
     * @param q1 the first hard run of the week and its rung, or null when the week has none ({@link #coached})
     * @param q2 the second hard run and its rung, or null
     * @param eased a deload or a taper: the hard runs two reps lighter
     * @param strides the strides of the week's easy run with strides
     * @param walk the rung of the run-walk ladder, or -1 for a run-walk that reads the volume (a hybrid's)
     * @param longKm the long run of a running plan, or null for one that reads the volume
     * @param longBuilds whether the long run ends quicker ({@link Workout#RUN_LONG_BUILD})
     * @param only the one run of a week with a single run, or null: the roles of the week decide ({@link #onlyRun})
     */
    private record Frame(int number, int total, LocalDate monday, double factor, Load load, int quality,
            boolean soft, int level, boolean gentle, int rehab, Workout q1, int q1Rung, Workout q2, int q2Rung,
            boolean eased, int strides, int walk, BigDecimal longKm, boolean longBuilds, Role only) {

        /** A week before {@link #coached}: no hard runs chosen, no long run measured. */
        Frame(int number, int total, LocalDate monday, double factor, Load load, int quality, boolean soft, int level,
                boolean gentle, int rehab) {
            this(number, total, monday, factor, load, quality, soft, level, gentle, rehab, null, 0, null, 0, false, 0, -1,
                    null, false, null);
        }

        /** This week with one hard session and not two; asked before {@link #coached}. */
        Frame withOneHard() {
            return new Frame(number, total, monday, factor, load, 1, soft, level, gentle, rehab);
        }

        /**
         * This week with the start test the first week had no day for (27/12: a plan opened on a Sunday, with its days already
         * past, lost it, as {@link MixedWeeks} never did): a loading week starts with it, a deload has it as its test.
         */
        Frame carryingTheStartTest() {
            Load carried = load == Load.LOAD ? Load.START_TEST : load == Load.DELOAD ? Load.DELOAD_TEST : load;
            return new Frame(number, total, monday, factor, carried, quality, soft, level, gentle, rehab, q1, q1Rung, q2,
                    q2Rung, eased, strides, walk, longKm, longBuilds, only == null || carried == load ? only : Role.TEST);
        }
    }

    // ---------------------------------------------------------------- il piano

    /**
     * All the plan's weeks, first to last; empty when the dates do not add up. A first week with no day left for its test
     * hands it to the second ({@link Frame#carryingTheStartTest}).
     */
    public static List<Week> write(Spec spec) {
        if (spec == null || spec.purpose() == null || spec.planStart() == null || spec.end() == null
                || spec.end().isBefore(spec.planStart())) {
            return List.of();
        }
        List<Week> weeks = new ArrayList<>();
        List<Frame> frames = new ArrayList<>(coached(spec, frames(spec)));
        for (int i = 0; i < frames.size(); i++) {
            Frame frame = frames.get(i);
            Week week = fill(spec, frame, 0);
            weeks.add(week);
            if (i + 1 < frames.size() && frame.load() == Load.START_TEST && testDue(spec, frame)
                    && week.sessions().stream().noneMatch(one -> PlanTests.Test.is(one.workout()))) {
                frames.set(i + 1, frames.get(i + 1).carryingTheStartTest());
            }
        }
        return List.copyOf(weeks);
    }

    /**
     * Le settimane di una disciplina dentro un piano di più discipline ({@link MixedWeeks}): ogni settimana al più
     * {@code times} sedute, scelte con l'ordine di sempre ({@code Role.keep}), anche una sola. I giorni sono provvisori:
     * li decide {@link MixedWeeks}, insieme a quelli delle altre discipline.
     */
    static List<Week> writeFor(Spec spec, int times) {
        if (spec == null || spec.purpose() == null || spec.planStart() == null || spec.end() == null
                || spec.end().isBefore(spec.planStart()) || times <= 0) {
            return List.of();
        }
        List<Week> weeks = new ArrayList<>();
        for (Frame frame : coached(spec, frames(spec))) {
            weeks.add(fill(spec, frame, times));
        }
        return List.copyOf(weeks);
    }

    private static List<Frame> frames(Spec spec) {
        LocalDate firstMonday = spec.planStart().with(DayOfWeek.MONDAY);
        int total = (int) ChronoUnit.WEEKS.between(firstMonday, spec.end().with(DayOfWeek.MONDAY)) + 1;
        return easierAfterALateTest(spec, switch (spec.purpose()) {
            case RACE -> spec.raceDay() == null ? improveFrames(spec, total, firstMonday)
                    : raceFrames(spec);
            case INJURY_RETURN -> returnFrames(spec, total, firstMonday, true);
            case ACTIVITY_RETURN -> returnFrames(spec, total, firstMonday, false);
            case IMPROVE_SPORT -> improveFrames(spec, total, firstMonday);
        });
    }

    /**
     * A plan begun after Monday has its first test late in the week, and two hard sessions in the next one left the long run a
     * weekday, that every later week then kept (29/12, Davide: «lungo ok»): the second week has one hard session.
     */
    private static List<Frame> easierAfterALateTest(Spec spec, List<Frame> frames) {
        if (frames.size() < 2 || frames.get(0).load() != Load.START_TEST || spec.planStart().getDayOfWeek() == DayOfWeek.MONDAY
                || frames.get(1).quality() < 2) {
            return frames;
        }
        List<Frame> easier = new ArrayList<>(frames);
        easier.set(1, frames.get(1).withOneHard());
        return easier;
    }

    /** The kilometres a week that carry two hard runs (01/01): at 16 km in four runs they were two thirds of the week. */
    private static final double TWO_HARD_KM = 25;

    /** Quante sedute dure: una fino a tre sedute a settimana, due da quattro in su; nella corsa, dai {@link #TWO_HARD_KM}. */
    private static int qualityFor(Spec spec) {
        return spec.sessionsPerWeek() <= 3 || spec.purpose() == PlanPurpose.IMPROVE_SPORT && runs(spec.discipline())
                && spec.weeklyKm().doubleValue() < TWO_HARD_KM ? 1 : 2;
    }

    /**
     * Migliorare: blocchi di tre settimane di carico e una di scarico (due e una per chi comincia o si
     * allena poco), contati dalla fine come le gare, cosi' l'ultima settimana e' scarico e test; il pezzo di
     * blocco che avanza in testa e' un avvio al volume di partenza. Il carico sale di al più il 10% al
     * mese ({@link #improveFactor}); dopo uno scarico si riparte dall'ultimo picco. Un test la prima settimana, sempre
     * (Luca, 03/11: «il test deve stare sempre anche a inizio piano»), e da tre settimane in su uno l'ultima e in mezzo uno
     * nella settimana di scarico ogni {@link #TEST_EVERY_WEEKS} settimane almeno: quello di fine piano non calibra niente,
     * e allo scarico si arriva riposati (Luca, 03/11, `docs/lavoro/SCHEDE-A-BLOCCHI.md`).
     */
    private static List<Frame> improveFrames(Spec spec, int total, LocalDate firstMonday) {
        int cycle = spec.novice() || spec.sessionsPerWeek() < 3 ? 3 : 4;
        int quality = qualityFor(spec);
        boolean tests = total >= 3;
        // Contati dalla fine, i blocchi lasciano in testa un pezzo di blocco quando le settimane non sono un
        // multiplo: su nove, lo scarico cadeva sulla prima settimana. Quel pezzo e' un avvio al volume di
        // partenza, senza scarico e senza salire: si sale dal primo blocco intero.
        int intro = (total - 1) % cycle + 1 < cycle ? (total - 1) % cycle + 1 : 0;
        List<Frame> frames = new ArrayList<>(total);
        int climbed = 0;
        double lastLoad = 1.0;
        int lastTest = 1;
        for (int n = 1; n <= total; n++) {
            LocalDate monday = firstMonday.plusWeeks(n - 1);
            if (total >= cycle && n <= intro) {
                Load load = n == 1 ? Load.START_TEST : Load.LOAD;
                frames.add(new Frame(n, total, monday, 1.0, load, quality, false, 0, false, 0));
                continue;
            }
            boolean deload = total >= cycle && (total - n) % cycle == 0;
            if (deload) {
                boolean test = tests && (n == total || n - lastTest >= TEST_EVERY_WEEKS);
                Load load = test ? Load.DELOAD_TEST : Load.DELOAD;
                if (test) {
                    lastTest = n;
                }
                frames.add(new Frame(n, total, monday, round(lastLoad * DELOAD), load, quality, false, 0,
                        false, 0));
                continue;
            }
            double factor = improveFactor(climbed, cycle);
            Load load = n == 1 ? Load.START_TEST : n == total && tests ? Load.DELOAD_TEST : Load.LOAD;
            frames.add(new Frame(n, total, monday, factor, load, quality, false, levelOf(factor), false, 0));
            lastLoad = factor;
            climbed++;
        }
        return frames;
    }

    /**
     * The load of an improving plan's loading week on the first one: in blocks of four 1, 1.05, 1.10, then 1.14, 1.17, 1.21,
     * then 1.25, 1.29, 1.33. After a deload the climb goes on from the last peak, a third of the month at a time; a shorter
     * block climbs its share of the month.
     *
     * @param loads the loading weeks before it, deloads and the opening weeks left out
     * @param cycle the weeks of a block, its deload included
     */
    static double improveFactor(int loads, int cycle) {
        int inBlock = cycle - 1;
        double rise = IMPROVE_MONTH * cycle / MONTH_WEEKS;
        int block = loads / inBlock;
        int week = loads % inBlock;
        double climbed = block == 0 ? (double) week / (inBlock - 1) : (double) (week + 1) / inBlock;
        return round(Math.min(IMPROVE_CAP, Math.pow(1 + rise, block) * (1 + rise * climbed)));
    }

    /**
     * I rientri: blocchi di due settimane e una di scarico, contati dall'inizio, perche' non c'e' una data
     * verso cui arrivare freschi. Si parte sotto - al 60% dopo una pausa, al 40% dopo un infortunio - e si
     * sale di dieci punti a settimana di carico fino al volume pieno, poi del 5% fino a +10%.
     *
     * <p>Dopo una pausa: un test la prima settimana, che misura da dove si riparte (03/11, «il test deve stare sempre
     * anche a inizio piano»), niente altre sedute dure le prime due settimane, poi una morbida, e un test alla fine.
     * Dopo un infortunio: sedute dolci finche' il volume e' sotto l'80%, rinforzo ogni settimana, la
     * seduta morbida solo dopo due settimane intere a volume pieno, e nessun test - un massimale non e'
     * un esame da fare a chi rientra.
     */
    private static List<Frame> returnFrames(Spec spec, int total, LocalDate firstMonday, boolean injury) {
        double next = injury ? INJURY_RETURN_START : ACTIVITY_RETURN_START;
        double lastLoad = next;
        int fullWeeks = 0;
        int rehab = injury ? (spec.sessionsPerWeek() >= 4 ? 2 : 1) : 0;
        List<Frame> frames = new ArrayList<>(total);
        for (int n = 1; n <= total; n++) {
            LocalDate monday = firstMonday.plusWeeks(n - 1);
            boolean finalTest = !injury && total >= 4 && n == total;
            boolean deload = n % 3 == 0;
            double factor;
            if (deload) {
                factor = round(lastLoad * RETURN_DELOAD);
            } else {
                factor = round(next);
                lastLoad = factor;
                next = next < 1.0 ? Math.min(1.0, next + 0.10) : Math.min(1.10, next + 0.05);
                if (factor >= 1.0) {
                    fullWeeks++;
                }
            }
            int quality = injury ? (fullWeeks >= 2 ? 1 : 0) : (n <= 2 ? 0 : 1);
            Load load = finalTest ? Load.DELOAD_TEST : deload ? Load.DELOAD
                    : n == 1 && !injury ? Load.START_TEST : Load.LOAD;
            frames.add(new Frame(n, total, monday, factor, load, finalTest ? Math.max(1, quality) : quality,
                    true, 0, injury && factor < GENTLE_BELOW, rehab));
        }
        return frames;
    }

    /**
     * Una gara che il generatore di maratona, mezza e Hyrox non conta: le stesse fasi
     * ({@link Periodisation}), con una settimana di scarico che e' quella della gara. Il volume sale nella
     * base e nella costruzione, scende nel picco mentre l'intensita' sale, e non sale mai piu' del 10% da
     * una settimana all'altra.
     */
    private static List<Frame> raceFrames(Spec spec) {
        List<CycleWeek> block = Periodisation.of(OTHER_RACE_TAPER_WEEKS, spec.planStart(), spec.raceDay());
        int quality = qualityFor(spec);
        List<Frame> frames = new ArrayList<>(block.size());
        double lastLoad = 1.0;
        for (CycleWeek week : block) {
            if (week.isRaceWeek()) {
                frames.add(new Frame(week.number(), week.total(), week.monday(), 0.5, Load.RACE_WEEK, 0,
                        false, 0, false, 0));
                continue;
            }
            double[] ramp = switch (week.phase()) {
                case BASE -> new double[] {1.00, 1.10};
                case BUILD -> new double[] {1.12, 1.30};
                case PEAK -> new double[] {1.25, 1.15};
                case TAPER -> new double[] {0.60, 0.60};
            };
            double position = positionInPhase(block, week);
            double factor = Math.min(ramp[0] + (ramp[1] - ramp[0]) * position, lastLoad * MOST_WEEKLY_RISE);
            int level = switch (week.phase()) {
                case BASE -> 0;
                case BUILD, TAPER -> 1;
                case PEAK -> 2;
            };
            if (week.deload()) {
                frames.add(new Frame(week.number(), week.total(), week.monday(), round(factor * 0.72),
                        Load.DELOAD, Math.min(quality, 1), false, 0, false, 0));
                continue;
            }
            factor = round(factor);
            lastLoad = factor;
            int hard = week.phase() == CyclePhase.BASE || week.phase() == CyclePhase.TAPER
                    ? Math.min(quality, 1) : quality;
            // Il test d'inizio (03/11): la prima settimana, se non e' gia' lo scarico verso la gara - a ridosso della gara
            // il test e' la gara stessa.
            Load load = week.phase() == CyclePhase.TAPER ? Load.TAPER
                    : week.number() == 1 ? Load.START_TEST : Load.LOAD;
            frames.add(new Frame(week.number(), week.total(), week.monday(), factor, load, hard, false, level, false, 0));
        }
        return frames;
    }

    private static double positionInPhase(List<CycleWeek> block, CycleWeek week) {
        List<CycleWeek> same = block.stream().filter(other -> other.phase() == week.phase()).toList();
        return same.size() <= 1 ? 0 : (double) same.indexOf(week) / (same.size() - 1);
    }

    private static int levelOf(double factor) {
        return factor < 1.07 ? 0 : factor < 1.15 ? 1 : 2;
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100d;
    }

    /**
     * The weeks as a coach climbs them (20/12, the running guide; Luca: «piani troppo uguali e ripetitivi, non c'è
     * progressione né variazione»). The hard runs take turns by hard week, not by week number, and each kind climbs its
     * own ladder ({@link RaceSessions}) only in a week that runs it: in the opening test week the first hard run is the
     * test, and does not climb. A deload, a deload with the test and a taper run the last hard week's kinds at their rung,
     * two reps fewer. The strides climb in the loading weeks that have them and hold in a deload. In a running plan the
     * long run and the run-walk climb too; the other disciplines keep their sessions. Since 28/12 the long run climbs a
     * kilometre each loading week and every other one ends quicker, and a single run a week takes turns ({@link #onlyRun}).
     */
    private static List<Frame> coached(Spec spec, List<Frame> frames) {
        if (spec.discipline() == null) {
            return frames;
        }
        boolean runs = runs(spec.discipline());
        Map<Workout, Integer> rungs = new java.util.EnumMap<>(Workout.class);
        int hardWeeks = 0;
        Workout lastQ1 = RUN_Q1_TURNS.get(0);
        Workout lastQ2 = RUN_Q2_TURNS.get(0);
        int lastQ1Rung = 0;
        int lastQ2Rung = 0;
        int strideRung = 0;
        int walkRung = -1;
        List<BigDecimal> longs = new ArrayList<>();
        boolean longClimbs = runs && (spec.purpose() == PlanPurpose.IMPROVE_SPORT || spec.purpose() == PlanPurpose.RACE);
        BigDecimal lastLong = null;
        boolean rested = false;
        int longTurn = 0;
        int onlyTurn = 0;
        List<Frame> coached = new ArrayList<>(frames.size());
        for (Frame frame : frames) {
            Role only = runs && spec.sessionsPerWeek() == 1 ? onlyRun(spec, frame, onlyTurn) : null;
            onlyTurn += only != null && frame.load() == Load.LOAD ? 1 : 0;
            List<Role> roles = only == null ? roles(spec, frame) : List.of(only);
            boolean hasQ1 = roles.contains(Role.Q1);
            boolean hasQ2 = roles.contains(Role.Q2);
            boolean loading = frame.load() == Load.LOAD || frame.load() == Load.START_TEST;
            boolean hard = loading && frame.quality() > 0 && !frame.soft() && (only == null || hasQ1 || only == Role.TEST);
            if (hard) {
                lastQ1 = firstHardRun(spec, hardWeeks);
                lastQ2 = secondHardRun(spec, hardWeeks);
                hardWeeks++;
                lastQ1Rung = rungs.getOrDefault(lastQ1, firstRung(spec, lastQ1));
                lastQ2Rung = rungs.getOrDefault(lastQ2, firstRung(spec, lastQ2));
                if (hasQ1) {
                    rungs.put(lastQ1, lastQ1Rung + 1);
                }
                if (hasQ2) {
                    rungs.put(lastQ2, lastQ2Rung + 1);
                }
            }
            int strides = 0;
            if (roles.contains(Role.STRIDES) && !frame.gentle()) {
                strides = RaceSessions.stridesAt(loading ? strideRung : strideRung - 1);
                strideRung += loading ? 1 : 0;
            }
            int walk = -1;
            if (runs && frame.gentle()) {
                walkRung = frame.load() == Load.DELOAD ? Math.max(0, walkRung)
                        : Math.min(RUN_WALK_LADDER.length - 1, walkRung + 1);
                walk = walkRung;
            }
            BigDecimal longKm = null;
            boolean builds = false;
            if (runs && roles.contains(Role.LONG) && !frame.gentle()) {
                longKm = longRun(spec, frame, longs.subList(Math.max(0, longs.size() - 4), longs.size()),
                        longClimbs ? lastLong : null, rested);
                if (frame.load() == Load.LOAD) {
                    builds = longClimbs && isL2(spec) && longTurn % 2 != 0;
                    longTurn++;
                }
                lastLong = loading ? longKm : lastLong;
            }
            rested = !loading;
            longs.add(longKm);
            coached.add(new Frame(frame.number(), frame.total(), frame.monday(), frame.factor(), frame.load(),
                    frame.quality(), frame.soft(), frame.level(), frame.gentle(), frame.rehab(), hasQ1 ? lastQ1 : null,
                    lastQ1Rung, hasQ2 ? lastQ2 : null, lastQ2Rung, !hard, strides, walk, longKm, builds, only));
        }
        return coached;
    }

    /**
     * The one run of a week that has only one (28/12): the test when it is due, an easy run with strides in a deload, and in
     * the loading weeks the long run and a hard one in turn. Until then the week kept its first run, the hard one, so who
     * runs once a week got hills and intervals every week - the testers' «la maggior parte delle sedute sono ripetute in
     * salita» - against the guide, which wants four fifths of the running easy.
     */
    private static Role onlyRun(Spec spec, Frame frame, int turn) {
        if (frame.gentle()) {
            return null;
        }
        if (frame.load() == Load.RACE_WEEK) {
            return Role.PRE_RACE;
        }
        if (testDue(spec, frame)) {
            return Role.TEST;
        }
        boolean hardRuns = frame.quality() > 0 && RunMethod.of(spec) != RunMethod.EASY_BASE;
        Role hard = !hardRuns ? Role.STRIDES : frame.soft() ? Role.SOFT : Role.Q1;
        return switch (frame.load()) {
            case DELOAD, DELOAD_TEST -> Role.STRIDES;
            case TAPER -> hard;
            default -> turn % 2 == 0 ? Role.LONG : hard;
        };
    }

    /**
     * The guide's level of the athlete, 0 for L1 to 3 for L4-L5 (28/12): by the week's kilometres, and with a year of
     * practice never under L2.
     */
    private static int level(Spec spec) {
        int level = 0;
        while (level < LEVEL_KM.length && spec.weeklyKm().doubleValue() >= LEVEL_KM[level]) {
            level++;
        }
        app.myono.model.Experience years = spec.levels().running();
        return years == null || years.isNew() ? level : Math.max(1, level);
    }

    /** L2 and above: the long run with a quicker end and the longer hills are theirs. */
    private static boolean isL2(Spec spec) {
        return level(spec) > 0;
    }

    /** Where a hard run starts on its ladder: hills and fartlek from eight reps for an L2 (28/12, the guide's 8-12). */
    private static int firstRung(Spec spec, Workout kind) {
        return (kind == Workout.RUN_HILLS || kind == Workout.RUN_FARTLEK) && isL2(spec) ? 1 : 0;
    }

    /** Running and trail: the disciplines whose plans climb like a coach's (20/12). */
    private static boolean runs(SportType sport) {
        return sport != null && sport.isRun();
    }

    /**
     * The long run of a running plan: the share of the week it always had, and since 28/12 a kilometre more than the last
     * loading week's (the guide's «+1-2 km a settimana»), the same again after a deload, {@link #LONG_DELOAD} of it in one.
     * At most {@link ProgrammeWriter#LONG_GROWTH} over the longest of the last four weeks (a kilometre at least), the minutes
     * of the athlete's level and its share of the week, to the half kilometre below. Until then it followed the volume alone:
     * at 20 km a week 9 km, three weeks in a row.
     *
     * @param last the long run of the last loading week, or null when this plan's does not climb
     * @param rested whether the week before was a deload
     */
    private static BigDecimal longRun(Spec spec, Frame frame, List<BigDecimal> recent, BigDecimal last, boolean rested) {
        double most = halfBelow(longestMinutes(spec) * 60d / (spec.flatPace() + LONG_OFFSET));
        BigDecimal longest = recent.stream().filter(java.util.Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
        if (longest != null) {
            double grown = longest.doubleValue();
            most = Math.min(most, halfBelow(Math.max(grown * ProgrammeWriter.LONG_GROWTH, grown + 1)));
        }
        double wanted = volumeLong(spec, frame.factor());
        if (last != null && frame.load() == Load.LOAD) {
            double share = spec.sessionsPerWeek() == 1 ? 1 : spec.sessionsPerWeek() == 2 ? LONG_SHARE_OF_TWO : LONG_SHARE;
            wanted = Math.max(wanted, Math.min(last.doubleValue() + (rested ? 0 : 1),
                    spec.weeklyKm().doubleValue() * frame.factor() * share));
        } else if (last != null && (frame.load() == Load.DELOAD || frame.load() == Load.DELOAD_TEST)) {
            wanted = Math.max(wanted, last.doubleValue() * LONG_DELOAD);
        }
        return km(Math.min(wanted, most), 5, 30);
    }

    /** The minutes a long run may last: by level in a plan to improve, {@link #LONGEST_LONG_MINUTES} towards a race. */
    private static int longestMinutes(Spec spec) {
        return spec.purpose() == PlanPurpose.IMPROVE_SPORT ? LONG_MINUTES[level(spec)] : LONGEST_LONG_MINUTES;
    }

    /** The long run the volume asks for: 1.6 average runs, and 45% of the week at most; who runs once a week, most of it. */
    private static double volumeLong(Spec spec, double factor) {
        if (spec.sessionsPerWeek() == 1) {
            return spec.weeklyKm().doubleValue() * factor * ONLY_LONG_SHARE;
        }
        return Math.min(perSession(spec) * factor * 1.6, spec.weeklyKm().doubleValue() * factor * 0.45);
    }

    private static double halfBelow(double km) {
        return Math.floor(km * 2) / 2;
    }

    // ---------------------------------------------------------------- una settimana

    private static Week fill(Spec spec, Frame frame, int times) {
        Set<DayOfWeek> blocked = EnumSet.noneOf(DayOfWeek.class);
        blocked.addAll(spec.unavailable() == null ? Set.of() : spec.unavailable());
        Set<LocalDate> taken = spec.taken() == null ? Set.of() : spec.taken();
        LocalDate from = spec.writeFrom() == null ? spec.planStart() : spec.writeFrom();
        for (int i = 0; i < 7; i++) {
            LocalDate day = frame.monday().plusDays(i);
            boolean closed = day.isBefore(from) || day.isAfter(spec.end()) || taken.contains(day);
            // La gara e i due giorni prima sono liberi: e' l'unico punto in cui i giorni dichiarati non
            // comandano, come in ProgrammeWriter.raceWeek.
            boolean nearTheRace = frame.load() == Load.RACE_WEEK && spec.raceDay() != null
                    && !day.isBefore(spec.raceDay().minusDays(2));
            if (closed || nearTheRace) {
                blocked.add(day.getDayOfWeek());
            }
        }
        List<Role> wanted = roles(spec, frame);
        int room = Math.min(wanted.size(), 7 - blocked.size());
        List<Role> kept = frame.only() != null && room > 0 ? List.of(frame.only())
                : keep(wanted, times > 0 ? Math.min(room, times) : room);
        if (kept.isEmpty()) {
            return new Week(frame.number(), frame.total(), frame.load(), List.of());
        }
        List<DayOfWeek> days = ProgrammeWriter.chooseDays(kept.size(), blocked);
        kept = withMedium(spec, frame, kept, days);
        List<Session> sessions = new ArrayList<>(kept.size());
        for (int i = 0; i < kept.size() && i < days.size(); i++) {
            LocalDate day = frame.monday().plusDays(days.get(i).getValue() - 1);
            sessions.add(session(spec, frame, kept.get(i), day));
        }
        return new Week(frame.number(), frame.total(), frame.load(), inTheVolume(spec, frame, sessions));
    }

    /** The runs that give or take the kilometres of a week: the long and the hard ones keep what they are for. */
    private static final Set<Workout> EASY_KM = EnumSet.of(Workout.RUN_EASY, Workout.RUN_STRIDES, Workout.RUN_RECOVERY);

    /** The shortest easy run, in kilometres, and the longest one as a share of the week's long run. */
    private static final double LEAST_EASY_KM = 3;
    private static final double MOST_EASY_OF_LONG = 0.85;

    /**
     * The week of an improving running plan holds its kilometres (01/01): the easy runs give back what the warm-ups and the
     * reps of the hard ones add. At 16 km a week the third week was written for 21, and the ten per cent a month was only of
     * the factor. They never go under {@link #LEAST_EASY_KM}, so a small week in many runs can still be a little over.
     */
    private static List<Session> inTheVolume(Spec spec, Frame frame, List<Session> sessions) {
        List<Session> week = new ArrayList<>(sessions);
        if (spec.purpose() != PlanPurpose.IMPROVE_SPORT || !runs(spec.discipline())) {
            return List.copyOf(week);
        }
        double longKm = week.stream().filter(one -> one.workout() == Workout.RUN_LONG || one.workout() == Workout.RUN_LONG_BUILD)
                .mapToDouble(one -> one.km().doubleValue()).max().orElse(0);
        double over = week.stream().filter(one -> one.km() != null).mapToDouble(one -> one.km().doubleValue()).sum()
                - spec.weeklyKm().doubleValue() * frame.factor();
        while (Math.abs(over) >= 0.5) {
            boolean less = over > 0;
            Comparator<Session> byKm = Comparator.comparing(Session::km);
            Session next = week.stream().filter(one -> EASY_KM.contains(one.workout()))
                    .filter(one -> less ? one.km().doubleValue() > LEAST_EASY_KM
                            : one.km().doubleValue() + 0.5 <= longKm * MOST_EASY_OF_LONG && frame.load() == Load.LOAD
                                    && one.workout() == Workout.RUN_EASY)
                    .max(less ? byKm : byKm.reversed()).orElse(null);
            if (next == null) {
                break;
            }
            double step = less ? -0.5 : 0.5;
            week.set(week.indexOf(next), next.withKm(km(next.km().doubleValue() + step, LEAST_EASY_KM, 25)));
            over += step;
        }
        return List.copyOf(week);
    }

    /**
     * The medium-long run of a running plan (20/12, the guide): in a loading week of a plan to improve or towards a race,
     * from {@link RaceSessions#L3_KM_PER_WEEK} km a week and three easy runs, the easy run farthest from the long run -
     * never its eve - weighs {@link #MEDIUM_SHARE} easy runs, below the long one.
     */
    private static List<Role> withMedium(Spec spec, Frame frame, List<Role> kept, List<DayOfWeek> days) {
        boolean due = runs(spec.discipline()) && frame.load() == Load.LOAD && frame.longKm() != null
                && (spec.purpose() == PlanPurpose.IMPROVE_SPORT || spec.purpose() == PlanPurpose.RACE)
                && spec.weeklyKm().doubleValue() >= RaceSessions.L3_KM_PER_WEEK
                && kept.stream().filter(role -> role == Role.EASY || role == Role.STRIDES || role == Role.RECOVERY)
                        .count() >= 3
                && mediumKm(spec, frame).compareTo(easyKm(spec, frame.factor())) > 0;
        int longAt = kept.indexOf(Role.LONG);
        if (!due || longAt < 0 || longAt >= days.size()) {
            return kept;
        }
        DayOfWeek longDay = days.get(longAt);
        int best = -1;
        for (int i = 0; i < kept.size() && i < days.size(); i++) {
            if (kept.get(i) == Role.EASY && days.get(i) != longDay.minus(1)
                    && (best < 0 || ProgrammeWriter.apart(days.get(i), longDay)
                            > ProgrammeWriter.apart(days.get(best), longDay))) {
                best = i;
            }
        }
        if (best < 0) {
            return kept;
        }
        List<Role> named = new ArrayList<>(kept);
        named.set(best, Role.MEDIUM);
        return named;
    }

    /** Le sedute che restano quando i giorni sono meno, nell'ordine in cui la settimana le voleva. */
    private static List<Role> keep(List<Role> wanted, int room) {
        if (room >= wanted.size()) {
            return wanted;
        }
        if (room <= 0) {
            return List.of();
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingInt(i -> wanted.get(i).keep));
        List<Integer> chosen = new ArrayList<>(order.subList(0, room));
        chosen.sort(Comparator.naturalOrder());
        return chosen.stream().map(wanted::get).toList();
    }

    /**
     * La forma della settimana: le sedute dure in testa e separate, il lungo nell'ultimo giorno.
     *
     * <p>Con i giorni di {@link ProgrammeWriter#chooseDays} le due sedute dure non cadono mai attaccate e
     * il lungo cade la domenica, quando l'atleta non ha detto di non poterci essere.
     */
    private static List<Role> roles(Spec spec, Frame frame) {
        if (frame.load() == Load.RACE_WEEK) {
            return List.of(Role.PRE_RACE, Role.PRE_RACE);
        }
        int n = Math.max(2, Math.min(7, spec.sessionsPerWeek()));
        boolean injury = spec.purpose() == PlanPurpose.INJURY_RETURN;
        if (spec.discipline() == null) {
            // A written sport (12/12, Luca: «deve capire che disciplina è e smistarla sensatamente nel piano»): the times on
            // its tile are its own sessions, and the gym and the run that prepare it come on top. A return from an injury
            // keeps rehab and mobility only.
            List<Role> roles = injury
                    ? new ArrayList<>(List.of(Role.REHAB, Role.MOBILITY, Role.REHAB, Role.MOBILITY).subList(0, Math.min(4, n)))
                    : writtenSportRoles(Math.max(1, Math.min(7, spec.sessionsPerWeek())));
            if (frame.quality() == 0) {
                roles.replaceAll(role -> role == Role.RUN ? Role.MOBILITY : role);
            }
            // Il test nel proprio sport (03/11, «Test e carta test devono esserci per tutte le discipline»): al posto della
            // corsa, o della mobilità; mai in un rientro da infortunio, che non si misura a tutta.
            if (!injury && testDue(spec, frame)) {
                placeTest(roles, frame, indexOf(roles, Role.RUN, Role.MOBILITY, Role.POWER, Role.OWN));
            }
            return roles;
        }
        List<Role> roles = new ArrayList<>(isHybrid(spec.discipline()) ? hybridShape(n) : enduranceShape(n));
        // An esordiente's method has no hard runs (21/12, MODULO-CORSA §6): every week as one without quality.
        int quality = RunMethod.of(spec) == RunMethod.EASY_BASE ? 0 : frame.quality();
        if (quality == 0) {
            roles.replaceAll(role -> role == Role.Q1 || role == Role.Q2 ? Role.EASY : role);
        } else if (frame.soft()) {
            roles.replaceAll(role -> role == Role.Q1 ? Role.SOFT : role == Role.Q2 ? Role.EASY : role);
        } else if (quality == 1) {
            roles.replaceAll(role -> role == Role.Q2 ? Role.EASY : role);
        }
        if (testDue(spec, frame)) {
            placeTest(roles, frame, indexOf(roles, Role.Q1, Role.SOFT, Role.EASY));
        }
        if (frame.load() == Load.DELOAD_TEST) {
            roles.replaceAll(role -> role == Role.Q2 ? Role.EASY : role);
        }
        for (int i = 0; i < frame.rehab(); i++) {
            int at = indexOf(roles, Role.STRENGTH, Role.EASY);
            if (at >= 0) {
                roles.set(at, Role.REHAB);
            }
        }
        // From six runs with three easy ones, the first easy run - the day after the long run - is a recovery run (20/12).
        if (runs(spec.discipline()) && !frame.gentle() && roles.size() >= 6
                && roles.stream().filter(role -> role == Role.EASY).count() >= 3) {
            roles.set(roles.indexOf(Role.EASY), Role.RECOVERY);
        }
        // Every other week the first easy run left closes with strides (16/12, Luca: «soprattutto nella corsa bisogna
        // variare»); back to running after a pause, from the first week, hard runs or not (20/12, the guide).
        boolean strides = spec.purpose() == PlanPurpose.ACTIVITY_RETURN && runs(spec.discipline())
                ? frame.number() % 2 != 0 : quality > 0 && frame.number() % 2 == 0;
        if (strides) {
            int at = roles.indexOf(Role.EASY);
            if (at >= 0) {
                roles.set(at, Role.STRIDES);
            }
        }
        return roles;
    }

    /**
     * How many gym and run sessions prepare a written sport, by how many times a week the athlete plays it (12/12, Luca: the
     * times on the tile are the sport's own). Up to three times, a gym and a run; four times, the gym alone; from five, the
     * sport is the week.
     */
    static int supportFor(int own) {
        return own <= 3 ? 2 : own == 4 ? 1 : 0;
    }

    /** The sport first, then the gym and the run between its sessions: two times are the mock's sport, gym, run, sport. */
    private static List<Role> writtenSportRoles(int own) {
        int support = Math.min(supportFor(own), 7 - own);
        List<Role> roles = new ArrayList<>();
        int owned = 0;
        int supported = 0;
        for (Role role : List.of(Role.OWN, Role.POWER, Role.RUN, Role.OWN, Role.OWN, Role.OWN, Role.OWN, Role.OWN,
                Role.OWN)) {
            if (role == Role.OWN && owned < own) {
                roles.add(role);
                owned++;
            } else if (role != Role.OWN && supported < support) {
                roles.add(role);
                supported++;
            }
        }
        return roles;
    }

    /**
     * Se la settimana vuole il suo test: una settimana di test ({@link Load#START_TEST}, {@link Load#DELOAD_TEST}) in cui il
     * test di questo sport non c'è già stato. Riscrivere un piano dopo il test - «Applica» sotto la proposta del passo nuovo
     * lo fa il giorno dopo - rimetteva il test nei giorni che restavano della stessa settimana.
     */
    private static boolean testDue(Spec spec, Frame frame) {
        if (frame.load() != Load.START_TEST && frame.load() != Load.DELOAD_TEST) {
            return false;
        }
        SportType sport = workoutFor(spec, frame, Role.TEST).sportIn(spec.discipline());
        return !spec.testedIn(sport, frame.monday());
    }

    /**
     * Il test al posto della seduta in {@code at}. Nella prima settimana va in testa, e diventa la prima seduta del piano in
     * quella disciplina (Luca, 03/11: «tipicamente la prima seduta di ogni disciplina dovrebbe essere un test che ricalibra
     * eventualmente tutto il piano»): si scambia con la prima, che prende il suo posto. Prima stava dove stava la seduta dura,
     * anche al secondo o al terzo giorno, dopo un lento che si correva con i passi da ricalibrare.
     */
    private static void placeTest(List<Role> roles, Frame frame, int at) {
        if (at < 0) {
            return;
        }
        roles.set(at, Role.TEST);
        if (frame.load() == Load.START_TEST) {
            java.util.Collections.swap(roles, 0, at);
        }
    }

    private static int indexOf(List<Role> roles, Role... wanted) {
        for (Role one : wanted) {
            int at = roles.indexOf(one);
            if (at >= 0) {
                return at;
            }
        }
        return -1;
    }

    private static List<Role> enduranceShape(int n) {
        return switch (n) {
            case 2 -> List.of(Role.Q1, Role.LONG);
            case 3 -> List.of(Role.Q1, Role.EASY, Role.LONG);
            case 4 -> List.of(Role.Q1, Role.EASY, Role.Q2, Role.LONG);
            case 5 -> List.of(Role.Q1, Role.EASY, Role.Q2, Role.EASY, Role.LONG);
            case 6 -> List.of(Role.EASY, Role.Q1, Role.EASY, Role.Q2, Role.EASY, Role.LONG);
            default -> List.of(Role.EASY, Role.Q1, Role.EASY, Role.Q2, Role.EASY, Role.EASY, Role.LONG);
        };
    }

    /** Come {@code ProgrammeWriter.hybridShape}: la corsa sotto fatica, la forza, il circuito. */
    private static List<Role> hybridShape(int n) {
        return switch (n) {
            case 2 -> List.of(Role.Q1, Role.STRENGTH);
            case 3 -> List.of(Role.Q1, Role.STRENGTH, Role.Q2);
            case 4 -> List.of(Role.Q1, Role.STRENGTH, Role.Q2, Role.EASY);
            case 5 -> List.of(Role.STRENGTH, Role.Q1, Role.STRENGTH, Role.Q2, Role.EASY);
            case 6 -> List.of(Role.STRENGTH, Role.Q1, Role.EASY, Role.STRENGTH, Role.Q2, Role.LONG);
            default -> List.of(Role.STRENGTH, Role.Q1, Role.EASY, Role.STRENGTH, Role.Q2, Role.EASY,
                    Role.LONG);
        };
    }

    private static boolean isHybrid(SportType sport) {
        return sport == SportType.HYROX || sport == SportType.OCR || sport == SportType.CROSSFIT;
    }

    // ---------------------------------------------------------------- una seduta

    private static Session session(Spec spec, Frame frame, Role role, LocalDate day) {
        Workout workout = workoutFor(spec, frame, role);
        SportType sport = workout.sportIn(spec.discipline());
        double f = frame.factor();
        int level = frame.level();
        return switch (workout) {
            case RUN_EASY -> run(day, workout, sport, easyKm(spec, f), spec.flatPace() + EASY_OFFSET);
            case RUN_RECOVERY -> {
                // Slower than an easy run and short, like a race block's (ProgrammeWriter.recoveryCap).
                int pace = spec.flatPace() + EASY_OFFSET + ProgrammeWriter.RECOVERY_SLOWER;
                yield run(day, workout, sport, km(Math.min(perSession(spec) * f * 0.9,
                        halfBelow(ProgrammeWriter.RECOVERY_MINUTES * 60d / pace)), 3, 25), pace);
            }
            case RUN_MEDIUM -> run(day, workout, sport, mediumKm(spec, frame), spec.flatPace() + EASY_OFFSET);
            // Written by ProgrammeWriter for marathon and half blocks only (20/12): no rotation here picks it.
            case RUN_LONG_FINISH -> throw new IllegalStateException(workout + " is a race block's");
            case RUN_LONG_BUILD -> {
                int last = (int) Math.max(1, Math.round(frame.longKm().doubleValue() * LONG_BUILD_SHARE));
                yield new Session(day, sport, workout.kind(), workout, frame.longKm(), null, List.of(frame.longKm(),
                        mmss(spec.flatPace() + LONG_OFFSET), last, mmss(spec.flatPace() + PROGRESSIVE_END_OFFSET)));
            }
            // A hybrid's long run keeps the volume's (20/12: the guide is the run's).
            case RUN_LONG -> run(day, workout, sport, frame.longKm() != null ? frame.longKm()
                    : km(volumeLong(spec, f), 5, 30), spec.flatPace() + LONG_OFFSET);
            case RUN_THRESHOLD, RUN_INTERVALS, RUN_FARTLEK, RUN_HILLS ->
                    hardRun(spec, frame, workout, sport, day, role == Role.Q2 ? frame.q2Rung() : frame.q1Rung());
            case RUN_STRIDES -> {
                BigDecimal km = easyKm(spec, f);
                yield new Session(day, sport, workout.kind(), workout, km, null,
                        List.of(km, mmss(spec.flatPace() + EASY_OFFSET), frame.strides()));
            }
            case RUN_PROGRESSIVE -> {
                BigDecimal total = km(perSession(spec) * f, 4, 16);
                yield new Session(day, sport, workout.kind(), workout, total, null,
                        List.of(total, mmss(spec.flatPace() + EASY_OFFSET), mmss(spec.flatPace() + PROGRESSIVE_END_OFFSET)));
            }
            // A running plan climbs the ladder week by week; a hybrid's still reads the volume.
            case RUN_WALK -> {
                int[] steps = frame.walk() >= 0 ? RUN_WALK_LADDER[frame.walk()]
                        : f < 0.5 ? new int[] {10, 1, 1} : f < 0.6 ? new int[] {8, 2, 1}
                        : f < 0.7 ? new int[] {6, 3, 1} : new int[] {5, 4, 1};
                yield new Session(day, sport, workout.kind(), workout, null,
                        steps[0] * (steps[1] + steps[2]) + 10, List.of(steps[0], steps[1], steps[2]));
            }
            case RUN_TEST -> {
                BigDecimal test = runTestKm(spec.levels().running(), spec.weeklyKm());
                // The test alone since 16/12: the warm-up is the athlete's, and not recorded.
                yield new Session(day, sport, workout.kind(), workout, test, null, List.of(test));
            }
            // I tempi del nuoto dal passo sui 100 m dichiarato, o dal ripiego (DA-FARE §60): la tecnica non ne ha, si nuota
            // a sensazione.
            case SWIM_EASY, SWIM_LONG, SWIM_TECHNIQUE -> {
                double base = spec.novice() ? 1.0 : 1.5;
                double share = workout == Workout.SWIM_LONG ? 1.3 : workout == Workout.SWIM_TECHNIQUE ? 0.8 : 1.0;
                BigDecimal total = tenths(base * f * share, 0.6, 4.0);
                int swim = spec.levels().swim();
                yield new Session(day, sport, workout.kind(), workout, total, null,
                        workout == Workout.SWIM_TECHNIQUE ? List.of(metres(total))
                                : List.of(metres(total), mmss(swim + (workout == Workout.SWIM_LONG
                                        ? SWIM_LONG_OFFSET : SWIM_EASY_OFFSET))));
            }
            case SWIM_PACE -> {
                int reps = new int[] {8, 10, 12}[level];
                BigDecimal total = tenths(0.5 + reps * 0.1, 0.6, 4.0);
                yield new Session(day, sport, workout.kind(), workout, total, null,
                        List.of(reps, 15, mmss(spec.levels().swim() + SWIM_PACE_OFFSET)));
            }
            case SWIM_SPEED -> {
                int reps = new int[] {6, 8, 10}[level];
                BigDecimal total = tenths(0.6 + reps * 0.05, 0.6, 4.0);
                yield new Session(day, sport, workout.kind(), workout, total, null,
                        List.of(reps, seconds((spec.levels().swim() + SWIM_SPEED_OFFSET) / 2)));
            }
            // Due prove, 400 e 200 m, per tutti (03/11): la velocità critica è (T400 − T200) / 2, e il modulo del risultato
            // chiede quei due tempi. Prima il testo diceva una prova sola - 200 m per chi comincia - e il modulo ne chiedeva due.
            case SWIM_TEST -> new Session(day, sport, workout.kind(), workout, tenths(1.2, 0.6, 4.0), null,
                    List.of(400));
            // Le due metà della pesante le scrive MixedWeeks.split da una GYM_HEAVY: qui si scrivono come lei.
            case GYM_HEAVY, GYM_HEAVY_LOWER, GYM_HEAVY_UPPER ->
                    gym(day, workout, sport, minutes(60 * f), frame.load() == Load.DELOAD ? 2 : 3 + level);
            case GYM_VOLUME -> gym(day, workout, sport, minutes(55 * f), frame.load() == Load.DELOAD ? 2 : 3 + Math.min(1, level));
            case GYM_ACCESSORY, GYM_LIGHT, GYM_LEGS, RUN_STRENGTH -> gym(day, workout, sport, minutes(40 * f), null);
            case GYM_TEST -> gym(day, workout, sport, 60, null);
            case GYM_REHAB -> gym(day, workout, sport, 30, null);
            case WALK_EASY -> gym(day, workout, sport, minutes(40 * f), null);
            case WALK_LONG -> gym(day, workout, sport, minutes(70 * f), null);
            case WALK_BRISK -> {
                int reps = new int[] {4, 5, 6}[level];
                yield new Session(day, sport, workout.kind(), workout, null, 15 + reps * 7, List.of(reps));
            }
            case WALK_TEST -> new Session(day, sport, workout.kind(), workout, BigDecimal.valueOf(3), 40,
                    List.of());
            case HIKE_EASY -> hike(day, workout, sport, km(perSession(spec) * f * 0.8, 4, 25));
            case HIKE_LONG -> hike(day, workout, sport, km(Math.min(perSession(spec) * f * 1.8,
                    spec.weeklyKm().doubleValue() * f * 0.5), 6, 35));
            case HIKE_HILLS -> {
                int reps = new int[] {6, 7, 8}[level];
                yield new Session(day, sport, workout.kind(), workout, null, 25 + reps * 6, List.of(reps));
            }
            case HIKE_TEST -> new Session(day, sport, workout.kind(), workout, null, 60, List.of());
            case HYB_STRENGTH -> gym(day, workout, sport, minutes(50 * f), null);
            // Il lavoro del circuito e del WOD secondo il livello di CrossFit e OCR (DA-FARE §60); l'Hyrox non ha un livello a
            // parole, ha il tempo, e il suo circuito resta quello della fase.
            case HYB_METCON -> {
                int work = fives(new int[] {20, 25, 30}[level] * spec.levels().skillFactor(sport), 15, 40);
                yield new Session(day, sport, workout.kind(), workout, null, work + 20, List.of(work));
            }
            // La corsa sotto fatica al passo della corsa di gara, dal tempo di Hyrox dichiarato; senza, dal chilometro secco.
            case HYB_COMPROMISED -> {
                int reps = new int[] {4, 6, 8}[level];
                Integer race = spec.levels().hyroxRunPace();
                yield new Session(day, sport, workout.kind(), workout, BigDecimal.valueOf(reps + 2), null,
                        List.of(reps, mmss(race != null ? race : spec.flatPace() + HYROX_RUN_OVER_FLAT), STATION_ANY));
            }
            case HYB_WOD -> gym(day, workout, sport, minutes(45 * f * spec.levels().skillFactor(sport)), null);
            case HYB_AEROBIC -> gym(day, workout, sport, minutes(40 * f), null);
            case HYB_TEST -> new Session(day, sport, workout.kind(), workout, null, 45, List.of());
            case SUPPORT_POWER -> new Session(day, sport, workout.kind(), workout, null, minutes(50 * f),
                    List.of(minutes(50 * f), new Turn(familyOf(spec), true, (frame.number() - 1) % POWER_TURNS),
                            new TurnTitle((frame.number() - 1) % POWER_TURNS)));
            case SUPPORT_MOBILITY -> gym(day, workout, sport, 25, null);
            case OTHER_TEST -> new Session(day, sport, workout.kind(), workout, null, 35, List.of());
            case OTHER_OWN -> {
                int own = ownMinutes(familyOf(spec));
                yield new Session(day, sport, workout.kind(), workout, null, own, List.of(OWN_SPORT, own));
            }
            case SUPPORT_RUN -> new Session(day, sport, workout.kind(), workout, null, minutes(35 * f),
                    List.of(minutes(35 * f), new Turn(familyOf(spec), false, (frame.number() - 1) % RUN_TURNS)));
            case PRE_RACE -> gym(day, workout, sport, 25, null);
        };
    }

    /**
     * Il segnaposto della stazione dopo ogni frazione: chi scrive il testo lo sostituisce con la frase
     * generica, o con le stazioni della gara dove il generatore le conosce.
     */
    public static final String STATION_ANY = "station.any";

    /** The placeholder of the written sport's name in a note: the calendar puts the plan's name there (12/12). */
    public static final String OWN_SPORT = "sport.own";

    /** How long a session of a written sport of this family is taken to last, in minutes. */
    static int ownMinutes(Family family) {
        return family == Family.TEAM ? 90 : 60;
    }

    /**
     * The weeks of a written sport are not all alike (12/12, Luca: «non c'è un minimo di variabilità»): the run turns over
     * three kinds of work for the family, the gym over two cards.
     */
    static final int RUN_TURNS = 3;

    /**
     * The hard run of a week turns (16/12, Luca: «una volta soglia, una volta ripetute»; until then the threshold every week,
     * and the intervals only from four runs): threshold, intervals, changes of pace, one turn each hard week ({@link
     * #coached}, 20/12: by week number a deload skipped a turn). The second hard run, from four runs a week, is never the
     * same as the first in the same week. Since 21/12 they are the Daniels method's, and a plan follows its own method's
     * ({@link RunMethod}).
     */
    static final List<Workout> RUN_Q1_TURNS = RunMethod.DANIELS.firstTurns();
    static final List<Workout> RUN_Q2_TURNS = RunMethod.DANIELS.secondTurns();

    /** The hard runs an athlete can name in the plan's box, in the order of {@link PlanWishes.HardRun}. */
    static final List<Workout> HARD_RUNS = List.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_FARTLEK,
            Workout.RUN_HILLS);

    /** The runs the box asked for, as the plan writes them. */
    public static List<Workout> hardRunsOf(List<PlanWishes.HardRun> asked) {
        return asked == null ? List.of() : asked.stream().map(one -> HARD_RUNS.get(one.ordinal())).toList();
    }

    /** The hard run an athlete would call this one by, or null for any other session: {@link #hardRunsOf} back. */
    static PlanWishes.HardRun hardRunOf(Workout workout) {
        int at = HARD_RUNS.indexOf(workout);
        return at < 0 ? null : PlanWishes.HardRun.values()[at];
    }

    /**
     * The first hard run of the hard week {@code turn} (counted from 0, {@link #coached}): the athlete's turn when they
     * named one in the box (20/12, Luca on 16/12: «alterna una settimana soglia e una settimana ripetute», and the plan
     * wrote no intervals), else the plan's own.
     */
    static Workout firstHardRun(Spec spec, int turn) {
        List<Workout> kinds = spec.hardRuns().isEmpty() ? firstTurnsOf(spec) : spec.hardRuns();
        return kinds.get(turn % kinds.size());
    }

    /**
     * The second hard run of the hard week {@code turn}, never the first's kind: the next one of the athlete's turn that
     * differs, else the plan's own turn.
     */
    static Workout secondHardRun(Spec spec, int turn) {
        Workout first = firstHardRun(spec, turn);
        List<Workout> asked = spec.hardRuns();
        for (int k = 1; k <= asked.size(); k++) {
            Workout next = asked.get((turn + k) % asked.size());
            if (next != first) {
                return next;
            }
        }
        List<Workout> own = secondTurnsOf(spec);
        for (int k = 0; k < own.size(); k++) {
            Workout next = own.get((turn + k) % own.size());
            if (next != first) {
                return next;
            }
        }
        return own.get(0);
    }

    /**
     * The first hard run's turn of the plan's method (21/12), or the plan's own when the method has none. With a single hard
     * run a week the kinds only the second one has take their turn too (28/12): in the Daniels weeks the hills, which until
     * then came from four runs a week.
     */
    private static List<Workout> firstTurnsOf(Spec spec) {
        RunMethod method = RunMethod.of(spec);
        List<Workout> first = method != null && method.hasHardRuns() ? method.firstTurns() : RUN_Q1_TURNS;
        if (qualityFor(spec) > 1) {
            return first;
        }
        List<Workout> all = new ArrayList<>(first);
        secondTurnsOf(spec).stream().filter(kind -> !all.contains(kind)).forEach(kind -> all.add(all.size() - 1, kind));
        return List.copyOf(all);
    }

    /** The second hard run's turn of the plan's method (21/12), or the plan's own. */
    private static List<Workout> secondTurnsOf(Spec spec) {
        RunMethod method = RunMethod.of(spec);
        return method != null && method.hasHardRuns() ? method.secondTurns() : RUN_Q2_TURNS;
    }
    static final int POWER_TURNS = 2;

    /** Which turn of a family's gym or run a week has: its words are {@code planFamily.<family>.<run|power>[.<n>]}. */
    public record Turn(Family family, boolean power, int n) {
        public String messageKey() {
            return "planFamily." + family.messageSuffix() + (power ? ".power" : ".run") + (n > 0 ? "." + n : "");
        }
    }

    /** The title of the gym of a written sport in a turn: {@code planFamily.power.title.<n>}. */
    public record TurnTitle(int n) {
        public String messageKey() {
            return "planFamily.power.title." + n;
        }
    }

    private static Family familyOf(Spec spec) {
        return spec.family() == null ? Family.ENDURANCE : spec.family();
    }

    private static Workout workoutFor(Spec spec, Frame frame, Role role) {
        if (role == Role.PRE_RACE) {
            return Workout.PRE_RACE;
        }
        if (role == Role.REHAB) {
            return Workout.GYM_REHAB;
        }
        if (spec.discipline() == null) {
            return switch (role) {
                case POWER -> Workout.SUPPORT_POWER;
                case OWN -> Workout.OTHER_OWN;
                case RUN -> Workout.SUPPORT_RUN;
                // Il test nel proprio sport (03/11): prima la settimana di test dava una seduta di mobilità.
                case TEST -> Workout.OTHER_TEST;
                default -> Workout.SUPPORT_MOBILITY;
            };
        }
        boolean gentle = frame.gentle();
        return switch (spec.discipline()) {
            case SWIMMING -> switch (role) {
                case Q1, SOFT -> Workout.SWIM_PACE;
                case Q2 -> Workout.SWIM_SPEED;
                case TEST -> Workout.SWIM_TEST;
                case LONG -> gentle ? Workout.SWIM_TECHNIQUE : Workout.SWIM_LONG;
                default -> gentle ? Workout.SWIM_TECHNIQUE : Workout.SWIM_EASY;
            };
            case STRENGTH -> switch (role) {
                case Q1 -> Workout.GYM_HEAVY;
                case Q2, SOFT -> Workout.GYM_VOLUME;
                case TEST -> Workout.GYM_TEST;
                case LONG -> gentle ? Workout.GYM_LIGHT : Workout.GYM_VOLUME;
                default -> gentle ? Workout.GYM_LIGHT : Workout.GYM_ACCESSORY;
            };
            case WALKING -> switch (role) {
                case Q1, Q2, SOFT -> Workout.WALK_BRISK;
                case TEST -> Workout.WALK_TEST;
                case LONG -> Workout.WALK_LONG;
                default -> Workout.WALK_EASY;
            };
            case HIKING -> switch (role) {
                case Q1, SOFT -> Workout.HIKE_HILLS;
                case Q2 -> Workout.GYM_LEGS;
                case TEST -> Workout.HIKE_TEST;
                case LONG -> gentle ? Workout.WALK_LONG : Workout.HIKE_LONG;
                default -> gentle ? Workout.WALK_EASY : Workout.HIKE_EASY;
            };
            case HYROX, OCR -> switch (role) {
                case Q1 -> Workout.HYB_COMPROMISED;
                case Q2, SOFT -> Workout.HYB_METCON;
                case TEST -> Workout.HYB_TEST;
                case STRENGTH -> Workout.HYB_STRENGTH;
                case LONG -> gentle ? Workout.RUN_WALK : Workout.RUN_LONG;
                default -> gentle ? Workout.RUN_WALK : Workout.RUN_EASY;
            };
            case CROSSFIT -> switch (role) {
                case Q1 -> Workout.HYB_WOD;
                case Q2, SOFT -> Workout.HYB_METCON;
                case TEST -> Workout.HYB_TEST;
                case STRENGTH -> Workout.HYB_STRENGTH;
                default -> Workout.HYB_AEROBIC;
            };
            default -> switch (role) {
                case Q1 -> frame.q1();
                case Q2 -> frame.q2();
                case RECOVERY -> Workout.RUN_RECOVERY;
                case MEDIUM -> Workout.RUN_MEDIUM;
                case STRIDES -> gentle ? Workout.RUN_WALK : Workout.RUN_STRIDES;
                case SOFT -> Workout.RUN_PROGRESSIVE;
                case TEST -> Workout.RUN_TEST;
                case LONG -> gentle ? Workout.RUN_WALK : frame.longBuilds() ? Workout.RUN_LONG_BUILD : Workout.RUN_LONG;
                default -> gentle ? Workout.RUN_WALK : Workout.RUN_EASY;
            };
        };
    }

    // ---------------------------------------------------------------- i conti piccoli

    /**
     * I chilometri di una seduta media, alla settimana di partenza. Chi fa Hyrox, OCR o CrossFit corre due
     * volte a settimana, non in tutte le sedute: i suoi chilometri si dividono per due.
     */
    private static double perSession(Spec spec) {
        int runs = isHybrid(spec.discipline()) ? 2
                : Math.max(runs(spec.discipline()) ? 1 : 2, Math.min(7, spec.sessionsPerWeek()));
        return spec.weeklyKm().doubleValue() / runs;
    }

    /** An easy run: nine tenths of an average run; for who runs once a week, no longer than {@link #EASY_MINUTES}. */
    private static BigDecimal easyKm(Spec spec, double factor) {
        double wanted = perSession(spec) * factor * 0.9;
        double most = spec.sessionsPerWeek() == 1 ? EASY_MINUTES[level(spec)] * 60d / (spec.flatPace() + EASY_OFFSET) : wanted;
        return km(Math.min(wanted, most), 3, 25);
    }

    /**
     * The kilometres of the week when the athlete does not say them (28/12): an average run by their years of practice, for
     * the runs of the plan, three at most. Until then 20 km whatever the runs, so one run a week was written as a third of a
     * week it was all of.
     */
    static BigDecimal kmIfUnsaid(app.myono.model.Experience years, int runs) {
        double each = years == app.myono.model.Experience.JUST_STARTED ? 3.5
                : years == app.myono.model.Experience.UNDER_A_YEAR ? 5 : 20 / 3d;
        return BigDecimal.valueOf(Math.round(each * Math.max(1, Math.min(3, runs))));
    }

    /** A medium-long run: {@link #MEDIUM_SHARE} easy runs, a kilometre below the week's long run at least. */
    private static BigDecimal mediumKm(Spec spec, Frame frame) {
        double longKm = frame.longKm() == null ? Double.MAX_VALUE : frame.longKm().doubleValue() - 1;
        return km(Math.min(perSession(spec) * frame.factor() * 0.9 * MEDIUM_SHARE, longKm), 3, 25);
    }

    /**
     * A hard run at its rung of the guide's ladder ({@link RaceSessions}), on this plan's paces: two reps fewer in a deload
     * or a taper, never under its fewest, then within the guide's caps on the planned week and the long run (20/12). The
     * words keep their arguments: threshold reps, minutes, pace and recovery; interval reps, metres, pace and recovery;
     * fartlek reps and pace; hill repeats.
     */
    private static Session hardRun(Spec spec, Frame frame, Workout workout, SportType sport, LocalDate day, int rung) {
        int easy = spec.flatPace() + EASY_OFFSET;
        RaceSessions.Quality quality = switch (workout) {
            case RUN_THRESHOLD -> RaceSessions.thresholdAt(rung, spec.flatPace() + THRESHOLD_OFFSET, easy);
            case RUN_INTERVALS -> RaceSessions.intervalsAt(rung, spec.flatPace() + INTERVALS_OFFSET, easy);
            case RUN_FARTLEK -> RaceSessions.fartlekAt(rung, spec.flatPace() + FARTLEK_OFFSET, easy);
            default -> RaceSessions.hillsAt(rung, spec.flatPace() + THRESHOLD_OFFSET, easy);
        };
        if (frame.eased()) {
            quality = quality.withReps(Math.max(quality.fewestReps(), quality.reps() - 2));
        }
        quality = ProgrammeWriter.capped(quality, spec.weeklyKm().doubleValue() * frame.factor(),
                frame.longKm() != null ? frame.longKm() : BigDecimal.valueOf(Integer.MAX_VALUE));
        String pace = mmss(quality.pace());
        List<Object> args = switch (workout) {
            case RUN_THRESHOLD -> List.of(quality.reps(), RaceSessions.thresholdMinutes(rung), pace, quality.recovery());
            case RUN_INTERVALS -> List.of(quality.reps(), thousands(quality.metres()), pace, quality.recovery());
            case RUN_FARTLEK -> List.of(quality.reps(), pace);
            default -> List.of(quality.reps());
        };
        return new Session(day, sport, workout.kind(), workout, km(quality.km(), 4, 20), null, args);
    }

    private static Session run(LocalDate day, Workout workout, SportType sport, BigDecimal km, int pace) {
        return new Session(day, sport, workout.kind(), workout, km, null, List.of(km, mmss(pace)));
    }

    private static Session hike(LocalDate day, Workout workout, SportType sport, BigDecimal km) {
        return new Session(day, sport, workout.kind(), workout, km, null, List.of(km));
    }

    private static Session gym(LocalDate day, Workout workout, SportType sport, int minutes, Integer sets) {
        List<Object> args = sets == null ? List.of(minutes) : List.of(minutes, sets);
        return new Session(day, sport, workout.kind(), workout, null, minutes, args);
    }

    /** Chilometri al mezzo chilometro, fra un minimo e un massimo: «8» e «8,5», mai «8,0». */
    private static BigDecimal km(double value, double least, double most) {
        long twice = Math.round(Math.max(least, Math.min(most, value)) * 2);
        return BigDecimal.valueOf(twice / 2d).setScale(twice % 2 == 0 ? 0 : 1, RoundingMode.HALF_UP);
    }

    /** Chilometri al centinaio di metri: il nuoto si conta in vasche. */
    private static BigDecimal tenths(double value, double least, double most) {
        double clamped = Math.max(least, Math.min(most, value));
        return BigDecimal.valueOf(clamped).setScale(1, RoundingMode.HALF_UP);
    }

    private static int metres(BigDecimal km) {
        return km.multiply(BigDecimal.valueOf(1000)).intValue();
    }

    /** Minuti ai cinque, fra venti e novanta. */
    private static int minutes(double value) {
        return (int) Math.max(20, Math.min(90, Math.round(value / 5) * 5));
    }

    /** I metri di una ripetuta come li scrive la nota: {@code 1.000}, letto da PlannedSessionView. */
    private static String thousands(int metres) {
        return metres >= 1000 ? (metres / 1000) + "." + String.format("%03d", metres % 1000)
                : String.valueOf(metres);
    }

    /** Minuti ai cinque, fra un minimo e un massimo. */
    private static int fives(double value, int least, int most) {
        return (int) Math.max(least, Math.min(most, Math.round(value / 5) * 5));
    }

    /** Il tempo di una 50 in vasca: «45"» sotto il minuto, «1:05» sopra. */
    private static String seconds(int value) {
        int at = Math.max(20, value);
        return at < 60 ? at + "\"" : mmss(at);
    }

    private static String mmss(int seconds) {
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }
}
