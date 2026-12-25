package app.myono.service;

import java.time.Duration;
import java.util.List;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.ToLongFunction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.springframework.ai.chat.model.ChatResponse;

import app.myono.model.AiCall;
import app.myono.model.PlanInForce;
import app.myono.model.UsedFeature;
import app.myono.repository.AiCallRepository;
import app.myono.repository.AiCallMoment;
import app.myono.util.IdGenerator;
import app.myono.util.OncePerWindow;
import app.myono.util.RateLimiter;

/**
 * Keeps AI spending predictable (spec §9.9), across every feature that calls the model.
 *
 * <p>The expected cost of this application is a few dollars a month. These limits do not exist for
 * the average case — they exist for the two situations that actually empty a budget: someone
 * abusing a feature, and a bug that loops. Four independent limits, so no single mistake removes
 * them all:
 *
 * <ol>
 *   <li><b>10 calls a minute per athlete</b> — stops a script hammering an endpoint.
 *   <li><b>The plan's interactions a day per athlete</b> (25 for everybody until 22/11, {@link PlanCaps} since) — counted
 *       from {@link AiCallRepository}, so a
 *       restart does not hand anyone a fresh allowance. Since 04/11 a bucket rather than a window
 *       ({@link AllowanceBucket}): three eighths of the number in a row, then one back every day divided by it, so nobody
 *       who runs out in the morning waits for tomorrow; every lane of the athlete the same way. One
 *       interaction is one completion the athlete asked for. Four kinds are not among them, each
 *       with a lane and a ceiling of its own: photographs ({@link #PHOTO_PREFIX}, an upload counts
 *       once and not once per image, because every picture in it travels in the same request),
 *       the advice under the dashboard boxes ({@link #ADVICE_PREFIX}), the reading of what the
 *       athlete wrote for a note ({@link #NOTES_PREFIX}) and the work nobody asked for this minute
 *       - the nightly insight and compaction, the reading of exercise loads
 *       ({@link #SERVICE_PREFIX}). A lane is a prefix ending in a colon, and only a lane has one
 *       ({@link #recordCall}): the athlete's interactions are the rows without.
 *   <li><b>20 concurrent calls across the process</b> — bounds what the provider can bill at any
 *       one instant, and stops a traffic spike turning into a queue of paid requests.
 *   <li><b>A daily cap for the whole platform</b> — the same ledger, counted across every athlete.
 *       This one bounds the deployment rather than the person: the per-athlete cap does nothing
 *       about a hundred accounts, or about a bug that walks a list of athletes calling the model for
 *       each, which is the shape of every nightly job here. It used to say "handled by the caller
 *       reading token totals", and no caller did.
 * </ol>
 *
 * <p><b>E dal 22/11 i tetti del piano</b> (lotto 4 di DA-FARE §97, DECISIONI 2026-11-21 (8)): ogni numero per atleta
 * qui sopra è quello del piano in vigore ({@link PlanCaps}, chiesto ad {@link AthletePlans}), e sopra le corsie c'è il
 * mese del piano ({@link MonthlySpend}): un tetto di spesa in dollari diviso per settimane e per giorni, e per il Gratuito
 * 5 domande e 3 foto a settimana (le foto al mese fino al 24/11), e per il Pro le foto del giorno, che dal 24/11 non sono un
 * secchio. Il fusibile di tutta l'applicazione resta in token (decisione di Luca, 2026-11-22
 * (6)).
 *
 * <p>The chat used to be the only caller, so the daily cap was counted from stored chat messages —
 * which meant a second feature calling the model without writing one, the gym coach's comments
 * (then on each exercise and on the session), spent budget that count never saw. It is now counted from
 * {@link AiCall}, one shared ledger every caller writes to via {@link #recordCall}, so the limit
 * protects the athlete's total spend rather than one feature's.
 *
 * <p>Refusing a request is always preferable to an unbounded bill: the athlete sees a polite
 * message and can try again shortly.
 */
@Service
public class AiBudgetGuard {

    private static final Logger log = LoggerFactory.getLogger(AiBudgetGuard.class);
    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final AiCallRepository calls;
    private final RateLimiter rateLimiter;
    private final IdGenerator ids;
    private final AthleteClock clock;
    /** Il piano in vigore, che decide i tetti e chi non ne ha: una domanda sola, a {@link AthletePlans}. */
    private final AthletePlans plans;
    /** I tetti di ogni piano, dalla configurazione. */
    private final PlanCaps planCaps;
    /** Il mese del piano: la spesa in dollari e i contatori del Gratuito. */
    private final MonthlySpend monthly;
    private final long callsPerMinute;
    private final long platformCallsPerDay;
    private final long platformTokensPerDay;
    private final long noteReadsPerDay;
    private final Semaphore concurrentCalls;

    /**
     * One lock per athlete, so that "count, compare, record" runs as one step for that athlete.
     *
     * <p>Every cap here was check-then-act: a count, a comparison, and an insert, with nothing
     * between them. Twenty concurrent requests all counted 24 of 25 and all recorded. Security
     * audit of September 2026, M-7. The lock is in-process, which matches the deployment this
     * application documents (one instance, OPERAZIONI.md 12); a second instance would need the
     * quota row the audit describes, and that is written in docs/lavoro/DA-FARE.md.
     *
     * <p>A {@link ReentrantLock} and not {@code synchronized} (scan S-054): the application runs on
     * virtual threads, and a virtual thread blocked on database I/O inside a {@code synchronized}
     * block pins its carrier - the carrier cannot run anybody else until the query returns. Under
     * load that is the pool the ledger needs, starved by the ledger's own callers.
     *
     * <p><b>A fixed number of them</b>, and an athlete always lands on the same one. They were a map
     * with one lock per athlete that only grew (scan, giro 3, S-178); and a lock cannot live in a
     * cache that evicts, because evicting one somebody is holding hands the next caller a new one,
     * and two athletes' checks run at once again. Two athletes sharing a stripe only wait for each
     * other for the length of a count and an insert.
     */
    private final ReentrantLock[] athleteLocks = java.util.stream.IntStream.range(0, 256)
            .mapToObj(i -> new ReentrantLock()).toArray(ReentrantLock[]::new);

    private ReentrantLock lockFor(UUID userId) {
        return athleteLocks[Math.floorMod(userId.hashCode(), athleteLocks.length)];
    }

    /**
     * How many of the shared slots unattended batch work may hold at once.
     *
     * <p>Small on purpose. The nightly jobs have nobody waiting on them and run at three in the
     * morning; what matters is that they can never be the reason a person is told the system is
     * busy. Two leaves eighteen of the twenty for interactive traffic even mid-batch.
     */
    private static final int BATCH_SLOTS = 2;
    private final Semaphore batchCalls = new Semaphore(BATCH_SLOTS);

    public AiBudgetGuard(
            AiCallRepository calls,
            RateLimiter rateLimiter,
            IdGenerator ids,
            AthleteClock clock,
            AthletePlans plans,
            PlanCaps planCaps,
            MonthlySpend monthly,
            @Value("${app.ratelimit.ai-per-minute:10}") long callsPerMinute,
            @Value("${app.ai.daily-platform-call-cap:2000}") long platformCallsPerDay,
            @Value("${app.ai.max-concurrent-calls:20}") int maxConcurrentCalls,
            @Value("${app.ai.daily-platform-token-cap:0}") long platformTokensPerDay,
            @Value("${app.ai.daily-note-read-cap:30}") long noteReadsPerDay) {
        this.calls = calls;
        this.rateLimiter = rateLimiter;
        this.ids = ids;
        this.clock = clock;
        this.plans = plans;
        this.planCaps = planCaps;
        this.monthly = monthly;
        this.callsPerMinute = callsPerMinute;
        this.platformCallsPerDay = platformCallsPerDay;
        this.platformTokensPerDay = platformTokensPerDay;
        this.noteReadsPerDay = noteReadsPerDay;
        this.concurrentCalls = new Semaphore(maxConcurrentCalls);
    }

    /**
     * Prefix marking a call that is billed but does not consume the athlete's daily allowance.
     *
     * <p>Only embeddings. One costs about a five-hundredth of a completion and is part of a single
     * interaction rather than an interaction of its own — an athlete asking one question makes one
     * completion and one embedding to recall their notes. Counting the embedding against the cap
     * would halve the questions they can ask in order to control 0.2% of the bill.
     *
     * <p>They are still written to the ledger. "Not capped" is not "not measured": every row of
     * {@code ai_calls} is a billed call, embeddings included, and the day embeddings stop being
     * negligible, the number is already there to count.
     *
     * <p>Uncapped in both directions, which is the part that is easy to get wrong. An embedding is
     * neither counted against the cap nor refused by it: nearly every one happens inside a
     * completion that has already passed the gate, so refusing one would mean paying for that
     * completion and then throwing away the notes it needed — the ledger poorer and the answer
     * worse. The exceptions are a note from a form - a date marked on the calendar or corrected, the
     * reason a session was skipped, the race a plan marks when it is opened - and, since 25/12, a
     * note the athlete corrects ({@link #reserveEditedNote}): neither has a
     * completion above it, and so each has a ceiling of its own where its embedding is asked for:
     * {@link #reserveFormNote}. This paragraph used to say "every embedding hangs off a
     * completion", and then that the exceptions were "bounded where they are written", by the
     * limiter on {@code POST /events} and because "a session is skipped once". The limiter covered
     * one route of three, and a session could be explained again on every request (scan S-097,
     * reopened in round 3).
     */
    public static final String UNCAPPED_PREFIX = "embed:";

    /**
     * The ledger tag of a note written from what the athlete typed in a form: an embedding with
     * a ceiling, {@link #reserveFormNote}. In the embeddings' lane, so neither the twenty-five nor
     * the platform ceiling, which count completions, see it.
     */
    public static final String FORM_NOTE = UNCAPPED_PREFIX + "form";

    /**
     * Notes from a form one athlete may write in a day. An athlete marks a race, corrects it, says
     * why a session was skipped: a handful on a busy day. A script correcting one date in a loop
     * stops here, after thirty rows instead of hundreds of megabytes an hour.
     */
    static final long FORM_NOTES_PER_DAY = 30;

    /**
     * The ledger tag of a note the athlete corrects, by hand or with a yes in chat ({@link #reserveEditedNote}). An
     * embedding like {@link #FORM_NOTE}: until 25/12 it had no lane, and one athlete correcting a note a thousand times
     * used up the platform's calls for everybody.
     */
    public static final String EDITED_NOTE = UNCAPPED_PREFIX + "edit";

    /** Corrections of a note one athlete may make in a day (Luca, 25/12). */
    static final long EDITED_NOTES_PER_DAY = 30;

    /**
     * Prefix marking work the application does on the athlete's behalf, paid for separately.
     *
     * <p>The advice under the dashboard boxes. The athlete did not ask for it — it appears because
     * they finished a run, or because the week turned — and charging it to the twenty-five
     * interactions they use for questions means a day spent before they have typed anything. It
     * gets its own daily ceiling, {@code app.ai.<piano>.daily-box-advice-cap} ({@link PlanCaps}), and everything
     * else still applies: the platform-wide limit, the concurrency slots, and a row in the ledger, so its real
     * cost is as visible as any other.
     *
     * <p>For one athlete this is the only daily limit on the advice: no box has one of its own, but the
     * headline has two writes in the morning before the first workout ({@code DashboardCommentService.writesPerDay},
     * 01/12). The eating card's button left this lane on 01/12: it is the athlete's question
     * ({@code nutrition-asked}), and its six a day ({@link app.myono.model.DashboardBox#maxWritesPerDay}) stay. A box is rewritten
     * when the facts it talks about have moved, and the fingerprint of those facts is what stops a
     * page reload from paying twice. The default of sixteen was sized for a day with a run in the
     * morning and a session in the evening; a ceiling that cut them off mid-day would read as a
     * broken page rather than as a budget.
     */
    public static final String ADVICE_PREFIX = "advice:";

