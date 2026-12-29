package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import app.myono.dto.PlannedSessionView;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Riorganizza quello che resta di una settimana, tutta insieme.
 *
 * <p><b>Il difetto che l'ha prodotta.</b> <i>«Dovrebbe sapere che io corro e faccio palestra in
 * giorni diversi e riadattare tutta la settimana, non semplicemente spostare corsa allo stesso giorno
 * di palestra»</i>. Il coach aveva uno strumento solo, che sposta una seduta; gli è stato chiesto
 * «sposta la corsa a domani» e ha messo le ripetute sopra la palestra del giovedì. Ha fatto quello che
 * gli era stato chiesto, e non poteva fare altro: niente gli diceva cosa pesa una seduta, cosa si
 * può accorciare, cosa l'atleta non mette mai insieme.
 *
 * <p><b>Il calendario lo calcola Java, non il modello.</b> È la regola di tutta l'applicazione - il
 * modello non ricava un numero - e una settimana è un numero con sette cifre. Il modello capisce cosa
 * è successo («oggi non riesco», «spostala a domani») e lo passa qui come vincoli; qui si provano
 * tutte le disposizioni e si sceglie quella che costa meno. Una settimana ha al più sette giorni e
 * qualche seduta: provarle tutte è più semplice, e più onesto, di un'euristica.
 *
 * <p><b>Cosa costa.</b> Spostare una seduta costa poco, e un po' di più se va lontano; farla saltare
 * costa quanto vale (una camminata quasi niente, le ripetute moltissimo); le regole dello sport - due
 * giorni duri di fila, due corse nello stesso giorno - costano più di qualunque spostamento, e quelle
 * dell'atleta ({@link Habits}) quando sono dette o imparate non si violano affatto. Il costo è una
 * somma di numeri scritti qui sotto, uno per regola, e ognuno dice perché vale quello che vale.
 *
 * <p>Nessuna dipendenza da Spring né dal database: riceve sedute e restituisce cambiamenti, così le
 * prove la eseguono su settimane vere senza un mock.
 */
public final class WeekRearranger {

    /** Quante sedute in un giorno, al massimo. Tre in un giorno è un errore, non un piano. */
    static final int MOST_PER_DAY = 2;

    /**
     * Quanti nodi prova la ricerca prima di accontentarsi della migliore trovata.
     *
     * <p>Con otto sedute e otto scelte ciascuna i casi sono milioni, ma il taglio sui costi parziali
     * ne scarta quasi tutti. Il tetto c'è per la settimana patologica - venti sedute scritte a mano -
     * dove una risposta buona fra un attimo vale più di quella perfetta fra un minuto.
     */
    static final int MOST_NODES = 2_000_000;

    /**
     * Quante ricerche intere girano insieme, in tutto il processo (14/11).
     *
     * <p>Misurato con {@code TheWeekSearchTakesItsTurnTest}: una settimana patologica (venti sedute scritte a mano, giorni
     * tolti) arriva al tetto dei nodi in circa mezzo secondo di CPU, e una richiesta di «Ripianifica la settimana» ne fa
     * fino a tre ({@code WeekRearrangementService.arrange}). Con i thread virtuali nessuno le contava: dieci anteprime
     * insieme erano quindici secondi di CPU su due. Una settimana vera ne costa dieci o venti millisecondi, e una alla
     * volta non si nota.
     */
    static final int SEARCHES_AT_ONCE = 1;

    /**
     * Quanto aspetta una ricerca il suo turno, in millisecondi: due ricerche patologiche davanti. Oltre, non si rifiuta
     * niente (la chat, il mattino e l'anteprima non hanno una frase per «occupato», e la settimana serve lo stesso): la
     * ricerca si fa corta, {@link #SHORT_NODES} nodi, e dà la migliore che trova in quei pochi.
     */
    static final int SEARCH_WAIT_MS = 1_000;

    /**
     * I nodi di una ricerca che non ha avuto il turno: 60 ms di CPU sulla settimana patologica, contro 500-630 della ricerca
     * intera ({@code TheWeekSearchTakesItsTurnTest}). La prima settimana completa che la ricerca incontra è quella con
     * ogni seduta il più vicino possibile a dov'era ({@code optionsFor}), quindi una la trova nei primi nodi; se in
     * ventimila non ne trova nessuna, risponde come al tetto intero, con una settimana che non torna ({@code found} falso).
     */
    static final int SHORT_NODES = 20_000;

    /** Equo: chi aspetta da più tempo passa prima. */
    private static final java.util.concurrent.Semaphore SEARCHING =
            new java.util.concurrent.Semaphore(SEARCHES_AT_ONCE, true);

    /** Le ricerche fatte corte perché il turno non è arrivato: la traccia di un tetto che ha detto no. */
    private static final java.util.concurrent.atomic.AtomicLong SHORTENED = new java.util.concurrent.atomic.AtomicLong();

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(WeekRearranger.class);

    // ---------- i costi, uno per regola ----------

    /** Spostare una seduta: poco, perché è il gesto che si sta chiedendo. */
    static final double MOVE = 1.0;
    /** Un po' di più per ogni giorno di distanza: a parità, la seduta resta vicino a dov'era. */
    static final double MOVE_PER_DAY = 0.1;
    /** Mandare le ripetute alla settimana dopo, al posto di un lento: meglio che perderle. */
    static final double CARRY = 5.0;
    /** Due sedute nello stesso giorno, quando è permesso: si può, ma meglio di no. */
    static final double DOUBLE_DAY = 0.5;
    /** Corsa e palestra nello stesso giorno quando l'atleta non l'ha detto: sconsigliato. */
    static final double RUN_AND_GYM_SOFT = 2.0;
    /** Due corse o due palestre nello stesso giorno: una delle due non serve a niente. */
    static final double SAME_DISCIPLINE_TWICE = 6.0;
    /**
     * Palestra il giorno prima di ripetute o lungo: le gambe arrivano stanche alla seduta che conta.
     * Solo quando la scheda carica le gambe, o non si sa ({@link Session#tiresTheLegs}). E dal 31/10 il busto pesante il
     * giorno prima del nuoto duro ({@link Session#tiresTheUpper}): stesso costo, perché è la stessa regola su un altro
     * distretto (SessionLoads).
     */
    static final double GYM_BEFORE_HARD = 2.0;
    /** Un giorno che l'atleta salta spesso: ci si può mettere qualcosa, ma rischia di saltare. */
    static final double OFTEN_SKIPPED_DAY = 2.0;
    /**
     * Due giorni duri di fila, o due sedute dure nello stesso giorno.
     *
     * <p>Più di qualunque combinazione di spostamenti, meno che perdere le ripetute: tra un lungo il
     * giorno dopo le ripetute e nessuna ripetuta, un allenatore sceglie il primo e lo dice.
     */
    static final double HARD_BACK_TO_BACK = 20.0;
    /**
     * Due corse in due giorni consecutivi, quando il registro dell'atleta dice che dopo gli fa male
     * qualcosa ({@code TrainingAfterEffects}, abitudine {@code after.run.consecutive.sore.*}).
     *
     * <p>Un costo e non un divieto, e piu' basso di {@link #HARD_BACK_TO_BACK}: se la settimana non
     * ha altra forma si fa, e il coach lo dice; ma fra due disposizioni che costano uguale per il
     * resto vince quella che tiene le corse separate. E' il modo in cui «tenerne conto quando agisce»
     * (Luca, 03/10) vale anche per l'azione che il modello non vede: la settimana la ricompone Java.
     */
    static final double RUN_BACK_TO_BACK_WHEN_IT_HURTS = 8.0;
    /**
     * Due attività uguali in due giorni di fila, quando nessuno le ha spostate: il piano le aveva scritte così (30/10, Luca:
     * «Mai mettere due attività consecutive se non lo specifico io», e poi «Regole anche sul piano»). Quelle che sposta il
     * riorganizzatore non ci arrivano mai ({@link Search#sameTwoDaysRunning}); queste si separano dove c'è un giorno libero.
     * Solo per chi l'ha scelto in «Organizza» ({@link Habits#alikeApart}): Davide, 30/10, «se utente non ha selezionato di non
     * mettere due attività consecutive una settimana può reggerne 7».
     *
     * <p>Un costo e non un divieto, e sotto la metà di far saltare un lento ({@link Weight#dropCost}, 3): una seduta in mezzo a
     * tre giorni di fila fa due coppie, e saltarla non deve convenire (la prima prova, a 2,5, faceva saltare la corsa di
     * giovedì fra quella di mercoledì e quella di venerdì). Spostare costa meno fino a quattro giorni di distanza, e vince; ma
     * dove ogni altro giorno è preso - cinque corse in sette giorni - due restano vicine, e nessuna seduta salta per questo.
     * Le camminate non contano (saltarne una costa meno di questo), né la gara: la sua vigilia e il giorno dopo hanno regole
     * loro, per tutti ({@link Search#onTheEve}, {@link Search#afterARace}).
     */
    static final double SAME_TWO_DAYS_RUNNING = 1.45;

