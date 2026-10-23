package app.hybrx.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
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

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.LiveWorkoutService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.util.RateLimiter;

/**
 * Le sedute registrate dal vivo (lotto 1 dei moduli in esecuzione, 10/10): la scelta «Che allenamento fai?», la corsa a
 * schermo intero, e il salvataggio con «Salva allenamento». docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md.
 *
 * <p>La corsa vive sul telefono (static/js/run.js): il tempo, il GPS e la distanza si misurano li', e la posizione non
 * arriva mai qui. Il server disegna la pagina e riceve, una volta sola, i numeri finali.
 */
@Controller
public class LiveWorkoutController {

    private static final Logger log = LoggerFactory.getLogger(LiveWorkoutController.class);

    /** Il corpo di un salvataggio: sette numeri e una chiave stanno in duecento byte; quattro KiB sono il tetto. */
    static final int MOST_BYTES = 4096;

    /**
     * Il corpo delle ripetute (lotto 2): i numeri della corsa e tre per serie, al piu' {@code RunSteps.MOST_STEPS} serie -
     * duecento serie da una trentina di byte stanno in sei KiB; sedici sono il tetto.
     */
    static final int MOST_INTERVALS_BYTES = 16_384;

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
    private final RateLimiter rateLimiter;
    /** Il GPS spento in «I tuoi consensi» (23/10): la corsa e le ripetute misurano solo il tempo. */
    private final app.hybrx.service.HealthConsentService consents;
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
     * Il corpo del lotto 1, senza il segno dei km a mano, con lo stesso lettore: lo manda una pagina aperta prima del
     * rilascio del lotto 1b, con una corsa a meta'. Da togliere quando una copia sul telefono di prima non puo' piu'
     * esistere - 48 ore dopo il deploy, {@link LiveWorkoutService#OLDEST_START} - e il registro non mostra piu' la riga
     * di {@link #parse}, come dice OPERAZIONI.md.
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
            LiveWorkoutService live, TrainingPlanService plans, RateLimiter rateLimiter,
            app.hybrx.service.HealthConsentService consents) {
        this.consents = consents;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.planned = planned;
        this.live = live;
        this.plans = plans;
        this.rateLimiter = rateLimiter;
    }

    /** Le modalita' della scelta, nell'ordine del mock e poi la palestra (11/10): la parola e' quella dell'indirizzo. Pubblica: la legge la pagina. */
    public enum Mode {
        CORSA("sport-running"), RIPETUTE("clock"), HYROX("sport-hyrox"), CROSSFIT("sport-crossfit"),
        // La palestra, ultima (Luca, 11/10, cerchiando il posto sotto CrossFit: «Aggiungi anche palestra qui»; il 10/10 era
        // «resta dalle schede»).
        PALESTRA("sport-strength");

        private final String icon;

        Mode(String icon) {
            this.icon = icon;
        }

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** La sagoma della riga, da {@code fragments/icons}. */
        public String icon() {
            return icon;
        }

        static Optional<Mode> of(String key) {
            for (Mode mode : values()) {
                if (mode.key().equals(key)) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }

        /** La modalita' di una seduta in programma, o niente quando nessuna la fa (il nuoto, la camminata...). */
        static Optional<Mode> of(PlannedSessionView session) {
            return switch (session.sport()) {
                case RUNNING, TRAIL -> Optional.of(session.hasPlan() ? RIPETUTE : CORSA);
                case CYCLING, WALKING, HIKING -> session.hasPlan() ? Optional.empty() : Optional.of(CORSA);
                case HYROX -> Optional.of(HYROX);
                case CROSSFIT -> Optional.of(CROSSFIT);
                case STRENGTH -> Optional.of(PALESTRA);
                default -> Optional.empty();
            };
        }
    }

    /**
     * «Che allenamento fai?»: la seduta di oggi ancora da fare, se una modalita' la fa, gia' scelta; sotto le
     * modalita'. Con {@code modo} e' «Inizia»: porta dove quella modalita' si fa.
     *
     * @param modo   la modalita' scelta, dal modulo; senza, la pagina
     * @param seduta la seduta di oggi da cui si parte, quando e' quella scelta
     */
    @GetMapping("/allenamento")
    public String choose(@RequestParam(name = "modo", required = false) String modo,
            @RequestParam(name = "seduta", required = false) UUID seduta, Model model) {
        UUID userId = currentUser.get().id();
        List<PlannedSessionView> today = planned.plannedFor(userId, athlete.now().today()).stream()
                .filter(PlannedSessionView::isOpen).filter(session -> Mode.of(session).isPresent()).toList();
        Optional<Mode> chosen = Mode.of(modo);
        if (chosen.isPresent()) {
            Optional<PlannedSessionView> session = today.stream()
                    .filter(candidate -> candidate.id().equals(seduta))
                    .filter(candidate -> Mode.of(candidate).equals(chosen)).findFirst();
            return "redirect:" + whereToStart(chosen.get(), session.orElse(null));
        }
        PlannedSessionView first = today.isEmpty() ? null : today.get(0);
        model.addAttribute("fullScreen", true);
        model.addAttribute("draftOwner", draftOwnerOf(userId));
        model.addAttribute("todaySession", first);
        model.addAttribute("modes", Mode.values());
        model.addAttribute("chosenMode", first == null ? Mode.CORSA : Mode.of(first).orElse(Mode.CORSA));
        return "training/live-choice";
    }

    /**
     * Dove si fa una modalita'. La corsa e' la pagina dal vivo, con il bersaglio della seduta di oggi, o senza una seduta
     * «Che disciplina fai?» ({@link #discipline}); le ripetute dal vivo con la scheda della seduta di oggi (lotto 2,
     * {@link #intervals}), senza le attivita' di corsa della libreria; Hyrox e CrossFit, finche' i loro lotti non arrivano
     * (DA-FARE §40), e la palestra (11/10) la scheda della seduta di oggi o la libreria di quello sport, che si esegue con il
     * tracker; senza schede di quello sport la libreria apre la scheda nuova.
     */
    static String whereToStart(Mode mode, PlannedSessionView session) {
        return switch (mode) {
            // Senza una seduta, prima la disciplina (11/10): la pagina della corsa non ha piu' le pastiglie dello sport.
            case CORSA -> session == null ? "/allenamento/disciplina"
                    : "/allenamento/corsa?sport=" + session.sport().id() + "&seduta=" + session.id();
            // Le ripetute dal vivo (lotto 2): la scheda della seduta di oggi si corre col GPS; se non si corre dal vivo (un
            // altro sport, vuota) la pagina rimanda alla scheda.
            case RIPETUTE -> session != null ? "/allenamento/ripetute?scheda=" + session.planId()
                    : "/plans?sport=" + SportType.RUNNING.id();
            case HYROX -> session != null && session.hasPlan() ? "/plans/" + session.planId()
                    : "/plans?sport=" + SportType.HYROX.id();
            case CROSSFIT -> session != null && session.hasPlan() ? "/plans/" + session.planId()
                    : "/plans?sport=" + SportType.CROSSFIT.id();
            case PALESTRA -> session != null && session.hasPlan() ? "/plans/" + session.planId()
                    : "/plans?sport=" + SportType.STRENGTH.id();
        };
    }

    /**
     * Le sedute di oggi che «Inizia» apre dalla carta della home (lotto 1b, Luca 10/10), con il loro indirizzo: per ogni
     * sport della corsa quella di {@link PlannedSessionService#closedByALiveRun}, se e' una corsa libera - non di qualita',
     * che senza una scheda non ha le serie da correre (con la scheda la apre il modulo della carta, che porta alle ripetute
     * dal vivo), ne' una gara. Il ritorno e' la home ({@code da=home}). Calcolato dalle sedute che la home ha gia' letto.
     */
    static Map<UUID, String> liveStartsOf(List<PlannedSessionView> today) {
        Map<UUID, String> starts = new java.util.LinkedHashMap<>();
        for (SportType sport : LiveWorkoutService.LIVE_SPORTS) {
            PlannedSessionService.closedByALiveRun(today, sport)
                    .filter(found -> found.kind() != SessionKind.QUALITY && found.kind() != SessionKind.RACE)
                    .ifPresent(found -> starts.put(found.id(), whereToStart(Mode.CORSA, found) + "&da=home"));
        }
        return starts;
    }

    /**
     * Dove porta «Inizia l'attivita'» nella carta di oggi (Luca, 11/10: «apre direttamente l'attivita' programmata, se non
     * c'e' programma correlato apre la sezione di selezione»): una corsa, un trail o una bici libera la corsa dal vivo
     * ({@link #liveStartsOf}); una seduta senza scheda di uno sport delle schede - palestra, nuoto, Hyrox... - la scelta
     * delle schede di quello sport, che senza schede apre la scheda nuova ({@code TrainingPlanController.list}). Una seduta
     * con la sua scheda non sta qui: la esegue il modulo della carta («Esegui», che per un'attivita' di corsa o di trail apre
     * le ripetute dal vivo, lotto 2). Niente su una gara, e niente su una corsa di qualita' senza scheda: non ha le serie.
     */
    static Map<UUID, String> startsOf(List<PlannedSessionView> today) {
        Map<UUID, String> starts = liveStartsOf(today);
        for (PlannedSessionView session : today) {
            if (session.isOpen() && !session.hasPlan() && session.kind() != SessionKind.RACE
                    && !LiveWorkoutService.LIVE_SPORTS.contains(session.sport())
                    && SportType.forSchedules().contains(session.sport())) {
                starts.put(session.id(), "/plans?sport=" + session.sport().id());
            }
        }
        return starts;
    }

    /**
     * «Che disciplina fai?», il passaggio fra la scelta e la corsa (Luca, 11/10: «La schermata di esecuzione deve essere
     * pulita, metti in passaggi intermedi che disciplina fa (elenco discipline grossi con icona affianco)»): le cinque
     * discipline col GPS, ognuna un collegamento alla corsa dal vivo di quella disciplina. Ci si arriva dalla riga del GPS
     * senza una seduta; con la seduta di oggi, da «Inizia l'attivita'» o da «Torna alla corsa» la disciplina e' gia' nota.
     */
    @GetMapping("/allenamento/disciplina")
    public String discipline(Model model) {
        model.addAttribute("fullScreen", true);
        model.addAttribute("liveSports", LiveWorkoutService.LIVE_SPORTS);
        return "training/live-sport";
    }

    /**
     * La corsa, a schermo intero (niente barre: {@code fullScreen}). Lo sport che non si registra dal vivo e' la corsa; la
     * seduta, se e' quella di oggi che la corsa chiude ({@link PlannedSessionService#closedByALiveRun}), da' il nome e il bersaglio - i metri o
     * i minuti.
     *
     * @param da {@code home} quando si parte da «Inizia» sulla home: la X e «Elimina» tornano li'; ogni altro valore, o
     *           nessuno, torna a «Che allenamento fai?». Un valore chiuso, mai un indirizzo: un parametro che porta un
     *           indirizzo sarebbe un rimando verso qualunque sito
     */
    @GetMapping("/allenamento/corsa")
    public String run(@RequestParam(name = "sport", required = false) String sport,
            @RequestParam(name = "seduta", required = false) UUID seduta,
            @RequestParam(name = "da", required = false) String da, Model model) {
        UUID userId = currentUser.get().id();
        SportType chosen = LiveWorkoutService.LIVE_SPORTS.stream().filter(live -> live.id().equals(sport)).findFirst()
                .orElse(SportType.RUNNING);
        Optional<PlannedSessionView> session = seduta == null ? Optional.empty()
                : PlannedSessionService.closedByALiveRun(planned.plannedFor(userId, athlete.now().today()), chosen)
                        .filter(candidate -> candidate.id().equals(seduta));
        model.addAttribute("leaveUrl", "home".equals(da) ? "/dashboard" : "/allenamento");
        model.addAttribute("fullScreen", true);
        model.addAttribute("draftOwner", draftOwnerOf(userId));
        model.addAttribute("runSport", chosen);
        model.addAttribute("runSession", session.orElse(null));
        model.addAttribute("targetMeters", session.map(PlannedSessionView::distanceKm)
                .map(km -> km.multiply(BigDecimal.valueOf(1000)).intValue()).orElse(null));
        model.addAttribute("targetSeconds", session.filter(found -> found.distanceKm() == null)
                .map(PlannedSessionView::durationMin).map(minutes -> minutes * 60).orElse(null));
        model.addAttribute("gpsOff", consents.locationOff(userId));
        return "training/live-run";
    }

    /**
     * Le ripetute dal vivo (lotto 2, 12/10; mock 2a-2f di Luca): un'attivita' di corsa o di trail a blocchi, eseguita col GPS
     * del telefono, una serie alla volta. Ci si arriva da «Esegui» sulla scheda, da «Inizia l'attivita'» sulla carta di oggi,
     * o da «Che allenamento fai?»; una scheda che non si corre dal vivo - di un altro, di un altro sport, vuota - torna alla
     * scheda. Solo lettura: la seduta nasce con «Salva allenamento».
     *
     * @param scheda la scheda da correre, dell'atleta ({@link TrainingPlanService#liveIntervals})
     * @param da     {@code home} quando si parte dalla home: la X e «Elimina» tornano li'; altrimenti alla scheda
     */
    @GetMapping("/allenamento/ripetute")
    public String intervals(@RequestParam(name = "scheda", required = false) UUID scheda,
            @RequestParam(name = "da", required = false) String da, Model model) {
        if (scheda == null) {
            return "redirect:/plans?sport=" + SportType.RUNNING.id();
        }
        UUID userId = currentUser.get().id();
        Optional<app.hybrx.dto.LiveIntervals> intervals = plans.liveIntervals(userId, scheda);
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
     */
    record RunBody(UUID key, String sport, long startedAt, long stoppedAt, int movingSeconds, Integer distanceMeters,
            int pauses, long sentAt, String owner, boolean distanceTyped) {
    }

    /** Il corpo del lotto 1, letto da {@link #RUN_READER_BEFORE}: una corsa senza km scritti a mano. */
    record RunBodyBefore(UUID key, String sport, long startedAt, long stoppedAt, int movingSeconds,
            Integer distanceMeters, int pauses, long sentAt, String owner) {

        RunBody withoutTypedDistance() {
            return new RunBody(key, sport, startedAt, stoppedAt, movingSeconds, distanceMeters, pauses, sentAt, owner,
                    false);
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
                        .map(run -> live.save(userId, run, Instant.now(), LocaleContextHolder.getLocale())))));
    }

    /**
     * Il corpo delle ripetute dal vivo (lotto 2, 12/10): i numeri della corsa - senza pause, che le ripetute non hanno, e
     * senza km scritti a mano -, la scheda e la sua impronta come le ha viste la pagina, e una riga per serie
     * ({@link StepBody}), nell'ordine dei passi della scheda.
     */
    record IntervalsBody(UUID key, UUID planId, String planPrint, String sport, long startedAt, long stoppedAt,
            int movingSeconds, Integer distanceMeters, long sentAt, String owner, List<StepBody> steps) {
    }

    /**
     * Una serie: i secondi corsi, i metri del GPS, i secondi del recupero dopo; tutti null per una serie non arrivata.
     * Nomi di una lettera: duecento serie stanno nel tetto del corpo.
     */
    record StepBody(Integer t, Integer m, Integer r) {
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
        byte[] body = app.hybrx.util.BoundedBody.read(request, mostBytes);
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
            return saved.get().refusal() == LiveWorkoutService.Refusal.IMPLAUSIBLE
                    ? ResponseEntity.unprocessableEntity().body(Map.of("code", "IMPLAUSIBLE"))
                    : invalid();
        }
        return ResponseEntity.ok(Map.of("redirect", "/sessions/" + saved.get().sessionId()));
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
        // Il gettone preso come argomento, mascherato: e' quello che FormTokens salva nella sessione appena aperta dal
        // ricordami, e che il salvataggio dopo porta indietro.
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
     * aperta prima del lotto 1b ({@link #RUN_READER_BEFORE}); tutti e due con il lettore severo. Nel registro una riga
     * quando passa il corpo di prima, senza valori - dice quando si puo' togliere (scan del lotto 1b) -; e nient'altro:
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
                log.info("Live run sent with the body of before lot 1b");
                return Optional.of(before.withoutTypedDistance());
            } catch (RuntimeException malformed) {
                return Optional.empty();
            }
        }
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

    /** Il corpo delle ripetute letto, o niente: malformato, o con un campo in piu' o in meno (il lettore severo). */
    static Optional<IntervalsBody> parseIntervals(byte[] body) {
        try {
            return Optional.ofNullable(INTERVALS_READER.readValue(body));
        } catch (RuntimeException malformed) {
            return Optional.empty();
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
        SportType sport = app.hybrx.dto.RunSteps.SPORTS.stream().filter(one -> one.id().equals(parsed.sport()))
                .findFirst().orElse(null);
        if (sport == null || parsed.steps().stream().anyMatch(java.util.Objects::isNull)) {
            return Optional.empty();
        }
        Integer meters = parsed.distanceMeters() != null && parsed.distanceMeters() == 0 ? null : parsed.distanceMeters();
        LiveWorkoutService.LiveRun run = new LiveWorkoutService.LiveRun(parsed.key(), sport,
                Instant.ofEpochMilli(parsed.startedAt()), Instant.ofEpochMilli(parsed.stoppedAt()), parsed.movingSeconds(),
                meters, 0, Instant.ofEpochMilli(parsed.sentAt()), false);
        List<LiveWorkoutService.StepMeasure> steps = parsed.steps().stream()
                .map(step -> new LiveWorkoutService.StepMeasure(zeroIsNone(step.t()), zeroIsNone(step.m()), step.r()))
                .toList();
        return Optional.of(new LiveWorkoutService.IntervalsRun(run, parsed.planId(), parsed.planPrint(), steps));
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
     * Torna al server solo nel corpo del salvataggio, per il 409 ({@link RunBody#owner}); non si salva e non va nel
     * registro (era scritto «non torna mai al server»: S-275).
     */
    static String draftOwnerOf(UUID userId) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(("hybrx:bozza-corsa:v1:" + userId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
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