    /**
     * Prefix marking a call that carries a photograph, which has a lane of its own.
     *
     * <p>A photograph and a typed question used to cost the athlete the same one interaction out of
     * twenty-five, and they do not cost the operator anything like the same: the image is folded
     * into the prompt as tokens, so reading one is several times the price of answering a sentence.
     * The twenty-five therefore bounded the number of requests and not the bill — somebody who only
     * sent photographs cost several times somebody who only asked questions, with both of them
     * inside the same limit and neither of them visibly doing anything unusual.
     *
     * <p>Its own ceiling, {@code app.ai.pro.daily-photo-cap} (the Gratuito: {@code app.ai.free.weekly-photo-cap}); since
     * 24/11 not a bucket but a count of the plan's day or week ({@link MonthlySpend}), fifteen a day on Pro. Everything else still applies: the per-minute limiter, because sending a photograph <em>is</em> somebody pressing a
     * button, unlike a page filling five panels; the platform ceiling; and a row in the ledger.
     */
    public static final String PHOTO_PREFIX = "photo:";

    /**
     * La riga di un messaggio dell'atleta in chat ({@code ChatService}), senza corsia: la sola che conta fra le 5 domande a
     * settimana del Gratuito. Luca, 22/11, alla domanda «cosa contiamo come domanda?»: <i>«Solo i messaggi in chat»</i>.
     * Le altre righe senza corsia - un pasto scritto, una nota, una scheda scritta dal coach - restano sotto il tetto in
     * dollari del piano e i loro contatori; un messaggio con una foto è una foto ({@link #PHOTO_PREFIX}{@code chat}).
     */
    public static final String CHAT_FEATURE = "chat";

    /**
     * Prefix marking the reading of what the athlete wrote, for a note to remember.
     *
     * <p>Every chat message long enough to hold a fact is read a second time, by a completion that
     * looks for one ({@code SelfReportNotes}). Counted among the twenty-five it made every message
     * cost two, and the athlete got twelve questions a day instead of the twenty-five the bar
     * promised (scan S-053). It is counted - a completion nobody counted is what the audit of
     * September 2026 found behind the check-up (C-1) - but in a lane of its own, with its own
     * ceiling, {@code app.ai.daily-note-read-cap}, and the platform ceiling on top. At that ceiling
     * the reading is skipped and nothing else: the athlete never waits on it.
     */
    public static final String NOTES_PREFIX = "notes:";

    /**
     * Prefix marking work the application does on its own schedule: the nightly insight, the
     * nightly compaction of the chat, the reading of what an exercise loads.
     *
     * <p>It was counted among the twenty-five, so the athlete lost questions to work they never saw
     * - and with the provider down, every half hour of visits to the home cost one more, because
     * the reading of exercise loads starts again from the pages while a name is unread (scan S-113).
     * A lane of its own, with a small ceiling per athlete ({@link #SERVICE_CALLS_PER_DAY}) and a
     * share of the platform ceiling ({@link #SERVICE_SHARE_PERCENT}): the batch walks every athlete,
     * and on the rolling twenty-four hours it used to be able to spend the whole platform ceiling
     * by itself, from about five hundred athletes up (scan S-007).
     */
    public static final String SERVICE_PREFIX = "service:";

    /**
     * Service calls one athlete may cost in a day: an insight and a compaction a night, and the
     * reading of a few exercise loads. A loop - a reading that fails and starts again every half
     * hour - stops here.
     */
    static final long SERVICE_CALLS_PER_DAY = 12;

    /**
     * Le chiamate di servizio che l'unione delle note della notte ({@link #NIGHT_SERVICE}) lascia sempre al giorno: la
     * domanda su una nota, i carichi degli esercizi, la chiusura delle 20 con i suoi due tentativi.
     *
     * <p>Il 07/12 e l'08/12 (Luca: <i>«Non ha mandato la notifica delle 20»</i>) il riordino delle note delle 3:40, una
     * chiamata per nota, andava avanti fino al tetto: la finestra si apre alla prima chiamata e dura almeno venti ore, quindi
     * la notte spendeva il giorno dopo, e la chiusura veniva rifiutata ogni cinque minuti fino a mezzanotte. Il riordino è
     * tolto; questo tetto resta per l'unione e la divisione delle note che il riassunto della chat scrive di notte, perché
     * nessun lavoro della notte possa più arrivare al giorno dopo.
     */
    static final long SERVICE_KEPT_FOR_THE_DAY = 6;

    /**
     * Il lavoro di servizio della notte che si ferma prima del tetto: l'unione e la divisione delle note, una chiamata per nota,
     * e dal 15/12 la riscrittura al tu delle note già scritte ({@code NotesSpeakToYou}), che non ha fretta.
     * Il riassunto della chat no: è una chiamata a notte, e fermato prima del tetto lo perderebbe, una notte dopo l'altra, chi
     * di giorno ne usa sei (revisione dell'08/12).
     */
    static final java.util.Set<String> NIGHT_SERVICE = java.util.Set.of("note-merge", "note-split", "notes-to-you");

    /**
     * La parte che l'app può spendere da sola, in percento della parte di un giorno della settimana (27/11; del giorno dal
     * 01/12): i commenti della Home, i messaggi della giornata in chat e la domanda su una nota ({@link #isUnprompted}). Il
     * registro della settimana fino al 27/11: i commenti erano metà della spesa dell'AI, 0,77 $ su 1,50 $, e con quelli dei
     * messaggi della giornata il lavoro che l'atleta non chiede passava il 60%. Una settimana normale sta intorno al 18%; il
     * tetto ferma il caso anomalo, e oltre i riquadri hanno il testo di Java (come il Gratuito) e le domande restano
     * intatte. <b>Si conta ogni giorno da capo</b>: il massimo di oggi è questa percentuale di quota / L, sulla sola spesa
     * automatica di oggi, e niente passa al giorno dopo ({@link MonthlySpend#unpromptedDayMax}). Fino al 01/12 era della
     * settimana con un giorno di vantaggio, e finita la settimana i commenti restavano fermi per giorni (Luca: <i>«i limiti
     * devono essere giornalieri non settimanali, non possiamo lasciare utente senza per giorni»</i>).
     */
    public static final int UNPROMPTED_SHARE_PERCENT = 25;

    /**
     * I messaggi della giornata in chat scritti dal modello ({@code DayBookends}): dal 01/12 la chiusura sola
     * ({@code service:day-close}); fino ad allora anche l'apertura, la risposta al check-up e il sonno.
     */
    static final String DAY_MESSAGE_PREFIX = SERVICE_PREFIX + "day-";

    /** La domanda del coach su una nota da ricontrollare ({@code NoteFollowUp}). */
    static final String NOTE_FOLLOW_UP = SERVICE_PREFIX + "note-follow-up";

    /**
     * Un commento che l'atleta ha chiesto (01/12, Luca: <i>«il costo va conteggiato nella spesa giornaliera dell'utente»</i>):
     * il bottone dell'ultimo allenamento, e il consiglio in testa riscritto dopo un turno di chat che ha cambiato i fatti.
     * Nella corsia dei commenti, con i suoi tetti, ma non nella parte automatica. Il bottone del cibo è una riga senza corsia,
     * {@code nutrition-asked}, come una domanda (Davide, 01/12).
     */
    public static final String ASKED_ADVICE_PREFIX = ADVICE_PREFIX + "asked-";

    /**
     * Se una riga è lavoro che l'app fa da sola e che l'atleta legge (27/11): la corsia dei commenti ({@code advice:}: i
     * riquadri della Home, l'efficacia di un allenamento, il perché del controllo del mattino) tranne quelli che l'atleta ha
     * chiesto ({@link #ASKED_ADVICE_PREFIX}, dal 01/12: il bottone dell'ultimo allenamento, il consiglio dopo la chat), un
     * messaggio della giornata, la domanda su una nota. Non il bottone del cibo, una riga senza corsia ({@code nutrition-asked}).
     * Non il resto della corsia del
     * servizio (il riassunto della chat, la lettura degli esercizi, le note unite o divise, i nomi degli sport, i tempi
     * degli infortuni): costa pochi centesimi al mese, e
     * senza le zone degli esercizi o le note in ordine si fermerebbero il dolore e la settimana. La query della pagina
     * «Utenti» ({@code AdminUsersRepository.spendFrom}) scrive gli stessi tre modelli come testo
     * ({@code TheUnpromptedShareIsOneRuleTest}).
     */
    static boolean isUnprompted(String feature) {
        return feature != null && ((feature.startsWith(ADVICE_PREFIX) && !feature.startsWith(ASKED_ADVICE_PREFIX))
                || feature.startsWith(DAY_MESSAGE_PREFIX) || feature.equals(NOTE_FOLLOW_UP));
    }

    /**
     * Se quello che l'app fa da sola è fermo adesso per questo atleta (27/11): la parte automatica di oggi o la spesa del
     * piano. Per chi deve decidere se preparare un messaggio del modello (la buonanotte, {@code DayBookends.close}) senza
     * prenotare una chiamata.
     */
    public boolean unpromptedStopped(UUID userId) {
        return allowance(userId).adviceLimit() != null;
    }

    /**
     * The most of the platform ceiling the service lane may take, in percent. The rest is for the
     * people who are awake: whatever the night has done, they find at least seventy of every
     * hundred calls the deployment allows.
     */
    static final long SERVICE_SHARE_PERCENT = 30;

    /**
     * Prefix marking the second check of an answer ({@link SecondCheck}, §13.10, 25/09).
     *
     * <p>Like an embedding, it is part of an answer that has already passed the gate, not an
     * interaction of its own: counted among the twenty-five it would halve them, and counted in the
     * platform's call ceiling it would halve that too - a thousand answers a day would become five
     * hundred, for a call a tenth the size of the answer. So neither counts it, and nothing refuses
     * it: refusing the check means withholding an answer that was already paid for. Its tokens are in
     * the ledger like every other row, and the platform's token ceiling sees them, which is where
     * its real cost shows.
     */
    public static final String CHECK_PREFIX = "check:";

    /**
     * La riga di una foto che il modello non ha letto (24/11, DA-FARE §107 punto 5): Luca, 23/11, sul tester che aveva finito
     * le foto con letture fallite - <i>«Le foto non lette non devono contare come conteggio»</i>. Nasce {@link #PHOTO_PREFIX},
     * e quando la superficie sa che non ha letto niente la sposta qui ({@link #photoUnread}): non conta più fra le foto del
     * giorno o della settimana, e i suoi token restano dove sono, nella spesa in dollari del piano, nel tetto in token
     * dell'atleta e in quello della piattaforma. Si smette di contarla come foto, non come costo.
     */
    public static final String UNREAD_PREFIX = "unread:";

    /**
     * La corsia delle foto non ha un secchio (dal 24/11, DA-FARE §107 punto 6): le foto le conta il mese del piano, al giorno o
     * alla settimana ({@link MonthlySpend}), e si usano anche tutte di fila.
     */
    private static final ToLongFunction<PlanCaps.Caps> NOT_A_BUCKET = caps -> 0;

    /** Every lane, each a prefix ending in a colon; a feature with a colon names one of these. */
    private static final java.util.List<String> LANES = java.util.List.of(UNCAPPED_PREFIX,
            ADVICE_PREFIX, PHOTO_PREFIX, UNREAD_PREFIX, NOTES_PREFIX, SERVICE_PREFIX, CHECK_PREFIX);

    // I TOKEN PRENOTATI PRIMA DELLA CHIAMATA (14/11). I token veri si scrivono a chiamata finita (recordSpend), e fino ad
    // allora la riga del registro non pesava niente: otto chiamate dello stesso atleta in volo (SLOTS_PER_ATHLETE) e venti
    // in tutta l'applicazione passavano tutte su un tetto che insieme sfondavano, e una chiamata fallita non costava un
    // token. Ora una riga senza token vale la stima della sua corsia ({@link #estimateOf}): il tetto dell'atleta e quello
    // della piattaforma la vedono appena la riga c'è, e recordSpend la sostituisce con i numeri veri. La stima vale finché
    // la chiamata può essere in volo (IN_FLIGHT); dopo, una riga senza token è una chiamata fallita e non pesa. Tenerla per
    // tutto il giorno, come nella prima versione, sbagliava di molto dalla parte del conto: un'ora di fornitore giù o di
    // credito finito lasciava le stime di ogni tentativo (i lavori di notte, cinque commenti a ogni visita alla Home) e
    // spegneva il coach a tutti per un giorno (revisione del lotto B). Una lettura scaduta il fornitore può averla fatta
    // pagare: dopo IN_FLIGHT non pesa, come prima del 14/11 non pesava nessuna riga senza token.
    // Ogni stima è il tetto più alto della corsia, più lo spazio del ragionamento (ModelParameters.REASONING_ROOM, 8.000:
    // a medium dal 16/10 ogni chiamata da almeno 400 token ragiona) più un'entrata tipica. Una stima più alta del vero
    // ferma prima chi ha tante chiamate in volo; una più bassa lascia sforare di meno di prima, mai di più. Vale per i tetti in
    // token; nei dollari un commento della home in volo pesa dal 28/11 quello che costa di solito (ADVICE_ESTIMATE_OUTPUT),
    // non il suo tetto: cinque commenti in volo possono passare il 25% o la parte del giorno di un paio di centesimi, il
    // prezzo scelto per non fermare la Home prima del dovuto (DECISIONI 2026-11-28 (6)).