    /**
     * Una seduta che carica una zona che l'atleta ha detto stanca (M3, 01/11; DA-FARE §49): i DOMS del check-up valgono il
     * giorno in cui li ha detti e tutto il giorno dopo, salvo un check-up nuovo che dica altro (Davide: «testa stanca per tutto
     * il giorno dopo salvo diverse comunicazioni da utente o da check-up»). Fino al 01/11 contavano solo per oggi, nel
     * controllo del mattino, e «Riorganizza» o gli orari mettevano il giorno dopo una corsa sulle gambe di oggi.
     *
     * <p>Più di uno spostamento di qualche giorno, e sotto il far saltare un lento ({@link Weight#dropCost}, 3): la seduta va
     * in un altro giorno se c'è, e resta, con il controllo del mattino che la alleggerisce, se non c'è.
     */
    static final double TIRED_ZONE = 2.5;

    /**
     * Una seduta spostata il giorno dopo una seduta pesante già fatta della stessa disciplina, in una settimana di una
     * disciplina sola (02/11, Luca: «In caso di piani di allenamento di una sola disciplina è consentito mettere stessa
     * disciplina più giorni consecutivi ma possibilmente non dopo attività pesanti»): un costo, come la zona stanca - va
     * altrove se c'è posto. Con più discipline non ci va affatto ({@link Search#afterADoneOne}).
     */
    static final double AFTER_HARD_DONE = 2.5;

    /**
     * Quando delle sedute saltano in una settimana di più discipline, le discipline perdono la stessa parte (02/11). Luca, con
     * «Riorganizza» che teneva le tre corse e faceva saltare due palestre su tre: «Non è equilibrato [...] Un piano di
     * allenamento multidisciplinare che prevede sia corsa che palestra, entrambe devono avere lo stesso peso come importanza».
     * Ogni seduta che salta in una disciplina (corsa, palestra, o lo stesso sport; camminate e gare no) costa in più questo
     * per la parte della disciplina già saltata prima di lei: la prima niente, la seconda di tre palestre 12 × 1/3 = 4, la
     * terza 8. Così la seconda palestra costa più del lento al suo posto, e saltare una seduta in più non conviene mai (la
     * prima stesura misurava la differenza fra le parti, e far saltare anche l'altra la azzerava). Le sedute chiave - lungo e
     * ripetute ({@link Weight#HARD}, 40) - restano più care: l'equilibrio si fa fra le altre. Con una disciplina sola, niente.
     */
    static final double DISCIPLINE_BALANCE = 12.0;

    /** La sgambata della vigilia di una gara: al più questi minuti, al passo della seduta, dove la sua durata si sa (02/11). */
    static final int EVE_SHAKEOUT_MINUTES = 20;

    /**
     * La sgambata di una disciplina: al più {@code mostKm} (anche senza la durata), mai sotto {@code leastKm}, a
     * {@code decimals} cifre dopo la virgola - il nuoto a un decimo, il resto a chilometri interi.
     */
    record Shakeout(BigDecimal mostKm, BigDecimal leastKm, int decimals) {
    }

    /**
     * Le discipline facili che la vigilia di una loro gara diventano una sgambata (02/11; Luca: «Sgambata vale anche per altre
     * discipline»), con i loro tetti. Proposti da Claude, da far rivedere a Davide (DA-FARE §49).
     */
    static final Map<SportType, Shakeout> EVE_SHAKEOUT = Map.of(
            SportType.RUNNING, new Shakeout(BigDecimal.valueOf(4), BigDecimal.valueOf(2), 0),
            SportType.TRAIL, new Shakeout(BigDecimal.valueOf(4), BigDecimal.valueOf(2), 0),
            SportType.CYCLING, new Shakeout(BigDecimal.valueOf(10), BigDecimal.valueOf(5), 0),
            SportType.SWIMMING, new Shakeout(BigDecimal.ONE, new BigDecimal("0.5"), 1));

    /** Gli sport che caricano il busto anche senza una scheda: il nuoto e le gare a stazioni. */
    private static final Set<SportType> UPPER_SPORTS = EnumSet.of(SportType.SWIMMING, SportType.HYROX, SportType.OCR,
            SportType.CROSSFIT);

    /** Gli sport che pesano sulle gambe sempre, per il giorno dopo una gara (Davide, 30/10). La palestra dipende dalla scheda. */
    private static final Set<SportType> LEGS_SPORTS = EnumSet.of(SportType.RUNNING, SportType.TRAIL, SportType.CYCLING,
            SportType.SWIMMING, SportType.HYROX, SportType.OCR, SportType.CROSSFIT);

    private WeekRearranger() {
    }

    // ---------- che seduta è ----------

    /** Quanto pesa una seduta: decide cosa si protegge, cosa si accorcia, cosa salta per primo. */
    public enum Weight {
        /** La gara: non si sposta mai. */
        RACE,
        /** Ripetute, lungo, corsa compromessa: si spostano, non saltano, non stanno vicine. */
        HARD,
        /** Palestra e circuiti. */
        STRENGTH,
        /** Il lento: si sposta, si accorcia, e salta prima della palestra. */
        EASY,
        /** Camminata e simili: la prima cosa che salta. */
        LIGHT;

        /** Quanto costa farla saltare. */
        double dropCost() {
            return switch (this) {
                case RACE -> Double.POSITIVE_INFINITY;
                case HARD -> 40.0;
                case STRENGTH -> 4.0;
                case EASY -> 3.0;
                case LIGHT -> 0.8;
            };
        }
    }

    /**
     * Che seduta è, quando non l'ha scritto il generatore del programma.
     *
     * <p>Le sedute scritte a mano e quelle nate prima di V106 hanno la disciplina e una nota, e il
     * tipo si ricava da lì: le ripetute scritte nella nota ({@link PlannedSessionView#intervalKmIn},
     * la stessa lettura della tessera), il lungo come la corsa decisamente più lunga della settimana,
     * il resto è un lento. Una regola sola, qui, e non una UPDATE nella migrazione: le righe scritte
     * a mano domani hanno bisogno della stessa.
     *
     * @param longestOtherRunKm la corsa più lunga fra le altre della settimana, o null se non ce ne sono
     */
    public static SessionKind kindOf(SessionKind stored, SportType sport, String note,
            BigDecimal km, BigDecimal longestOtherRunKm) {
        if (stored != null) {
            return stored;
        }
        if (sport == null) {
            return null;
        }
        return switch (sport) {
            case STRENGTH -> SessionKind.STRENGTH;
            // Hyrox, OCR e CrossFit (03/10) pesano come un METCON: lavoro a stazioni, gambe comprese. Proposta
            // approvata da Luca il 03/10.
            case TRAINING, HYROX, OCR, CROSSFIT -> SessionKind.METCON;
            case RUNNING -> {
                if (PlannedSessionView.intervalKmIn(note) != null) {
                    yield SessionKind.QUALITY;
                }
                boolean clearlyLongest = km != null && km.compareTo(BigDecimal.valueOf(12)) >= 0
                        && (longestOtherRunKm == null || km.compareTo(
                                longestOtherRunKm.multiply(new BigDecimal("1.3"))) >= 0);
                yield clearlyLongest ? SessionKind.LONG_RUN : SessionKind.EASY_RUN;
            }
            default -> null;
        };
    }

    /** Il peso di una seduta dal suo tipo, o dalla disciplina quando il tipo non c'è. */
    public static Weight weightOf(SessionKind kind, SportType sport) {
        if (kind != null) {
            return switch (kind) {
                case RACE -> Weight.RACE;
                case QUALITY, LONG_RUN, COMPROMISED -> Weight.HARD;
                case STRENGTH, METCON -> Weight.STRENGTH;
                case EASY_RUN -> Weight.EASY;
                case REST -> Weight.LIGHT;
            };
        }
        if (sport == null) {
            return Weight.LIGHT;
        }
        return switch (sport) {
            case STRENGTH, TRAINING, HYROX, OCR, CROSSFIT -> Weight.STRENGTH;
            case RUNNING, TRAIL, CYCLING, SWIMMING -> Weight.EASY;
            default -> Weight.LIGHT;
        };
    }

    // ---------- cosa entra ----------

