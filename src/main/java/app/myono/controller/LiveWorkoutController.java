package app.myono.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletRequest;

import app.myono.dto.PlannedSessionView;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LiveWorkoutService;
import app.myono.service.PlannedSessionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.WorkoutSessionService;
import app.myono.util.RateLimiter;

/**
 * Le sedute registrate dal vivo (lotto 1 dei moduli in esecuzione, 10/10): «Scegli la scheda» (dal 23/10, al posto di
 * «Che allenamento fai?»), la corsa a schermo intero, e il salvataggio con «Salva allenamento».
 * docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md.
 *
 * <p>La corsa vive sul telefono (static/js/run.js): il tempo, il GPS e la distanza si misurano li', e la posizione non
 * arriva mai qui. Il server disegna la pagina e riceve, una volta sola, i numeri finali.
 */
@Controller
public class LiveWorkoutController {

    private static final Logger log = LoggerFactory.getLogger(LiveWorkoutController.class);

    /**
     * Il corpo di un salvataggio: sette numeri e una chiave stanno in duecento byte, e dal 13/12 il passo della corsa,
     * al più {@code LiveWorkoutService.MOST_TRAIL_POINTS} coppie di interi da una dozzina di byte, sotto i diciotto KiB;
     * trentadue sono il tetto.
     */
    static final int MOST_BYTES = 32_768;

    /**
     * Il corpo delle ripetute (lotto 2): i numeri della corsa e quattro per serie, al piu' {@code RunSteps.MOST_STEPS} serie -
     * duecento serie da una quarantina di byte stanno in otto KiB - e dal 26/12 il passo, come la corsa, sotto i diciotto:
     * quarantotto sono il tetto (sedici fino al 26/12).
     */
    static final int MOST_INTERVALS_BYTES = 49_152;

    /** Dieci salvataggi in dieci minuti per atleta: un doppio tocco e qualche riprova, non un ciclo. */
    static final int SAVES_PER_WINDOW = 10;
    static final Duration SAVE_WINDOW = Duration.ofMinutes(10);

    /**
     * E venti in un giorno. Dieci ogni dieci minuti sarebbero 1.440 allenamenti al giorno, per sempre, e ognuno fa
     * riscrivere a pagamento i pareri della home alla visita dopo (revisione di sicurezza del lotto 1). Venti sono
     * piu' di quanti ne faccia chiunque, con le riprove.
     */
    static final int SAVES_PER_DAY = 20;

    /**
     * Il gettone ha il secchio suo: la pagina lo chiede ogni dieci minuti mentre si corre, e un rifiuto sull'uno non
     * deve fermare l'altro.
     */
    static final int TOKENS_PER_WINDOW = 10;

    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final PlannedSessionService planned;
    private final LiveWorkoutService live;
    private final TrainingPlanService plans;
    private final WorkoutSessionService sessions;
    private final RateLimiter rateLimiter;
    /** Il GPS spento in «I tuoi consensi» (23/10): la corsa e le ripetute misurano solo il tempo. */
    private final app.myono.service.HealthConsentService consents;
    private app.myono.service.MuscleWork muscles;
    private app.myono.service.PlanAsText planText;
    private app.myono.service.ScheduleVisionService vision;
    /**
     * Il lettore del corpo, severo: un salvataggio porta quello che la pagina manda, e niente di diverso. L'ObjectMapper
     * di Spring Boot ignora i campi sconosciuti, prende {@code 12.9} per {@code 12}, un {@code null} per zero e la seconda
     * di due chiavi uguali; qui ognuna di queste e' un 400 (revisione di sicurezza del lotto 1). Suo e non quello di
     * Spring, perche' le regole di un corpo che arriva da un telefono non devono cambiare quelle di tutta l'applicazione.
     */
    static final ObjectReader RUN_READER = strictReaderFor(RunBody.class);

    /** Il lettore delle ripetute (lotto 2), severo come quello della corsa. */
    static final ObjectReader INTERVALS_READER = strictReaderFor(IntervalsBody.class);

    /**
     * Il corpo delle ripetute di prima del 26/12, senza il passo, con lo stesso lettore severo: lo manda una pagina aperta prima
     * del rilascio, con le ripetute a metà. Da togliere quando una copia sul telefono di prima non può più esistere - 48 ore
     * dopo il deploy, {@link LiveWorkoutService#OLDEST_START} - e il registro non mostra più la riga di {@link #parseIntervals},
     * come dice OPERAZIONI.md. Fino al 26/12 era il corpo di prima della V273, senza i giri, tolto come diceva lì.
     */
    private static final ObjectReader INTERVALS_READER_BEFORE = strictReaderFor(IntervalsBodyBefore.class);

    /**
     * Il corpo senza il passo della corsa, con lo stesso lettore: lo manda una pagina aperta prima del rilascio del 13/12,
     * con una corsa a metà. Da togliere quando una copia sul telefono di prima non può più esistere - 48 ore dopo il
     * deploy, {@link LiveWorkoutService#OLDEST_START} - e il registro non mostra più la riga di {@link #parse}, come dice
     * OPERAZIONI.md. Fino al 13/12 era il corpo del lotto 1, senza il segno dei km a mano.
     */
    private static final ObjectReader RUN_READER_BEFORE = strictReaderFor(RunBodyBefore.class);