    // UN TURNO DELLA CHAT È FINO A SETTE CHIAMATE (revisione del 22/11). La riga della chat è una per turno, e un turno con
    // gli strumenti fa fino a TOOL_TURN_COMPLETIONS completamenti, ognuno con tutto il contesto: la stima di una chiamata
    // sola lasciava passare cinque domande insieme di un Gratuito all'ultimo giorno della settimana, che insieme
    // spendevano fino a sette volte la loro stima, e la riga restava «in volo» per cinque minuti quando un turno può
    // durarne quattordici. Ora la riga di una corsia con gli strumenti pesa il turno intero (toolTurn), e IN_FLIGHT copre un
    // turno intero alla lettura più lunga.

    /**
     * Quanti completamenti fa al più un turno con gli strumenti: {@link BoundedToolRounds#MOST_ROUNDS} giri, quello con la
     * nota che il budget è finito, e la risposta (o il fermo) dopo la nota.
     */
    static final int TOOL_TURN_COMPLETIONS = BoundedToolRounds.MOST_ROUNDS + 2;

    /**
     * Per quanto una riga senza token può essere una chiamata in volo: un turno intero della chat, ogni completamento alla
     * lettura più lunga del client del modello ({@code AiConfig.REASONING_READ_TIMEOUT}, 120 secondi; un'attesa scaduta
     * non si ritenta), più un minuto per il collegamento e i ritentativi di un 5xx: quindici minuti. Fino al 22/11 erano
     * cinque, cioè poco più di due completamenti. Dopo, è una chiamata fallita.
     */
    static final java.time.Duration IN_FLIGHT = app.myono.config.AiConfig.REASONING_READ_TIMEOUT
            .multipliedBy(TOOL_TURN_COMPLETIONS).plusMinutes(1);

    /** Una domanda: 4.200 della scheda scritta dal coach (la più lunga), 8.000 di ragionamento, ~12.800 di entrata. */
    static final long QUESTION_ESTIMATE = 25_000;

    /** Una foto: 6.000 della scheda alimentare, 8.000 di ragionamento, ~26.000 di entrata con le immagini. */
    static final long PHOTO_ESTIMATE = 40_000;

    /** Un commento della home: 1.500, 8.000 di ragionamento, ~5.500 di entrata. */
    static final long ADVICE_ESTIMATE = 15_000;

    /**
     * Quanto pesa in dollari un commento della home ancora in volo (28/11, l'analisi di Davide: «5 riquadri chiesti insieme
     * prenotano 75.000 token d'uscita», e il 25% della parte automatica scattava prima del dovuto). I 15.000 token di
     * {@link #ADVICE_ESTIMATE} sono il tetto di quello che un commento può pagare, e al prezzo dell'uscita erano 0,75
     * centesimi; un commento vero ne paga circa 4.500 in uscita (il Carico ~350 scritti e ~3.700 di ragionamento, le query del
     * 27/11) e 5.500 in entrata: 0,28 centesimi. La prenotazione resta, perché protegge da un picco, e pesa quello che un
     * commento costa davvero. Le altre corsie restano alla stima intera. Vale per tutta la corsia {@code advice:}: i riquadri
     * della home, il bottone del cibo, il giudizio della seduta e il controllo del mattino.
     */
    static final long ADVICE_ESTIMATE_OUTPUT = 4_500;

    /** L'entrata di un commento della home in volo, al prezzo dell'entrata ({@link #ADVICE_ESTIMATE_OUTPUT}). */
    static final long ADVICE_ESTIMATE_INPUT = 5_500;

    /** Una lettura per le note: i 700 di default, 8.000 di ragionamento, ~3.300 di entrata. */
    static final long NOTES_ESTIMATE = 12_000;

    /** Un lavoro dell'applicazione: 3.000 della lettura degli esercizi, 8.000 di ragionamento, ~9.000 di entrata. */
    static final long SERVICE_ESTIMATE = 20_000;

    /** Un secondo controllo: 32 token di verdetto, nessun ragionamento (sotto i 400), ~3.000 di entrata. */
    static final long CHECK_ESTIMATE = 3_000;

    /** Una riscrittura ({@link SafeRewrite}): 3.000 come la chat, 8.000 di ragionamento, ~4.000 di entrata. */
    static final long REWRITE_ESTIMATE = 15_000;

    /**
     * Quanto vale una riga del registro che non ha ancora i suoi token: la stima della sua corsia, e per una corsia con gli
     * strumenti quella del turno intero ({@link #toolTurn}). Zero per un embedding, che non scrive mai i suoi token (costa
     * circa un cinquecentesimo di una domanda, e il registro ne tiene la riga, non il prezzo): contato a una stima,
     * peserebbe sul tetto più di quanto pesa sul conto.
     */
    static long estimateOf(String feature) {
        long one = oneCallEstimateOf(feature);
        return toolTurn(feature) ? one * TOOL_TURN_COMPLETIONS : one;
    }

    /**
     * Se la riga è un turno della chat, che chiama gli strumenti: un messaggio, con o senza foto. Le altre superfici
     * chiamano il client senza strumenti ({@code CoachClient.withoutTools}), un completamento per riga.
     */
    static boolean toolTurn(String feature) {
        return CHAT_FEATURE.equals(feature) || (PHOTO_PREFIX + CHAT_FEATURE).equals(feature)
                || (UNREAD_PREFIX + CHAT_FEATURE).equals(feature);
    }

    /** La stima di un completamento solo della corsia. */
    private static long oneCallEstimateOf(String feature) {
        if (feature == null || feature.startsWith(UNCAPPED_PREFIX)) {
            return 0;
        }
        if (feature.startsWith(CHECK_PREFIX)) {
            return feature.endsWith(" rewrite") ? REWRITE_ESTIMATE : CHECK_ESTIMATE;
        }
        if (feature.startsWith(PHOTO_PREFIX) || feature.startsWith(UNREAD_PREFIX)) {
            return PHOTO_ESTIMATE;
        }
        if (feature.startsWith(ADVICE_PREFIX)) {
            return ADVICE_ESTIMATE;
        }
        if (feature.startsWith(NOTES_PREFIX)) {
            return NOTES_ESTIMATE;
        }
        if (feature.startsWith(SERVICE_PREFIX)) {
            return SERVICE_ESTIMATE;
        }
        return QUESTION_ESTIMATE;
    }

    /**
     * Quante volte un token preso dalla cache pesa meno di uno pieno, nei tetti in token (27/11): un decimo, come costa sul
     * modello della chat (gpt-6-luna, 0,01 contro 0,10 dollari al milione in {@code AiSpendMeter}). Il tetto giornaliero
     * resta (Luca: «il tetto giornaliero deve rimanere»); conta il consumo vero. Fino ad allora ogni token in cache pesava
     * come uno pieno, e quattro domande in chat con gli strumenti - in gran parte il contesto riletto dalla cache - vuotavano
     * il secchio del Pro con pochi centesimi spesi (Ivan, tester, 4 centesimi di euro in un giorno).
     */
    static final long CACHED_WEIGHT = 10;

    /**
     * I token di una riga: quelli veri, con quelli presi dalla cache a un decimo ({@link #CACHED_WEIGHT}), o la stima della
     * sua corsia finché la chiamata non li ha scritti; e la stima sempre per una riga che ha risposto senza dire quanto è
     * costata ({@link #weighsItsEstimate}).
     */
    static long tokensOf(AiCallMoment call) {
        if (call.tokens() != null) {
            long cached = call.cachedTokens() == null ? 0 : Math.max(0, Math.min(call.cachedTokens(), call.tokens()));
            return call.tokens() - cached + (cached + CACHED_WEIGHT - 1) / CACHED_WEIGHT;
        }
        return weighsItsEstimate(call, Instant.now()) ? estimateOf(call.feature()) : 0;
    }

    /**
     * Se una riga senza token pesa la stima della sua corsia: finché la chiamata può essere in volo ({@link #IN_FLIGHT}),
     * e sempre se ha il modello, cioè una risposta che non aveva il blocco {@code usage} (revisione del 22/11). Fino ad
     * allora una risposta così scriveva zero token, e una chiamata pagata pesava niente per sempre; ora lascia i token
     * nulli con il modello ({@link #recordSpend}), e pesa come prenotata. Senza modello e passato il volo è una chiamata
     * fallita, che non pesa. Una sola regola per il secchio, il mese in dollari ({@code MonthlySpend.dollarsOf}) e il fusibile
     * ({@code AiCallRepository.tokensByFeatureSince}).
     */
    static boolean weighsItsEstimate(AiCallMoment call, Instant now) {
        return call.tokens() == null && (call.model() != null || call.at().isAfter(now.minus(IN_FLIGHT)));
    }

    /**
     * Why a request was refused, so the caller can show the right message.
     *
     * <p>Tre motivi del piano dal 22/11 (lotto 4), uno per quando torna, perché la frase deve dire il vero: il secchio di
     * oggi torna in un'ora, il piano domani, con la settimana nuova o con il rinnovo. Ognuno ha la sua frase senza il giorno,
     * la stessa su ogni superficie ({@link #planMessageKey}); dal lotto 5 la chat, la home e le foto spente dicono anche che
     * cosa si è fermato e il giorno in cui torna ({@link Allowance#questionsLimit}, {@link Allowance#photosLimit},
     * {@link Allowance#adviceLimit}, da {@link MonthlySpend.Standing#backOn}).
     */
    public enum Refusal {
        /** Too many calls in the last minute. */
        TOO_FAST(null),
        /** Daily allowance used up. */
        DAILY_CAP_REACHED(null),
        /** The process is already handling as many model calls as it will. */
        SYSTEM_BUSY(null),
        /** La spesa del giorno del piano: torna domani. */
        PLAN_DAY_REACHED("ai.plan.dayReached"),
        /** La spesa della settimana, o le domande della settimana del Gratuito: torna con la settimana dopo. */
        PLAN_WEEK_REACHED("ai.plan.weekReached"),
        /** La spesa del mese: torna con il rinnovo. */
        PLAN_MONTH_REACHED("ai.plan.monthReached"),
        /** Le foto del giorno del Pro, tutte usate (dal 24/11 non un secchio: DA-FARE §107): tornano domani. */
        PHOTOS_DAY_REACHED("ai.plan.photosDayReached"),
        /** Le foto della settimana del Gratuito: tornano con la settimana nuova. */
        PHOTOS_WEEK_REACHED("ai.plan.photosWeekReached");

        private final String planMessageKey;

        Refusal(String planMessageKey) {
            this.planMessageKey = planMessageKey;
        }

        /** La frase di un tetto del piano, la stessa su ogni superficie; null per gli altri motivi. */
        public String planMessageKey() {
            return planMessageKey;
        }

        /** Il motivo di un tetto del piano, da quando torna quello che si è fermato; le foto con la loro frase. */
        static Refusal of(MonthlySpend.Stop stop) {
            if (stop == MonthlySpend.Stop.PHOTOS_DAY_REACHED) {
                return PHOTOS_DAY_REACHED;
            }
            if (stop == MonthlySpend.Stop.PHOTOS_WEEK_REACHED) {
                return PHOTOS_WEEK_REACHED;
            }
            return switch (stop.period()) {
                case DAY -> PLAN_DAY_REACHED;
                case WEEK -> PLAN_WEEK_REACHED;
                case MONTH -> PLAN_MONTH_REACHED;
            };
        }
    }

    /**
     * Checks the per-athlete limits before any work is done.
     *
     * @return the reason to refuse, or null when the request may proceed
     */
    public Refusal checkAllowance(UUID userId) {
        return allowanceFor(userId, null);
    }

    /**
     * {@link #checkAllowance} per un messaggio in chat ({@link #CHAT_FEATURE}): in più le domande della settimana del
     * Gratuito, che contano solo i messaggi in chat (22/11). La chat chiede qui prima di scrivere il messaggio nel filo,
     * così il rifiuto arriva subito e con la sua frase; la prenotazione ({@link #reserve} con {@link #CHAT_FEATURE}) decide.
     */
    public Refusal chatAllowance(UUID userId) {
        return allowanceFor(userId, CHAT_FEATURE);
    }