    /**
     * Una seduta della settimana.
     *
     * @param kind      già risolto con {@link #kindOf}
     * @param open      ancora da fare; una seduta fatta resta dov'è e conta per i giorni vicini
     * @param heavyLegs per la palestra con una scheda: se carica le gambe ({@link HeavyLegs}); null
     *                  quando non si sa, e allora costa come se le caricasse
     */
    public record Session(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km,
            boolean open, Boolean heavyLegs, Integer minutes, Boolean heavyUpper) {

        /** Senza sapere del busto (prima del 31/10): una palestra di cui non si sa costa anche prima del nuoto duro. */
        public Session(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km,
                boolean open, Boolean heavyLegs, Integer minutes) {
            this(id, sport, kind, day, km, open, heavyLegs, minutes, null);
        }

        /** Senza sapere niente delle gambe: una corsa, o una palestra di cui non si sa. */
        public Session(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km,
                boolean open) {
            this(id, sport, kind, day, km, open, null, null, null);
        }

        /** Senza sapere quanto dura: non ha un giorno troppo corto (29/10, i minuti dei sette giorni). */
        public Session(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km,
                boolean open, Boolean heavyLegs) {
            this(id, sport, kind, day, km, open, heavyLegs, null, null);
        }

        /**
         * Se stanca le gambe per il giorno dopo.
         *
         * <p><i>«La palestra il giorno prima delle ripetute va bene purché sia una scheda che non
         * prevede gambe pesanti»</i>: una scheda letta e senza gambe pesanti non costa niente il
         * giorno prima; una che le ha, o di cui non si sa, sì.
         */
        boolean tiresTheLegs() {
            return isGym() && !Boolean.FALSE.equals(heavyLegs);
        }

        /**
         * Se stanca il busto per il giorno dopo (31/10): spalle e dorsali, che il nuoto duro vuole freschi. Come le gambe, una
         * scheda letta che non passa la soglia non costa niente; una che la passa, o di cui non si sa, sì.
         */
        boolean tiresTheUpper() {
            return isGym() && !Boolean.FALSE.equals(heavyUpper);
        }

        /**
         * Se pesa sulle gambe di chi ha appena fatto una gara (30/10). Davide: «corsa, trail running, bicicletta, nuoto e
         * palestra (se presenti esercizi di gambe nella scheda) pesano sulle gambe», e poi «Hyrox, OCR, CrossFit pesano sulle
         * gambe». La palestra come per il giorno prima delle ripetute: una scheda letta senza gambe pesanti no, una che le ha o
         * di cui non si sa sì; Hyrox, OCR e CrossFit sempre, anche con una scheda senza gambe pesanti (le stazioni corrono).
         */
        boolean loadsTheLegs() {
            return LEGS_SPORTS.contains(sport) || tiresTheLegs();
        }

        /** Se carica il busto (M3): il nuoto e le gare a stazioni sempre, la palestra se la scheda lo carica o non si sa. */
        boolean loadsTheUpper() {
            return UPPER_SPORTS.contains(sport) || tiresTheUpper();
        }

        /** Se carica quel distretto: le gambe o il busto. Il core lo caricano tutte un po', e non decide un giorno. */
        boolean loads(SessionLoads.Region region) {
            return switch (region) {
                case LOWER -> loadsTheLegs();
                case UPPER -> loadsTheUpper();
                case CORE -> false;
            };
        }

        Weight weight() {
            return weightOf(kind, sport);
        }

        boolean isRun() {
            return sport != null && sport.isRun();
        }

        boolean isGym() {
            return weight() == Weight.STRENGTH;
        }

        boolean isHard() {
            return weight() == Weight.HARD || weight() == Weight.RACE;
        }
    }

