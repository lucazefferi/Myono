package app.myono.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * A che punto è una proposta di schede, per la barra della schermata d'attesa (05/12, Luca, con un video dell'attesa ferma su
 * «Leggo il tuo profilo»: <i>«Possiamo mettere una barra con percentuale che cresce ma che rispecchi davvero il lavoro
 * dietro?»</i>).
 *
 * <p><b>Cosa è vero e cosa è stimato.</b> I passi sono veri: {@link GymDesigner} dice quando legge il profilo, quando chiede
 * lo scheletro, quando scrive (e quante parti, e quante sono già tornate) e quando controlla. Dentro a un passo il modello
 * non dice a che punto è - la risposta arriva tutta insieme - quindi la barra avanza col tempo trascorso, sulla durata
 * <b>misurata</b> di quel passo nelle proposte di prima ({@link #SECONDS}, una media che si aggiorna a ogni passo finito), e
 * rallenta senza arrivare in fondo al passo finché il passo non finisce davvero. Una parte tornata alza il pavimento della
 * scrittura. La barra non torna mai indietro ({@link #shown}) e non dice 100 prima che la proposta sia arrivata.
 *
 * <p><b>Chi la tiene.</b> {@link GymProposals} ne crea una per lavoro e la mette sul thread del lavoro ({@link #during});
 * {@link GymDesigner} la prende con {@link #current()}. Le altre strade (la chat, i piani) non ne hanno una: ricevono una
 * barra che nessuno legge e che non tocca le medie.
 */
public final class GymProgress {

    /** I passi di una proposta, nell'ordine. The last, since 28/12, only for a plan the coach reads again ({@link PlanReviewer}). */
    public enum Step { PROFILE, PLAN, WRITE, CHECK, REVIEW }

    /**
     * Quanto dura un passo, in secondi: la partenza dai tempi dei log del 05/12 (una scheda in una chiamata, 63 secondi), poi la
     * media delle proposte vere. Sette chiavi fisse (la sesta, dal 12/12, la scrittura di una scheda di corsa; la settima, dal
     * 28/12, il piano riletto): la mappa non cresce.
     */
    static final Map<String, Double> STARTING_SECONDS = Map.of(
            "PROFILE", 1.0, "PLAN", 20.0, "WRITE_ONE", 60.0, "WRITE_PARTS", 35.0, "CHECK", 10.0, "RUN_WRITE", 25.0,
            "REVIEW", 20.0);

    private static final Map<String, Double> SECONDS = new ConcurrentHashMap<>(STARTING_SECONDS);

    /** Quanto conta una proposta nuova nella media: le ultime cinque o sei pesano quasi tutto. */
    static final double WEIGHT_OF_THE_NEW = 0.3;

    /** Dentro a un passo la barra arriva al più al 95% di lui: l'ultimo tratto lo fa solo il passo finito. */
    static final double MOST_WITHIN_A_STEP = 0.95;

    private static final ThreadLocal<GymProgress> CURRENT = new ThreadLocal<>();

    /**
     * Un lucchetto e non {@code synchronized}: le metà dicono {@link #partDone} da thread virtuali, e un monitor blocca il loro
     * portante (TheBudgetLockDoesNotPinTest).
     */
    private final ReentrantLock lock = new ReentrantLock();
    private final LongSupplier nanos;
    private final boolean counts;
    private final boolean run;
    /** Whether the job writes cards, and whether the coach reads the plan after it: the steps the bar counts. */
    private boolean writes = true;
    private boolean reviews;
    private Step step = Step.PROFILE;
    private long stepStarted;
    private boolean planned;
    private boolean inParts;
    private int parts = 1;
    private int partsDone;
    private int shown;
    private boolean finished;
    /** What the designer says it is doing, in order, with when it was said (18/12). */
    private final java.util.List<Said> said = new java.util.ArrayList<>();
    private final java.util.List<Long> saidAt = new java.util.ArrayList<>();

    GymProgress(LongSupplier nanos, boolean counts) {
        this(nanos, counts, false);
    }

    private GymProgress(LongSupplier nanos, boolean counts, boolean run) {
        this.nanos = nanos;
        this.counts = counts;
        this.run = run;
        this.stepStarted = nanos.getAsLong();
    }

    /** La barra di un lavoro di {@link GymProposals}: i suoi tempi entrano nelle medie. */
    public static GymProgress forAJob() {
        return new GymProgress(System::nanoTime, true);
    }

    /**
     * The bar of a run or trail card job ({@link RunProposals}, 12/12): one call, so its writing has an average of its own and
     * does not move the gym's.
     */
    public static GymProgress forARunJob() {
        return new GymProgress(System::nanoTime, true, true);
    }

    /**
     * The bar of a new plan's job ({@link PlanCardDrafts}, 28/12): its gym cards, when it needs some, and the coach reading the
     * whole plan.
     */
    public static GymProgress forAPlan(boolean writesCards, boolean readAfter) {
        return forAPlan(System::nanoTime, writesCards, readAfter);
    }

    static GymProgress forAPlan(LongSupplier nanos, boolean writesCards, boolean readAfter) {
        GymProgress progress = new GymProgress(nanos, true);
        progress.writes = writesCards;
        progress.reviews = readAfter;
        return progress;
    }

    /** La barra del lavoro in corso su questo thread, o una che nessuno legge. */
    public static GymProgress current() {
        GymProgress running = CURRENT.get();
        return running != null ? running : new GymProgress(System::nanoTime, false);
    }

    /** Il lavoro con la sua barra sul thread, e il thread pulito dopo. */
    public static <T> T during(GymProgress progress, Supplier<T> work) {
        CURRENT.set(progress);
        try {
            return work.get();
        } finally {
            CURRENT.remove();
            progress.finish();
        }
    }

    /**
     * Come sarà fatta la proposta: con uno scheletro prima ({@code planned}) e scritta in parti insieme ({@code inParts}).
     * Lo dice {@link GymDesigner} prima di cominciare, perché la barra sappia quanto è lunga la strada.
     */
    public void shape(boolean withASkeleton, boolean writtenInParts) {
        lock.lock();
        try {
            this.planned = withASkeleton;
            this.inParts = writtenInParts;
        } finally {
            lock.unlock();
        }
    }

    /** Comincia lo scheletro. */
    public void planning() {
        lock.lock();
        try {
            moveTo(Step.PLAN);
        } finally {
            lock.unlock();
        }
    }

    /** Comincia la scrittura, in {@code count} parti insieme (1: una chiamata sola). */
    public void writing(int count) {
        lock.lock();
        try {
            if (step == Step.WRITE) {
                // Una scrittura rifatta (le parti non si leggevano, si torna alla chiamata sola): il passo riparte, la barra no.
                stepStarted = nanos.getAsLong();
            } else {
                moveTo(Step.WRITE);
            }
            this.inParts = count > 1;
            this.parts = Math.max(1, count);
            this.partsDone = 0;
        } finally {
            lock.unlock();
        }
    }

    /** Una parte della scrittura è tornata. */
    public void partDone() {
        lock.lock();
        try {
            partsDone = Math.min(parts, partsDone + 1);
        } finally {
            lock.unlock();
        }
    }

    /** How long, at least, each sentence stays on the screen: under it the next waits its turn. */
    static final double SAID_FOR = 2.5;

    /**
     * A sentence of the work really being done (18/12, Luca: «leggo il tuo profilo, verifico i tuoi infortuni, leggo le tue
     * indicazioni [...] l'attesa è motivata»): a message key of {@code plan.wait.say.*} or a step's, and the body areas it names
     * ({@code pain.area.*} suffixes) when it names some. Said by {@link GymDesigner} as it does the thing, never on a timer.
     */
    public record Said(String key, java.util.List<String> areas) {
        /** The list received, copied (DECISIONI 2026-11-13 (17)). */
        public Said {
            areas = areas == null ? java.util.List.of() : java.util.List.copyOf(areas);
        }

        /** The message keys of the areas, for the page that names them in its language. */
        public java.util.List<String> areaKeys() {
            return areas.stream().map(area -> "pain.area." + area).toList();
        }
    }

    /** The designer is doing this now; the bar says it after the sentences before it have had their seconds. */
    public void say(String key, String... areas) {
        lock.lock();
        try {
            said.add(new Said(key, java.util.List.of(areas)));
            saidAt.add(nanos.getAsLong());
        } finally {
            lock.unlock();
        }
    }

    /** Every sentence said so far, in order: for the tests. */
    java.util.List<Said> saidSoFar() {
        lock.lock();
        try {
            return java.util.List.copyOf(said);
        } finally {
            lock.unlock();
        }
    }

    /** The sentence on the screen now: each starts when it was said or when the one before has had its seconds. */
    private Said saidNow(long now) {
        Said current = null;
        long previousStart = Long.MIN_VALUE;
        long least = (long) (SAID_FOR * 1_000_000_000L);
        for (int one = 0; one < said.size(); one++) {
            long start = previousStart == Long.MIN_VALUE ? saidAt.get(one) : Math.max(saidAt.get(one), previousStart + least);
            if (start > now) {
                break;
            }
            current = said.get(one);
            previousStart = start;
        }
        return current;
    }

    /** Cominciano i controlli: le correzioni, gli esercizi chiesti, il controllo del server. */
    public void checking() {
        lock.lock();
        try {
            moveTo(Step.CHECK);
        } finally {
            lock.unlock();
        }
    }

    /** The coach reads the whole plan; the sentence is the step's own. */
    public void reviewing() {
        lock.lock();
        try {
            moveTo(Step.REVIEW);
        } finally {
            lock.unlock();
        }
        say("plan.wait.step.REVIEW");
    }

    private void finish() {
        lock.lock();
        try {
            if (!finished && (step == Step.CHECK || step == Step.REVIEW)) {
                record(keyOf(step), seconds(nanos.getAsLong() - stepStarted));
            }
            finished = true;
        } finally {
            lock.unlock();
        }
    }

    private void moveTo(Step next) {
        long now = nanos.getAsLong();
        if (next.ordinal() > step.ordinal() && writes) {
            record(keyOf(step), seconds(now - stepStarted));
        }
        step = next;
        stepStarted = now;
    }

    private void record(String key, double took) {
        if (!counts || took <= 0) {
            return;
        }
        SECONDS.merge(key, took, (before, now) -> before * (1 - WEIGHT_OF_THE_NEW) + now * WEIGHT_OF_THE_NEW);
    }

    private String keyOf(Step of) {
        if (of == Step.WRITE && run) {
            return "RUN_WRITE";
        }
        return of == Step.WRITE ? (inParts ? "WRITE_PARTS" : "WRITE_ONE") : of.name();
    }

    private static double seconds(long nanos) {
        return nanos / 1_000_000_000.0;
    }

    private static double expected(String key) {
        return SECONDS.getOrDefault(key, STARTING_SECONDS.getOrDefault(key, 10.0));
    }

    /** Quello che la barra mostra adesso: il passo, le parti, la percentuale. */
    public record Shown(Step step, int percent, int partsDone, int parts, Said said) {

        /** La barra all'inizio: niente ancora fatto. */
        public static final Shown START = new Shown(Step.PROFILE, 0, 0, 1);

        /** Without a sentence of the work. */
        public Shown(Step step, int percent, int partsDone, int parts) {
            this(step, percent, partsDone, parts, null);
        }

        /**
         * La classe della larghezza, a passi di 5 come {@code .fill-N} nel foglio (la CSP non lascia uno stile in linea), e mai
         * {@code fill-0}: a zero la barra delle onde è la pista intera, e da lì al primo passo l'onda attraversava tutta la
         * barra tornando indietro. Il primo tratto d'onda dice «è partita».
         */
        public int fill() {
            return Math.max(5, percent / 5 * 5);
        }

        /** Scritta in parti insieme, con almeno una tornata: la riga lo dice («1 di 2 pronte»). */
        public boolean countsParts() {
            return step == Step.WRITE && parts > 1;
        }
    }

    /** Il punto della barra adesso. Mai indietro, e 99 al più finché il lavoro non è finito. */
    public Shown shown() {
        lock.lock();
        try {
            if (finished) {
                shown = 100;
                return new Shown(step, 100, partsDone, parts, saidNow(nanos.getAsLong()));
            }
            double before = 0;
            double total = 0;
            double current = 0;
            for (Step one : Step.values()) {
                if (one == Step.PLAN && !planned || one == Step.REVIEW && !reviews || one != Step.REVIEW && !writes) {
                    continue;
                }
                double length = expected(keyOf(one));
                total += length;
                if (one.ordinal() < step.ordinal()) {
                    before += length;
                } else if (one == step) {
                    current = length;
                }
            }
            double elapsed = seconds(nanos.getAsLong() - stepStarted);
            double within = MOST_WITHIN_A_STEP * (1 - Math.exp(-1.7 * elapsed / Math.max(current, 0.1)));
            if (step == Step.WRITE && parts > 1) {
                within = Math.max(within, MOST_WITHIN_A_STEP * partsDone / parts);
            }
            int percent = (int) Math.floor(100 * (before + current * within) / Math.max(total, 0.1));
            shown = Math.max(shown, Math.min(99, Math.max(0, percent)));
            return new Shown(step, shown, partsDone, parts, saidNow(nanos.getAsLong()));
        } finally {
            lock.unlock();
        }
    }

    /** Per le prove: le medie come alla partenza. */
    static void forgetTheTimings() {
        SECONDS.clear();
        SECONDS.putAll(STARTING_SECONDS);
    }
}