    private Refusal allowanceFor(UUID userId, String feature) {
        return tooFast(userId) ? Refusal.TOO_FAST : dailyCap(userId, feature);
    }

    /** Spends one of the calls of this minute, and says whether there was none left. */
    private boolean tooFast(UUID userId) {
        if (rateLimiter.tryConsumeFor(userId, "ai-minute", callsPerMinute, Duration.ofMinutes(1))) {
            return false;
        }
        securityLog.info("AI rate limit hit userId={}", userId);
        refused("too_fast");
        return true;
    }

    /**
     * The daily cap alone, without spending a token of the per-minute limit: the athlete's own
     * allowance, then the platform ceiling.
     *
     * <p>Two doors reach it. {@link #checkAllowance} puts the per-minute limit in front, for a
     * request the athlete is making now; {@link #reserve} checks and records in one step, for a
     * caller that makes exactly one model call. The work the application does on its own schedule -
     * the nightly insight, the compaction at 03:30 - does not come here: it has its own lane and
     * ceiling in {@link #reserveService}, so a night of batch work cannot spend the athlete's day.
     *
     * <p>Private, and it stays private: a way to consult the cap without recording the call is the
     * exact hole this class exists to close. There used to be a public
     * {@code dailyAllowance} door onto this method, for the dashboard boxes — they went to
     * {@link #adviceAllowance} instead and nothing ever called it.
     */
    private Refusal dailyCap(UUID userId, String feature) {
        // UN SECCHIO, NON UNA FINESTRA (04/11, Luca: «Applica secchio a tutto»). Fino ad allora un conto dalla prima chiamata
        // a mezzanotte, mai meno di venti ore: chi finiva le domande al mattino aspettava l'indomani. Ora ne tiene al più
        // dieci di fila e una torna ogni cinquantotto minuti (AllowanceBucket), dal registro delle ultime ventiquattro ore -
        // nessun fuso da scegliere, nessuna finestra da aprire, e un riavvio non regala niente.
        return laneThenTokens(userId, PlanCaps.Caps::questionsPerDay, null, "daily_cap", Refusal.DAILY_CAP_REACHED,
                CHAT_FEATURE.equals(feature));
    }

    /**
     * Il percorso di ogni corsia che si prenota: il secchio della corsia (le foto no, dal 24/11: {@link #NOT_A_BUCKET}),
     * poi il mese del piano, poi i token dell'atleta, poi la piattaforma.
     *
     * <p>Il mese del piano (22/11, lotto 4, {@link #planMonth}) sta prima del tetto in token: la spesa in dollari del giorno,
     * della settimana e del mese, e per il Gratuito le domande e le foto della settimana, per il Pro le foto del giorno. Un numero al giorno a
     * zero non chiama il secchio ({@link PlanCaps}): il Gratuito non ha domande né foto al giorno, e un secchio da zero
     * sarebbe un secchio da uno.
     *
     * <p>Un admin «Senza limiti» ({@link PlanInForce#UNLIMITED}) salta il secchio della corsia, e dal 22/11 il mese del
     * piano, e nient'altro (14/11).
     * Fino ad allora sei rami uguali - le domande, i commenti e le foto, e le loro prenotazioni - andavano dritti al tetto della piattaforma, e
     * saltavano con il secchio anche il tetto in token dell'atleta: un account illimitato poteva spendere da solo i dieci
     * milioni del fusibile, e spegnere il coach a tutti per un giorno. Adesso ha il suo tetto in token, più alto
     * ({@link #UNLIMITED_TOKEN_MULTIPLE}), in un ramo solo.
     *
     * @param perDay il numero al giorno della corsia, dai tetti del piano dell'atleta
     * @param prefix la corsia nel registro, o null per le domande (le righe senza corsia)
     */
    private Refusal laneThenTokens(UUID userId, ToLongFunction<PlanCaps.Caps> perDay, String prefix, String reason,
            Refusal full) {
        return laneThenTokens(userId, perDay, prefix, reason, full, false);
    }

    /** @param chatMessage un messaggio in chat: le domande della settimana del Gratuito contano solo lui (22/11) */
    private Refusal laneThenTokens(UUID userId, ToLongFunction<PlanCaps.Caps> perDay, String prefix, String reason,
            Refusal full, boolean chatMessage) {
        return laneThenTokens(userId, perDay, prefix, reason, full, chatMessage, ADVICE_PREFIX.equals(prefix));
    }

    /**
     * @param unprompted se la chiamata è lavoro che l'app fa da sola, e si ferma anche alla sua parte della settimana: ogni
     *                   commento fino al 01/12, da allora non quelli chiesti dall'atleta ({@link #ASKED_ADVICE_PREFIX})
     */
    private Refusal laneThenTokens(UUID userId, ToLongFunction<PlanCaps.Caps> perDay, String prefix, String reason,
            Refusal full, boolean chatMessage, boolean unprompted) {
        AthletePlans.InForce plan = plans.inForce(userId);
        PlanCaps.Caps caps = planCaps.of(plan.plan());
        List<AiCallMoment> moments = momentsOf(userId);
        if (plan.plan() != PlanInForce.UNLIMITED) {
            long daily = perDay.applyAsLong(caps);
            if (daily > 0 && !roomIn(daily, moments, prefix)) {
                if (prefix == null) {
                    securityLog.info("AI question bucket empty userId={}", userId);
                    limitTouched(userId, UsedFeature.Limit.QUESTIONS);
                }
                return laneFull(reason, full);
            }
            Refusal month = planMonth(userId, plan, caps, moments, prefix, chatMessage, unprompted);
            if (month != null) {
                return month;
            }
        }
        Refusal tokens = athleteTokens(userId, caps, moments);
        return tokens != null ? tokens : platformCeiling();
    }

    /**
     * Il mese del piano, per una corsia (22/11, lotto 4): le domande della settimana del Gratuito per i messaggi in chat,
     * le foto del giorno o della settimana per le foto (dal 24/11), e per ogni corsia la spesa del giorno, della settimana e del mese. Un rifiuto passa da
     * {@link #laneFull} con il nome di quello che si è fermato ({@code spend_day_reached}, {@code questions_week_reached}…),
     * e il motivo dice quando torna ({@link Refusal#of}). Nessuna lettura per un piano senza niente da contare nel mese.
     *
     * <p><b>Le domande della settimana sono solo i messaggi in chat</b> (Luca, 22/11: <i>«Solo i messaggi in chat»</i>): un
     * pasto scritto, una nota, una scheda o un piano scritti dal coach sono righe senza corsia anche loro, e prima le 5 della
     * settimana le contavano tutte, così cinque pasti scritti finivano la settimana del coach. Ora le altre funzioni si
     * fermano solo alla spesa in dollari del piano, e ai loro contatori.
     *
     * <p><b>E la parte che l'app spende da sola</b> (27/11, {@link #UNPROMPTED_SHARE_PERCENT}): per un commento della Home,
     * un messaggio della giornata o la domanda su una nota ({@code unprompted}), anche la loro parte del giorno; un rifiuto
     * lì non tocca le domande dell'atleta, che hanno la spesa intera.
     *
     * <p>Ogni rifiuto conta un limite toccato per la pagina «App» ({@link #limitTouched}), con il piano in vigore: le
     * domande della settimana come domande, le foto del giorno o della settimana come foto, la spesa del giorno, della settimana o del mese
     * come spesa.
     *
     * @param prefix      la corsia, o null per le domande
     * @param chatMessage se la domanda è un messaggio in chat ({@link #CHAT_FEATURE})
     */
    private Refusal planMonth(UUID userId, AthletePlans.InForce plan, PlanCaps.Caps caps, List<AiCallMoment> moments,
            String prefix, boolean chatMessage, boolean unprompted) {
        if (!caps.countsTheMonth()) {
            return null;
        }
        MonthlySpend.Standing standing = monthly.standing(userId, plan, caps, moments);
        MonthlySpend.Stop stop = standing.spend();
        if (prefix == null && chatMessage && standing.questions() != null) {
            stop = standing.forQuestions();
        } else if (PHOTO_PREFIX.equals(prefix) && standing.photos() != null) {
            stop = standing.forPhotos();
        } else if (unprompted && standing.unprompted() != null) {
            // La parte che l'app spende da sola (27/11): il commento non si scrive, le domande dell'atleta restano. Con un
            // nome suo nel registro, e senza un limite toccato per la pagina «App»: la spesa dell'atleta non è finita, e
            // contarla come spesa la direbbe finita per chi ha ancora tutte le sue domande.
            if (stop == null) {
                MonthlySpend.Stop share = standing.forUnprompted();
                return laneFull("unprompted_" + share.name().toLowerCase(java.util.Locale.ROOT), Refusal.of(share));
            }
            stop = standing.forUnprompted();
        }
        if (stop == null) {
            return null;
        }
        limitTouched(userId, plan.plan(), switch (stop) {
            case QUESTIONS_WEEK_REACHED -> UsedFeature.Limit.QUESTIONS;
            case PHOTOS_DAY_REACHED, PHOTOS_WEEK_REACHED -> UsedFeature.Limit.PHOTOS;
            case SPEND_DAY_REACHED, SPEND_WEEK_REACHED, SPEND_MONTH_REACHED -> UsedFeature.Limit.SPEND;
        });
        return laneFull(stop.name().toLowerCase(java.util.Locale.ROOT), Refusal.of(stop));
    }

    /**
     * The ceiling for the whole deployment, which every kind of call passes through.
     *
     * <p>The per-athlete cap bounds one person; it does nothing about a hundred people, or about a
     * bug that walks a list of athletes calling the model for each - and the nightly jobs are
     * exactly that shape. This is the number that cannot be exceeded however many accounts exist,
     * and it is the reason the advice allowance is separate from the athlete's rather than
     * unbounded.
     *
     * <p>The athlete sees the same message as their own cap, deliberately. "The platform is out of
     * budget" tells them something they cannot act on and that is nobody's business but the
     * operator's; the experience is identical either way, no AI until it resets. The log line and
     * the metric tag are distinct, so whoever runs this can tell the two apart in the one place
     * where the difference matters.
     *
     * <p>A rolling twenty-four hours, unlike the athlete's day. It protects the operator's bill
     * rather than anybody's expectations, athletes are spread across time zones, and there is no
     * one midnight that is theirs.
     *
     * <p>E lo dice prima di arrivarci (14/11): una riga {@code SECURITY} all'80% e una al 100%, una volta per finestra
     * ({@link #alarm}). Fino ad allora la riga c'era solo al tetto, e una per ogni chiamata rifiutata: centinaia in
     * un'ora, quando il coach era già spento per tutti.
     */
    private Refusal platformCeiling() {
        Instant now = Instant.now();
        Instant since = now.minus(Duration.ofDays(1));
        if (platformCallsPerDay > 0) {
            long platformToday = calls.countCappedAcrossAllUsers(
                    since, UNCAPPED_PREFIX + "%", CHECK_PREFIX + "%");
            alarm("calls", platformToday, platformCallsPerDay, now);
            if (platformToday >= platformCallsPerDay) {
                refused("platform_cap");
                return Refusal.DAILY_CAP_REACHED;
            }
        }
        // Tokens as well as calls, because a call is not a call: a turn with tools is several
        // completions and one ledger row, and a photograph is thousands of tokens in one. The
        // token columns recordSpend fills are what this reads, and a row still without them counts at its lane's
        // estimate (estimateOf, 14/11). Security audit of September 2026, M-8. Zero switches it off.
        if (platformTokensPerDay > 0) {
            long tokensToday = platformTokensSince(since);
            alarm("tokens", tokensToday, platformTokensPerDay, now);
            if (tokensToday >= platformTokensPerDay) {
                refused("platform_token_cap");
                return Refusal.DAILY_CAP_REACHED;
            }
        }
        return null;
    }

    /** La soglia del primo allarme, in percento di un tetto della piattaforma. */
    static final long ALARM_PERCENT = 80;

    /** Gli allarmi già dati in questa finestra: quattro chiavi fisse, una mappa che non cresce. */
    private final OncePerWindow alarms = new OncePerWindow(Duration.ofDays(1));