    private static ObjectReader strictReaderFor(Class<?> type) {
        return JsonMapper.builder()
                .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                // In Jackson 3 the enum rule has its own family (18/10): the same rule, a number is not a sport.
                .enable(tools.jackson.databind.cfg.EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .build().readerFor(type);
    }

    public LiveWorkoutController(CurrentUserProvider currentUser, CurrentAthlete athlete, PlannedSessionService planned,
            LiveWorkoutService live, TrainingPlanService plans, WorkoutSessionService sessions, RateLimiter rateLimiter,
            app.myono.service.HealthConsentService consents) {
        this.consents = consents;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.planned = planned;
        this.live = live;
        this.plans = plans;
        this.sessions = sessions;
        this.rateLimiter = rateLimiter;
    }

    /**
     * «Avvia un'attività» and «Scegli la scheda» (14/12, Luca: «Le discipline devono venire scelte. In una pagina con i box
     * con le immagini non con scelta in alto»): without {@code sport} the discipline tiles, with it only that discipline's
     * free activity and schedules ({@link StartChoice}), today's session on top of both. A single discipline (the gym menu
     * entry) skips the tiles.
     *
     * @param sport  the discipline to open, from a tile or from «Inizia l'attività» on the home ({@link #startsOf})
     * @param schede {@code palestra} or {@code altre}, from the two menu entries (06/11): only that entry's disciplines
     */
    @GetMapping("/allenamento")
    public String choose(@RequestParam(name = "sport", required = false) String sport,
            @RequestParam(name = "schede", required = false) String schede, Model model) {
        UUID userId = currentUser.get().id();
        app.myono.dto.AthleteNow now = athlete.now();
        StartChoice.Scope scope = StartChoice.Scope.of(schede);
        PlannedSessionView today = planned.plannedFor(userId, now.today()).stream()
                .filter(PlannedSessionView::isOpen).filter(session -> session.kind() != SessionKind.REST)
                .filter(session -> scope.showsToday(session.sport()))
                .findFirst().orElse(null);
        // Con la cornice di ogni pagina, la barra in alto con il logo e il menu (Luca, 24/10: «deve esserci l'header con il
        // logo e il menù»; era a schermo intero come la corsa), ma senza il pie' di pagina: «Il footer non si deve vedere».
        model.addAttribute("footerHidden", true);
        model.addAttribute("draftOwner", draftOwnerOf(userId));
        model.addAttribute("todaySession", today);
        // Con il GPS spento in «I tuoi consensi» l'attivita' libera misura solo il tempo, e la sua carta lo dice.
        model.addAttribute("gpsOff", consents.locationOff(userId));
        // «Schede palestra» e «Altre discipline» del menu (06/11): la stessa pagina, con le sole discipline della voce.
        StartChoice choice = StartChoice.of(plans.library(userId), sessions.lastDoneByPlan(userId), now, today, sport, scope);
        model.addAttribute("choice", choice);
        // Without a discipline the page is the tiles of «Avvia un'attività» (14/12); with one, only its schedules.
        model.addAttribute("pickSport", sport == null && !choice.single());
        model.addAttribute("startScope", scope);
        model.addAttribute("cardMuscles", musclesOf(choice));
        model.addAttribute("shareTexts", shareTextsOf(choice));
        // «Importa da foto o screen» only where the photos of a schedule can be read (27/12).
        model.addAttribute("scanAvailable", vision != null && vision.isAvailable());
        if (today != null) {
            // La foto della disciplina, come la carta di oggi della home e dallo stesso mazzo: lo stesso giorno, la stessa.
            String photo = today.photo(null);
            model.addAttribute("todayPhoto", photo);
            model.addAttribute("todayVariant", photo == null ? null : new app.myono.dto.PhotoDeck(userId, now.today(),
                    athlete.profile().map(app.myono.dto.AthleteProfile::sex).orElse(null)).next(photo));
        }
        return "training/start";
    }

    /** The muscles of the saved cards; without it (the tests that build the controller by hand) the cards show none. */
    @org.springframework.beans.factory.annotation.Autowired
    void setMuscles(app.myono.service.MuscleWork muscles) {
        this.muscles = muscles;
    }

    /** Each schedule in words, for its share button; without it (the tests that build the controller by hand) no button. */
    @org.springframework.beans.factory.annotation.Autowired
    void setPlanText(app.myono.service.PlanAsText planText, app.myono.service.ScheduleVisionService vision) {
        this.planText = planText;
        this.vision = vision;
    }

    /**
     * Each schedule of the opened discipline in plain words, by id (27/12, the share button of mock B): written once here,
     * from the schedules the page already read, so the phone shares what the server wrote.
     */
    private Map<UUID, String> shareTextsOf(StartChoice choice) {
        if (planText == null || choice.disciplines().isEmpty()) {
            return Map.of();
        }
        java.util.Locale locale = LocaleContextHolder.getLocale();
        Map<UUID, String> texts = new java.util.HashMap<>();
        for (StartChoice.Option option : choice.opened().plans()) {
            texts.put(option.plan().id(), planText.of(option.plan(), locale));
        }
        return texts;
    }

    /**
     * The muscles each saved gym card works, done whole, by card id (21/12, Luca: «Ogni scheda memorizzata deve mostrare
     * silouette dei muscoli allenati»): only for the gym, and empty on the tiles.
     */
    private Map<UUID, app.myono.dto.MuscleMap> musclesOf(StartChoice choice) {
        if (muscles == null || choice.disciplines().isEmpty() || choice.opened().sport() != SportType.STRENGTH) {
            return Map.of();
        }
        return muscles.ofPlans(currentUser.get().id(), choice.opened().plans().stream().map(StartChoice.Option::plan).toList());
    }

    /**
     * Le sedute di oggi che «Inizia» apre dalla carta della home (lotto 1b, Luca 10/10), con il loro indirizzo: per ogni
     * sport della corsa quella di {@link PlannedSessionService#closedByALiveRun}, se e' una corsa libera - non di qualita',
     * che senza una scheda non ha le serie da correre (con la scheda la apre il modulo della carta, che porta alle ripetute
     * dal vivo), ne' una gara. Il ritorno e' la home ({@code da=home}). Dalle sedute di oggi, dopo che «Inizia» ha portato a oggi
     * quella scelta ({@link PlannedSessionController#start}).
     */
    static Map<UUID, String> liveStartsOf(List<PlannedSessionView> today) {
        Map<UUID, String> starts = new java.util.LinkedHashMap<>();
        for (SportType sport : LiveWorkoutService.LIVE_SPORTS) {
            PlannedSessionService.closedByALiveRun(today, sport)
                    .filter(found -> found.kind() != SessionKind.QUALITY && found.kind() != SessionKind.RACE)
                    .ifPresent(found -> starts.put(found.id(),
                            "/allenamento/corsa?sport=" + found.sport().id() + "&seduta=" + found.id() + "&da=home"));
        }
        return starts;
    }

    /**
     * Dove porta «Inizia l'attivita'» una seduta senza scheda ({@link PlannedSessionController#start}; Luca, 11/10: «apre direttamente l'attivita' programmata, se non
     * c'e' programma correlato apre la sezione di selezione»): una corsa, un trail o una bici libera la corsa dal vivo
     * ({@link #liveStartsOf}); una seduta senza scheda di uno sport delle schede - palestra, nuoto, Hyrox... - «Scegli la
     * scheda» aperta su quello sport (dal 23/10; erano le schede di quello sport, una pagina che non c'e' piu'). Una seduta
     * con la sua scheda non sta qui: la esegue il modulo della carta («Esegui», che per un'attivita' di corsa o di trail apre
     * le ripetute dal vivo, lotto 2). Niente su una gara, e niente su una corsa di qualita' senza scheda: non ha le serie.
     */
    static Map<UUID, String> startsOf(List<PlannedSessionView> today) {
        Map<UUID, String> starts = liveStartsOf(today);
        for (PlannedSessionView session : today) {
            if (session.isOpen() && !session.hasPlan() && session.kind() != SessionKind.RACE
                    && !LiveWorkoutService.LIVE_SPORTS.contains(session.sport())
                    && SportType.forSchedules().contains(session.sport())) {
                starts.put(session.id(), "/allenamento?sport=" + session.sport().id());
            }
        }
        return starts;
    }

    /**
     * La corsa, a schermo intero (niente barre: {@code fullScreen}). Lo sport che non si registra dal vivo e' la corsa; la
     * seduta, se e' quella di oggi che la corsa chiude ({@link PlannedSessionService#closedByALiveRun}) - o quella di
     * ieri, se e' ancora aperta: un allenamento iniziato ieri e non ancora salvato ({@link #sessionOf}) -, da' il nome e
     * il bersaglio - i metri o i minuti.
     *
     * @param da {@code home} quando si parte da «Inizia» sulla home: la X e «Elimina» tornano li'; ogni altro valore, o
     *           nessuno, torna a «Scegli la scheda». Un valore chiuso, mai un indirizzo: un parametro che porta un
     *           indirizzo sarebbe un rimando verso qualunque sito
     */
    @GetMapping("/allenamento/corsa")
    public String run(@RequestParam(name = "sport", required = false) String sport,
            @RequestParam(name = "seduta", required = false) UUID seduta,
            @RequestParam(name = "da", required = false) String da, Model model) {
        UUID userId = currentUser.get().id();
        SportType chosen = LiveWorkoutService.LIVE_SPORTS.stream().filter(live -> live.id().equals(sport)).findFirst()
                .orElse(SportType.RUNNING);
        // La seduta dell'indirizzo, fra quelle di oggi; e se non e' li', fra quelle di ieri ancora aperte (15/11, Luca:
        // «Accetta la seduta di ieri se è ancora aperta»): un allenamento iniziato ieri e ancora da salvare torna con la
        // sua seduta, il suo nome e il suo bersaglio.
        LocalDate today = athlete.now().today();
        Optional<PlannedSessionView> session = seduta == null ? Optional.empty()
                : sessionOf(userId, today, chosen, seduta).or(() -> sessionOf(userId, today.minusDays(1), chosen, seduta));
        model.addAttribute("leaveUrl", "home".equals(da) ? "/dashboard" : "/allenamento");
        model.addAttribute("fullScreen", true);
        model.addAttribute("draftOwner", draftOwnerOf(userId));
        model.addAttribute("runSport", chosen);
        model.addAttribute("runSession", session.orElse(null));
        model.addAttribute("targetMeters", session.map(PlannedSessionView::distanceKm)
                .map(km -> km.multiply(BigDecimal.valueOf(1000)).intValue()).orElse(null));
        model.addAttribute("targetSeconds", session.filter(found -> found.distanceKm() == null)
                .map(PlannedSessionView::durationMin).map(minutes -> minutes * 60).orElse(null));
        // «Altro sport» si misura a tempo (08/11): niente GPS, come con la posizione spenta nei consensi, e la pagina lo dice
        // a modo suo (data-time-only). Tranne quando la lettura del nome della sua seduta dice che si misura in distanza
        // (15/11: la mountain bike, lo sci di fondo, il kayak; non gli sport a motore): allora il GPS e' quello della corsa, con i km e la velocita' al posto del passo.
        boolean named = LiveWorkoutService.TIME_ONLY.contains(chosen);
        boolean ownName = named && session.map(PlannedSessionView::ownName).isPresent();
        boolean byDistance = ownName && planned.measuredByDistance(userId, session.get().id());
        boolean timeOnly = named && !byDistance;
        boolean locationOff = consents.locationOff(userId);
        model.addAttribute("byDistance", byDistance);
        model.addAttribute("timeOnly", timeOnly);
        model.addAttribute("gpsOff", timeOnly || locationOff);
        // Il GPS spento dai consensi, detto a parte: gpsOff e' vero anche per uno sport a tempo, e una registrazione nata
        // in distanza che si riapre su una pagina a tempo deve sapere quale dei due e' (run.js, drawnFor).
        model.addAttribute("locationOff", locationOff);
        // Un nome non ancora letto: la lettura e' partita adesso, in sottofondo, e arriva in pochi secondi. La pagina puo'
        // richiederlo prima di START (data-measure-url, qualche volta e basta); senza un nome, con un nome gia' letto
        // «non in distanza», o con il GPS spento dai consensi, non c'e' niente da aspettare.
        model.addAttribute("measurePending", ownName && !byDistance && !locationOff
                && planned.sportNameUnread(userId, session.get().id()));
        // I tetti del salvataggio, per dire prima dell'invio che una registrazione dimenticata aperta non si salva: i
        // numeri di LiveWorkoutService, da qui alla pagina e alla sua frase, e in nessun altro posto.
        model.addAttribute("longestMovingS", LiveWorkoutService.LONGEST_MOVING_S);
        model.addAttribute("longestElapsedS", LiveWorkoutService.LONGEST_ELAPSED.toSeconds());
        return "training/live-run";
    }

    /**
     * La seduta {@code seduta} fra quelle di un giorno dell'atleta, se la pagina dal vivo di questo sport la puo' portare:
     * ancora da fare, e quella che l'allenamento chiude. Per «Altro sport» (08/11) e' lei per id - due nello stesso giorno,
     * «Motocross» e «Vela», sono due sport diversi, e la prima non e' l'altra; per gli altri e' la prima ancora da fare
     * del suo sport ({@link PlannedSessionService#closedByALiveRun}). Le sedute sono quelle di {@code plannedFor}, lette
     * per atleta: l'id di un altro non e' fra loro.
     */
    private Optional<PlannedSessionView> sessionOf(UUID userId, LocalDate day, SportType chosen, UUID seduta) {
        List<PlannedSessionView> thatDay = planned.plannedFor(userId, day);
        return LiveWorkoutService.TIME_ONLY.contains(chosen)
                ? thatDay.stream().filter(candidate -> candidate.isOpen() && candidate.sport() == chosen
                        && candidate.id().equals(seduta)).findFirst()
                : PlannedSessionService.closedByALiveRun(thatDay, chosen).filter(candidate -> candidate.id().equals(seduta));
    }

    /**
     * Le ripetute dal vivo (lotto 2, 12/10; mock 2a-2f di Luca): un'attivita' di corsa o di trail a blocchi, eseguita col GPS
     * del telefono, una serie alla volta. Ci si arriva da «Esegui» sulla scheda (anche aperta da «Scegli la scheda») o da
     * «Inizia l'attivita'» sulla carta di oggi; una scheda che non si corre dal vivo - di un altro, di un altro sport, vuota - torna alla
     * scheda, e senza una scheda si torna a sceglierla, sulla corsa. Solo lettura: la seduta nasce con «Salva allenamento».
     *
     * @param scheda la scheda da correre, dell'atleta ({@link TrainingPlanService#liveIntervals})
     * @param da     {@code home} quando si parte dalla home: la X e «Elimina» tornano li'; altrimenti alla scheda (fino al
     *               26/10 {@code allenamento} tornava a «Scegli la scheda», da INIZIA: ora da li' si entra nella scheda)
     */
    @GetMapping("/allenamento/ripetute")
    public String intervals(@RequestParam(name = "scheda", required = false) UUID scheda,
            @RequestParam(name = "da", required = false) String da, Model model) {
        if (scheda == null) {
            return "redirect:/allenamento?sport=" + SportType.RUNNING.id();
        }
        UUID userId = currentUser.get().id();
        Optional<app.myono.dto.LiveIntervals> intervals = plans.liveIntervals(userId, scheda);
        if (intervals.isEmpty()) {
            return "redirect:/plans/" + scheda;
        }
        model.addAttribute("leaveUrl", "home".equals(da) ? "/dashboard" : "/plans/" + scheda);
        model.addAttribute("fullScreen", true);
        model.addAttribute("draftOwner", draftOwnerOf(userId));
        model.addAttribute("intervals", intervals.get());
        model.addAttribute("gpsOff", consents.locationOff(userId));
        return "training/live-intervals";
    }

    /**
     * Il corpo di «Salva allenamento». Gli istanti in millisecondi, come li conta il telefono ({@code Date.now()}); solo
     * interi. Tutti i campi ci sono, anche la distanza ({@code null} senza GPS).
     *
     * @param sentAt l'«adesso» del telefono all'invio: il server riporta gli istanti sul suo orologio
     * @param owner  l'impronta dell'atleta che ha fatto la corsa ({@link #draftOwnerOf}), scritta dalla pagina quando e'
     *               nata: su un browser condiviso un'altra atleta puo' essere entrata da un'altra scheda, e la sessione e'
     *               la sua (revisione di sicurezza del lotto 1)
     * @param distanceTyped se {@code distanceMeters} l'ha scritta l'atleta: i km del tapis roulant, dei rulli, della
     *               cyclette, in una corsa senza GPS (lotto 1b, 10/10). Il server non sa se il GPS c'era: controlla i km
     *               come gli altri, e la seduta li dice scritti a mano
     * @param trailSeconds i secondi da START di ogni punto del passo (13/12), o null
     * @param trailMeters  i metri fatti a ogni punto, o null: mai una coordinata
     */
    record RunBody(UUID key, String sport, long startedAt, long stoppedAt, int movingSeconds, Integer distanceMeters,
            int pauses, long sentAt, String owner, boolean distanceTyped, int[] trailSeconds, int[] trailMeters) {

        /** Copies of the arrays: the record keeps what it read. */
        RunBody {
            trailSeconds = trailSeconds == null ? null : trailSeconds.clone();
            trailMeters = trailMeters == null ? null : trailMeters.clone();
        }

        @Override
        public int[] trailSeconds() {
            return trailSeconds == null ? null : trailSeconds.clone();
        }

        @Override
        public int[] trailMeters() {
            return trailMeters == null ? null : trailMeters.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof RunBody body && java.util.Objects.equals(key, body.key) && sport.equals(body.sport)
                    && startedAt == body.startedAt && stoppedAt == body.stoppedAt && movingSeconds == body.movingSeconds
                    && java.util.Objects.equals(distanceMeters, body.distanceMeters) && pauses == body.pauses
                    && sentAt == body.sentAt && java.util.Objects.equals(owner, body.owner)
                    && distanceTyped == body.distanceTyped && java.util.Arrays.equals(trailSeconds, body.trailSeconds)
                    && java.util.Arrays.equals(trailMeters, body.trailMeters);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(key, sport, startedAt, stoppedAt, movingSeconds, distanceMeters, pauses, sentAt,
                    owner, distanceTyped, java.util.Arrays.hashCode(trailSeconds), java.util.Arrays.hashCode(trailMeters));
        }

        @Override
        public String toString() {
            return "RunBody[" + sport + ", " + (trailSeconds == null ? 0 : trailSeconds.length) + " points]";
        }
    }

    /** Il corpo di prima del 13/12, letto da {@link #RUN_READER_BEFORE}: una corsa senza il passo. */
    record RunBodyBefore(UUID key, String sport, long startedAt, long stoppedAt, int movingSeconds,
            Integer distanceMeters, int pauses, long sentAt, String owner, boolean distanceTyped) {

        RunBody withoutTrail() {
            return new RunBody(key, sport, startedAt, stoppedAt, movingSeconds, distanceMeters, pauses, sentAt, owner,
                    distanceTyped, null, null);
        }
    }

    /**
     * «Salva allenamento»: i numeri della corsa, controllati da {@link LiveWorkoutService}. Risponde con la seduta da
     * aprire; 422 {@code IMPLAUSIBLE} quando la distanza non e' possibile per lo sport (il telefono offre di salvare
     * senza), 409 {@code OWNER} quando la corsa e' di un altro atleta, 400 per un corpo che una pagina vera non manda, 413
     * oltre {@value #MOST_BYTES} byte, 429 oltre il tetto.
     *
     * <p>La strada del corpo, dell'impronta e delle risposte e' quella di tutti i salvataggi dal vivo ({@link #saveFrom}).
     */
    @PostMapping("/api/allenamento/corsa")
    @ResponseBody
    public ResponseEntity<Map<String, String>> save(HttpServletRequest request) throws IOException {
        return saveFrom(request, MOST_BYTES, (userId, body) -> parse(body)
                .map(parsed -> new Sent(parsed.owner(), () -> runOf(parsed)
                        .map(run -> {
                            String seduta = request.getParameter("seduta");
                            String ownName = ownNameOf(userId, run.sport(), seduta);
                            // La distanza di «Altro sport» la decide il server, dalla seduta dell'indirizzo (15/11).
                            UUID id = ownName == null ? null : sessionIdOf(seduta);
                            boolean byDistance = id != null && planned.measuredByDistance(userId, id);
                            return live.save(userId, run, Instant.now(), LocaleContextHolder.getLocale(), ownName,
                                    byDistance, trailOf(parsed));
                        }))));
    }

    /**
     * Il nome di «Altro sport» per la seduta che si salva (08/11), scritto dall'atleta in «Nuova seduta» o in «Scegli la
     * scheda»: quello della seduta che la pagina porta nell'indirizzo di salvataggio ({@code ?seduta=}), cercata per id fra
     * quelle dell'atleta - anche dopo mezzanotte -, o senza di lei quello della prima di oggi. Mai dal corpo del telefono,
     * che resta quello di sempre; null per ogni altro sport, e senza una seduta («Altro sport», come la pastiglia).
     */
    private String ownNameOf(UUID userId, SportType sport, String seduta) {
        if (!LiveWorkoutService.TIME_ONLY.contains(sport)) {
            return null;
        }
        UUID id = sessionIdOf(seduta);
        if (id != null) {
            return planned.ownNameOf(userId, id);
        }
        return PlannedSessionService.closedByALiveRun(planned.plannedFor(userId, athlete.now().today()), sport)
                .map(PlannedSessionView::ownName).orElse(null);
    }

    /** L'id di una seduta scritto in un indirizzo, o null: anche per un testo che una pagina vera non scrive. */
    private static UUID sessionIdOf(String seduta) {
        try {
            return seduta == null ? null : UUID.fromString(seduta);
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * «Inizia» di «Altro sport» in «Scegli la scheda» (08/11, Luca: «io domenica farò motocross»): il nome scritto diventa la
     * seduta di oggi ({@link PlannedSessionService#startOther}), e da li' la pagina dal vivo a tempo, che chiude quella seduta e
     * ne prende il nome. Senza nome si torna alla pastiglia con la frase.
     */
    @PostMapping("/allenamento/altro")
    public String startOther(@RequestParam(name = "sportName", required = false) String sportName,
            org.springframework.web.servlet.mvc.support.RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PlannedSessionService.OtherStart started = planned.startOther(userId, sportName);
        if (started.errorKey() != null) {
            redirect.addFlashAttribute("otherError", started.errorKey());
            return "redirect:/allenamento?sport=" + SportType.OTHER.id();
        }
        return "redirect:/allenamento/corsa?sport=" + SportType.OTHER.id() + "&seduta=" + started.sessionId();
    }

    /**
     * Il corpo delle ripetute dal vivo (lotto 2, 12/10): i numeri della corsa - senza pause, che le ripetute non hanno, e
     * senza km scritti a mano -, la scheda e la sua impronta come le ha viste la pagina, una riga per serie
     * ({@link StepBody}), nell'ordine dei passi della scheda, e dal 26/12 il passo come quello della corsa
     * ({@link RunBody#trailSeconds}): i secondi da START e i metri fatti a ogni punto, mai una coordinata, o null.
     */
    record IntervalsBody(UUID key, UUID planId, String planPrint, String sport, long startedAt, long stoppedAt,
            int movingSeconds, Integer distanceMeters, long sentAt, String owner, List<StepBody> steps,
            List<Integer> trailSeconds, List<Integer> trailMeters) {

        /** The lists received, copied: the record does not change with whoever passed them (nulls inside kept). */
        IntervalsBody {
            steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
            trailSeconds = trailSeconds == null ? null
                    : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(trailSeconds));
            trailMeters = trailMeters == null ? null
                    : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(trailMeters));
        }
    }

    /**
     * Una serie: i secondi corsi, i metri del GPS, i secondi del recupero dopo, e i giri di un AMRAP (V273); tutti null per una
     * serie non arrivata. Nomi di una lettera: duecento serie stanno nel tetto del corpo.
     */
    record StepBody(Integer t, Integer m, Integer r, Integer g) {
    }

    /** Il corpo di prima del 26/12, letto da {@link #INTERVALS_READER_BEFORE}: le ripetute senza il passo. */
    record IntervalsBodyBefore(UUID key, UUID planId, String planPrint, String sport, long startedAt, long stoppedAt,
            int movingSeconds, Integer distanceMeters, long sentAt, String owner, List<StepBody> steps) {

        /** The list received, copied. */
        IntervalsBodyBefore {
            steps = steps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(steps));
        }

        IntervalsBody withoutTrail() {
            return new IntervalsBody(key, planId, planPrint, sport, startedAt, stoppedAt, movingSeconds, distanceMeters,
                    sentAt, owner, steps, null, null);
        }
    }

    /**
     * «Salva allenamento» delle ripetute dal vivo: come {@link #save}, con i controlli delle serie
     * ({@link LiveWorkoutService#saveIntervals}). Le stesse risposte: 422 {@code IMPLAUSIBLE} quando una distanza non e'
     * possibile (il telefono offre di salvare senza), 409 {@code OWNER}, 400, 413 oltre {@value #MOST_INTERVALS_BYTES} byte,
     * 429 oltre il tetto, che e' lo stesso della corsa: un allenamento e' un allenamento.
     */
    @PostMapping("/api/allenamento/ripetute")
    @ResponseBody
    public ResponseEntity<Map<String, String>> saveIntervals(HttpServletRequest request) throws IOException {
        return saveFrom(request, MOST_INTERVALS_BYTES, (userId, body) -> parseIntervals(body)
                .map(parsed -> new Sent(parsed.owner(), () -> intervalsOf(parsed)
                        .map(run -> live.saveIntervals(userId, run, Instant.now(), LocaleContextHolder.getLocale())))));
    }

    /** Un corpo letto: l'impronta dell'atleta che l'ha mandato, e il salvataggio, che non parte prima del controllo. */
    private record Sent(String owner, java.util.function.Supplier<Optional<LiveWorkoutService.Saved>> save) {
    }

    /**
     * La strada comune dei salvataggi dal vivo: il tetto, il tipo, il corpo letto con un tetto, l'impronta dell'atleta, e la
     * risposta. Il corpo si legge a mano e con un tetto, prima di Jackson: un {@code @RequestBody} leggerebbe tutto quello
     * che arriva. Il CSRF c'e', come su ogni {@code /api/**}: lo porta l'intestazione presa dal {@code meta} della pagina.
     *
     * <p><b>Un allenamento si salva solo nell'account di chi l'ha fatto.</b> Su un browser condiviso l'atleta A lascia la
     * corsa aperta, B entra da un'altra scheda, e il cookie della sessione e' lo stesso per tutte: «Salva» nella scheda di A
     * prendeva un 403, chiedeva un gettone - quello di B - e la corsa di A finiva nello storico di B. L'impronta della
     * pagina viaggia nel corpo, e quella diversa dall'atleta della sessione e' un 409, senza scrivere niente.
     *
     * <p>Il tipo del corpo si guarda qui e non con {@code consumes}: un tipo sbagliato fermato prima dell'handler non
     * passa dai gestori di questo controller, e tornava la pagina HTML d'errore (revisione di sicurezza del lotto 1).
     */
    private ResponseEntity<Map<String, String>> saveFrom(HttpServletRequest request, int mostBytes,
            java.util.function.BiFunction<UUID, byte[], Optional<Sent>> reader) throws IOException {
        UUID userId = currentUser.get().id();
        if (!rateLimiter.tryConsumeFor(userId, "live-save", SAVES_PER_WINDOW, SAVE_WINDOW)
                || !rateLimiter.tryConsumeFor(userId, "live-save-day", SAVES_PER_DAY, Duration.ofDays(1))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", String.valueOf(SAVE_WINDOW.toSeconds())).body(Map.of("code", "LIMIT"));
        }
        if (!isJson(request.getContentType())) {
            return invalid();
        }
        byte[] body = app.myono.util.BoundedBody.read(request, mostBytes);
        if (body == null) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(Map.of("code", "TOO_LARGE"));
        }
        Optional<Sent> sent = reader.apply(userId, body);
        if (sent.isEmpty()) {
            return invalid();
        }
        if (!draftOwnerOf(userId).equals(sent.get().owner())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("code", "OWNER"));
        }
        Optional<LiveWorkoutService.Saved> saved = sent.get().save().get();
        if (saved.isEmpty()) {
            return invalid();
        }
        if (!saved.get().ok()) {
            return switch (saved.get().refusal()) {
                case IMPLAUSIBLE -> ResponseEntity.unprocessableEntity().body(Map.of("code", "IMPLAUSIBLE"));
                // Il tetto delle sedute del giorno (WorkoutStarts, 14/11): la risposta del ritmo, che la pagina sa dire
                // («l'allenamento resta sul telefono»).
                case LIMIT -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .header("Retry-After", String.valueOf(SAVE_WINDOW.toSeconds())).body(Map.of("code", "LIMIT"));
                case INVALID -> invalid();
            };
        }
        return ResponseEntity.ok(Map.of("redirect", "/sessions/" + saved.get().sessionId()));
    }