    /**
     * Come l'atleta organizza la settimana.
     *
     * @param runAndGymApart     corsa e palestra mai nello stesso giorno: detto, o imparato dallo storico
     * @param preferApart        non detto e non imparato: stesso giorno sconsigliato, non vietato
     * @param never              i giorni in cui non si allena mai
     * @param oftenSkipped       i giorni che salta spesso (vedi {@code WeekHabits})
     * @param runsNotBackToBack  il registro dice che dopo due corse di fila gli fa male qualcosa: le
     *                           corse in giorni consecutivi costano ({@link #RUN_BACK_TO_BACK_WHEN_IT_HURTS})
     * @param alikeApart         l'atleta ha scelto «mai due attività uguali di fila» in «Organizza» (30/10): il
     *                           riorganizzatore non ne mette, e separa quelle del piano dove può ({@link #SAME_TWO_DAYS_RUNNING}).
     *                           Senza la scelta si possono, fino a sette corse in sette giorni (Davide)
     */
    public record Habits(boolean runAndGymApart, boolean preferApart, Set<DayOfWeek> never,
            Set<DayOfWeek> oftenSkipped, boolean runsNotBackToBack, boolean alikeApart) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Habits {
            never = never == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(never));
            oftenSkipped = oftenSkipped == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(oftenSkipped));
        }

        /** Senza la scelta sulle attività uguali di fila: si possono. */
        public Habits(boolean runAndGymApart, boolean preferApart, Set<DayOfWeek> never,
                Set<DayOfWeek> oftenSkipped, boolean runsNotBackToBack) {
            this(runAndGymApart, preferApart, never, oftenSkipped, runsNotBackToBack, false);
        }

        /** Le abitudini di prima del 03/10, senza quelle imparate dai dati. */
        public Habits(boolean runAndGymApart, boolean preferApart, Set<DayOfWeek> never,
                Set<DayOfWeek> oftenSkipped) {
            this(runAndGymApart, preferApart, never, oftenSkipped, false);
        }

        /** Le stesse, con la scelta sulle attività uguali di fila. */
        public Habits alikeApart(boolean apart) {
            return new Habits(runAndGymApart, preferApart, never, oftenSkipped, runsNotBackToBack, apart);
        }

        public static Habits none() {
            return new Habits(false, true, EnumSet.noneOf(DayOfWeek.class),
                    EnumSet.noneOf(DayOfWeek.class));
        }
    }

    /**
     * Cosa è successo, detto dall'atleta e tradotto dal coach.
     *
     * @param firstDay    il primo giorno che si può cambiare: oggi, o il lunedì quando si riorganizza
     *                    la settimana dopo (dal 04/10). Le sedute prima restano ferme, e il giorno
     *                    prima conta come vicino
     * @param lastDay     la domenica della settimana che si riorganizza
     * @param unavailable i giorni in cui non può («oggi non riesco»)
     * @param pins        le sedute che ha chiesto di mettere in un giorno preciso, ognuna con il suo giorno (dal 30/10 più
     *                    d'una: «Ripianifica deve spostare anche più sedute alla volta»)
     * @param minutes     i minuti che un giorno ha per allenarsi, detti a parole in una richiesta (fino al 13/11 anche dalle
     *                    ore degli orari): una seduta più lunga non ci va, e quella che c'è già se ne va - tranne un lento, una
     *                    bici o un nuoto, che restano brevi, e la palestra, che resta (dal 13/11, {@link Search#keepsItsDay}).
     *                    Un giorno che non c'è non ha limiti
     * @param races       le gare segnate, ognuna con il suo sport (null quando non si sa: vale la corsa), dalla domenica
     *                    prima al lunedì dopo (30/10). Nessuna seduta ci arriva da un altro giorno, nemmeno quella chiesta in un giorno: la
     *                    gara è una data segnata e non una seduta, e senza questo la palestra di sabato finiva sulla domenica
     *                    della 10k (Luca: «Domenica ho una gara fissata non deve propormi di spostare altri allenamenti in
     *                    quel giorno»). Una seduta che sta già lì non è spostata da qui. E la gara conta per i giorni vicini
     *                    come una seduta dura del suo sport ({@link Search#sameTwoDaysRunning}), e ha una vigilia e un giorno
     *                    dopo con regole loro ({@link Search#onTheEve}, {@link Search#afterARace})
     * @param tests       le date «Test» segnate, ognuna con il suo sport (null quando non si sa), nel giorno in cui la richiesta
     *                    le lascia o le porta (05/11, Luca: «non esiste che nel calendario lui mi metta allo stesso giorno un
     *                    allenamento e un test. Il test vale come allenamento»): in quel giorno resta solo la seduta del test
     *                    ({@link Search#arrivesOn}), e per i vicini il test è un giorno duro, come una gara
     * @param off         i giorni in cui l'atleta non vuole una disciplina, con le discipline (08/11, Luca: «Domenica niente
     *                    palestra»): nessuna seduta di quello sport ci arriva, e quella che c'è se ne va
     *                    ({@link Search#arrivesOn})
     * @param easy        i giorni leggeri (29/11): nessuna seduta che stanca ci arriva (ripetute, lungo, palestra, circuiti), e
     *                    quella che c'è se ne va
     */
    public record Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, Map<UUID, LocalDate> pins,
            Map<LocalDate, Integer> minutes, Map<LocalDate, SportType> races,
            Map<LocalDate, Set<SessionLoads.Region>> tired, boolean doubles, Set<UUID> done,
            Map<LocalDate, SportType> tests, Map<LocalDate, Set<SportType>> off, Set<LocalDate> easy) {

        public Ask {
            easy = easy == null ? Set.of() : Set.copyOf(easy);
            off = off == null ? Map.of() : Map.copyOf(off);
            tests = java.util.Collections.unmodifiableMap(new java.util.HashMap<>(tests == null ? Map.of() : tests));
            done = done == null ? Set.of() : Set.copyOf(done);
            pins = pins == null ? Map.of() : Map.copyOf(pins);
            minutes = java.util.Collections.unmodifiableMap(new java.util.HashMap<>(minutes == null ? Map.of() : minutes));
            races = java.util.Collections.unmodifiableMap(new java.util.HashMap<>(races == null ? Map.of() : races));
            tired = tired == null ? Map.of() : Map.copyOf(tired);
            unavailable = unavailable == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(unavailable));
        }

        /** Senza giorni leggeri: com'era fino al 29/11. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, Map<UUID, LocalDate> pins,
                Map<LocalDate, Integer> minutes, Map<LocalDate, SportType> races,
                Map<LocalDate, Set<SessionLoads.Region>> tired, boolean doubles, Set<UUID> done,
                Map<LocalDate, SportType> tests, Map<LocalDate, Set<SportType>> off) {
            this(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, done, tests, off, Set.of());
        }

        /**
         * La stessa richiesta, con i giorni leggeri ({@link #easy}, 29/11): nessuna seduta dura ci arriva, e quella che c'è se
         * ne va - «domani dono il sangue», «domani devo essere fresco».
         */
        public Ask withEasy(Set<LocalDate> days) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, done, tests, off, days);
        }

        /**
         * Se quel giorno è leggero e la seduta lo stanca: ripetute, lungo, palestra, circuiti. Un lento o una camminata ci stanno;
         * la gara non si sposta mai.
         */
        boolean keepsHardOff(LocalDate day, Session session) {
            return easy.contains(day) && tires(session);
        }

        /** Se una seduta non sta in un giorno leggero ({@link #keepsHardOff}). */
        static boolean tires(Session session) {
            return session.weight() == Weight.HARD || session.weight() == Weight.STRENGTH;
        }

        /** Senza giorni senza una disciplina: com'era fino al 08/11. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, Map<UUID, LocalDate> pins,
                Map<LocalDate, Integer> minutes, Map<LocalDate, SportType> races,
                Map<LocalDate, Set<SessionLoads.Region>> tired, boolean doubles, Set<UUID> done,
                Map<LocalDate, SportType> tests) {
            this(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, done, tests, Map.of());
        }

        /** La stessa richiesta, con i giorni in cui l'atleta non vuole una disciplina ({@link #off}). */
        public Ask withOff(Map<LocalDate, Set<SportType>> days) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, done, tests, days, easy);
        }

        /** Se in quel giorno l'atleta non vuole quella disciplina. */
        boolean keepsOff(LocalDate day, SportType sport) {
            return sport != null && off.getOrDefault(day, Set.of()).contains(sport);
        }

        /** Senza zone stanche: com'era fino al 01/11. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, Map<UUID, LocalDate> pins,
                Map<LocalDate, Integer> minutes, Map<LocalDate, SportType> races) {
            this(firstDay, lastDay, unavailable, pins, minutes, races, Map.of(), false, Set.of(), Map.of());
        }

        /**
         * La stessa richiesta, con i distretti stanchi giorno per giorno (M3): una seduta che li carica in quel giorno costa
         * {@link #TIRED_ZONE}.
         */
        public Ask withTired(Map<LocalDate, Set<SessionLoads.Region>> days) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, days, doubles, done, tests, off, easy);
        }

        /**
         * La stessa richiesta, con il permesso di mettere due sedute nello stesso giorno (02/11). Senza, il riorganizzatore non
         * ne affianca mai due: ne sacrifica una. Luca, con «Riorganizza» che metteva corsa e palestra insieme venerdì e domenica:
         * «non va bene mettere due sedute assieme nello stesso giorno, doveva sacrificarne una»; il permesso lo dà l'atleta,
         * alla domanda dell'anteprima.
         */
        public Ask withDoubles(boolean allowed) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, tired, allowed, done, tests, off, easy);
        }

        /**
         * La stessa richiesta, con le sedute già fatte (02/11): il giorno dopo una di loro il riorganizzatore non mette la stessa
         * disciplina ({@link Search#afterADoneOne}).
         */
        public Ask withDone(Set<UUID> ids) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, ids, tests, off, easy);
        }

        /** La stessa richiesta, con le date «Test» della settimana e il loro sport ({@link #tests}). */
        public Ask withTests(Map<LocalDate, SportType> days) {
            return new Ask(firstDay, lastDay, unavailable, pins, minutes, races, tired, doubles, done, days, off, easy);
        }

        /**
         * Se una seduta può stare in un giorno di test: solo se è la seduta del test, cioè del suo sport (o il test non ha uno
         * sport), e già lì o chiesta lì - la seduta che va con il test spostato. Fuori da un giorno di test, sempre.
         */
        boolean fitsTheTest(Session session, LocalDate day) {
            if (!tests.containsKey(day)) {
                return true;
            }
            SportType sport = tests.get(day);
            return (sport == null || sport == session.sport())
                    && (day.equals(session.day()) || day.equals(pins.get(session.id())));
        }

        /** Le gare senza il loro sport: valgono come gare di corsa. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, Map<UUID, LocalDate> pins,
                Map<LocalDate, Integer> minutes, Set<LocalDate> races) {
            this(firstDay, lastDay, unavailable, pins, minutes, withoutSport(races));
        }

        private static Map<LocalDate, SportType> withoutSport(Set<LocalDate> races) {
            Map<LocalDate, SportType> days = new java.util.HashMap<>();
            if (races != null) {
                races.forEach(day -> days.put(day, null));
            }
            return days;
        }

        /** Una seduta sola in un giorno, come la chiede il coach in chat. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay,
                Map<LocalDate, Integer> minutes, Map<LocalDate, SportType> races) {
            this(firstDay, lastDay, unavailable, pinned == null || pinnedDay == null ? Map.of() : Map.of(pinned, pinnedDay),
                    minutes, races);
        }

        /** Una seduta sola, con le gare senza il loro sport. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay,
                Map<LocalDate, Integer> minutes, Set<LocalDate> races) {
            this(firstDay, lastDay, unavailable, pinned, pinnedDay, minutes, withoutSport(races));
        }

        /** Senza le gare. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay,
                Map<LocalDate, Integer> minutes) {
            this(firstDay, lastDay, unavailable, pinned, pinnedDay, minutes, Map.of());
        }

        /** Senza i minuti dei giorni: nessun limite di tempo. */
        public Ask(LocalDate firstDay, LocalDate lastDay, Set<LocalDate> unavailable, UUID pinned, LocalDate pinnedDay) {
            this(firstDay, lastDay, unavailable, pinned, pinnedDay, Map.of());
        }
    }

    // ---------- cosa esce ----------

    public enum Op {
        /** Un altro giorno della stessa settimana. */
        MOVE,
        /**
         * Più corta: un lento finito il giorno prima di ripetute o lungo, la sgambata della vigilia, o una seduta facile nel
         * tempo che il suo giorno ha (13/11).
         */
        SHORTEN,
        /** Salta, e si può rimettere. */
        DROP,
        /** Alla settimana dopo, al posto di un lento che salta. */
        CARRY
    }

    /**
     * Un cambiamento.
     *
     * @param to il giorno nuovo, per MOVE e CARRY
     * @param km i chilometri nuovi, per SHORTEN
     */
    public record Change(Op op, Session session, LocalDate to, BigDecimal km) {
    }

    /** Una regola che la settimana migliore trovata non riesce comunque a rispettare. */
    public enum Compromise {
        HARD_BACK_TO_BACK,
        RUN_AND_GYM_SAME_DAY,
        SAME_DISCIPLINE_TWICE;

        /** La frase che lo dice, la stessa in chat e nell'anteprima (M5, 01/11): una chiave sola, scritta qui. */
        public String messageKey() {
            return "chat.action.summary.rearrangeCompromise." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * Cosa cambiare, e cosa resta storto anche così.
     *
     * @param found false quando nessuna disposizione rispetta le regole che non si violano - per
     *     esempio la seduta chiesta in un giorno dove c'è già la palestra, per chi le tiene separate.
     *     Si dice, invece di proporre una settimana che l'atleta ha già detto di non volere.
     * @param eveShakeouts le sedute facili accorciate a sgambata perché sono la vigilia di una gara (02/11): l'anteprima dice
     *     perché, e quei km non si riprendono sugli altri lenti della settimana della gara
     */
    public record Plan(List<Change> changes, Set<Compromise> compromises, boolean found, Set<UUID> eveShakeouts) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Plan {
            changes = changes == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(changes));
            compromises = compromises == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(compromises));
            eveShakeouts = eveShakeouts == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(eveShakeouts));
        }

        /** Senza sgambate della vigilia. */
        public Plan(List<Change> changes, Set<Compromise> compromises, boolean found) {
            this(changes, compromises, found, Set.of());
        }

        public boolean changesNothing() {
            return changes.isEmpty();
        }
    }

    // ---------- uno spostamento a mano (M2, 01/11) ----------

    /** Una regola che uno spostamento fatto a mano rompe: si dice, e la seduta resta dove l'atleta l'ha messa. */
    public enum Broken {
        /** Nel giorno di una gara segnata. */
        RACE_DAY,
        /** Nel giorno di un test di un'altra disciplina (05/11): il test vale come la seduta del giorno. */
        TEST_DAY,
        /** Il giorno prima di una gara dello stesso sport. */
        RACE_EVE,
        /** Il giorno dopo una gara, e pesa sulle gambe o è dello stesso sport. */
        AFTER_RACE,
        /** Dura, accanto a un'altra seduta dura o a una gara. */
        HARD_BACK_TO_BACK,
        /** Accanto a una seduta della stessa disciplina, per chi ha scelto «mai» in «Organizza». */
        SAME_TWO_DAYS_RUNNING,
        /** Su un distretto che il check-up dice stanco quel giorno (M3). */
        TIRED_ZONE,
        /** Corsa e palestra nello stesso giorno, per chi in «Organizza» le ha scelte separate (M4, 02/11). */
        RUN_AND_GYM_SAME_DAY
    }

    /**
     * Le regole che una seduta messa a mano in un giorno rompe (M2, 01/11; DA-FARE §49: «"Sposta a" e il trascinamento
     * mettono la palestra sulla gara o due corse di fila senza una parola»). Le stesse del riorganizzatore, guardate su un
     * giorno solo: l'atleta ha deciso, quindi non si sposta niente, si dice soltanto. Le gare stanno in {@link Ask#races}, i
     * distretti stanchi in {@link Ask#tired}; {@code others} sono le sedute da fare e fatte dei giorni intorno.
     */
    public static Set<Broken> breaks(Session moved, LocalDate day, List<Session> others, Habits habits, Ask ask) {
        Set<Broken> broken = EnumSet.noneOf(Broken.class);
        Session there = new Session(moved.id(), moved.sport(), moved.kind(), day, moved.km(), moved.open(),
                moved.heavyLegs(), moved.minutes(), moved.heavyUpper());
        java.util.function.Function<LocalDate, Session> race = on -> ask.races().containsKey(on)
                ? new Session(new UUID(0L, on.toEpochDay()), ask.races().get(on) == null ? SportType.RUNNING
                        : ask.races().get(on), SessionKind.RACE, on, null, false)
                : null;
        if (race.apply(day) != null) {
            broken.add(Broken.RACE_DAY);
        }
        if (ask.tests().containsKey(day) && ask.tests().get(day) != null && ask.tests().get(day) != moved.sport()) {
            broken.add(Broken.TEST_DAY);
        }
        Session eve = race.apply(day.plusDays(1));
        if (eve != null && Search.sameDiscipline(eve, there)) {
            broken.add(Broken.RACE_EVE);
        }
        Session after = race.apply(day.minusDays(1));
        if (after != null && (Search.sameDiscipline(after, there) || there.loadsTheLegs())) {
            broken.add(Broken.AFTER_RACE);
        }
        List<Session> near = others.stream()
                .filter(other -> !other.id().equals(moved.id()))
                .filter(other -> other.day().equals(day.minusDays(1)) || other.day().equals(day.plusDays(1)))
                .toList();
        if (there.isHard() && (near.stream().anyMatch(Session::isHard)
                || race.apply(day.minusDays(1)) != null || race.apply(day.plusDays(1)) != null
                || ask.tests().containsKey(day.minusDays(1)) || ask.tests().containsKey(day.plusDays(1)))) {
            broken.add(Broken.HARD_BACK_TO_BACK);
        }
        if (habits.alikeApart() && there.weight() != Weight.LIGHT && near.stream()
                .anyMatch(other -> other.weight() != Weight.LIGHT && Search.sameDiscipline(other, there))) {
            broken.add(Broken.SAME_TWO_DAYS_RUNNING);
        }
        if (ask.tired().getOrDefault(day, Set.of()).stream().anyMatch(there::loads)) {
            broken.add(Broken.TIRED_ZONE);
        }
        // La stessa regola che il riorganizzatore tiene spostando (habits.runAndGymApart), qui solo detta (M4, 02/11).
        if (habits.runAndGymApart() && others.stream()
                .filter(other -> !other.id().equals(moved.id()) && other.day().equals(day))
                .anyMatch(other -> (other.isRun() && there.isGym()) || (other.isGym() && there.isRun()))) {
            broken.add(Broken.RUN_AND_GYM_SAME_DAY);
        }
        return broken;
    }

    // ---------- la ricerca ----------

    /**
     * La settimana che costa meno.
     *
     * <p>Una ricerca intera alla volta in tutto il processo ({@link #SEARCHES_AT_ONCE}): chi non ha il turno entro
     * {@link #SEARCH_WAIT_MS} cerca in {@link #SHORT_NODES} nodi invece di {@link #MOST_NODES} (14/11).
     *
     * @param week      le sedute della settimana, fatte e da fare, senza quelle saltate; quelle prima
     *                  di {@link Ask#firstDay} restano ferme
     * @param nextWeek  le sedute aperte della settimana dopo: solo i lenti possono cedere il posto
     */
    public static Plan rearrange(List<Session> week, List<Session> nextWeek, Habits habits, Ask ask) {
        boolean whole = takeTheTurn();
        try {
            return search(week, nextWeek, habits, ask, whole ? MOST_NODES : SHORT_NODES);
        } finally {
            if (whole) {
                SEARCHING.release();
            }
        }
    }

    /** La ricerca vera, con il tetto di nodi che il turno le ha dato. */
    private static Plan search(List<Session> week, List<Session> nextWeek, Habits habits, Ask ask, int budget) {
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate day = ask.firstDay(); !day.isAfter(ask.lastDay()); day = day.plusDays(1)) {
            days.add(day);
        }
        List<Session> movable = week.stream()
                .filter(s -> s.open() && !s.day().isBefore(ask.firstDay()))
                .sorted(Comparator.comparing(Session::weight).thenComparing(Session::day))
                .toList();
        List<Session> fixed = week.stream().filter(s -> !movable.contains(s)).toList();
        List<Session> slots = nextWeek.stream()
                .filter(s -> s.open() && s.weight() == Weight.EASY && s.isRun())
                .sorted(Comparator.comparing(Session::day))
                .toList();

        // La gara come una seduta ferma del suo sport, per i giorni vicini e solo per loro: non è una riga del calendario,
        // quindi non entra nei compromessi, non si accorcia e non si sposta. Lo sport nel modulo di una gara è facoltativo, e
        // una gara senza vale come una di corsa: la gara di Luca del 30/10 era «di corsa» a parole, e il giorno dopo nessuno
        // corre con le gambe rotte.
        List<Session> races = ask.races().entrySet().stream()
                .map(race -> new Session(new UUID(0L, race.getKey().toEpochDay()),
                        race.getValue() == null ? SportType.RUNNING : race.getValue(), SessionKind.RACE, race.getKey(), null,
                        false))
                .toList();
        Search search = new Search(movable, fixed, races, slots, days, habits, ask);
        search.budget = budget;
        search.run(0, 0.0);
        return search.plan();
    }

    /**
     * Il turno per una ricerca intera, aspettato al più {@link #SEARCH_WAIT_MS}. Senza turno la ricerca si fa corta e lo
     * dice nel registro, senza niente dell'atleta: chi gestisce vede che il tetto lavora.
     */
    private static boolean takeTheTurn() {
        boolean taken;
        try {
            taken = SEARCHING.tryAcquire(SEARCH_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            taken = false;
        }
        if (!taken) {
            log.info("Week search shortened to {} nodes: another search held the turn for {} ms ({} so far)",
                    SHORT_NODES, SEARCH_WAIT_MS, SHORTENED.incrementAndGet());
        }
        return taken;
    }

    /** Le ricerche fatte corte finora. Per le prove, che non vedono altrimenti se il turno è arrivato. */
    static long shortenedSearches() {
        return SHORTENED.get();
    }

    /** I turni liberi adesso: un turno mai restituito, da fuori, non si vede finché tutte le ricerche si fanno corte. */
    static int freeTurns() {
        return SEARCHING.availablePermits();
    }

    /** Prende il turno e lo tiene, per le prove; false se non arriva in un secondo. */
    static boolean holdTheTurn() throws InterruptedException {
        return SEARCHING.tryAcquire(1, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** Restituisce il turno preso da {@link #holdTheTurn}. */
    static void giveBackTheTurn() {
        SEARCHING.release();
    }

    /** Una scelta per una seduta: un giorno, il posto di un lento della settimana dopo, o niente. */
    private record Choice(LocalDate day, Session replaces, boolean drop) {

        static Choice on(LocalDate day) {
            return new Choice(day, null, false);
        }

        static Choice carry(Session easy) {
            return new Choice(null, easy, false);
        }

        static Choice dropped() {
            return new Choice(null, null, true);
        }
    }

    private static final class Search {

        private final List<Session> movable;
        private final List<Session> fixed;
        private final List<Session> races;
        private final List<LocalDate> days;
        private final Habits habits;
        private final Ask ask;
        /** Se tutte le sedute della settimana sono di una disciplina sola, camminate e gare escluse (02/11). */
        private final boolean oneDiscipline;
        /** Quante sedute ha ogni disciplina nella settimana, camminate e gare escluse ({@link #DISCIPLINE_BALANCE}). */
        private final Map<String, Integer> inTheWeek = new java.util.HashMap<>();
        private final List<List<Choice>> options = new ArrayList<>();
        private final Choice[] current;
        private Choice[] best;
        private double bestCost = Double.POSITIVE_INFINITY;
        private int nodes;
        /** {@link #MOST_NODES}, o {@link #SHORT_NODES} per una ricerca che non ha avuto il turno. */
        private int budget = MOST_NODES;

        Search(List<Session> movable, List<Session> fixed, List<Session> races, List<Session> slots,
                List<LocalDate> days, Habits habits, Ask ask) {
            this.movable = movable;
            this.fixed = fixed;
            this.races = races;
            this.days = days;
            this.habits = habits;
            this.ask = ask;
            // Una settimana di una disciplina sola (02/11): ogni seduta che non è una camminata è della stessa disciplina.
            List<Session> all = new ArrayList<>(movable);
            all.addAll(fixed);
            List<Session> real = all.stream().filter(s -> s.weight() != Weight.LIGHT && s.weight() != Weight.RACE).toList();
            this.oneDiscipline = real.stream().allMatch(s -> sameDiscipline(s, real.get(0)));
            // Le sedute di ogni disciplina nella settimana, per l'equilibrio di quelle che saltano (DISCIPLINE_BALANCE).
            for (Session session : real) {
                inTheWeek.merge(family(session), 1, Integer::sum);
            }
            this.current = new Choice[movable.size()];
            for (Session session : movable) {
                options.add(optionsFor(session, slots));
            }
        }

        /** Il giorno di prima per primo, poi i più vicini: a parità di costo vince il meno spostato. */
        private List<Choice> optionsFor(Session session, List<Session> slots) {
            List<Choice> choices = new ArrayList<>();
            LocalDate pinnedDay = ask.pins().get(session.id());
            if (pinnedDay != null && arrivesOn(session, pinnedDay)) {
                choices.add(Choice.on(pinnedDay));
                return choices;
            }
            if (session.weight() == Weight.RACE) {
                choices.add(Choice.on(session.day()));
                return choices;
            }
            days.stream()
                    .filter(day -> usable(day) && arrivesOn(session, day) && fits(session, day)
                            && (oneDiscipline || afterADoneOne(session, day) == null))
                    .sorted(Comparator.comparingLong((LocalDate d) ->
                            Math.abs(ChronoUnit.DAYS.between(session.day(), d)))
                            .thenComparing(d -> d))
                    .forEach(d -> choices.add(Choice.on(d)));
            if (session.weight() == Weight.HARD) {
                slots.forEach(easy -> choices.add(Choice.carry(easy)));
            }
            choices.add(Choice.dropped());
            return choices;
        }

        /**
         * La seduta già fatta della stessa disciplina il giorno prima, o null (02/11, Luca: «Se la domenica c'è una disciplina o
         * gara completata non deve rimettere stessa disciplina al lunedì dopo»). Vale per quello che sposta il riorganizzatore:
         * con più discipline non ci va ({@link #optionsFor}), con una sola costa solo dopo una pesante ({@link #AFTER_HARD_DONE}).
         * La gara ha la sua regola ({@link #afterARace}). Le camminate non contano.
         */
        private Session afterADoneOne(Session session, LocalDate day) {
            if (session.weight() == Weight.LIGHT || day.equals(session.day())) {
                return null;
            }
            return fixed.stream().filter(other -> ask.done().contains(other.id()) && other.day().equals(day.minusDays(1))
                    && other.weight() != Weight.LIGHT && sameDiscipline(other, session)).findFirst().orElse(null);
        }

        /**
         * Se la seduta può stare in quel giorno: un giorno di gara solo se c'era già, un giorno di test solo se è la seduta del
         * test ({@link Ask#fitsTheTest}, 05/11), e mai in un giorno in cui l'atleta non vuole il suo sport, nemmeno se c'era
         * già ({@link Ask#off}, 08/11).
         */
        private boolean arrivesOn(Session session, LocalDate day) {
            return (day.equals(session.day()) || !ask.races().containsKey(day)) && ask.fitsTheTest(session, day)
                    && !ask.keepsOff(day, session.sport()) && !ask.keepsHardOff(day, session);
        }

        private boolean usable(LocalDate day) {
            return !ask.unavailable().contains(day) && !habits.never().contains(day.getDayOfWeek());
        }

        /**
         * Se la seduta ci sta nel tempo del giorno (29/10): una seduta da 90 minuti non va su un giorno da 60. Senza la durata
         * della seduta, o senza i minuti del giorno, ci sta. E nel suo giorno ci sta anche più lunga quando sa farsi più corta
         * ({@link #keepsItsDay}, 13/11).
         */
        private boolean fits(Session session, LocalDate day) {
            Integer room = ask.minutes().get(day);
            return session.minutes() == null || room == null || session.minutes() <= room
                    || (day.equals(session.day()) && keepsItsDay(session, room));
        }

        /**
         * Se la seduta resta nel suo giorno anche quando il giorno ha meno minuti di lei (13/11, Luca: <i>«Se ti dice venerdì ho
         * mezz'ora, il coach deve dire: in mezz'ora posso metterti solo una corsa breve, o ti consiglio una scheda breve,
         * oppure: le schede che hai in programma sono più lunghe, fai solo gli esercizi principali»</i>). Un lento, una bici o
         * un nuoto diventano brevi ({@link #shortFor}); la palestra resta com'è, e l'anteprima consiglia gli esercizi
         * principali. Fino ad allora lasciavano il giorno, o saltavano. Il lungo e le ripetute no: vanno dove c'è il tempo, e
         * se non c'è «Il piano non torna» chiede all'atleta, anche di accorciarli (PlanReconciliation).
         */
        private static boolean keepsItsDay(Session session, int room) {
            return session.sport() == SportType.STRENGTH || shortFor(session, room) != null;
        }

        /**
         * I chilometri di una seduta facile che stanno in {@code room} minuti, al suo passo e alle cifre della sua disciplina
         * ({@link #EVE_SHAKEOUT}: la corsa a chilometri interi, il nuoto a un decimo); null quando non si accorcia - non è
         * facile, non ha km o minuti, ci sta già, o non ne resterebbe niente.
         */
        static BigDecimal shortFor(Session session, int room) {
            if (!canShakeOut(session) || session.minutes() == null || session.minutes() <= room || room <= 0
                    || session.km().signum() <= 0) {
                return null;
            }
            BigDecimal km = session.km().multiply(BigDecimal.valueOf(room)).divide(BigDecimal.valueOf(session.minutes()),
                    EVE_SHAKEOUT.get(session.sport()).decimals(), RoundingMode.DOWN);
            return km.signum() > 0 ? km : null;
        }

        void run(int index, double partial) {
            if (partial >= bestCost || ++nodes > budget) {
                return;
            }
            if (index == movable.size()) {
                double total = partial + layoutCost(current) + balanceCost(current);
                if (total < bestCost) {
                    bestCost = total;
                    best = current.clone();
                }
                return;
            }
            Session session = movable.get(index);
            for (Choice choice : options.get(index)) {
                if (!fits(index, choice)) {
                    continue;
                }
                current[index] = choice;
                run(index + 1, partial + choiceCost(session, choice));
                current[index] = null;
            }
        }

        /**
         * Le regole che non si violano mai: quante sedute in un giorno, che ci stiano insieme nei minuti del giorno, un lento
         * ceduto una volta.
         */
        private boolean fits(int index, Choice choice) {
            if (choice.replaces() != null) {
                for (int i = 0; i < index; i++) {
                    if (current[i] != null && choice.replaces().equals(current[i].replaces())) {
                        return false;
                    }
                }
                return true;
            }
            if (choice.drop()) {
                return true;
            }
            List<Session> sameDay = on(choice.day(), index);
            if (sameDay.size() + 1 > MOST_PER_DAY) {
                return false;
            }
            Session session = movable.get(index);
            // Due sedute nello stesso giorno solo con il permesso dell'atleta (Ask#withDoubles, 02/11): una che spostiamo noi
            // non arriva dove ce n'è già una, e nessuna resta dove ne abbiamo portata un'altra. Quelle che il piano aveva già
            // scritto insieme restano, e quelle che chiede l'atleta pure. La ricerca le guarda una alla volta, e la seconda
            // vede la prima: per questo il controllo è in tutte e due le direzioni.
            if (!ask.doubles() && !sameDay.isEmpty() && (placedByUs(session, choice.day())
                    || sameDay.stream().anyMatch(other -> placedByUs(other, choice.day())))) {
                return false;
            }
            // I minuti del giorno valgono per tutte le sue sedute insieme (29/10): un lento da 45 e una palestra da 60 non
            // stanno in un giorno da 90, anche se ognuno da solo ci starebbe. Una seduta di cui non si sa la durata non conta.
            // Una seduta che resta nel suo giorno più corta (keepsItsDay, 13/11) ne prende tutto il tempo, e non di più.
            Integer room = ask.minutes().get(choice.day());
            if (room != null && session.minutes() != null) {
                int used = sameDay.stream().map(Session::minutes).filter(java.util.Objects::nonNull)
                        .mapToInt(Integer::intValue).sum();
                int needs = choice.day().equals(session.day()) && session.minutes() > room && keepsItsDay(session, room)
                        ? room : session.minutes();
                if (used + needs > room) {
                    return false;
                }
            }
            if (habits.runAndGymApart()) {
                for (Session other : sameDay) {
                    if ((other.isRun() && session.isGym()) || (other.isGym() && session.isRun())) {
                        return false;
                    }
                }
            }
            return !afterARace(session, choice.day()) && !onTheEve(session, choice.day())
                    && !(habits.alikeApart() && sameTwoDaysRunning(index, choice.day()));
        }

        /**
         * Una seduta che pesa sulle gambe il giorno dopo una gara, o dello sport della gara, se non l'ha chiesta lì l'atleta
         * (30/10). Luca, con la corsa del lunedì dopo la gara della domenica: «Faccio una gara di corsa, avrò già le gambe
         * rotte»; e Davide, sulla domanda se conti la disciplina o le gambe: corsa, trail, bici, nuoto e la palestra con le
         * gambe ({@link Session#loadsTheLegs}). Vale anche per una seduta che il programma aveva messo lì: aperta, si sposta
         * o salta.
         */
        private boolean afterARace(Session session, LocalDate day) {
            return !isPinned(session, day) && races.stream().anyMatch(race -> race.day().plusDays(1).equals(day)
                    && (sameDiscipline(race, session) || session.loadsTheLegs()));
        }

        /**
         * Una seduta dello sport della gara il giorno prima, se non l'ha chiesta lì l'atleta (30/10). Davide: «Vigilia di gara
         * sempre non consigliare allenamento della stessa disciplina, se è presente consigliare di spostarlo o diminuire
         * intensità o annullarlo». Qui si sposta o salta, anche quella che il programma aveva messo lì; tranne una seduta facile
         * già nel suo giorno, che resta e diventa una sgambata (02/11, {@link #shakeoutsOnTheEve}).
         */
        private boolean onTheEve(Session session, LocalDate day) {
            // Una seduta facile che è già lì resta, e diventa una sgambata (shakeoutsOnTheEve, 02/11): «diminuire intensità».
            // Non ci arriva da un altro giorno: lì il programma non l'aveva messa.
            if (canShakeOut(session) && day.equals(session.day())) {
                return false;
            }
            return isEve(session, day);
        }

        /** Il giorno prima di una gara della stessa disciplina, e non l'ha chiesto l'atleta. */
        private boolean isEve(Session session, LocalDate day) {
            return !isPinned(session, day) && races.stream()
                    .anyMatch(race -> race.day().minusDays(1).equals(day) && sameDiscipline(race, session));
        }

        /** Una seduta facile con i suoi km, di una disciplina che ha una sgambata. */
        private static boolean canShakeOut(Session session) {
            return session.weight() == Weight.EASY && session.km() != null && EVE_SHAKEOUT.containsKey(session.sport());
        }

        /**
         * Due attività uguali in due giorni di fila, quando a metterle lì è stato il riorganizzatore (30/10), per chi ha scelto
         * «mai» ({@link Habits#alikeApart}). Luca: «Mai mettere due attività consecutive se non lo specifico io»; l'anteprima
         * metteva la palestra di giovedì sulla domenica, dietro a quella di sabato. Una seduta che resta nel suo giorno, o che l'atleta ha chiesto in quel giorno,
         * non è messa lì da qui: è la vicina che non può arrivarle accanto. I vicini sono le sedute ferme, le gare, e quelle
         * già messe prima di questa; il giorno prima del primo conta, quello dopo l'ultimo solo per una gara.
         */
        private boolean sameTwoDaysRunning(int index, LocalDate day) {
            Session session = movable.get(index);
            boolean placedHere = placedByUs(session, day);
            for (LocalDate near : List.of(day.minusDays(1), day.plusDays(1))) {
                for (Session other : fixed) {
                    if (placedHere && other.day().equals(near) && sameDiscipline(session, other)) {
                        return true;
                    }
                }
                for (Session race : races) {
                    if (placedHere && race.day().equals(near) && sameDiscipline(session, race)) {
                        return true;
                    }
                }
                for (int i = 0; i < index; i++) {
                    if (current[i] != null && near.equals(current[i].day()) && sameDiscipline(session, movable.get(i))
                            && (placedHere || placedByUs(movable.get(i), near))) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Se la seduta in quel giorno la mette il riorganizzatore: spostata, e non dove l'atleta l'ha chiesta. */
        private boolean placedByUs(Session session, LocalDate day) {
            return !day.equals(session.day()) && !isPinned(session, day);
        }

        private boolean isPinned(Session session, LocalDate day) {
            return day.equals(ask.pins().get(session.id()));
        }

        /** La stessa attività: due corse, due palestre, o lo stesso sport. */
        private static boolean sameDiscipline(Session one, Session other) {
            return (one.isRun() && other.isRun()) || (one.isGym() && other.isGym())
                    || (one.sport() != null && one.sport() == other.sport());
        }

        /** Chi c'è già in quel giorno: le sedute ferme e quelle già messe prima di questa. */
        private List<Session> on(LocalDate day, int upTo) {
            List<Session> there = new ArrayList<>();
            fixed.stream().filter(s -> s.day().equals(day)).forEach(there::add);
            for (int i = 0; i < upTo; i++) {
                if (current[i] != null && day.equals(current[i].day())) {
                    there.add(movable.get(i));
                }
            }
            return there;
        }

        private double choiceCost(Session session, Choice choice) {
            if (choice.drop()) {
                return session.weight().dropCost();
            }
            if (choice.replaces() != null) {
                return CARRY;
            }
            if (choice.day().equals(session.day())) {
                return 0.0;
            }
            double cost = MOVE + MOVE_PER_DAY
                    * Math.abs(ChronoUnit.DAYS.between(session.day(), choice.day()));
            if (habits.oftenSkipped().contains(choice.day().getDayOfWeek())) {
                cost += OFTEN_SKIPPED_DAY;
            }
            Session doneBefore = afterADoneOne(session, choice.day());
            if (oneDiscipline && doneBefore != null && doneBefore.isHard()) {
                cost += AFTER_HARD_DONE;
            }
            return cost;
        }

        /** La disciplina di una seduta per l'equilibrio: la corsa, la palestra, o il suo sport. */
        private static String family(Session session) {
            return session.isRun() ? "run" : session.isGym() ? "gym" : String.valueOf(session.sport());
        }

        /**
         * Quanto costa in più che saltino più sedute della stessa disciplina ({@link #DISCIPLINE_BALANCE}): per una disciplina
         * con {@code n} sedute di cui ne saltano {@code d}, 0 + 1 + ... + (d - 1) volte la sua parte 1/n. Zero in una settimana di
         * una disciplina sola, e sempre in aumento con una seduta saltata in più.
         */
        private double balanceCost(Choice[] chosen) {
            if (inTheWeek.size() < 2) {
                return 0.0;
            }
            Map<String, Integer> dropped = new java.util.HashMap<>();
            for (int i = 0; i < chosen.length; i++) {
                Session session = movable.get(i);
                if (chosen[i] != null && chosen[i].drop() && inTheWeek.containsKey(family(session))) {
                    dropped.merge(family(session), 1, Integer::sum);
                }
            }
            double cost = 0.0;
            for (Map.Entry<String, Integer> family : dropped.entrySet()) {
                int d = family.getValue();
                cost += DISCIPLINE_BALANCE * (d * (d - 1) / 2.0) / inTheWeek.get(family.getKey());
            }
            return cost;
        }

        /** Le regole dello sport, sulla settimana intera: si possono vedere solo a disposizione finita. */
        private double layoutCost(Choice[] chosen) {
            double cost = 0.0;
            LocalDate from = ask.firstDay().minusDays(1);
            for (LocalDate day = from; !day.isAfter(ask.lastDay()); day = day.plusDays(1)) {
                List<Session> today = at(day, chosen);
                cost += dayCost(today, day.isBefore(ask.firstDay()));
                cost += tiredCost(today, day);
                List<Session> next = at(day.plusDays(1), chosen);
                // Una gara è un giorno duro per i suoi vicini (30/10): la domenica prima della settimana compresa.
                // E un test (05/11): vale come una seduta dura, anche senza una seduta del piano accanto.
                boolean hardToday = today.stream().anyMatch(Session::isHard) || raceOn(day) || ask.tests().containsKey(day);
                boolean hardNext = next.stream().anyMatch(Session::isHard) || raceOn(day.plusDays(1))
                        || ask.tests().containsKey(day.plusDays(1));
                if (!day.plusDays(1).isAfter(ask.lastDay())) {
                    if (hardToday && hardNext) {
                        cost += HARD_BACK_TO_BACK;
                    }
                    if (habits.runsNotBackToBack()
                            && today.stream().anyMatch(Session::isRun)
                            && next.stream().anyMatch(Session::isRun)) {
                        cost += RUN_BACK_TO_BACK_WHEN_IT_HURTS;
                    }
                    if (today.stream().anyMatch(Session::tiresTheLegs)
                            && next.stream().anyMatch(s -> s.weight() == Weight.HARD && s.sport() != SportType.SWIMMING)) {
                        cost += GYM_BEFORE_HARD;
                    }
                    if (today.stream().anyMatch(Session::tiresTheUpper)
                            && next.stream().anyMatch(s -> s.weight() == Weight.HARD && s.sport() == SportType.SWIMMING)) {
                        cost += GYM_BEFORE_HARD;
                    }
                    if (habits.alikeApart() && alikeOnBoth(today, day, next)) {
                        cost += SAME_TWO_DAYS_RUNNING;
                    }
                }
            }
            return cost;
        }

        /**
         * Se nei due giorni ci sono due attività uguali che l'atleta non ha chiesto lì ({@link #SAME_TWO_DAYS_RUNNING}). Senza
         * le camminate, che saltano prima di costare tanto.
         */
        private boolean alikeOnBoth(List<Session> today, LocalDate day, List<Session> next) {
            for (Session one : today) {
                for (Session other : next) {
                    if (one.weight() != Weight.LIGHT && other.weight() != Weight.LIGHT && sameDiscipline(one, other)
                            && !isPinned(one, day) && !isPinned(other, day.plusDays(1))) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Le sedute di un giorno che caricano un distretto stanco quel giorno (M3): una volta per seduta. */
        private double tiredCost(List<Session> there, LocalDate day) {
            Set<SessionLoads.Region> tired = ask.tired().getOrDefault(day, Set.of());
            if (tired.isEmpty() || day.isBefore(ask.firstDay())) {
                return 0.0;
            }
            return TIRED_ZONE * there.stream()
                    .filter(session -> session.weight() != Weight.RACE && tired.stream().anyMatch(session::loads))
                    .count();
        }

        /** Quello che costa un giorno da solo. Il giorno prima del primo conta solo come suo vicino. */
        private double dayCost(List<Session> there, boolean yesterday) {
            if (yesterday || there.size() < 2) {
                return 0.0;
            }
            double cost = DOUBLE_DAY * (there.size() - 1);
            long runs = there.stream().filter(Session::isRun).count();
            long gyms = there.stream().filter(Session::isGym).count();
            long hards = there.stream().filter(Session::isHard).count();
            if (runs > 1 || gyms > 1) {
                cost += SAME_DISCIPLINE_TWICE;
            }
            if (runs > 0 && gyms > 0 && habits.preferApart()) {
                cost += RUN_AND_GYM_SOFT;
            }
            if (hards > 1) {
                cost += HARD_BACK_TO_BACK;
            }
            return cost;
        }

        private boolean raceOn(LocalDate day) {
            return ask.races().containsKey(day);
        }

        private List<Session> at(LocalDate day, Choice[] chosen) {
            List<Session> there = new ArrayList<>();
            fixed.stream().filter(s -> s.day().equals(day)).forEach(there::add);
            for (int i = 0; i < chosen.length; i++) {
                if (chosen[i] != null && day.equals(chosen[i].day())) {
                    there.add(movable.get(i));
                }
            }
            return there;
        }

        Plan plan() {
            if (best == null) {
                return new Plan(List.of(), EnumSet.noneOf(Compromise.class), false);
            }
            List<Change> changes = new ArrayList<>();
            for (int i = 0; i < best.length; i++) {
                Session session = movable.get(i);
                Choice choice = best[i];
                if (choice.drop()) {
                    changes.add(new Change(Op.DROP, session, null, null));
                } else if (choice.replaces() != null) {
                    changes.add(new Change(Op.CARRY, session, choice.replaces().day(), null));
                    changes.add(new Change(Op.DROP, choice.replaces(), null, null));
                } else if (!choice.day().equals(session.day())) {
                    changes.add(new Change(Op.MOVE, session, choice.day(), null));
                }
            }
            shortenToTheTime(changes);
            shortenTheEasyRunsBeforeAHardDay(changes);
            Set<UUID> shakeouts = shakeoutsOnTheEve(changes);
            return new Plan(List.copyOf(changes), compromises(), true, Set.copyOf(shakeouts));
        }

        /**
         * La seduta facile della vigilia di una gara della stessa disciplina diventa una sgambata (02/11): corsa, trail, bici
         * e nuoto (Luca: «Sgambata vale anche per altre discipline»). Davide, 30/10: «Vigilia di gara
         * sempre non consigliare allenamento della stessa disciplina, se è presente consigliare di spostarlo o diminuire
         * intensità o annullarlo». Le sedute dure si spostano o saltano ({@link #onTheEve}); una facile che il programma
         * aveva messo lì resta, più corta: al più {@link #EVE_SHAKEOUT_MINUTES} minuti al suo passo dove la durata si sa, e
         * comunque al più il tetto della sua disciplina, mai sotto il suo minimo ({@link #EVE_SHAKEOUT}). I numeri li ha proposti
         * Claude e li rivede Davide (DA-FARE §49). Un accorciamento più forte già deciso resta.
         */
        private Set<UUID> shakeoutsOnTheEve(List<Change> changes) {
            Set<UUID> shakeouts = new java.util.HashSet<>();
            for (int i = 0; i < best.length; i++) {
                Session session = movable.get(i);
                Choice choice = best[i];
                if (choice.drop() || choice.replaces() != null || choice.day() == null || !canShakeOut(session)
                        || !isEve(session, choice.day())) {
                    continue;
                }
                Shakeout limits = EVE_SHAKEOUT.get(session.sport());
                BigDecimal target = limits.mostKm();
                if (session.minutes() != null && session.minutes() > 0) {
                    target = target.min(session.km().multiply(BigDecimal.valueOf(EVE_SHAKEOUT_MINUTES))
                            .divide(BigDecimal.valueOf(session.minutes()), limits.decimals(), RoundingMode.DOWN));
                }
                target = target.max(limits.leastKm());
                BigDecimal already = changes.stream()
                        .filter(c -> c.op() == Op.SHORTEN && c.session().id().equals(session.id()))
                        .map(Change::km).findFirst().orElse(session.km());
                if (target.compareTo(already) >= 0) {
                    continue;
                }
                changes.removeIf(c -> c.op() == Op.SHORTEN && c.session().id().equals(session.id()));
                changes.add(new Change(Op.SHORTEN, session, null, target));
                shakeouts.add(session.id());
            }
            return shakeouts;
        }

        /**
         * Una seduta facile rimasta in un giorno con meno minuti di lei diventa breve: i km che ci stanno ({@link #shortFor}, 13/11).
         * Prima della sgambata della vigilia, che tiene la più corta delle due.
         */
        private void shortenToTheTime(List<Change> changes) {
            for (int i = 0; i < best.length; i++) {
                Session session = movable.get(i);
                Choice choice = best[i];
                Integer room = choice.day() == null ? null : ask.minutes().get(choice.day());
                if (room == null || !choice.day().equals(session.day())) {
                    continue;
                }
                BigDecimal km = shortFor(session, room);
                if (km != null) {
                    changes.add(new Change(Op.SHORTEN, session, null, km));
                }
            }
        }

        /**
         * Un lento spostato al giorno prima di ripetute o lungo si accorcia di un terzo.
         *
         * <p>Solo se è stato spostato: dove l'aveva messo il programma, il programma sapeva cosa
         * faceva. Non sotto i 3 km, e a chilometri interi: «accorciato a 4,67 km» non è un piano.
         */
        private void shortenTheEasyRunsBeforeAHardDay(List<Change> changes) {
            for (int i = 0; i < best.length; i++) {
                Session session = movable.get(i);
                Choice choice = best[i];
                if (choice.day() == null || choice.day().equals(session.day())
                        || session.weight() != Weight.EASY || !session.isRun()
                        || session.km() == null) {
                    continue;
                }
                boolean hardNext = at(choice.day().plusDays(1), best).stream()
                        .anyMatch(s -> s.weight() == Weight.HARD);
                BigDecimal shorter = session.km().multiply(BigDecimal.valueOf(2))
                        .divide(BigDecimal.valueOf(3), 0, RoundingMode.HALF_UP)
                        .max(BigDecimal.valueOf(3));
                if (hardNext && shorter.compareTo(session.km()) < 0) {
                    changes.add(new Change(Op.SHORTEN, session, null, shorter));
                }
            }
        }

        /** Le regole che restano rotte anche nella settimana migliore: si dicono, non si nascondono. */
        private Set<Compromise> compromises() {
            Set<Compromise> broken = EnumSet.noneOf(Compromise.class);
            for (LocalDate day = ask.firstDay(); !day.isAfter(ask.lastDay()); day = day.plusDays(1)) {
                List<Session> there = at(day, best);
                if (there.stream().filter(Session::isHard).count() > 1
                        || (there.stream().anyMatch(Session::isHard)
                                && at(day.minusDays(1), best).stream().anyMatch(Session::isHard))) {
                    broken.add(Compromise.HARD_BACK_TO_BACK);
                }
                if (there.stream().anyMatch(Session::isRun) && there.stream().anyMatch(Session::isGym)) {
                    broken.add(Compromise.RUN_AND_GYM_SAME_DAY);
                }
                if (there.stream().filter(Session::isRun).count() > 1
                        || there.stream().filter(Session::isGym).count() > 1) {
                    broken.add(Compromise.SAME_DISCIPLINE_TWICE);
                }
            }
            return broken;
        }
    }
}