    /**
     * Una riga {@code SECURITY} quando un tetto della piattaforma passa l'80%, e una quando lo raggiunge: una volta per
     * finestra di ventiquattro ore e per soglia, non una per chiamata. Chi arriva al 100% senza essere passato dall'80% ha
     * la riga del 100% sola, e l'80% si conta come detto. In memoria: un deploy la può far ripetere una volta, un prezzo
     * piccolo rispetto a una tabella per due righe di registro.
     */
    private void alarm(String what, long used, long cap, Instant now) {
        if (used >= cap) {
            alarms.firstSince(what + "-80", now);
            if (alarms.firstSince(what + "-100", now)) {
                securityLog.warn("AI platform {} at the 24h ceiling: {} of {}, the coach is off for everybody",
                        what, used, cap);
            }
        } else if (used * 100 >= cap * ALARM_PERCENT && alarms.firstSince(what + "-80", now)) {
            securityLog.warn("AI platform {} past {}% of the 24h ceiling: {} of {}", what, ALARM_PERCENT, used, cap);
        }
    }

    /**
     * I token di tutti dall'istante: quelli veri di ogni riga, e per una riga che non li ha ancora, e può essere in volo
     * ({@link #IN_FLIGHT}), la stima della sua corsia. Una lettura sola, sommata per funzione nel database: qualche
     * decina di righe, che qui si moltiplicano per la stima.
     */
    private long platformTokensSince(Instant since) {
        long total = 0;
        for (AiCallRepository.FeatureTokens row : calls.tokensByFeatureSince(since, Instant.now().minus(IN_FLIGHT))) {
            total += valueOf(row.getSpent()) + valueOf(row.getUnanswered()) * estimateOf(row.getFeature());
        }
        return total;
    }

    private static long valueOf(Long sum) {
        return sum == null ? 0 : sum;
    }

    private static long valueOf(Integer tokens) {
        return tokens == null ? 0 : tokens;
    }

    /**
     * The athlete's own ceiling in tokens, over every lane (S-251, 23/10).
     *
     * <p>The lanes count calls, and a call is not a call: inside their twenty-five questions an athlete asking only long
     * questions with tools and photographs reached seven or eight million tokens, and the platform's fuse is ten - two
     * like that switched the coach off for everybody for a day. So the lanes still say how many times, and this says how
     * much: every row of the athlete's window, the second checks included, because those are the bill too. Not the
     * embeddings: they never write their tokens ({@link #estimateOf}). Proposed at a million, about four times a typical
     * day of 230,000; Luca halved it: <i>«Abbassa i token per user alla metà»</i>.
     *
     * <p>Every lane that reserves asks it, between its own count and the platform's ceiling; embeddings, checks and notes
     * from a form do not, since refusing them throws away an answer already paid for (see {@link #UNCAPPED_PREFIX}). Since
     * 14/11 a call in flight weighs its lane's estimate from the moment its row is written, so eight calls at once cannot
     * all pass on a ceiling they overshoot together; the real tokens replace the estimate when the call ends, and the last
     * call can still go over by the difference. An unlimited account has a ceiling too, a multiple of this one
     * ({@link #UNLIMITED_TOKEN_MULTIPLE}).
     *
     * <p>Un secchio anche lui dal 04/11 ({@link AllowanceBucket}): tre ottavi del numero al giorno di fila, e il resto
     * restituito un po' alla volta. Chi lo vuota aspetta minuti, non l'indomani.
     *
     * <p>Dal 22/11 per piano ({@link PlanCaps}, regola 2 della 2026-11-21 (8), allargata dal punto 2 della 2026-11-22
     * (6)): tre settimi della settimana del tetto al mese, dal 24/11 circa 300.000 il Gratuito e 2.500.000 il Pro e la prova;
     * così resta un freno contro un giorno esagerato e non cancella il riporto della settimana.
     *
     * @param caps    i tetti del piano dell'atleta ({@link PlanCaps#of}), con i suoi token al giorno
     * @param moments le chiamate dell'atleta delle ultime ventiquattro ore ({@link #momentsOf})
     */
    private Refusal athleteTokens(UUID userId, PlanCaps.Caps caps, List<AiCallMoment> moments) {
        if (tokensLeftIn(caps, moments)) {
            return null;
        }
        securityLog.info("AI athlete token cap reached userId={}", userId);
        limitTouched(userId, UsedFeature.Limit.SPEND);
        return laneFull("athlete_token_cap", Refusal.DAILY_CAP_REACHED);
    }

    /** Se il tetto in token del giorno ha ancora posto, senza scrivere niente: la domanda di {@link #athleteTokens}. */
    private static boolean tokensLeftIn(PlanCaps.Caps caps, List<AiCallMoment> moments) {
        return caps.tokensPerDay() <= 0 || AllowanceBucket.daily(caps.tokensPerDay())
                .level(moments, AiBudgetGuard::tokensOf, Instant.now()) > 0;
    }

    /**
     * Le chiamate dell'atleta delle ultime ventiquattro ore, una lettura per tutte le corsie (04/11); e da mezzanotte di
     * Roma se è prima (22/11): la spesa di oggi del piano si conta da qui ({@link MonthlySpend}), e il giorno del cambio
     * dell'ora ne ha venticinque. I secchi guardano comunque solo le ultime ventiquattro ({@link AllowanceBucket#level}).
     */
    private List<AiCallMoment> momentsOf(UUID userId) {
        Instant now = Instant.now();
        Instant dayStart = RenewalMonth.startOf(RenewalMonth.dayOf(now));
        Instant lookBack = now.minus(AllowanceBucket.LOOK_BACK);
        return calls.momentsFor(userId, dayStart.isBefore(lookBack) ? dayStart.minusMillis(1) : lookBack);
    }

    /** Le chiamate di una corsia: con il suo prefisso, o le domande (le righe senza corsia) con null. */
    private static List<AiCallMoment> lane(List<AiCallMoment> moments, String prefix) {
        return moments.stream().filter(one -> prefix == null ? one.isQuestion() : one.isOf(prefix)).toList();
    }

    /** Se resta un uso intero nel secchio di una corsia, adesso. */
    private static boolean roomIn(long perDay, List<AiCallMoment> moments, String prefix) {
        return AllowanceBucket.daily(perDay).level(lane(moments, prefix), one -> 1, Instant.now()) >= 1;
    }

    /**
     * What is left of both allowances today, for the athlete to see.
     *
     * <p>Asked for on the home page: "metti un contatore delle interazioni rimanenti giornaliero,
     * sia commenti automatici che domande". Two ceilings means two counters — one number would have
     * to pick which of the two it means, and either choice is wrong half the time.
     *
     * <p>Read-only by construction: it counts, it never records, and nothing decides anything from
     * what it returns. That matters because {@link #dailyCap} is private on purpose — a way to
     * consult the cap without recording the call is the hole this class exists to close — and this
     * is a screen, not a caller. The refusals stay where they are.
     *
     * @param left how many of the athlete's own interactions remain, never below zero
     * @param cap the athlete's daily allowance, so the screen can say "3 of 25"
     * @param adviceLeft how many unasked-for comments the coach may still write today
     * @param adviceCap that allowance
     * @param unlimited true for a configured account, which has no ceiling of its own to show
     * @param plan      dove sta l'atleta nel mese del suo piano (22/11, lotto 4): cosa si è fermato, quando torna, e se la
     *                  settimana è oltre l'80%, per l'avviso e il blocco del lotto 5 ({@link #questionsLimit},
     *                  {@link #weekRenewsSoon}); null senza un mese da contare
     * @param inForce   il piano in vigore: «Vedi i piani» non va al Pro, che non ha un piano sopra (lotto 5; dal 24/11)
     * @param tokensLeft se il tetto in token del giorno ha ancora posto: pieno, l'AI è ferma per qualche ora
     */
    public record Allowance(long left, long cap, long adviceLeft, long adviceCap,
            boolean unlimited, MonthlySpend.Standing plan, PlanInForce inForce, boolean tokensLeft) {

        /**
         * Il limite del piano che ferma le domande in chat, con il giorno in cui tornano: le domande della settimana del
         * Gratuito o la spesa, quella che torna più tardi ({@link MonthlySpend.Standing#forQuestions}); null se non c'è.
         * Il secchio delle domande del giorno no: torna in un'ora, e ha la sua frase (lotto 5).
         */
        public app.myono.dto.PlanLimit questionsLimit() {
            return plan == null ? null : limitOf(plan.forQuestions());
        }

        /**
         * Perché il bottone delle foto è spento, o null se non lo è (lotto 5): le foto del giorno o della settimana, o la
         * spesa, con il giorno; poi il tetto in token del giorno, che torna da solo.
         */
        public app.myono.dto.PlanLimit photosLimit() {
            if (unlimited) {
                return null;
            }
            app.myono.dto.PlanLimit stopped = plan == null ? null : limitOf(plan.forPhotos());
            if (stopped != null) {
                return stopped;
            }
            return tokensLeft ? null
                    : new app.myono.dto.PlanLimit(app.myono.dto.PlanLimit.AI_FOR_NOW, null, null, offersPlans());
        }

        /**
         * Il limite che ferma i commenti della home: la spesa del piano, o dal 27/11 la parte che l'app spende da sola (del
         * giorno dal 01/12, {@link #UNPROMPTED_SHARE_PERCENT}), quella che torna più tardi, con il giorno; null se non c'è
         * (lotto 5).
         */
        public app.myono.dto.PlanLimit adviceLimit() {
            if (plan == null) {
                return null;
            }
            MonthlySpend.Stop stop = plan.forUnprompted();
            return stop == null ? null : limitOf(stop, plan.unpromptedBackOn());
        }

        /**
         * Il giorno in cui si rinnova la settimana, se la sua spesa è oltre l'80% e niente l'ha ancora fermata; altrimenti
         * null (regola 5 della 2026-11-21 (8): l'avviso, mai una barra né una percentuale). Al limite della settimana o del
         * mese l'avviso tace: «quasi finita» sopra a una cosa finita direbbe il falso.
         */
        public java.time.LocalDate weekRenewsSoon() {
            if (unlimited || plan == null || !plan.weekNearlySpent()) {
                return null;
            }
            MonthlySpend.Stop stop = plan.spend();
            if (stop == MonthlySpend.Stop.SPEND_WEEK_REACHED || stop == MonthlySpend.Stop.SPEND_MONTH_REACHED) {
                return null;
            }
            return plan.month().weekOf(plan.today()).end();
        }

        private app.myono.dto.PlanLimit limitOf(MonthlySpend.Stop stop) {
            if (stop == null) {
                return null;
            }
            return limitOf(stop, plan.backOn(stop));
        }

        /** Il limite con il giorno in cui torna già deciso: quello della parte automatica non è sempre {@code backOn}. */
        private app.myono.dto.PlanLimit limitOf(MonthlySpend.Stop stop, java.time.LocalDate back) {
            if (stop == MonthlySpend.Stop.SPEND_DAY_REACHED && back.isAfter(plan.today().plusDays(1))) {
                // La spesa di più giorni fatta in uno (28/11): non torna domani, e la frase dice il giorno.
                return new app.myono.dto.PlanLimit(app.myono.dto.PlanLimit.SPEND_DAYS_REACHED,
                        app.myono.dto.PlanLimit.DAYS, back, offersPlans());
            }
            return new app.myono.dto.PlanLimit(stop.name(), stop.period().name(), back, offersPlans());
        }

        /**
         * «Vedi i piani» sotto la frase: non al Pro, che dal 24/11 non ha un piano sopra (regola 8 della 2026-11-21 (8), che
         * lo diceva del Premium). La prova sì: è il Pro da abbonare.
         */
        private boolean offersPlans() {
            return inForce != PlanInForce.PRO;
        }

        /**
         * La barra di consumo (28/11, {@link app.myono.dto.UsageBar}): quanto della settimana è speso, e quando si
         * ripristina. Null per «Senza limiti» e per un piano senza un tetto al mese, che non hanno niente da misurare.
         *
         * <p>La barra si riempie con quello che è <b>speso</b>, come la schermata d'uso di Claude che l'ha chiesta (04/10:
         * «deve essere una cosa del genere, graficamente come è su Claude»): una barra che si svuota si legge come una
         * batteria, una che si riempie come un contatore.
         *
         * @param now adesso: le ore che mancano alla mezzanotte di Roma, quando è finita la parte di oggi
         */
        public app.myono.dto.UsageBar usage(Instant now) {
            if (unlimited || plan == null || plan.weekShare() == null) {
                return null;
            }
            int percent = app.myono.dto.UsageBar.rounded(plan.weekUsedPercent());
            MonthlySpend.Stop stop = plan.spend();
            if (stop == MonthlySpend.Stop.SPEND_MONTH_REACHED || stop == MonthlySpend.Stop.SPEND_WEEK_REACHED) {
                return new app.myono.dto.UsageBar(percent, app.myono.dto.UsageBar.levelFor(Math.max(percent, 90)),
                        stop == MonthlySpend.Stop.SPEND_MONTH_REACHED ? "MONTH" : "WEEK", 0, 0, plan.backOn(stop));
            }
            if (stop == MonthlySpend.Stop.SPEND_DAY_REACHED) {
                java.time.LocalDate back = plan.backOn(stop);
                if (back.isAfter(plan.today().plusDays(1))) {
                    // Ha speso oggi la parte di più giorni: non torna a mezzanotte, e la riga dice il giorno.
                    return new app.myono.dto.UsageBar(percent, app.myono.dto.UsageBar.levelFor(Math.max(percent, 90)),
                            "DAYS", 0, 0, back);
                }
                long minutes = Math.max(1, Duration.between(now,
                        RenewalMonth.startOf(plan.today().plusDays(1))).toMinutes());
                return new app.myono.dto.UsageBar(percent, app.myono.dto.UsageBar.levelFor(Math.max(percent, 90)),
                        "TODAY", minutes / 60, minutes % 60, null);
            }
            if (!tokensLeft) {
                return new app.myono.dto.UsageBar(percent, app.myono.dto.UsageBar.levelFor(Math.max(percent, 90)),
                        "SOON", 0, 0, null);
            }
            return new app.myono.dto.UsageBar(percent, app.myono.dto.UsageBar.levelFor(percent), "RENEWS", 0, 0,
                    plan.month().weekOf(plan.today()).end());
        }
    }