    /**
     * Se la seduta di «Altro sport» dell'atleta si misura in distanza (15/11): lo chiede la pagina dal vivo prima di START,
     * qualche volta, quando e' stata aperta con il nome non ancora letto - la lettura parte in sottofondo e arriva in
     * pochi secondi, e la pagina che lo scopre si riapre con il GPS. Non chiama il modello: legge quello che
     * {@link app.myono.service.NamedSports} ricorda. La seduta si cerca per atleta ({@link PlannedSessionService#measuredByDistance}):
     * l'id di un altro risponde falso, come una seduta che non c'e'. {@code read} dice se la lettura c'e' gia': un nome
     * letto «non in distanza» ferma le domande della pagina.
     */
    @GetMapping("/api/allenamento/misura")
    @ResponseBody
    public ResponseEntity<Map<String, Boolean>> measure(@RequestParam(name = "seduta") UUID seduta) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(Map.of("byDistance", planned.measuredByDistance(currentUser.get().id(), seduta),
                        "read", !planned.sportNameUnread(currentUser.get().id(), seduta)));
    }

    /** Quante volte in dieci minuti una pagina puo' dire che una registrazione e' aperta, o chiusa: una per apertura. */
    static final int OPEN_NOTES_PER_WINDOW = 30;

    /**
     * La pagina dal vivo dice che una registrazione e' partita, o che c'e' ancora (15/11, V234): il server la tiene a mente
     * per scrivere in chat, passata la mezzanotte, che e' rimasta aperta. Parametri di un modulo, non un corpo JSON: quattro
     * valori che Spring legge come tipi, e niente di misurato - mai la posizione, i metri o il tempo. L'atleta e' quello
     * della sessione. Non risponde niente che la pagina debba leggere: senza rete, o rifiutata, la registrazione va avanti
     * lo stesso, e resta solo senza promemoria.
     *
     * @param key       la chiave della registrazione, quella del salvataggio
     * @param startedAt START, in millisecondi
     * @param sentAt    l'«adesso» del telefono all'invio, per riportare START sull'orologio del server; puo' mancare
     * @param seduta    la seduta in programma dell'indirizzo, o niente
     */
    @PostMapping("/api/allenamento/aperta")
    @ResponseBody
    public ResponseEntity<Void> noteOpen(@RequestParam(name = "key") UUID key, @RequestParam(name = "sport") String sport,
            @RequestParam(name = "startedAt") long startedAt,
            @RequestParam(name = "sentAt", required = false) Long sentAt,
            @RequestParam(name = "seduta", required = false) UUID seduta) {
        UUID userId = currentUser.get().id();
        if (!rateLimiter.tryConsumeFor(userId, "live-open", OPEN_NOTES_PER_WINDOW, SAVE_WINDOW)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", String.valueOf(SAVE_WINDOW.toSeconds())).build();
        }
        live.noteOpen(userId, key, sport, startedAt, sentAt, seduta, Instant.now());
        return ResponseEntity.noContent().build();
    }

    /** «Elimina»: la registrazione con questa chiave non c'e' piu', e nemmeno il suo promemoria. Il salvataggio lo fa da se'. */
    @PostMapping("/api/allenamento/chiusa")
    @ResponseBody
    public ResponseEntity<Void> forgetOpen(@RequestParam(name = "key") UUID key) {
        UUID userId = currentUser.get().id();
        if (!rateLimiter.tryConsumeFor(userId, "live-open", OPEN_NOTES_PER_WINDOW, SAVE_WINDOW)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", String.valueOf(SAVE_WINDOW.toSeconds())).build();
        }
        live.forgetOpen(userId, key);
        return ResponseEntity.noContent().build();
    }

    /**
     * L'allenamento di palestra rimasto aperto, dal bottone del messaggio in chat ({@code AppSection.OPEN_WORKOUT},
     * 15/11): un indirizzo fisso, come ogni bottone della chat, che porta alla seduta aperta di chi lo tocca - cercata
     * adesso, per atleta - o alla Home se nel frattempo e' stata chiusa.
     */
    @GetMapping("/allenamento/aperto")
    public String openWorkout() {
        return sessions.inProgress(currentUser.get().id())
                .map(open -> "redirect:/sessions/" + open.id()).orElse("redirect:/dashboard");
    }

    /**
     * Un gettone nuovo, per il salvataggio che ha trovato la sessione scaduta: trenta minuti senza richieste, o un
     * rilascio. Con «Mantieni l'accesso» questa richiesta rientra da sola, e il salvataggio riprova una volta; senza,
     * porta all'accesso, e la corsa resta sul telefono. La pagina la chiama anche ogni dieci minuti mentre si corre, cosi'
     * la sessione non scade a meta'.
     */
    @GetMapping("/api/allenamento/gettone")
    @ResponseBody
    public ResponseEntity<Map<String, String>> token(CsrfToken csrf) {
        if (!rateLimiter.tryConsumeFor(currentUser.get().id(), "live-token", TOKENS_PER_WINDOW, SAVE_WINDOW)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header("Retry-After", String.valueOf(SAVE_WINDOW.toSeconds())).body(Map.of("code", "LIMIT"));
        }
        // Il gettone preso come argomento, mascherato: e' quello del cookie __Host-XSRF (FormTokens, dal 14/11), che il
        // rientro del ricordami non cambia, e che il salvataggio dopo porta indietro.
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(Map.of("header", csrf.getHeaderName(), "token", csrf.getToken()));
    }

    /** Se il tipo dichiarato e' JSON ({@code application/json}, con o senza la codifica). */
    static boolean isJson(String contentType) {
        try {
            return contentType != null
                    && org.springframework.http.MediaType.APPLICATION_JSON.isCompatibleWith(
                            org.springframework.http.MediaType.parseMediaType(contentType));
        } catch (org.springframework.http.InvalidMediaTypeException unreadable) {
            return false;
        }
    }

    /**
     * Il corpo letto, o niente: malformato, o con un campo in piu' o in meno. Quello di adesso, o quello di una pagina
     * aperta prima del 13/12, senza il passo ({@link #RUN_READER_BEFORE}); tutti e due con il lettore severo. Nel registro una riga
     * quando passa il corpo di prima, senza valori - dice quando si puo' togliere -; e nient'altro:
     * i messaggi di Jackson contengono i valori.
     */
    static Optional<RunBody> parse(byte[] body) {
        try {
            return Optional.ofNullable(RUN_READER.readValue(body));
        } catch (RuntimeException notTheBodyOfNow) {
            try {
                RunBodyBefore before = RUN_READER_BEFORE.readValue(body);
                if (before == null) {
                    return Optional.empty();
                }
                log.info("Live run sent with the body of before 13/12, without the trail");
                return Optional.of(before.withoutTrail());
            } catch (RuntimeException malformed) {
                return Optional.empty();
            }
        }
    }

    /** Il passo del corpo, o null quando la pagina non l'ha mandato: lo controlla il servizio. */
    static LiveWorkoutService.RunTrail trailOf(RunBody parsed) {
        int[] seconds = parsed.trailSeconds();
        int[] meters = parsed.trailMeters();
        if (seconds == null || meters == null) {
            return null;
        }
        return new LiveWorkoutService.RunTrail(java.util.Arrays.stream(seconds).boxed().toList(),
                java.util.Arrays.stream(meters).boxed().toList());
    }

    /** La corsa del corpo, o niente senza una chiave, o con uno sport che non si registra dal vivo. */
    static Optional<LiveWorkoutService.LiveRun> runOf(RunBody parsed) {
        if (parsed.key() == null || parsed.sport() == null) {
            return Optional.empty();
        }
        SportType sport = LiveWorkoutService.LIVE_SPORTS.stream().filter(live -> live.id().equals(parsed.sport()))
                .findFirst().orElse(null);
        if (sport == null) {
            return Optional.empty();
        }
        // Zero metri sono un GPS acceso che non ha misurato niente (al chiuso, un tapis roulant): solo il tempo, non un
        // rifiuto - un 400 qui era una corsa che non si salvava mai (revisione dell'architetto del lotto 1).
        Integer meters = parsed.distanceMeters() != null && parsed.distanceMeters() == 0 ? null : parsed.distanceMeters();
        return Optional.of(new LiveWorkoutService.LiveRun(parsed.key(), sport, Instant.ofEpochMilli(parsed.startedAt()),
                Instant.ofEpochMilli(parsed.stoppedAt()), parsed.movingSeconds(), meters, parsed.pauses(),
                Instant.ofEpochMilli(parsed.sentAt()), parsed.distanceTyped()));
    }

    /**
     * Il corpo delle ripetute letto, o niente: malformato, o con un campo in piu' o in meno (il lettore severo). Quello di
     * adesso, o quello di una pagina aperta prima del 26/12, senza il passo ({@link #INTERVALS_READER_BEFORE}), con una riga
     * nel registro senza valori, che dice quando si può togliere.
     */
    static Optional<IntervalsBody> parseIntervals(byte[] body) {
        try {
            return Optional.ofNullable(INTERVALS_READER.readValue(body));
        } catch (RuntimeException notTheBodyOfNow) {
            try {
                IntervalsBodyBefore before = INTERVALS_READER_BEFORE.readValue(body);
                if (before == null) {
                    return Optional.empty();
                }
                log.info("Live intervals sent with the body of before 26/12, without the trail");
                return Optional.of(before.withoutTrail());
            } catch (RuntimeException malformed) {
                return Optional.empty();
            }
        }
    }

    /**
     * Le ripetute del corpo, o niente senza una chiave, una scheda, le serie, o con uno sport che non e' corsa o trail. Zero
     * metri sono un GPS che non ha misurato niente, come per la corsa ({@link #runOf}); uno zero in una serie, lo stesso.
     */
    static Optional<LiveWorkoutService.IntervalsRun> intervalsOf(IntervalsBody parsed) {
        if (parsed.key() == null || parsed.planId() == null || parsed.planPrint() == null || parsed.sport() == null
                || parsed.steps() == null) {
            return Optional.empty();
        }
        SportType sport = app.myono.dto.RunSteps.SPORTS.stream().filter(one -> one.id().equals(parsed.sport()))
                .findFirst().orElse(null);
        if (sport == null || parsed.steps().stream().anyMatch(java.util.Objects::isNull)) {
            return Optional.empty();
        }
        Integer meters = parsed.distanceMeters() != null && parsed.distanceMeters() == 0 ? null : parsed.distanceMeters();
        LiveWorkoutService.LiveRun run = new LiveWorkoutService.LiveRun(parsed.key(), sport,
                Instant.ofEpochMilli(parsed.startedAt()), Instant.ofEpochMilli(parsed.stoppedAt()), parsed.movingSeconds(),
                meters, 0, Instant.ofEpochMilli(parsed.sentAt()), false);
        List<LiveWorkoutService.StepMeasure> steps = parsed.steps().stream()
                .map(step -> new LiveWorkoutService.StepMeasure(zeroIsNone(step.t()), zeroIsNone(step.m()), step.r(),
                        step.g()))
                .toList();
        LiveWorkoutService.RunTrail trail = parsed.trailSeconds() == null || parsed.trailMeters() == null ? null
                : new LiveWorkoutService.RunTrail(parsed.trailSeconds(), parsed.trailMeters());
        return Optional.of(new LiveWorkoutService.IntervalsRun(run, parsed.planId(), parsed.planPrint(), steps, trail));
    }

    private static Integer zeroIsNone(Integer value) {
        return value != null && value == 0 ? null : value;
    }

    /**
     * L'impronta che lega la copia della corsa sul telefono a questo atleta (revisione di sicurezza del lotto 1): su un
     * telefono condiviso, una sessione scaduta e un'altra atleta che entra dallo stesso browser non passano dall'uscita,
     * che cancella la memoria locale (Clear-Site-Data), e la seconda vedeva - e poteva salvare - la corsa della prima.
     * {@code run.js} cancella una copia con un'impronta diversa.
     *
     * <p>Un SHA-256 di una costante e dell'id, tagliato a 128 bit: l'id e' un UUID casuale e non si ricava, quindi un sale
     * non serve; una chiave generata all'avvio cambierebbe a ogni rilascio, e una corsa a meta' sembrerebbe di un altro.
     * La costante e' cambiata una volta, il 14/11 (v2, senza il nome che l'app aveva prima): una copia scritta prima di quel
     * rilascio ha l'impronta di allora: {@code run.js} la cancella invece di riprenderla, e una pagina aperta prima del
     * rilascio riceve 409 al salvataggio. Per questo quel rilascio si fa quando nessuno si allena.
     * Torna al server solo nel corpo del salvataggio, per il 409 ({@link RunBody#owner}); non si salva e non va nel
     * registro (era scritto «non torna mai al server»: S-275).
     */
    static String draftOwnerOf(UUID userId) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("bozza-corsa:v2:" + userId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest, 0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", impossible);
        }
    }

    /**
     * Un corpo che non si legge (la connessione caduta a meta') risponde JSON come gli altri rifiuti: senza, il gestore di
     * tutta l'applicazione rispondeva con la pagina HTML, che lo script non sa leggere.
     */
    @org.springframework.web.bind.annotation.ExceptionHandler(IOException.class)
    public ResponseEntity<Map<String, String>> unreadable() {
        return invalid();
    }

    private static ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("code", "INVALID"));
    }
}
