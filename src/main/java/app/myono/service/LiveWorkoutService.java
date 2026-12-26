package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.dto.RunSteps;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.WorkoutBlockLog;
import app.myono.model.WorkoutBlockRep;
import app.myono.model.WorkoutSession;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * La corsa registrata dal vivo (lotto 1 dei moduli in esecuzione, 10/10): corsa, trail e bici misurati con il GPS del
 * telefono, che con «Salva allenamento» diventano una seduta gia' finita e un allenamento dello storico. Dal lotto 2 (12/10)
 * anche le ripetute dal vivo: un'attivita' di corsa o di trail a blocchi, con i numeri del telefono serie per serie
 * ({@link #saveIntervals}).
 *
 * <p>Una classe sua perche' e' la sola porta da cui un telefono scrive una seduta intera in una richiesta, e i numeri che
 * porta li ha misurati lui: <b>non sono fidati</b>. Qui si controlla che siano possibili - i tempi, la distanza, la velocita'
 * per sport - e il resto (passo, calorie, carico) lo calcola il server ({@link InAppWorkoutHistory}). La posizione non
 * arriva mai: al server vanno solo numeri (Luca, 10/10: «resta sul telefono»).
 *
 * <p>Niente si salva da solo: questa e' chiamata solo da «Salva allenamento». Un doppio tocco, o un secondo invio dopo una
 * rete caduta, porta la stessa chiave del telefono e ritrova la seduta gia' scritta ({@code uq_workout_sessions_client_key},
 * V158).
 */
@Service
public class LiveWorkoutService {

    private static final Logger log = LoggerFactory.getLogger(LiveWorkoutService.class);

    /**
     * Gli sport che si registrano dal vivo col GPS del telefono: corsa, trail e bici dal lotto 1, camminata e trekking
     * dall'11/10 (Luca: «Aggiungi anche camminata trekking»), con i limiti della corsa. Le ripetute dal vivo
     * (lotto 2) sono di corsa e trail, poi Hyrox (03/12), CrossFit e OCR (04/12): {@code RunSteps.SPORTS}. Le discipline
     * di «Scegli la scheda» che hanno la prima carta senza scheda, col GPS ({@code StartChoice}). E dall'08/11 «Altro sport»,
     * a tempo e senza GPS ({@link #TIME_ONLY}), tranne quando la lettura del suo nome dice che si misura in distanza (15/11).
     */
    public static final List<SportType> LIVE_SPORTS = List.of(SportType.RUNNING, SportType.TRAIL, SportType.CYCLING,
            SportType.WALKING, SportType.HIKING, SportType.OTHER);

    /**
     * Gli sport dal vivo che si misurano a tempo, senza GPS e senza km (08/11): «Altro sport», quello scritto dall'atleta
     * col suo nome. Lo yoga o il padel non hanno una distanza. <b>Dal 15/11 non tutti</b> (Luca: <i>«coach deve capire che
     * sport è e applicare gps se ha senso»</i>; chiesto per il motocross e ritirato per gli sport a motore lo stesso
     * giorno, <i>«nessuno gira in moto col telefono»</i>: lo dice la lettura del nome, che per quelli risponde no): uno
     * sport «Altro» il cui nome la lettura dice misurato in distanza - la mountain bike, lo sci di fondo, il kayak -
     * ({@link NamedSports#measuredByDistance}) usa il GPS e salva i suoi km, con il tetto di {@link #FASTEST_NAMED_MPS}.
     * Lo decide il server, per la seduta dell'indirizzo; senza quella lettura resta a tempo.
     */
    public static final java.util.Set<SportType> TIME_ONLY = java.util.EnumSet.of(SportType.OTHER);

    /** Il tempo in movimento piu' lungo: dodici ore, come il {@code CHECK} di {@code moving_s} in V158. */
    public static final int LONGEST_MOVING_S = 43_200;

    /**
     * Il piu' corto: un minuto. Sotto, il telefono offre solo «Elimina» - un tocco su START e uno su STOP non sono un
     * allenamento, e nello storico sarebbero una riga da togliere a mano (revisione funzionale del lotto 1).
     */
    static final int SHORTEST_MOVING_S = 60;

    /** Dall'inizio alla fine, pause comprese: un giorno. Un ultra con le soste dentro, non una pagina dimenticata. */
    public static final Duration LONGEST_ELAPSED = Duration.ofHours(24);

    /**
     * Quanto indietro puo' essere iniziata una corsa che si salva adesso: quanto vive la copia sul telefono
     * ({@code run.js}, {@code DRAFT_LIFE_MS}), cosi' una corsa che il telefono offre di salvare il server la prende. Lascia
     * il posto a una corsa finita in montagna senza campo e salvata la sera dopo, e rifiuta una data inventata.
     */
    static final Duration OLDEST_START = Duration.ofHours(48);

    /**
     * Quanto puo' sbagliare l'orologio del telefono. Il telefono manda anche il suo «adesso» al momento dell'invio, e
     * gli istanti si spostano della differenza prima di ogni controllo: un telefono avanti di dieci minuti faceva una
     * corsa che non si salvava mai, e nel giorno sbagliato (revisione del lotto 1). Oltre un giorno non e' un orologio
     * sbagliato, e' un numero inventato.
     */
    static final Duration MOST_CLOCK_ERROR = Duration.ofHours(24);

    /** Quanto avanti puo' stare la fine, dopo lo spostamento: il viaggio della richiesta. */
    static final Duration CLOCK_SKEW = Duration.ofMinutes(2);

    /** Trecento chilometri, come il {@code CHECK} di {@code distance_m}. */
    static final int LONGEST_DISTANCE_M = 300_000;

    /** Cinquecento pause, come il {@code CHECK} di {@code pauses}. */
    static final int MOST_PAUSES = 500;

    /**
     * La velocita' media oltre la quale una corsa non e' una corsa: 6,7 m/s sono 2:29 al chilometro, piu' veloce del
     * record del mondo sui 1500 metri tenuto per tutta la distanza. Oltre, e' un'auto o un GPS impazzito. Giudicata su
     * ogni distanza: «400 m in un secondo» passava, e un passo da 0:02 al chilometro finiva nei record e nel prompt
     * (revisione di sicurezza del lotto 1).
     */
    static final double FASTEST_RUN_MPS = 6.7;

    /** Per la bici, 22 m/s di media: 79 km/h, una discesa intera. Oltre, e' un'auto. */
    static final double FASTEST_RIDE_MPS = 22.0;

    /**
     * Per uno sport «Altro» misurato in distanza (15/11), 30 m/s di media: 108 km/h. Scelto quando fra questi sport
     * c'era il motocross, che fa 40-60 km/h di media; gli sport a motore non si leggono piu' in distanza (stesso giorno), e
     * il tetto e' rimasto com'era, largo: copre una discesa in mountain bike o sugli sci, e qui non c'e' un record da
     * proteggere ne' un passo che finisce nel prompt - di questi sport si tengono i km e il tempo. Il numero e'
     * quello del telefono: {@code run.js} scarta come salto del GPS ogni tratto piu' veloce di 30 m/s ({@code RULES},
     * {@code fastest}), quindi una media oltre non puo' averla contata una pagina vera. Uno sport piu' veloce di cosi' - un
     * circuito in auto - perde i tratti oltre i 108 km/h sul telefono, e si salva con quelli che restano.
     */
    static final double FASTEST_NAMED_MPS = 30.0;

    /**
     * La velocita' di una ripetuta oltre la quale i metri del GPS non sono veri: 10,5 m/s sono 100 metri in 9,5 secondi, il
     * record del mondo. Una serie corta misurata col GPS largo puo' sembrare piu' veloce di cosi': perde i suoi metri, e
     * tiene il tempo. Solo lei: con un rifiuto, «salva senza distanza» toglieva i metri a tutto l'allenamento per un allungo
     * da 100 metri (scan del lotto 2; la soglia la rivede Davide).
     */
    static final double FASTEST_REP_MPS = 10.5;

    /** I secondi di una serie e i metri, come i {@code CHECK} di {@code workout_block_reps} (V154). */
    static final int LONGEST_REP_S = 36_000;
    static final int LONGEST_REP_M = 100_000;
    static final int LONGEST_RECOVERY_S = 3_600;

    private final WorkoutSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final InAppWorkoutHistory history;
    private final IdGenerator ids;
    private final TransactionTemplate transactions;
    private final MessageSource messages;
    private org.springframework.context.ApplicationEventPublisher events = event -> { };

    public LiveWorkoutService(WorkoutSessionRepository sessions, TrainingPlanRepository plans, InAppWorkoutHistory history,
            IdGenerator ids, TransactionTemplate transactions, MessageSource messages) {
        this.sessions = sessions;
        this.plans = plans;
        this.history = history;
        this.ids = ids;
        this.transactions = transactions;
        this.messages = messages;
    }

    /** Where a running test's time goes (16/12, {@link app.myono.event.RunTestRecorded}); nowhere in a test built by hand. */
    @org.springframework.beans.factory.annotation.Autowired
    void setEvents(org.springframework.context.ApplicationEventPublisher events) {
        this.events = events;
    }

    /**
     * Quello che il telefono manda con «Salva allenamento».
     *
     * @param key            la chiave dell'allenamento, generata sul telefono alla partenza
     * @param startedAt      START
     * @param stoppedAt      STOP
     * @param movingSeconds  il tempo senza le pause
     * @param distanceMeters i metri del GPS, o quelli scritti dall'atleta, o null (si e' misurato solo il tempo)
     * @param pauses         quante volte si e' premuto PAUSA
     * @param phoneNow       l'«adesso» del telefono al momento dell'invio, per riportare gli istanti sull'orologio del
     *                       server ({@link #MOST_CLOCK_ERROR})
     * @param distanceTyped  se i metri li ha scritti l'atleta - il tapis roulant, i rulli, la cyclette (lotto 1b) -: i
     *                       controlli sono gli stessi, velocita' per sport compresa
     */
    public record LiveRun(UUID key, SportType sport, Instant startedAt, Instant stoppedAt, int movingSeconds,
            Integer distanceMeters, int pauses, Instant phoneNow, boolean distanceTyped) {

        /** Gli stessi numeri, con gli istanti spostati di quanto sbaglia l'orologio del telefono. */
        LiveRun onTheServerClock(Duration phoneBehind) {
            return new LiveRun(key, sport, startedAt.plus(phoneBehind), stoppedAt.plus(phoneBehind), movingSeconds,
                    distanceMeters, pauses, phoneNow.plus(phoneBehind), distanceTyped);
        }
    }

    /**
     * Il passo della corsa (13/12, Luca: il grafico del passo vero accanto al battito dell'orologio): i metri contati dal
     * GPS del telefono, a un punto ogni pochi secondi, e i secondi da START. Mai una coordinata: il telefono la tiene per
     * sé e manda solo quanta strada ha fatto. Null quando la pagina non ne ha, o li ha scritti a mano.
     *
     * @param seconds i secondi da START di ogni punto, in salita
     * @param meters  i metri fatti fino a quel punto, mai in discesa
     */
    public record RunTrail(List<Integer> seconds, List<Integer> meters) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public RunTrail {
            seconds = seconds == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(seconds));
            meters = meters == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(meters));
        }
    }

    /** At most this many points of a run's trail: one every five seconds for two hours, thinned by the page beyond. */
    public static final int MOST_TRAIL_POINTS = 1_440;

    /** A trail's metres may pass the run's distance by this share, plus {@link #TRAIL_SLACK_M}: the last few seconds. */
    static final double TRAIL_OVER_SHARE = 0.05;
    static final int TRAIL_SLACK_M = 50;

    /** The pace of a point is read over at most this many seconds behind it, and at least {@link #SHORTEST_PACE_S}. */
    static final int PACE_WINDOW_S = 30;
    static final int SHORTEST_PACE_S = 5;

    /** Faster than this in one window is the GPS jumping, not the athlete: a sprint, or a fast descent on a bike. */
    static final double FASTEST_MOMENT_RUN_MPS = 10.5;
    static final double FASTEST_MOMENT_RIDE_MPS = 25.0;

    private TelemetryIntake intake;
    private app.myono.repository.ActivitySourceRepository activitySources;

    /** Where the run's trail goes once the run is saved (13/12): a setter, so the tests that build the service stay as they are. */
    @org.springframework.beans.factory.annotation.Autowired
    void setTrailWriting(TelemetryIntake intake, app.myono.repository.ActivitySourceRepository activitySources) {
        this.intake = intake;
        this.activitySources = activitySources;
    }

    /** Com'e' andata: salvata (con la seduta da aprire), o rifiutata con il perche'. */
    public record Saved(UUID sessionId, Refusal refusal) {

        static Saved as(UUID sessionId) {
            return new Saved(sessionId, null);
        }

        static Saved refused(Refusal why) {
            return new Saved(null, why);
        }

        public boolean ok() {
            return refusal == null;
        }
    }

    /**
     * Perche' un salvataggio e' rifiutato. {@code IMPLAUSIBLE} e' il solo che il telefono sa correggere: la distanza non e'
     * possibile per lo sport, e offre di salvare senza; gli altri sono numeri che una pagina vera non manda.
     */
    public enum Refusal {
        INVALID,
        IMPLAUSIBLE,
        /** Il tetto delle sedute avviate nel giorno ({@link WorkoutStarts}, 14/11): la corsa resta sul telefono. */
        LIMIT
    }

    /**
     * Il rifiuto di {@link WorkoutStarts} dentro alla transazione della scrittura: la seduta e' gia' costruita (le righe
     * si contano su di lei), niente e' ancora salvato, e {@link #saveChecked} lo rende un {@link Saved} rifiutato.
     */
    private static final class StartRefused extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final Refusal why;

        StartRefused(Refusal why) {
            super(why.name(), null, false, false);
            this.why = why;
        }
    }

    /**
     * Il tetto delle sedute avviate, lo stesso di «Esegui» (14/11): una corsa dal vivo e' una seduta, e le ripetute copiano
     * i blocchi della scheda. Con un setter come in {@code WorkoutSessionService}; Spring lo passa sempre.
     */
    private WorkoutStarts starts;

    @org.springframework.beans.factory.annotation.Autowired
    public void setStarts(WorkoutStarts starts) {
        this.starts = starts;
    }

    /**
     * Le registrazioni che il telefono ha aperte ({@code open_live_recordings}, V234), o null nelle prove che costruiscono
     * il servizio a mano: con un setter, come {@link #setStarts}.
     */
    private app.myono.repository.OpenLiveRecordingRepository openRecordings;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setOpenRecordings(app.myono.repository.OpenLiveRecordingRepository openRecordings) {
        this.openRecordings = openRecordings;
    }

    /**
     * La pagina dal vivo dice che una registrazione e' partita (15/11): il server la tiene a mente per poter scrivere in
     * chat, passata la mezzanotte, che e' rimasta aperta ({@link CoachNudges}). Il minimo, e niente di misurato: la chiave,
     * lo sport, l'inizio, la seduta in programma dell'indirizzo. Quello che non e' credibile non si scrive, in silenzio -
     * uno sport che non si registra dal vivo, un inizio piu' vecchio di quanto vive la copia ({@link #OLDEST_START}) o nel
     * futuro: e' un promemoria, non un dato, e una pagina vera non lo manda.
     *
     * <p>L'inizio si riporta sull'orologio del server con l'«adesso» del telefono, come nel salvataggio
     * ({@link #MOST_CLOCK_ERROR}): un telefono avanti di tre ore diceva un inizio nel futuro. E <b>una chiave gia' salvata
     * non si segna</b>: un salvataggio riuscito con la risposta persa lascia la copia sul telefono, la pagina riaperta lo
     * ridice, e il giorno dopo il coach avrebbe scritto «hai ancora una registrazione aperta» di un allenamento gia' nello
     * storico (revisione, 15/11).
     *
     * @param phoneNowMs       l'«adesso» del telefono all'invio, o null: allora l'inizio si prende com'e'
     * @param plannedSessionId la seduta dell'indirizzo, o null: non verificata qui, chi la usa la cerca per atleta
     * @return se e' stata segnata
     */
    public boolean noteOpen(UUID userId, UUID key, String sport, long startedAtMs, Long phoneNowMs,
            UUID plannedSessionId, Instant now) {
        if (openRecordings == null || userId == null || key == null || sport == null) {
            return false;
        }
        Optional<SportType> live = LIVE_SPORTS.stream().filter(one -> one.id().equals(sport)).findFirst();
        Duration phoneBehind = phoneNowMs == null ? Duration.ZERO : Duration.between(Instant.ofEpochMilli(phoneNowMs), now);
        if (live.isEmpty() || phoneBehind.abs().compareTo(MOST_CLOCK_ERROR) > 0) {
            return false;
        }
        Instant startedAt = Instant.ofEpochMilli(startedAtMs).plus(phoneBehind);
        if (startedAt.isBefore(now.minus(OLDEST_START)) || startedAt.isAfter(now.plus(CLOCK_SKEW))
                || alreadySaved(userId, key).isPresent()) {
            return false;
        }
        openRecordings.note(userId, new app.myono.repository.OpenLiveRecordingRepository.Open(key, live.get().id(),
                plannedSessionId, startedAt));
        return true;
    }

    /** La registrazione con questa chiave non e' piu' aperta: salvata, o eliminata dal telefono. */
    public void forgetOpen(UUID userId, UUID key) {
        if (openRecordings != null && userId != null && key != null) {
            openRecordings.forget(userId, key);
        }
    }

    /** La seduta costruita passa il tetto del giorno, o la scrittura si ferma qui, senza salvare niente. */
    private void mayStart(UUID userId, WorkoutSession session) {
        String refused = starts == null ? null : starts.refusal(userId, session.rowsCopied());
        if (refused != null) {
            throw new StartRefused(Refusal.LIMIT);
        }
    }

    /**
     * Salva la corsa, se i numeri sono possibili: una seduta finita, e da li' l'allenamento dello storico
     * ({@link #saveChecked}).
     *
     * @param locale la lingua dell'atleta, per il nome della seduta («Corsa»)
     */
    public Saved save(UUID userId, LiveRun sent, Instant now, Locale locale) {
        return save(userId, sent, now, locale, null);
    }

    /**
     * Lo stesso, con il nome dello sport scritto dall'atleta («Motocross», 08/11): la seduta si chiama cosi' invece che con
     * lo sport. Il nome lo trova il controller sulla seduta di oggi che la corsa chiude, mai dal corpo del telefono.
     *
     * @param ownName il nome di «Altro sport», o null: allora lo sport, come sempre
     */
    public Saved save(UUID userId, LiveRun sent, Instant now, Locale locale, String ownName) {
        return save(userId, sent, now, locale, ownName, false);
    }

    /**
     * Lo stesso, per uno sport «Altro» che la lettura del nome dice misurato in distanza (15/11): i metri del GPS si
     * tengono, con il tetto di {@link #FASTEST_NAMED_MPS}. Che lo sia lo dice il controller dalla seduta dell'indirizzo,
     * cercata per atleta: mai il corpo del telefono.
     *
     * @param byDistance se il nome scritto e' di uno sport che si misura in distanza
     */
    public Saved save(UUID userId, LiveRun sent, Instant now, Locale locale, String ownName, boolean byDistance) {
        return save(userId, sent, now, locale, ownName, byDistance, null);
    }

    /**
     * Lo stesso, con il passo della corsa (13/12): dopo la seduta, la sua serie. Un passo che non torna si lascia
     * fuori e la corsa si salva lo stesso ({@link #trailSamples}).
     *
     * @param trail i metri della corsa secondo per secondo, o null
     */
    public Saved save(UUID userId, LiveRun sent, Instant now, Locale locale, String ownName, boolean byDistance,
            RunTrail trail) {
        return saveChecked(userId, sent, now, byDistance, run -> Optional.empty(),
                run -> write(userId, run, locale, ownName, trail));
    }

    /**
     * I numeri di una serie delle ripetute dal vivo, misurati sul telefono: tutti null per una serie non arrivata (STOP
     * prima). I metri null anche senza GPS.
     */
    public record StepMeasure(Integer timeS, Integer distanceM, Integer recoveryS, Integer rounds) {

        /** Una serie senza giri: le ripetute e le prove di prima della V273. */
        public StepMeasure(Integer timeS, Integer distanceM, Integer recoveryS) {
            this(timeS, distanceM, recoveryS, null);
        }
    }

    /**
     * Le ripetute dal vivo (lotto 2, 12/10): la corsa, con la scheda da cui e' partita, la sua impronta come l'ha vista la
     * pagina ({@link RunSteps#print}), un numero per serie, nell'ordine dei passi, e dal 26/12 il passo, come la corsa
     * ({@link RunTrail}), o null.
     */
    public record IntervalsRun(LiveRun run, UUID planId, String planPrint, List<StepMeasure> steps, RunTrail trail) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public IntervalsRun {
            steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
        }

        /** Senza il passo: le prove e le pagine di prima del 26/12. */
        public IntervalsRun(LiveRun run, UUID planId, String planPrint, List<StepMeasure> steps) {
            this(run, planId, planPrint, steps, null);
        }
    }

    /**
     * Salva le ripetute: i controlli della corsa, poi quelli delle serie, e la seduta con i blocchi della scheda e i numeri
     * del telefono serie per serie.
     *
     * <p>La scheda si legge di nuovo, dell'atleta ({@code findByIdAndUserId}): il telefono manda solo misure, e la forma
     * della seduta - i blocchi, le distanze, i recuperi previsti - la decide il server. Una scheda tolta o cambiata mentre si
     * correva non fa perdere la corsa: si salva con i totali e senza le serie (il nome della scheda, se c'e' ancora), perche'
     * un tempo sulla serie sbagliata sarebbe peggio di nessun tempo.
     */
    public Saved saveIntervals(UUID userId, IntervalsRun sent, Instant now, Locale locale) {
        if (sent == null || sent.planId() == null || sent.steps() == null || sent.steps().size() > RunSteps.MOST_STEPS
                || sent.steps().stream().anyMatch(java.util.Objects::isNull)) {
            return Saved.refused(Refusal.INVALID);
        }
        // Un nullo prima di contains: List.of(...).contains(null) lancia (src/main/java/CLAUDE.md).
        if (sent.run() != null && (sent.run().sport() == null || !RunSteps.SPORTS.contains(sent.run().sport()))) {
            return Saved.refused(Refusal.INVALID);
        }
        return saveChecked(userId, sent.run(), now, false, run -> checkSteps(run, sent.steps()),
                run -> writeIntervals(userId, run, sent, locale));
    }

    /**
     * Il cammino di ogni salvataggio: l'orologio del telefono riportato su quello del server, i controlli della corsa e
     * quelli in piu' ({@code extra}), la chiave gia' vista, e la scrittura.
     *
     * <p>Due transazioni e non una: se un altro invio con la stessa chiave arriva nello stesso istante, l'indice unico
     * rifiuta il secondo, e la seduta del primo si rilegge in una transazione nuova (quella fallita non legge piu'
     * niente).
     */
    private Saved saveChecked(UUID userId, LiveRun sent, Instant now, boolean namedByDistance,
            java.util.function.Function<LiveRun, Optional<Refusal>> extra,
            java.util.function.Function<LiveRun, UUID> writer) {
        if (sent == null || sent.phoneNow() == null || sent.startedAt() == null || sent.stoppedAt() == null) {
            return Saved.refused(Refusal.INVALID);
        }
        Duration phoneBehind = Duration.between(sent.phoneNow(), now);
        if (phoneBehind.abs().compareTo(MOST_CLOCK_ERROR) > 0) {
            return Saved.refused(Refusal.INVALID);
        }
        LiveRun run = sent.onTheServerClock(phoneBehind);
        Optional<Refusal> refused = check(run, now, namedByDistance);
        if (refused.isEmpty() || refused.get() == Refusal.IMPLAUSIBLE) {
            // Una serie che non torna e' INVALID e vince su una velocita' impossibile: il telefono non sa correggerla.
            Optional<Refusal> steps = extra.apply(run);
            refused = steps.isPresent() && (refused.isEmpty() || steps.get() == Refusal.INVALID) ? steps : refused;
        }
        if (refused.isPresent()) {
            return Saved.refused(refused.get());
        }
        Optional<UUID> already = alreadySaved(userId, run.key());
        if (already.isPresent()) {
            forgetOpen(userId, run.key());
            return Saved.as(already.get());
        }
        try {
            Saved saved = Saved.as(transactions.execute(status -> writer.apply(run)));
            // Salvata: non e' piu' un allenamento aperto (V234). Dopo il commit, e fuori dalla sua transazione: se questo
            // fallisse, l'allenamento resta salvato e il promemoria si toglie da solo fra 48 ore.
            forgetOpen(userId, run.key());
            return saved;
        } catch (StartRefused stopped) {
            return Saved.refused(stopped.why);
        } catch (DataIntegrityViolationException sameKeyAtOnce) {
            return alreadySaved(userId, run.key()).map(Saved::as).orElseThrow(() -> sameKeyAtOnce);
        }
    }

    /**
     * Se i numeri delle serie sono possibili, con la corsa intera: ognuno nei limiti della sua colonna, i metri solo se la
     * corsa ne ha, la somma dei tempi e dei recuperi dentro il tempo in movimento (due secondi per serie: il tempo e il
     * recupero si arrotondano ognuno, e il tempo in movimento si tronca) e quella dei metri dentro la distanza (un metro per
     * serie). La velocita' di una serie non si giudica qui: una troppo veloce perde i suoi metri
     * ({@link #credibleMeters}).
     */
    static Optional<Refusal> checkSteps(LiveRun run, List<StepMeasure> steps) {
        long seconds = 0;
        long meters = 0;
        for (StepMeasure step : steps) {
            boolean time = step.timeS() == null || step.timeS() >= 1 && step.timeS() <= LONGEST_REP_S;
            boolean distance = step.distanceM() == null || step.distanceM() >= 1 && step.distanceM() <= LONGEST_REP_M;
            boolean recovery = step.recoveryS() == null || step.recoveryS() >= 0 && step.recoveryS() <= LONGEST_RECOVERY_S;
            // Una serie non corsa non ha metri ne' recupero; i metri vogliono la distanza della corsa.
            boolean shape = step.timeS() != null || step.distanceM() == null && step.recoveryS() == null;
            boolean gps = step.distanceM() == null || run.distanceMeters() != null;
            boolean rounds = step.rounds() == null || step.rounds() >= 0 && step.rounds() <= 999;
            if (!time || !distance || !recovery || !shape || !gps || !rounds) {
                return Optional.of(Refusal.INVALID);
            }
            seconds += (step.timeS() == null ? 0 : step.timeS()) + (step.recoveryS() == null ? 0 : step.recoveryS());
            meters += step.distanceM() == null ? 0 : step.distanceM();
        }
        if (seconds > run.movingSeconds() + 2L * steps.size()
                || run.distanceMeters() != null && meters > run.distanceMeters() + steps.size()) {
            return Optional.of(Refusal.INVALID);
        }
        return Optional.empty();
    }

    private Optional<UUID> alreadySaved(UUID userId, UUID key) {
        return transactions.execute(status -> sessions.findByUserIdAndClientKey(userId, key).map(WorkoutSession::getId));
    }

    private UUID write(UUID userId, LiveRun run, Locale locale, String ownName, RunTrail trail) {
        String name = ownName != null && !ownName.isBlank() ? ownName : nameOf(run.sport(), locale);
        WorkoutSession session = WorkoutSession.recordedLive(ids.newId(), userId, run.sport(), name,
                new WorkoutSession.Live(run.startedAt(), run.stoppedAt(), run.movingSeconds(), run.distanceMeters(),
                        run.pauses(), run.key(), run.distanceTyped()));
        mayStart(userId, session);
        sessions.saveAndFlush(session);
        history.record(userId, session);
        log.info("Live {} workout {} saved for user {} (distance: {})", run.sport(), session.getId(), userId,
                run.distanceMeters() == null ? "none" : run.distanceTyped() ? "typed" : "GPS");
        writeTheTrail(userId, run, session, trail);
        return session.getId();
    }

    /**
     * The run's pace as the workout's series, through the one door every series takes ({@link TelemetryIntake}), for the run
     * and, from 26/12, the intervals: in the save's transaction, so the workout and its pace commit together. A trail that does not hold leaves a line and no
     * series; the run is saved all the same.
     */
    private void writeTheTrail(UUID userId, LiveRun run, WorkoutSession session, RunTrail trail) {
        if (trail == null || intake == null) {
            return;
        }
        Optional<List<app.myono.dto.ParsedSample>> samples = trailSamples(run, trail);
        if (samples.isEmpty()) {
            log.info("Live workout {} for user {}: its trail did not hold, saved without the pace", session.getId(), userId);
            return;
        }
        Optional<UUID> activity = activitySources.activityOf(userId, session.getId());
        if (activity.isEmpty()) {
            return;
        }
        TelemetryIntake.Result result = intake.acceptFromTheRun(userId, activity.get(), run.startedAt(),
                (int) Duration.between(run.startedAt(), run.stoppedAt()).toSeconds(), samples.get());
        log.info("Live workout {} for user {}: pace of {} points, {} ({} rows)", session.getId(), userId,
                samples.get().size(), result.outcome(), result.written());
    }

    /**
     * The trail as readings: the distance at every point, and the speed and pace over the last {@link #PACE_WINDOW_S}
     * seconds (null across a pause, under {@link #SHORTEST_PACE_S} seconds, or faster than the sport goes). Empty when the
     * trail does not hold: two lists of different lengths, more than {@link #MOST_TRAIL_POINTS}, seconds that do not rise
     * inside the run, metres that go down or pass the run's distance, or a run without GPS metres.
     */
    static Optional<List<app.myono.dto.ParsedSample>> trailSamples(LiveRun run, RunTrail trail) {
        List<Integer> seconds = trail.seconds();
        List<Integer> meters = trail.meters();
        if (seconds == null || meters == null || seconds.size() != meters.size() || seconds.size() < 2
                || seconds.size() > MOST_TRAIL_POINTS || run.distanceMeters() == null || run.distanceTyped()
                || seconds.contains(null) || meters.contains(null)) {
            return Optional.empty();
        }
        long elapsed = Duration.between(run.startedAt(), run.stoppedAt()).toSeconds();
        double most = run.distanceMeters() * (1 + TRAIL_OVER_SHARE) + TRAIL_SLACK_M;
        for (int i = 0; i < seconds.size(); i++) {
            boolean rises = i == 0 ? seconds.get(0) >= 0 : seconds.get(i) > seconds.get(i - 1);
            boolean onward = i == 0 ? meters.get(0) >= 0 : meters.get(i) >= meters.get(i - 1);
            if (!rises || !onward || seconds.get(i) > elapsed + 5 || meters.get(i) > most) {
                return Optional.empty();
            }
        }
        double fastest = run.sport() == SportType.CYCLING ? FASTEST_MOMENT_RIDE_MPS : FASTEST_MOMENT_RUN_MPS;
        boolean paced = !TIME_ONLY.contains(run.sport());
        List<app.myono.dto.ParsedSample> samples = new java.util.ArrayList<>(seconds.size());
        int from = 0;
        for (int i = 0; i < seconds.size(); i++) {
            while (seconds.get(i) - seconds.get(from) > PACE_WINDOW_S) {
                from++;
            }
            int span = seconds.get(i) - seconds.get(from);
            boolean paused = i > 0 && seconds.get(i) - seconds.get(i - 1) > PACE_WINDOW_S;
            Double speed = paused || span < SHORTEST_PACE_S ? null : (meters.get(i) - meters.get(from)) / (double) span;
            if (speed != null && speed > fastest) {
                speed = null;
            }
            Float speedMs = speed == null ? null : speed.floatValue();
            Float pace = speed == null || !paced || speed < 0.3 ? null : (float) (1000 / speed);
            samples.add(new app.myono.dto.ParsedSample(run.startedAt().plusSeconds(seconds.get(i)), null, speedMs, pace,
                    null, null, null, meters.get(i).floatValue(), null, null, null));
        }
        return Optional.of(samples);
    }

    /**
     * Le ripetute salvate: la seduta dal vivo con il nome e l'id della scheda, i suoi blocchi e i numeri del telefono serie
     * per serie, quando la scheda e' ancora quella della pagina (la stessa impronta, lo stesso numero di serie); altrimenti
     * i soli totali.
     */
    private UUID writeIntervals(UUID userId, LiveRun run, IntervalsRun sent, Locale locale) {
        Optional<TrainingPlan> plan = plans.findByIdAndUserId(sent.planId(), userId);
        Optional<RunSteps> steps = plan.flatMap(RunSteps::of)
                .filter(now -> now.print().equals(sent.planPrint()) && now.steps().size() == sent.steps().size());
        // Lo sport della scheda quando le serie sono sue: quello del corpo e' del telefono (scan del lotto 2).
        WorkoutSession session = WorkoutSession.recordedLive(ids.newId(), userId,
                steps.isPresent() ? plan.get().getSport() : run.sport(),
                plan.map(TrainingPlan::getName).orElseGet(() -> nameOf(run.sport(), locale)),
                plan.map(TrainingPlan::getId).orElse(null),
                new WorkoutSession.Live(run.startedAt(), run.stoppedAt(), run.movingSeconds(), run.distanceMeters(),
                        run.pauses(), run.key(), run.distanceTyped()));
        if (steps.isPresent()) {
            session.copyBlocksFrom(plan.get(), ids::newId);
            int index = 0;
            for (WorkoutBlockLog block : session.getBlocks()) {
                for (WorkoutBlockRep rep : block.getReps()) {
                    RunSteps.Role role = steps.get().steps().get(index).role();
                    StepMeasure measure = sent.steps().get(index++);
                    rep.measuredByPhone(measure.timeS(), credibleMeters(measure), measure.recoveryS());
                    // I giri di un AMRAP (V273): sulla finestra e sui blocchi del giro, che la pagina manda con lo stesso numero.
                    // Altrove un numero mandato a mano non si scrive: la forma della seduta la decide il server.
                    if (measure.rounds() != null && (role == RunSteps.Role.AMRAP || role == RunSteps.Role.ROUND)) {
                        rep.roundsDone(measure.rounds());
                    }
                }
            }
        }
        mayStart(userId, session);
        sessions.saveAndFlush(session);
        history.record(userId, session);
        // A plan's running test, the test alone (16/12): its one set's time and metres are the result of the day's test.
        if (steps.isPresent() && PlannedSessionCards.isRunTest(plan.get().getFromWorkout())
                && steps.get().steps().size() == 1 && sent.steps().get(0).timeS() != null) {
            Integer metres = steps.get().steps().get(0).distanceM();
            events.publishEvent(new app.myono.event.RunTestRecorded(userId, run.startedAt(), sent.steps().get(0).timeS(),
                    metres == null ? 0 : metres));
        }
        log.info("Live intervals {} saved for user {} ({}, distance: {})", session.getId(), userId,
                steps.isPresent() ? "with the sets" : "totals only", run.distanceMeters() == null ? "none" : "GPS");
        // The pace, as the run's (26/12): a block workout recorded in Myono had its sets and no pace chart.
        writeTheTrail(userId, run, session, sent.trail());
        return session.getId();
    }

    /** I metri di una serie, o null quando sono piu' veloci di {@link #FASTEST_REP_MPS}: il GPS largo, non l'atleta. */
    static Integer credibleMeters(StepMeasure step) {
        return step.distanceM() == null || step.timeS() == null
                || step.distanceM() / (double) step.timeS() > FASTEST_REP_MPS ? null : step.distanceM();
    }

    /**
     * Il nome della seduta: lo sport come lo dicono le pastiglie della pagina («Corsa», «Trail», «Bici»), nella lingua
     * dell'atleta. Anche quando si parte dalla seduta di oggi: la chiude lo sport del giorno, e un orologio che si unisce
     * tiene il suo titolo.
     */
    private String nameOf(SportType sport, Locale locale) {
        return messages.getMessage("live.sport." + sport.id().toLowerCase(Locale.ROOT), null, sport.id(), locale);
    }

    /**
     * Se i numeri sono possibili. Ogni controllo ha il suo perche' nella costante che usa; la velocita' per ultima, perche'
     * e' la sola che il telefono sa correggere (salvando senza la distanza).
     */
    static Optional<Refusal> check(LiveRun run, Instant now) {
        return check(run, now, false);
    }

    /**
     * Lo stesso, sapendo se «Altro sport» si misura in distanza ({@link #TIME_ONLY}). A tempo, dei metri non sono
     * possibili per lo sport: e' {@code IMPLAUSIBLE}, il rifiuto che il telefono sa correggere salvando senza distanza -
     * una pagina che ha misurato i km di un nome che il server non legge (piu') in distanza non perde l'allenamento. Fino
     * al 15/11 era {@code INVALID}: nessuna pagina vera li mandava.
     *
     * @param namedByDistance se lo sport «Altro» della corsa si misura in distanza; per gli altri sport non conta
     */
    static Optional<Refusal> check(LiveRun run, Instant now, boolean namedByDistance) {
        // Gli sport delle ripetute dal vivo contano anche loro: l'Hyrox (03/12) si esegue solo da una scheda, e non ha
        // un'attività libera dal vivo (LIVE_SPORTS, «Scegli la scheda»).
        if (run == null || run.key() == null || run.sport() == null
                || !(LIVE_SPORTS.contains(run.sport()) || RunSteps.SPORTS.contains(run.sport()))
                || run.startedAt() == null || run.stoppedAt() == null) {
            return Optional.of(Refusal.INVALID);
        }
        Duration elapsed = Duration.between(run.startedAt(), run.stoppedAt());
        boolean times = run.movingSeconds() >= SHORTEST_MOVING_S && run.movingSeconds() <= LONGEST_MOVING_S
                && elapsed.toSeconds() >= run.movingSeconds() && elapsed.compareTo(LONGEST_ELAPSED) <= 0
                && !run.startedAt().isBefore(now.minus(OLDEST_START)) && !run.stoppedAt().isAfter(now.plus(CLOCK_SKEW));
        // Km scritti a mano vogliono dei km: una regola sola, qui (scan del lotto 1b; era un 400 nel controller e il segno
        // tolto in silenzio nel salvataggio).
        boolean counts = run.pauses() >= 0 && run.pauses() <= MOST_PAUSES
                && (run.distanceMeters() == null
                        || run.distanceMeters() >= 1 && run.distanceMeters() <= LONGEST_DISTANCE_M)
                && !(run.distanceTyped() && run.distanceMeters() == null);
        if (!times || !counts) {
            return Optional.of(Refusal.INVALID);
        }
        if (run.distanceMeters() != null) {
            boolean named = TIME_ONLY.contains(run.sport());
            if (named && !namedByDistance) {
                // Uno sport a tempo non ha metri: si salva senza.
                return Optional.of(Refusal.IMPLAUSIBLE);
            }
            double metersPerSecond = run.distanceMeters() / (double) run.movingSeconds();
            double fastest = named ? FASTEST_NAMED_MPS
                    : run.sport() == SportType.CYCLING ? FASTEST_RIDE_MPS : FASTEST_RUN_MPS;
            if (metersPerSecond > fastest) {
                return Optional.of(Refusal.IMPLAUSIBLE);
            }
        }
        return Optional.empty();
    }
}