    /**
     * Both counters, at this moment, for this athlete.
     *
     * <p>Con il mese del piano dal 22/11 (lotto 4): una domanda che il piano conta a settimana (il Gratuito) si mostra
     * come i messaggi in chat rimasti della settimana, e un piano fermo - la spesa, o le domande della settimana - dice
     * zero, come al tetto in token. La lettura della spesa prima di oggi è in memoria ({@link MonthlySpend}): la prima pagina del
     * giorno la paga, le altre no.
     */
    public Allowance allowance(UUID userId) {
        AthletePlans.InForce plan = plans.inForce(userId);
        PlanCaps.Caps caps = planCaps.of(plan.plan());
        if (plan.plan() == PlanInForce.UNLIMITED) {
            return new Allowance(caps.questionsPerDay(), caps.questionsPerDay(),
                    caps.advicePerDay(), caps.advicePerDay(),
                    true, null, plan.plan(), true);
        }
        // I due secchi, dalla stessa lettura dei rifiuti (04/11): la barra dice quanto c'è adesso nel secchio, e un secchio
        // che si riempie risale da solo. Una lettura sola per i tre numeri: la barra e' su ogni pagina
        // (TheHomeCountsItsQueriesIT).
        List<AiCallMoment> moments = momentsOf(userId);
        MonthlySpend.Standing standing = caps.countsTheMonth() ? monthly.standing(userId, plan, caps, moments) : null;
        boolean weekly = caps.questionsPerDay() <= 0 && caps.questionsPerWeek() > 0;
        AllowanceBucket questions = AllowanceBucket.daily(caps.questionsPerDay());
        AllowanceBucket advice = AllowanceBucket.daily(caps.advicePerDay());
        long questionCap = weekly ? caps.questionsPerWeek() : questions.capacity();
        boolean questionsStopped = standing != null && standing.forQuestions() != null;
        boolean adviceStopped = standing != null && standing.forUnprompted() != null;
        if (!tokensLeftIn(caps, moments)) {
            // Al tetto in token le domande e i commenti sono finiti anche se i secchi no: la barra che dice
            // «ne restano 10» sopra a un rifiuto dice il falso. Senza la riga del rifiuto e senza contare un limite
            // toccato (athleteTokens): questa è una pagina che guarda, non una chiamata rifiutata (lotto 5).
            return new Allowance(0, questionCap, 0, advice.capacity(), false, standing, plan.plan(), false);
        }
        Instant now = Instant.now();
        long questionsLeft = weekly ? Math.max(0, caps.questionsPerWeek() - standing.questionsThisWeek())
                : questions.left(questions.level(lane(moments, null), one -> 1, now));
        return new Allowance(
                questionsStopped ? 0 : questionsLeft, questionCap,
                adviceStopped ? 0 : advice.left(advice.level(lane(moments, ADVICE_PREFIX), one -> 1, now)),
                advice.capacity(), false, standing, plan.plan(), true);
    }

    /**
     * The separate allowance for advice the athlete did not ask for.
     *
     * <p>Its own ceiling, and then the platform's. Not the athlete's twenty-five, which is for
     * their questions and their photographs; not the per-minute limiter, because a page filling
     * five panels on load is not somebody hammering a button. The caller records the call.
     */
    public Refusal adviceAllowance(UUID userId) {
        // Il secchio dei commenti (04/11), dal registro e non dal fuso di adesso: scegliendo ogni ora il fuso in cui
        // mezzanotte era appena passata, i sedici consigli diventavano 384 (S-051), e un secchio non ha mezzanotte.
        return laneThenTokens(userId, PlanCaps.Caps::advicePerDay, ADVICE_PREFIX, "advice_cap", Refusal.DAILY_CAP_REACHED);
    }

    /**
     * Lo stesso per un commento, chiesto o no (01/12): uno chiesto dall'atleta ({@link #ASKED_ADVICE_PREFIX}) si ferma alla sua
     * spesa, non alla parte automatica.
     *
     * @param feature il nome nel registro, con la corsia
     */
    public Refusal adviceAllowance(UUID userId, String feature) {
        return laneThenTokens(userId, PlanCaps.Caps::advicePerDay, ADVICE_PREFIX, "advice_cap", Refusal.DAILY_CAP_REACHED,
                false, isUnprompted(feature));
    }

    /**
     * The separate allowance for a call that carries a photograph.
     *
     * <p>Its own small ceiling, because an image costs several times a sentence and the athlete's
     * twenty-five could not tell the two apart. Asked for in one line: <i>"togli le foto, metti
     * limite a 5 al giorno"</i>.
     *
     * <p><b>The per-minute limiter still applies here</b>, unlike {@link #adviceAllowance}. That
     * one exempts the dashboard because five panels filling on page load is not a person hammering
     * anything; a photograph is the opposite — somebody pressing a button, on the most expensive
     * call this application makes.
     *
     * <p>The caller records the call, with {@link #PHOTO_PREFIX} in front of its name, or it lands
     * in the twenty-five it was just taken out of.
     */
    public Refusal photoAllowance(UUID userId) {
        if (!rateLimiter.tryConsumeFor(userId, "ai-minute", callsPerMinute, Duration.ofMinutes(1))) {
            securityLog.info("AI rate limit hit userId={}", userId);
            refused("too_fast");
            return Refusal.TOO_FAST;
        }
        return laneThenTokens(userId, NOT_A_BUCKET, PHOTO_PREFIX, null, null);
    }

    /**
     * Checks the daily cap and, when there is room, records the call in one step.
     *
     * <p>For the callers that make exactly one model call and have nothing to do between deciding
     * and doing. The nightly insight and the nightly compaction once made their call without
     * touching this class at all, so an athlete's real daily total could exceed the cap that was
     * supposed to bound it, silently, because nothing was counting; they are counted now, on their
     * own lane ({@link #reserveService}). Embeddings are recorded with {@link #UNCAPPED_PREFIX} and
     * never pass through here.
     *
     * @return the reason to refuse, or null when the call may proceed and has been recorded
     */
    public Reservation reserve(UUID userId, String feature) {
        checked(feature);
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                Refusal refusal = dailyCap(userId, feature);
                return new Reservation(refusal, refusal == null ? recordCall(userId, feature) : null);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * Il registro non risponde: si rifiuta, e non si lancia (S-049).
     *
     * <p>Ogni chiamante prende il posto di concorrenza e poi prenota; un'eccezione qui, con il pool delle
     * connessioni esaurito per un attimo o PostgreSQL che riparte, saltava il ramo che rilascia il
     * posto. Dopo venti così ogni funzione del coach rispondeva «occupato» a tutti fino al riavvio, e
     * nessun log lo diceva. Un rifiuto passa dal ramo che tutti i chiamanti hanno già, quello che
     * rilascia. E rifiutare è la scelta giusta anche per il conto: senza registro non si sa quanto si
     * è speso, e una chiamata che non si può contare non si fa.
     */
    private Reservation ledgerUnavailable(UUID userId, RuntimeException cause) {
        log.warn("AI ledger unavailable for user {}, refusing the call: {}", userId,
                cause.getClass().getSimpleName());
        refused("ledger_unavailable");
        return new Reservation(Refusal.SYSTEM_BUSY, null);
    }

    /**
     * The photo lane's reservation: the same check as {@link #photoAllowance} minus the per-minute
     * limiter (already consumed by the pre-check), and the ledger row, as one step.
     *
     * <p>Callers keep the pre-check for its fast refusal and its message; this is the gate that
     * decides. Between the two only a semaphore is taken, so nothing an athlete does can slip a
     * second call through the same count.
     */
    public Reservation reservePhoto(UUID userId, String feature) {
        checked(feature);
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                Refusal refusal = laneThenTokens(userId, NOT_A_BUCKET, PHOTO_PREFIX, null, null);
                return new Reservation(refusal, refusal == null ? recordCall(userId, feature) : null);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * Una foto che il modello non ha letto: la sua riga passa da {@link #PHOTO_PREFIX} a {@link #UNREAD_PREFIX}, e la foto
     * torna disponibile, nel conto del giorno e in quello della settimana (24/11, DA-FARE §107 punto 5). La spesa della chiamata
     * resta. La chiama la superficie che ha prenotato la foto, quando la lettura non ha dato niente: il modello non ha
     * risposto, o ha risposto che nella foto non c'era quello che si cercava. Un errore del registro non ferma niente: la foto
     * resta contata, e la riga di registro lo dice.
     *
     * @param callId la riga della prenotazione ({@link Reservation#callId}); null non fa niente
     */
    public void photoUnread(UUID callId) {
        if (callId == null) {
            return;
        }
        try {
            calls.markPhotoUnread(callId, PHOTO_PREFIX, UNREAD_PREFIX);
        } catch (RuntimeException ledgerDown) {
            log.warn("AI ledger: an unread photo stays counted: {}", ledgerDown.getClass().getSimpleName());
        }
    }

    /** The advice lane's reservation, same shape as {@link #reservePhoto}. */
    public Reservation reserveAdvice(UUID userId, String feature) {
        checked(feature);
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                Refusal refusal = laneThenTokens(userId, PlanCaps.Caps::advicePerDay, ADVICE_PREFIX, "advice_cap",
                        Refusal.DAILY_CAP_REACHED, false, isUnprompted(feature));
                return new Reservation(refusal, refusal == null ? recordCall(userId, feature) : null);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * The note-reading lane's reservation, same shape as {@link #reserveAdvice}.
     *
     * <p>The feature is written with {@link #NOTES_PREFIX} in front, here and not by the caller, so
     * the one caller cannot forget it and land back among the twenty-five.
     */
    public Reservation reserveNoteRead(UUID userId, String feature) {
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                Refusal refusal = laneThenTokens(userId, caps -> noteReadsPerDay, NOTES_PREFIX, "note_cap",
                        Refusal.DAILY_CAP_REACHED);
                return new Reservation(refusal,
                        refusal == null ? recordCall(userId, NOTES_PREFIX + feature) : null);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * The ceiling on notes from a form, and their ledger row, as one step.
     *
     * <p>Marking a date, correcting it, saying why a session was skipped, opening a plan that marks
     * its race: each turns what the athlete typed into a note, and a note is an embedding and a row
     * of six kilobytes that nothing prunes. No completion sits above it, so nothing else here bounds
     * it. The limiter on {@code POST /events} bounded one route of three, and a script on the others
     * - a date corrected in a loop, the same session explained again on every request - paid for an
     * embedding and wrote a row each time, filling the database's disk and the executor every
     * athlete's notes share (scan S-097, reopened in round 3). So the ceiling is where the embedding
     * is asked for, and a route added tomorrow has it already.
     *
     * <p>The row is written here, under the athlete's lock, for the same reason as every other lane:
     * a count and an insert with nothing between them let two requests both see twenty-nine.
     */
    public Reservation reserveFormNote(UUID userId) {
        return reserveNoteEmbedding(userId, FORM_NOTE, FORM_NOTES_PER_DAY, "form_note_cap");
    }

    /**
     * The per-minute pace and the daily ceiling of a corrected note, and its ledger row. Neither the plan's spend nor the
     * platform ceiling is asked: a correction is one embedding, and it is saved also when the coach is at rest.
     */
    public Reservation reserveEditedNote(UUID userId) {
        if (tooFast(userId)) {
            return new Reservation(Refusal.TOO_FAST, null);
        }
        return reserveNoteEmbedding(userId, EDITED_NOTE, EDITED_NOTES_PER_DAY, "edited_note_cap");
    }

    /** The bucket of one kind of note and its row, as one step under the athlete's lock. */
    private Reservation reserveNoteEmbedding(UUID userId, String feature, long perDay, String reason) {
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                if (!isUnlimited(userId) && !roomIn(perDay, momentsOf(userId), feature)) {
                    return new Reservation(laneFull(reason, Refusal.DAILY_CAP_REACHED), null);
                }
                return new Reservation(null, recordCall(userId, feature));
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * The service lane's reservation: work the application does on its own schedule (see
     * {@link #SERVICE_PREFIX}). Its own ceiling per athlete, then the month of the plan (22/11: the spend counts the work
     * the application does for the athlete too, DECISIONI 2026-11-21 (7)), then its share of the platform ceiling,
     * then the platform ceiling itself; the feature is written with the prefix here, like
     * {@link #reserveNoteRead}.
     */
    public Reservation reserveService(UUID userId, String feature) {
        try {
            ReentrantLock lock = lockFor(userId);
            lock.lock();
            try {
                Refusal refusal = null;
                AthletePlans.InForce plan = plans.inForce(userId);
                PlanCaps.Caps caps = planCaps.of(plan.plan());
                boolean unlimited = plan.plan() == PlanInForce.UNLIMITED;
                // Il lavoro notturno resta a finestra: non lo aspetta nessuno, e il suo tetto difende il conto. La notte si
                // ferma prima, e lascia al giorno la sua parte (08/12, SERVICE_KEPT_FOR_THE_DAY).
                boolean night = NIGHT_SERVICE.contains(feature);
                long ceiling = night ? SERVICE_CALLS_PER_DAY - SERVICE_KEPT_FOR_THE_DAY : SERVICE_CALLS_PER_DAY;
                if (!unlimited && calls.countWithPrefixFor(userId, clock.allowanceWindowStart(userId),
                        SERVICE_PREFIX + "%") >= ceiling) {
                    refusal = laneFull(night ? "service_night_cap" : "service_cap", Refusal.DAILY_CAP_REACHED);
                }
                List<AiCallMoment> moments = refusal == null ? momentsOf(userId) : List.of();
                if (refusal == null && !unlimited) {
                    refusal = planMonth(userId, plan, caps, moments, SERVICE_PREFIX, false,
                            isUnprompted(SERVICE_PREFIX + feature));
                }
                if (refusal == null) {
                    // I token anche per un account illimitato (14/11), con il suo tetto più alto.
                    refusal = athleteTokens(userId, caps, moments);
                }
                if (refusal == null) {
                    refusal = serviceShare();
                }
                return new Reservation(refusal,
                        refusal == null ? recordCall(userId, SERVICE_PREFIX + feature) : null);
            } finally {
                lock.unlock();
            }
        } catch (RuntimeException ledgerDown) {
            return ledgerUnavailable(userId, ledgerDown);
        }
    }

    /**
     * Quante chiamate di una funzione di servizio l'atleta ha già fatto dall'istante, riuscite o no: una riga del registro
     * è una chiamata tentata (14/11, per i tentativi di {@code DayBookends}). Dal registro e non in memoria, così un deploy
     * non restituisce i tentativi a nessuno. Il nome si confronta intero ({@code LIKE} senza {@code %}, e i nomi di servizio
     * non hanno trattini bassi).
     */
    public long serviceCallsSince(UUID userId, String feature, Instant since) {
        return calls.countWithPrefixFor(userId, since, SERVICE_PREFIX + feature);
    }

    /** The service lane's share of the platform ceiling, and then the ceiling itself. */
    private Refusal serviceShare() {
        if (platformCallsPerDay > 0) {
            long serviceToday = calls.countWithPrefixAcrossAllUsers(
                    Instant.now().minus(Duration.ofDays(1)), SERVICE_PREFIX + "%");
            if (serviceToday * 100 >= platformCallsPerDay * SERVICE_SHARE_PERCENT) {
                log.info("AI service lane at its share of the platform ceiling: {} calls in 24h", serviceToday);
                refused("service_share");
                return Refusal.DAILY_CAP_REACHED;
            }
        }
        return platformCeiling();
    }

    /**
     * Chi conta i limiti toccati per la pagina «App» degli admin (V246; DECISIONI 2026-11-21 (8), regola 10: «quante
     * volte, per piano, qualcuno arriva al tetto di domande, foto o spesa»). Il registro delle chiamate non lo sa: un
     * rifiuto non scrive una riga. Un contatore senza chi, per piano in vigore e per limite, in memoria
     * ({@link FeatureUses}). Dal setter e non dal costruttore, di proposito: è un'aggiunta che non decide niente, e le
     * prove che costruiscono il guardiano a mano non ne hanno bisogno. Senza, non si conta niente.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void countLimitsWith(FeatureUses uses) {
        this.limitUses = uses;
    }

    private FeatureUses limitUses;

    /** Un limite toccato, contato per il piano in vigore: un admin «Senza limiti» non ne ha uno da contare. */
    private void limitTouched(UUID userId, UsedFeature.Limit limit) {
        limitTouched(userId, plans.of(userId), limit);
    }

    /** Lo stesso, per chi ha già il piano in vigore in mano. */
    private void limitTouched(UUID userId, PlanInForce plan, UsedFeature.Limit limit) {
        if (limitUses != null) {
            limitUses.count(userId, UsedFeature.limitOf(plan, limit));
        }
    }

    /**
     * A lane at its own ceiling: written down, then refused. Every lane's refusal leaves its line -
     * the note lane's did not, so from the thirty-first reading of the day the notes stopped being
     * written and nothing said so (scan S-115).
     */
    private Refusal laneFull(String reason, Refusal refusal) {
        refused(reason);
        return refusal;
    }

    /**
     * Every refusal leaves one line in the log, with its reason and nothing else: no athlete, no text.
     *
     * <p>Until 12/11 this was a counter, {@code ai.refusals}, on an actuator page nobody could reach: the
     * metrics lived on a port that was never published, in memory, and started from zero at every deploy.
     * When Actuator was reduced to its health page the counters went with it (Luca: <i>«togli AiMetrics e
     * ImportMetrics se non vengono usate»</i>), and the rule they stood for stays - a limit that refuses
     * without a trace is a belief - in the one place that is actually read, the deploy's log. A handful of
     * lines is normal use meeting a cap; a run of {@code system_busy} is a capacity problem, and a run of
     * {@code too_fast} is a script.
     */
    private static void refused(String reason) {
        log.info("AI request refused: {}", reason);
    }

    /**
     * The outcome of {@link #reserve}: whether it was allowed, and the ledger row it wrote.
     *
     * <p>The id is what lets the caller come back afterwards with {@link #recordSpend} and say what
     * the call cost. Null when the reservation was refused, because there is no row: a refusal
     * writes nothing.
     */
    public record Reservation(Refusal refusal, UUID callId) {

        public boolean refused() {
            return refusal != null;
        }
    }

    /**
     * Records that a call is being made, against the shared daily ledger.
     *
     * <p>Written once the call is attempted (a slot has been acquired), not only once it succeeds:
     * a provider that fails on every attempt is still spending the athlete's allowance of attempts,
     * and a bug that retries in a loop is exactly the case this cap exists to catch.
     *
     * <p>From the moment it is written the row weighs its lane's estimate on the token ceilings ({@link #estimateOf}):
     * that is the reservation, and {@link #recordSpend} replaces it with what the call cost. A row still without tokens
     * after {@link #IN_FLIGHT} is a call that failed, and weighs nothing. Nothing to pass for it - the
     * lane is in the tag, so the fifteen callers did not change.
     *
     * <p>A colon in the tag names a lane, and nothing else may have one: the athlete's allowance
     * is counted as the rows without ({@link AiCallMoment#isQuestion}), so a tag like
     * "gym:feedback" would have left the twenty-five without anybody deciding it.
     *
     * @param feature a short tag identifying the caller, for the metric breakdown — "chat",
     *                "gym-summary"
     * @throws IllegalArgumentException for a colon that names no lane
     */
    public UUID recordCall(UUID userId, String feature) {
        UUID id = ids.newId();
        calls.save(new AiCall(id, userId, checked(feature)));
        return id;
    }

    /**
     * The tag, if a colon in it names a lane. Checked again before a reservation opens its
     * {@code try}, whose failure branch would otherwise report a mistake in the code as a ledger that
     * does not answer.
     */
    private static String checked(String feature) {
        if (feature.indexOf(':') >= 0 && LANES.stream().noneMatch(feature::startsWith)) {
            throw new IllegalArgumentException("A colon in a ledger tag names a lane: " + feature);
        }
        return feature;
    }

    /**
     * The ledger row of a second check, with no ceiling in front of it: see {@link #CHECK_PREFIX}.
     *
     * @param surface where the answer was written, which is the rest of the tag
     */
    public UUID recordCheck(UUID userId, String surface) {
        return recordCall(userId, CHECK_PREFIX + surface);
    }

    /**
     * Writes what that call cost, once the provider has answered.
     *
     * <p>The other half of {@link #recordCall}, and the reason it now hands back an id. The ledger
     * could say how many calls an athlete had made and not what they had cost, which are different
     * questions: the caps count rows, and a row is a question of a few hundred tokens or a
     * photograph of twenty-five thousand. Asked for so the analysis can be done by reading the
     * database; the platform's token ceiling ({@code app.ai.daily-platform-token-cap}, off at zero)
     * reads these columns when it is switched on.
     *
     * <p>Best effort, deliberately: failing to record what something cost must never be the reason somebody does not get
     * their answer - only a reset is ({@link StartedOver}). The token ceilings read these columns, and until they are written the row counts at its lane's
     * estimate ({@link #estimateOf}, 14/11) for as long as the call may be in flight ({@link #IN_FLIGHT}): an update that
     * fails leaves the estimate in place that long, and then nothing. A response with no usage block writes its model
     * and no tokens, and weighs its estimate for as long as the ledger is read ({@link #weighsItsEstimate}, 22/11): it
     * used to write zero, a paid call that weighed nothing.
     *
     * @param callId what {@link #recordCall} returned, or null when the caller has no row to fill
     * @throws StartedOver once the cost is written, when the answer is about data the athlete has erased
     */
    public void recordSpend(UUID callId, ChatResponse response) {
        recordSpend(callId, response, null);
    }

    /**
     * The same, for a chat turn that used tools: its final response no longer says what was cached
     * (see {@link #cachedTokensOf}), and {@code cachedInFirstRound} is what the first round said.
     *
     * @param cachedInFirstRound {@link BoundedToolRounds.Spent#cachedForTheTurn()}, or null; never more than the turn's input
     */
    public void recordSpend(UUID callId, ChatResponse response, Integer cachedInFirstRound) {
        // One figure for the whole call. For a chat turn with tools that is still true: Spring AI
        // accumulates the usage of every round into the final response, and adding the rounds on
        // top wrote them twice (scan S-052).
        if (callId != null && response != null && response.getMetadata() != null) {
            writeSpend(callId, response, cachedInFirstRound);
        }
        refuseIfStartedOver(callId);
    }

    /**
     * An answer asked for before «Ricomincia da zero» and arrived after it: about data that is gone, so it is not used. Every
     * caller already treats a call that fails as nothing to write.
     */
    public static final class StartedOver extends RuntimeException {
        StartedOver() {
            super("the athlete started over while this was being written", null, false, false);
        }
    }

    /**
     * Refuses to go on with a call the athlete has started over since. {@link #recordSpend} asks it for every answer of the
     * model; whoever waits again before saving - an embedding, a second check - asks it once more, right before.
     *
     * <p>A few milliseconds stay open between this question and the write. A question that fails refuses nothing.
     */
    public void refuseIfStartedOver(UUID callId) {
        boolean startedOver = false;
        try {
            startedOver = callId != null && calls.askedBeforeTheReset(callId);
        } catch (RuntimeException e) {
            log.warn("Could not tell whether call {} is older than a reset: {}", callId, e.toString());
        }
        if (startedOver) {
            throw new StartedOver();
        }
    }

    private void writeSpend(UUID callId, ChatResponse response, Integer cachedInFirstRound) {
        var usage = response.getMetadata().getUsage();
        String model = response.getMetadata().getModel();
        // Una risposta senza il blocco usage arriva come un uso vuoto, a zero (EmptyUsage, o lo zero di
        // ResponsesChatModel): zero token scritti erano una chiamata pagata che non pesava niente. Si lasciano nulli, con
        // il modello, e la riga pesa la stima della sua corsia (weighsItsEstimate, revisione del 22/11).
        boolean measured = usage != null && valueOf(usage.getPromptTokens()) + valueOf(usage.getCompletionTokens()) > 0;
        if (!measured && (model == null || model.isBlank())) {
            return;
        }
        Integer cached = measured ? cachedTokensOf(usage) : null;
        try {
            calls.recordSpend(callId,
                    measured ? usage.getPromptTokens() : null,
                    measured ? usage.getCompletionTokens() : null,
                    cached != null ? cached : measured && cachedInFirstRound != null
                            ? Integer.valueOf((int) Math.min(cachedInFirstRound, valueOf(usage.getPromptTokens()))) : null,
                    model == null || model.isBlank() ? null : model);
        } catch (RuntimeException e) {
            // The answer is already on its way to the athlete; only the accounting is lost.
            log.warn("Could not record what call {} cost: {}", callId, e.toString());
        }
    }

    /**
     * How many input tokens the provider already had cached, from the usage block it returned.
     *
     * <p>OpenAI says it in {@code prompt_tokens_details.cached_tokens}: the start of a request
     * identical to a recent one, billed at half. Spring AI keeps that block only as the "native"
     * usage of a single completion. When it adds up the rounds of a turn with tools it builds a new
     * usage with the three totals and nothing else, so the final response of such a turn answers
     * null here - and the first round, which {@link BoundedToolRounds} reads, is the figure left.
     * That makes a tool turn's number a floor: the later rounds repeat the same start seconds later
     * and are almost all cached, and they are not counted.
     *
     * @return the cached tokens, or null when the response does not say
     */
    static Integer cachedTokensOf(org.springframework.ai.chat.metadata.Usage usage) {
        // Spring AI 2 (18/10) tiene come «nativo» l'oggetto dell'SDK di OpenAI: il blocco c'è o non c'è, e così il numero.
        if (usage != null && usage.getNativeUsage() instanceof com.openai.models.completions.CompletionUsage provider) {
            return provider.promptTokensDetails().flatMap(details -> details.cachedTokens()).map(Long::intValue)
                    .orElse(null);
        }
        return null;
    }

    /**
     * Quanti dei token in uscita sono ragionamento, dal blocco usage del fornitore ({@code reasoning_tokens}; la Responses API
     * lo scrive in {@code ResponsesChatModel.usage}). Per il registro delle schede (05/12, {@code GymDesigner}): il tempo di
     * una chiamata che ragiona è quasi tutto lì.
     *
     * @return i token di ragionamento, o null quando la risposta non lo dice
     */
    static Integer reasoningTokensOf(org.springframework.ai.chat.metadata.Usage usage) {
        if (usage != null && usage.getNativeUsage() instanceof com.openai.models.completions.CompletionUsage provider) {
            return provider.completionTokensDetails().flatMap(details -> details.reasoningTokens()).map(Long::intValue)
                    .orElse(null);
        }
        return null;
    }

    /**
     * Quello che è costato un embedding con una riga sua (la nota corretta dall'atleta, {@code MemoryService.editNote}): i
     * token in entrata, nessuna uscita, senza modello - un embedding costa meno di un completamento, e il mese in dollari lo
     * conta al prezzo del modello della chat, per eccesso. Fino al 22/11 la riga non li scriveva: pesava la stima di una
     * domanda mentre era in volo, e poi niente. Niente da scrivere se il fornitore non li dice: resta la stima, finché la
     * riga può essere in volo.
     */
    public void recordInputTokens(UUID callId, Integer inputTokens) {
        if (callId == null || inputTokens == null || inputTokens <= 0) {
            return;
        }
        try {
            calls.recordSpend(callId, inputTokens, 0, null, null);
        } catch (RuntimeException e) {
            log.warn("Could not record what call {} cost: {}", callId, e.toString());
        }
    }

    /**
     * What the tool rounds of a turn cost when the turn ended without a final response.
     *
     * <p>A turn cut short - by the tool ceiling, or by the provider failing on the sixth round -
     * has no {@code ChatResponse} to read, but the rounds before it were completions like any
     * other; the last round's usage is all of them (S-052). Nothing to write when no round ran.
     * Scan S-050.
     */
    public void recordRounds(UUID callId, int promptTokens, int completionTokens) {
        if (callId == null || promptTokens + completionTokens == 0) {
            return;
        }
        try {
            calls.recordSpend(callId, promptTokens, completionTokens, null, null);
        } catch (RuntimeException e) {
            log.warn("Could not record what call {} cost: {}", callId, e.toString());
        }
    }

    /**
     * Quante volte il tetto in token normale ha un admin «Senza limiti»: quattro, cioè 2.000.000 al
     * giorno sulla base di {@code app.ai.daily-athlete-token-cap}, 500.000 (14/11; dal 22/11 la base resta quella e i piani
     * hanno il loro, {@link PlanCaps}). Chi costruisce l'applicazione la prova senza contare le domande, e una giornata
     * di prove pesanti sta sotto i due milioni; uno script, o un account illimitato rubato, si ferma lì e non ai dieci
     * milioni del fusibile di tutti.
     */
    static final long UNLIMITED_TOKEN_MULTIPLE = 4;

    /**
     * Whether this account is exempt from its own caps: an admin «Senza limiti», {@link PlanInForce#UNLIMITED}.
     *
     * <p>For the people building the application. Testing a coach means asking it things, and
     * twenty-five interactions is an afternoon — a founder who cannot exercise their own product
     * without waiting for tomorrow will end up testing it less than they should.
     *
     * <p>The admins are {@code ADMIN_ACCOUNTS} ({@link app.myono.security.AdminAccounts}), and since 22/11 an admin is
     * unlimited only while it has not chosen to live a plan ({@code users.admin_lives_plan}, DECISIONI 2026-11-21 (8),
     * regola 9): an admin on Gratuito or Pro has that plan's ceilings like anybody else, to try it. So the
     * question goes to {@link AthletePlans}, not to the admin list. The admin's powers that are not ceilings - the chat's
     * context, the spend in the menu - stay with the list ({@code ChatTurnContexts}).
     *
     * <p>Exempt from the <em>per-athlete</em> lanes - questions, advice, photographs, note readings, notes from a form,
     * the service lane - and nothing else. The per-minute limiter and the concurrency slots still apply, because those
     * bound abuse and stability rather than spending; the platform-wide ceiling still applies, because that is the number
     * protecting the bill however many accounts exist; and since 14/11 a token ceiling of its own,
     * {@link #UNLIMITED_TOKEN_MULTIPLE} times the normal one. Every call is still written to the ledger, so an exempt
     * account's real spend is as visible as anyone else's.
     */
    private boolean isUnlimited(UUID userId) {
        return plans.of(userId) == PlanInForce.UNLIMITED;
    }

    /**
     * How many of the process-wide slots one athlete may hold at once.
     *
     * <p>Scan S-216: the slots did not know whose call they carried, so ten chat messages sent
     * together - each with the note reading that starts beside it - took all twenty, and for some
     * tens of seconds the coach was "busy" for everyone else. Eight and not the three the scan
     * proposed, because the home opens its five coach boxes 1.4 seconds apart and each call takes
     * several seconds: five at once is ordinary, and a chat message with its note on top makes
     * seven. Three would have turned a normal morning into two "busy" boxes.
     */
    static final int SLOTS_PER_ATHLETE = 8;

    /**
     * The slots each athlete holds right now. An athlete leaves the map with their last slot, so it
     * never holds more entries than there are slots in flight.
     */
    private final ConcurrentHashMap<UUID, Integer> slotsHeld = new ConcurrentHashMap<>();

    /**
     * Reserves one of the process-wide call slots, for one athlete.
     *
     * <p>Does not wait: if every slot is taken, or this athlete already holds
     * {@link #SLOTS_PER_ATHLETE}, the request is refused immediately. Queueing would hold a thread
     * and a database connection while the athlete stares at a spinner, and would still end in a
     * timeout.
     *
     * @return true when a slot was taken and must later be released with {@link #releaseCallSlot}
     */
    public boolean tryAcquireCallSlot(UUID userId) {
        Objects.requireNonNull(userId, "userId");
        boolean[] taken = {false};
        boolean[] theirShare = {false};
        slotsHeld.compute(userId, (athlete, held) -> {
            int now = held == null ? 0 : held;
            if (now >= SLOTS_PER_ATHLETE) {
                theirShare[0] = true;
                return held;
            }
            if (!concurrentCalls.tryAcquire()) {
                return held;
            }
            taken[0] = true;
            return now + 1;
        });
        if (!taken[0]) {
            // Counted here rather than at each caller: this is the one place the answer is "no",
            // and every SYSTEM_BUSY refusal in the application starts with it. The athlete's own
            // share apart, because it says something else: one person, not the whole process.
            refused(theirShare[0] ? "athlete_busy" : "system_busy");
        }
        return taken[0];
    }

    /**
     * Releases a slot taken by {@link #tryAcquireCallSlot} for the same athlete. Always call this
     * in a finally block. A release with no slot behind it gives nothing back: a second release
     * would otherwise grow the process ceiling by one, silently, every time it happened.
     */
    public void releaseCallSlot(UUID userId) {
        boolean[] held = {false};
        slotsHeld.computeIfPresent(userId, (athlete, count) -> {
            held[0] = true;
            return count <= 1 ? null : count - 1;
        });
        if (held[0]) {
            concurrentCalls.release();
        }
    }

    /** How many athletes hold a slot. Read by the tests, which is how a map that grows is seen. */
    int athletesHoldingSlots() {
        return slotsHeld.size();
    }

    /**
     * Slots currently free. Nothing in the application reads it: it is how the tests see a slot that
     * was never given back ({@code AiBatchSlotTest}, {@code ADatabaseHiccupDoesNotLeakASlotTest}),
     * which from outside looks like nothing at all until the twentieth call is refused.
     */
    int availableCallSlots() {
        return concurrentCalls.availablePermits();
    }

    /**
     * Reserves a slot for unattended batch work — the nightly insights and chat compaction.
     *
     * <p>They used to take no slot at all. Both reserved budget and called the provider directly, so
     * the invariant this class advertises — at most {@code max-concurrent-calls} model calls in
     * flight — simply did not cover them: a batch running while people were awake could put an
     * unbounded number of extra calls on top of the twenty. Found in a performance audit, and it is
     * the kind of hole that only shows up as a provider bill or a rate-limit error.
     *
     * <p>Two semaphores, both held. The shared one restores the global ceiling. The batch one is the
     * separate quota: nightly work may hold at most {@link #BATCH_SLOTS} of those slots, so even a
     * batch that runs long can never take more than a small share and leave a person waiting. Taking
     * the narrow permit first and the shared one second means a failure to get the second never
     * leaves the first held.
     *
     * <p>Refused rather than queued, like everywhere else here. Nobody is waiting for a batch: the
     * caller skips that athlete and the next run picks them up.
     *
     * @return true when both permits were taken and {@link #releaseBatchSlot} must be called
     */
    public boolean tryAcquireBatchSlot() {
        if (!batchCalls.tryAcquire()) {
            refused("batch_busy");
            return false;
        }
        if (!concurrentCalls.tryAcquire()) {
            batchCalls.release();
            refused("system_busy");
            return false;
        }
        return true;
    }

    /** Releases both permits taken by {@link #tryAcquireBatchSlot}. Always in a finally block. */
    public void releaseBatchSlot() {
        concurrentCalls.release();
        batchCalls.release();
    }
}
