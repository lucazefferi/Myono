package app.myono.controller;

import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GymBriefForm;
import app.myono.dto.AthleteEventView;
import app.myono.dto.Pages;
import app.myono.dto.SportCardBrief;
import app.myono.dto.TextLimits;
import app.myono.dto.WeekdayChoice;
import app.myono.model.BesideChoice;
import app.myono.model.EventKind;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.dto.DisciplineMix;
import app.myono.model.SportType;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.HistoryAndRecordsService;
import app.myono.service.PlanBookService;
import app.myono.service.UserService;
import app.myono.service.PlanCalendar;
import app.myono.service.PlannedSessionService;
import app.myono.service.ProgrammeService;

/**
 * «Piani di allenamento»: l'elenco, il piano nuovo, il piano, e la domanda «li colleghi?».
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«aggiungi nella voce I miei piani nel menu laterale una
 * voce che si chiama piani di allenamento che rimanda a tutti i piani creati»</i>, e poi: un piano
 * si crea da solo, un evento si crea da solo, e dopo ognuno dei due si chiede se collegarli. Il mock
 * approvato e' «Myono, eventi e piani» (03/10).
 *
 * <p><b>Nessuna chiamata al modello da qui.</b> Un piano verso una gara apre il blocco che il
 * generatore conta in Java; gli altri si riempiono una settimana alla volta con «Proponi la
 * settimana», che ha i suoi tetti in {@code AiBudgetGuard}. Le scritture contano nel secchio di
 * {@code /events}: segnano date e aprono piani, e un secchio solo per tutte le porte e' il limite
 * vero (S-097).
 *
 * <p>Ogni id che arriva dalla pagina - un piano, una data - vale solo se e' dell'atleta: lo decide la
 * query del servizio, che lo cerca con l'atleta dentro.
 */
@Controller
public class PlanBookController {

    private final PlanBookService book;

    /** La carta di benvenuto della home (07/11): un piano creato la spegne. Null nelle prove che non la guardano. */
    private app.myono.service.Welcome welcome;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWelcome(app.myono.service.Welcome welcome) {
        this.welcome = welcome;
    }
    private final ProgrammeService programme;
    private final AthleteEventService events;
    private final PlannedSessionService planned;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final app.myono.util.RateLimiter rateLimiter;
    private final long eventsPerHour;

    /** La configurazione: un piano creato mentre è aperta torna alla sua sezione del piano (31/10). */
    private final app.myono.service.OnboardingService onboarding;

    /** Le schede che mancano a un piano con la palestra (02/11): le scrive il builder, fuori dalla transazione del piano. */
    private final app.myono.service.GymBuilder gymBuilder;

    /** I giorni di questa settimana, nella carta del piano appena nato da questa settimana (04/11; senza le ore dal 13/11). */
    private final app.myono.service.WeekAvailabilityService weekDays;
    /** Il riquadro di «Nuovo piano» (05/11), letto una volta alla creazione; null nelle prove che non lo guardano. */
    private final app.myono.service.PlanNoteReader noteReader;
    /**
     * La proposta prima della conferma (06/11, Davide: «"visiona proposta del piano" [...] "conferma e metti a calendario"»);
     * null nelle prove che costruiscono il controller a mano, e lì il modulo crea subito come prima.
     */
    private final app.myono.service.PlanProposals proposals;

    /** La proposta in attesa di «Conferma», nella sessione dell'atleta: una alla volta, l'ultima vince. */
    static final String PENDING = "myono.planProposal";

    /**
     * Il passo detto alla registrazione (26/11): il modulo nuovo, senza un passo scritto, lo prende dal livello della corsa
     * (o del trail) e lo dice sotto («È il passo che ci hai detto: se è migliorato, scrivi quello nuovo»). Prima l'atleta lo
     * scriveva due volte, e dal telefono la prima volta non poteva (i due punti, DECISIONI 2026-11-26 (3)).
     */
    private void withThePaceTheyGave(UUID userId, Model model) {
        if (users == null || !(model.getAttribute("draft") instanceof PlanDraft draft) || draft.paceMin() != null) {
            return;
        }
        users.getDisciplines(userId).stream()
                .filter(found -> found.sport() == SportType.RUNNING || found.sport() == SportType.TRAIL)
                .map(AthleteDiscipline::level)
                .filter(level -> level != null && (level.paceOneKm() != null || level.paceFiveKm() != null))
                .findFirst()
                .ifPresent(level -> {
                    model.addAttribute("draft", draft.withPace(minutesOf(level.paceOneKm()), secondsOf(level.paceOneKm()),
                            minutesOf(level.paceFiveKm()), secondsOf(level.paceFiveKm())));
                    model.addAttribute("paceFromProfile", true);
                });
    }

    private static String minutesOf(Integer pace) {
        return pace == null ? null : String.valueOf(pace / 60);
    }

    private static String secondsOf(Integer pace) {
        return pace == null ? null : String.format("%02d", pace % 60);
    }

    /**
     * Il passo da cui il piano scrive le sue sedute, e i due passi ricordati nel profilo (26/11, Luca: «Metti sia passo su km
     * secco che passo sui 5km»). Il piano parte dal chilometro secco; scritto solo il passo sui 5 km, il chilometro secco viene
     * da lui con Riegel ({@link app.myono.service.TestCalibration#flatKilometre}, la stessa regola dei test). Quello che
     * l'atleta scrive qui è il suo passo di oggi: va nel livello della corsa (e del trail), come se l'avesse scritto in
     * «Obiettivi», così il prossimo piano e il coach lo sanno.
     */
    private Short runPace(UUID userId, Integer minutes, Integer seconds, Integer fiveMinutes, Integer fiveSeconds) {
        Short flat = ProgrammeController.pace(minutes, seconds);
        Short five = ProgrammeController.pace(fiveMinutes, fiveSeconds);
        if (users != null && (flat != null || five != null)) {
            users.rememberRunPaces(userId, flat == null ? null : flat.intValue(), five == null ? null : five.intValue());
        }
        if (flat == null && five != null) {
            int fromFive = app.myono.service.TestCalibration.flatKilometre(five * 5, 5000);
            return ProgrammeController.pace(fromFive / 60, fromFive % 60);
        }
        return flat;
    }

    /**
     * Le discipline dell'atleta, per il passo già detto; null nelle prove che costruiscono il controller senza. Dal
     * costruttore come ogni collaboratore: con un setter SpotBugs lo segnalava (EI_EXPOSE_REP2), e l'eccezione approvata
     * copre solo il costruttore (CI della PR #221).
     */
    private final app.myono.service.UserService users;

    /**
     * Quello che la conferma scrive: la richiesta già letta - il riquadro compreso, così il modello non lo legge due volte -,
     * il modulo com'era scritto per «Modifica», e chi l'ha chiesta.
     *
     * @param drafted Myono's gym cards, or null when the plan needs none or they are not written yet
     * @param ready   nothing more to wait for: the cards are written and the coach has read the plan (28/12)
     */
    record PendingPlan(UUID userId, PlanBookService.Request request, PlanDraft draft,
            app.myono.service.PlanNoteReader.Read note, List<UUID> cards, UUID fromEvent,
            app.myono.dto.GymDraft drafted, boolean ready) implements Serializable {

        PendingPlan(UUID userId, PlanBookService.Request request, PlanDraft draft,
                app.myono.service.PlanNoteReader.Read note, List<UUID> cards, UUID fromEvent) {
            this(userId, request, draft, note, cards, fromEvent, null, false);
        }

        /** The proposal as the job left it: Myono's gym cards (16/12), and what the coach changed in the weeks (28/12). */
        PendingPlan with(app.myono.service.ProposalJobs.Job<app.myono.service.PlanCardDrafts.Ask,
                app.myono.service.PlanReviewer.Prepared> job) {
            return new PendingPlan(userId, request.withReview(job.draft().review()), draft, note, cards, fromEvent,
                    job.brief().count() > 0 ? job.draft().cards() : null, true);
        }

        /** The same proposal with another request, already read: its cards and its corrections stay. */
        PendingPlan withRequest(PlanBookService.Request other) {
            return new PendingPlan(userId, other, draft, note, cards, fromEvent, drafted, ready);
        }
    }

    /**
     * Myono's gym cards of a proposal, written while the athlete looks at it (16/12); absent in the tests that build this
     * controller by hand, where the cards are written at the yes as before.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void draftCardsWith(app.myono.service.PlanCardDrafts drafts) {
        this.cardDrafts = drafts;
    }

    private app.myono.service.PlanCardDrafts cardDrafts;

    /**
     * The coach that reads the whole plan before the athlete (28/12, {@link app.myono.service.PlanReviewer}); absent in the tests
     * that build this controller by hand, where a plan is as Java wrote it.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void readPlansWith(app.myono.service.PlanReviewer reviewer) {
        this.reviewer = reviewer;
    }

    private app.myono.service.PlanReviewer reviewer;

    /**
     * Chi conta le aperture di «Nuovo piano» per la pagina «App» degli admin, senza chi (V246, {@link app.myono.service.FeatureUses}). Dal
     * setter: non decide niente di questa pagina, e le prove che la costruiscono a mano non ne hanno bisogno.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void countUsesWith(app.myono.service.FeatureUses uses) {
        this.uses = uses;
    }

    private app.myono.service.FeatureUses uses;

    /**
     * Who writes a plan's outcome before it is deleted (26/12, {@link app.myono.service.PlanOutcomes}). From the setter: the tests
     * that build the controller by hand do not delete plans.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void writeOutcomesWith(app.myono.service.PlanOutcomes outcomes) {
        this.outcomes = outcomes;
    }

    private app.myono.service.PlanOutcomes outcomes;

    /** Senza la lettura del riquadro di «Nuovo piano»: le prove che non la guardano, e il piano nasce senza. */
    public PlanBookController(PlanBookService book, ProgrammeService programme,
            AthleteEventService events, PlannedSessionService planned,
            CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.util.RateLimiter rateLimiter, long eventsPerHour,
            app.myono.service.OnboardingService onboarding, app.myono.service.GymBuilder gymBuilder,
            app.myono.service.WeekAvailabilityService weekDays) {
        this(book, programme, events, planned, currentUser, athlete, rateLimiter, eventsPerHour, onboarding, gymBuilder,
                weekDays, null);
    }

    /** Senza la proposta: il modulo crea subito, come prima del 06/11 (le prove che non la guardano). */
    public PlanBookController(PlanBookService book, ProgrammeService programme,
            AthleteEventService events, PlannedSessionService planned,
            CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.util.RateLimiter rateLimiter, long eventsPerHour,
            app.myono.service.OnboardingService onboarding, app.myono.service.GymBuilder gymBuilder,
            app.myono.service.WeekAvailabilityService weekDays, app.myono.service.PlanNoteReader noteReader) {
        this(book, programme, events, planned, currentUser, athlete, rateLimiter, eventsPerHour, onboarding, gymBuilder,
                weekDays, noteReader, null);
    }

    /** Senza le discipline dell'atleta: il passo non si precompila (le prove che non lo guardano). */
    public PlanBookController(PlanBookService book, ProgrammeService programme,
            AthleteEventService events, PlannedSessionService planned,
            CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.util.RateLimiter rateLimiter, long eventsPerHour,
            app.myono.service.OnboardingService onboarding, app.myono.service.GymBuilder gymBuilder,
            app.myono.service.WeekAvailabilityService weekDays, app.myono.service.PlanNoteReader noteReader,
            app.myono.service.PlanProposals proposals) {
        this(book, programme, events, planned, currentUser, athlete, rateLimiter, eventsPerHour, onboarding, gymBuilder,
                weekDays, noteReader, proposals, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PlanBookController(PlanBookService book, ProgrammeService programme,
            AthleteEventService events, PlannedSessionService planned,
            CurrentUserProvider currentUser, CurrentAthlete athlete,
            app.myono.util.RateLimiter rateLimiter,
            @Value("${app.ratelimit.events-per-hour:30}") long eventsPerHour,
            app.myono.service.OnboardingService onboarding, app.myono.service.GymBuilder gymBuilder,
            app.myono.service.WeekAvailabilityService weekDays, app.myono.service.PlanNoteReader noteReader,
            app.myono.service.PlanProposals proposals, app.myono.service.UserService users) {
        this.users = users;
        this.proposals = proposals;
        this.noteReader = noteReader;
        this.weekDays = weekDays;
        this.onboarding = onboarding;
        this.gymBuilder = gymBuilder;
        this.book = book;
        this.programme = programme;
        this.events = events;
        this.planned = planned;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.rateLimiter = rateLimiter;
        this.eventsPerHour = eventsPerHour;
    }

    /** L'elenco: gli aperti in cima, i chiusi sotto a pagine di dieci. */
    @GetMapping("/piani")
    public String list(@RequestParam(required = false) String pagina, Locale locale, Model model) {
        int page = Pages.within(Pages.read(pagina));
        var mine = book.book(currentUser.get().id(), page, locale);
        model.addAttribute("openPlans", mine.open());
        model.addAttribute("closedPlans", mine.closed());
        model.addAttribute("closedPage", page);
        model.addAttribute("closedCount", mine.closedCount());
        model.addAttribute("closedHasNext",
                (long) (page + 1) * HistoryAndRecordsService.A_PAGE < mine.closedCount());
        model.addAttribute("mostOpen", PlanBookService.MOST_OPEN);
        // Le schede in calendario senza un piano, dalla creazione guidata di prima del 31/10: una carta per toglierle.
        model.addAttribute("looseCards", planned.looseCards(currentUser.get().id()));
        return "training/plans";
    }

    /**
     * Back from the proposal, by the top arrow or by «No, cambio qualcosa»: the form comes back as it was written, on its last
     * step, the summary (12/12: the arrow opened step 1, and «back always goes to the step before»). The choice about days
     * with other sessions comes back as a hidden field, or the proposal made again loses it.
     */
    @GetMapping(value = "/piani/nuovo", params = "riprendi")
    public String resume(jakarta.servlet.http.HttpSession session, Locale locale, Model model) {
        PendingPlan back = pendingOf(session, currentUser.get().id());
        if (back != null && !model.containsAttribute("draft")) {
            model.addAttribute("draft", back.draft());
        }
        if (back != null && !model.containsAttribute("planStep")) {
            model.addAttribute("planStep", LAST_STEP);
        }
        if (back != null && back.request().besideOthers()) {
            model.addAttribute("besideKept",
                    BesideChoice.of(true, back.request().hardBesideOk()).value());
        }
        return create(back == null ? null : back.fromEvent(), null, null, locale, model);
    }

    /**
     * Il modulo «Nuovo piano».
     *
     * <p>Con {@code ?evento=} ci si arriva da «Crea un piano per questa gara»: la data e' gia' scelta,
     * e una gara o un test sono la fine del piano. Un id che non e' dell'atleta, o di una data gia'
     * passata, vale come nessuno.
     *
     * <p>Con {@code ?scheda=} (ripetuto) e {@code ?sedute=} ci si arriva dalla creazione guidata, con «Mettila anche in
     * calendario» e nessun piano con la palestra (03/11, {@link #newPlanWith}): la palestra, le volte a settimana dei passi
     * di prima e le schede appena create gia' spuntate sotto «Uso le mie». Solo le schede di palestra dell'atleta: un id che
     * non e' suo non si spunta.
     */
    @GetMapping("/piani/nuovo")
    public String create(@RequestParam(required = false) UUID evento,
            @RequestParam(required = false) List<String> scheda, @RequestParam(required = false) String sedute,
            Locale locale, Model model) {
        var user = currentUser.get();
        // Il modulo aperto, non quello che torna dopo un rifiuto (che ha la bozza): i piani salvati sono in macro_cycles.
        if (uses != null && !model.containsAttribute("draft")) {
            uses.count(user.id(), app.myono.model.UsedFeature.PLAN_FORM_OPENED);
        }
        LocalDate today = athlete.now().today();
        var fromEvent = events.view(user.id(), evento, today).filter(found -> !found.isPast());
        fromEvent.ifPresent(found -> model.addAttribute("fromEvent", found));
        var gymCards = book.gymCards(user.id(), locale);
        if (!model.containsAttribute("draft")) {
            Set<String> mine = gymCards.stream().map(card -> card.id().toString())
                    .collect(java.util.stream.Collectors.toSet());
            List<String> chosen = scheda == null ? List.of()
                    : uuids(scheda).stream().map(UUID::toString).filter(mine::contains).distinct().toList();
            model.addAttribute("draft", chosen.isEmpty() || fromEvent.isPresent()
                    ? PlanDraft.fresh(fromEvent.map(AthleteEventView::kind).orElse(null))
                    : PlanDraft.forTheCards(chosen, whole(sedute, TextLimits.WHOLE_COUNT)));
            withThePaceTheyGave(user.id(), model);
        }
        // Nell'ordine del mock approvato (30/11): migliorare per primo, che è il caso di quasi tutti, poi la gara e i due rientri.
        model.addAttribute("purposes", List.of(PlanPurpose.IMPROVE_SPORT, PlanPurpose.RACE, PlanPurpose.ACTIVITY_RETURN,
                PlanPurpose.INJURY_RETURN));
        model.addAttribute("disciplines", SportType.declarable());
        model.addAttribute("goals", RaceGoal.values());
        model.addAttribute("generatorOn", programme.isAvailable());
        // I giorni in cui puoi allenarti (dal 03/11 erano quelli in cui non puoi): nella lingua della richiesta, non quella del server - con
        // Locale.getDefault() uscivano «MON, TUE» su una pagina in italiano (verifica del 03/10).
        model.addAttribute("weekdays", WeekdayChoice.week(locale));
        model.addAttribute("weekAlreadyPlanned", !planned.thisWeek(user.id()).isEmpty());
        model.addAttribute("mostWeeks", PlanBookService.MOST_WEEKS);
        // Le gare e i test davanti, per «Quale gara»: le piu' vicine, quante ne offre il foglio.
        model.addAttribute("races", events.between(user.id(), today.plusDays(1), today.plusDays(731))
                .stream().filter(race -> race.kind().deservesAPlan())
                .limit(PlanBookService.MOST_CANDIDATES).toList());
        // Con la palestra (02/11, DA-FARE §65): le schede di palestra dell'atleta con che scheda è, e la risposta di prima a
        // «Due attività uguali di fila», che il modulo chiede di nuovo.
        model.addAttribute("gymCards", gymCards);
        model.addAttribute("alikeAnswer", book.alikeChoice(user.id()));
        // Le domande del builder per le schede che scrive Myono (30/11), con le sue scelte, e le tre domande di Davide con le
        // risposte di prima.
        model.addAttribute("gymSplits", app.myono.model.GymSplit.values());
        model.addAttribute("gymFocuses", app.myono.model.GymFocus.values());
        model.addAttribute("gymPlaces", app.myono.model.GymPlace.offered());
        model.addAttribute("gymMinutes", app.myono.dto.GymBrief.MINUTES);
        if (!model.containsAttribute("gymForm")) {
            model.addAttribute("gymForm", new GymBriefForm());
        }
        // Le risposte salvate, se un rifiuto non ha rimesso quelle scritte.
        if (users != null && !model.containsAttribute("intake")) {
            model.addAttribute("intake", users.getIntake(user.id()));
        }
        // Le volte a settimana di una disciplina (30/11, le tessere): al più cinque in un piano di più, sette da sola.
        model.addAttribute("mostPerSport", DisciplineMix.MOST_PER_DISCIPLINE);
        model.addAttribute("mostPerWeek", app.myono.dto.GymBrief.MOST_DAYS);
        return "training/plan-new";
    }

    /**
     * Crea il piano e porta alla sua pagina, con il foglio «lo colleghi?» aperto se c'e' qualcosa da
     * collegare.
     *
     * <p>Un rifiuto torna nel modulo com'era scritto, con la frase. Un secondo blocco verso una gara
     * torna nel modulo con la domanda «collegali o sostituisci?» ({@code conflict}), e i due bottoni
     * rimandano lo stesso modulo con la risposta.
     */
    @PostMapping("/piani")
    public String save(
            @RequestParam(required = false) String scopo,
            @RequestParam(required = false) String titolo,
            @RequestParam(required = false) String disciplina,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String durata,
            @RequestParam(required = false) String settimane,
            @RequestParam(required = false) String fine,
            @RequestParam(required = false) String evento,
            @RequestParam(required = false) String gara,
            @RequestParam(required = false) String nomeGara,
            @RequestParam(required = false) String giornoGara,
            @RequestParam(required = false) String goal,
            @RequestParam(required = false) Short daysPerWeek,
            @RequestParam(required = false) String baselineKm,
            @RequestParam(required = false) String paceMin,
            @RequestParam(required = false) String paceSec,
            @RequestParam(required = false) String start,
            @RequestParam(required = false) String conflitto,
            @RequestParam(required = false) List<String> altra,
            @RequestParam(required = false) String schede,
            @RequestParam(required = false) List<String> scheda,
            @RequestParam(required = false) String giorniDiFila,
            @RequestParam(required = false) List<String> giorni,
            @RequestParam(required = false) String nota,
            @RequestParam Map<String, String> all,
            Locale locale, RedirectAttributes redirect) {
        // Il passo sui 5 km (26/11) dalla mappa dei campi, non come parametro: il modulo lo manda accanto al km secco.
        String paceFiveMin = all.get("paceFiveMin");
        String paceFiveSec = all.get("paceFiveSec");
        UUID userId = currentUser.get().id();
        // Le tessere degli sport (30/11, «Nuovo piano» a passi): caselle che si chiamano tutte «altra», e la prima spuntata è
        // la disciplina. Il modulo di prima mandava «disciplina» e i menu «altra»: si leggono come prima.
        if ((disciplina == null || disciplina.isBlank()) && altra != null && !altra.isEmpty()) {
            List<String> ticked = altra.stream().filter(one -> one != null && !one.isBlank()).toList();
            if (!ticked.isEmpty()) {
                disciplina = ticked.get(0);
                altra = ticked.subList(1, ticked.size());
            }
        }
        // Quello che l'atleta chiede alle schede che scrive Myono (30/11), con «Nuove»: gli stessi campi del builder. Torna nel
        // modulo con un rifiuto, come il resto.
        GymBriefForm gymForm = "nuove".equals(schede) ? GymBriefForm.from(all) : null;
        if (gymForm != null) {
            redirect.addFlashAttribute("gymForm", gymForm);
        }
        // Le tre domande di Davide (30/11), quando il modulo le ha mandate: tornano nel modulo come scritte con un rifiuto, e
        // si salvano solo con il piano proposto (un rifiuto non scrive niente; più sotto).
        // Tagliate alla loro misura prima di finire nella sessione, come ogni campo della bozza: il limite del browser lo
        // scrive chi manda.
        app.myono.dto.AthleteIntake typedIntake = all.containsKey("intent")
                ? new app.myono.dto.AthleteIntake(TextLimits.clip(all.get("intent"), TextLimits.INTAKE_TEXT),
                        TextLimits.clip(all.get("limitations"), TextLimits.INTAKE_TEXT),
                        TextLimits.clip(all.get("dietConditions"), TextLimits.INTAKE_TEXT),
                        all.containsKey("noDietConditions"))
                : null;
        if (typedIntake != null) {
            redirect.addFlashAttribute("intake", typedIntake);
        }
        // Le schede di palestra spuntate valgono con «Uso le mie»: senza script le righe si vedono anche con «Nuove».
        List<UUID> cards = "nuove".equals(schede) ? List.of() : uuids(scheda);
        String alike = java.util.List.of(UserService.ALIKE_YES, UserService.ALIKE_NEVER, UserService.ALIKE_ASK)
                .contains(giorniDiFila == null ? "" : giorniDiFila) ? giorniDiFila : null;
        // Le altre discipline del piano (01/11, Luca: «per quale sport deve esserci un più»): un menu per ognuna sotto
        // «Quale sport», e per ognuna i giorni a settimana, «volte_RUNNING». Un menu lasciato su «Scegli» non conta.
        List<String> others = altra == null ? List.of() : altra.stream().filter(one -> one != null && !one.isBlank())
                .limit(DisciplineMix.MIXABLE.size()).map(PlanBookController::shortField).toList();
        List<String> mixed = others.isEmpty() ? List.of()
                : java.util.stream.Stream.concat(java.util.stream.Stream.of(shortField(disciplina)), others.stream())
                        .toList();
        Map<String, String> times = new java.util.HashMap<>();
        // Uno sport solo ha le volte sulla sua tessera anche lui (30/11), e un rifiuto le rimette com'erano: senza, la bozza
        // tornava al «2» di partenza, e «Unisci» o «Sostituisci» del foglio del conflitto creavano il piano a 2.
        if (mixed.isEmpty() && disciplina != null && !disciplina.isBlank()) {
            String key = timesKey(shortField(disciplina));
            String written = shortField(all.get("volte_" + key));
            if (written != null) {
                times.put(key, written);
            }
        }
        for (String chosen : mixed) {
            String written = chosen == null ? null : shortField(all.get("volte_" + chosen));
            if (written != null) {
                times.put(chosen, written);
            }
        }
        // I giorni in cui puoi allenarti (13/11, Luca: «anziché i giorni no, gli direi scegli i giorni in cui puoi allenarti»):
        // il piano tiene i riposi, cioè quelli non spuntati. La bozza li tiene così, e il modulo li rispunta al contrario.
        Set<java.time.DayOfWeek> off = daysOff(giorni);
        // Tutto quello che torna nel modulo viaggia nella sessione: ogni campo tagliato alla sua misura.
        PlanDraft draft = new PlanDraft(shortField(scopo),
                TextLimits.clip(titolo, TextLimits.TRAINING_PLAN_TITLE), shortField(disciplina),
                TextLimits.clip(sport, TextLimits.TRAINING_PLAN_SPORT), shortField(durata),
                shortField(settimane), shortField(fine), shortField(evento), shortField(gara),
                TextLimits.clip(nomeGara, TextLimits.EVENT_TITLE), shortField(giornoGara),
                shortField(goal), daysPerWeek, shortField(baselineKm), shortField(paceMin), shortField(paceSec), shortField(start), others,
                Map.copyOf(times), shortField(schede), cards.stream().map(UUID::toString).toList(), shortField(giorniDiFila),
                off.stream().sorted().map(java.time.DayOfWeek::name).toList(),
                TextLimits.clip(nota, TextLimits.PLAN_NOTE), shortField(paceFiveMin), shortField(paceFiveSec));
        // Nessun giorno spuntato: un piano senza un giorno per allenarsi non è un piano, e senza questa riga nasceva con le
        // sedute buttate su giorni che l'atleta ha appena detto di non avere.
        if (off.size() == java.time.DayOfWeek.values().length) {
            return refused("trainingPlan.error.noDays", draft, redirect);
        }

        if (!rateLimiter.tryConsumeFor(userId, "events", eventsPerHour, Duration.ofHours(1))) {
            return refused("event.error.tooFast", draft, redirect);
        }
        UUID fromEvent = uuid(evento);
        // Un menu a tendina, quindi un valore: due ripetuti Spring li unisce con la virgola, e «RACE,X» non e'
        // uno scopo - il servizio rifiuta con la frase.
        Set<PlanPurpose> purposes = PlanPurpose.parse(scopo == null ? List.of() : List.of(scopo));
        boolean forARace = purposes.contains(PlanPurpose.RACE);
        // «Quale gara» vale solo con lo scopo «Gara»: senza script la domanda si vede sempre, e una
        // scelta rimasta li' da prima non deve legare un piano di rientro a una gara.
        UUID chosenRace = fromEvent != null ? fromEvent : forARace ? uuid(gara) : null;
        LocalDate raceOn = forARace ? date(giornoGara) : null;
        boolean byDate = "data".equals(durata);
        LocalDate until = byDate ? date(fine) : null;
        Integer weeks = byDate ? null : whole(settimane, TextLimits.WHOLE_COUNT);
        if (!byDate && settimane != null && !settimane.isBlank() && weeks == null) {
            return refused("trainingPlan.error.duration", draft, redirect);
        }

        RaceGoal raceGoal = forARace ? RaceGoal.fromId(goal).orElse(null) : null;
        // Più discipline (dal 31/10; dal 01/11 la prima è quella di «Quale sport» e le altre dai menu sotto): con le loro
        // volte, e la somma come sedute a settimana. Non per maratona, mezza e Hyrox, che la disciplina ce l'hanno: lì la
        // parte non si vede, e senza script il server la ignora.
        DisciplineMix chosenMix = DisciplineMix.NONE;
        SportType discipline = AthleteEventController.discipline(disciplina);
        Short perWeek = daysPerWeek;
        // Uno sport solo con le sue volte sulla tessera (30/11): «volte_RUNNING» (per «Un altro sport» «volte_OTHER»), da 1 a
        // 7, al posto di «daysPerWeek», che vale solo verso maratona, mezza e Hyrox. Senza script quella domanda si vede e
        // parte sempre (il 5 di partenza), e vinceva sulle volte della tessera: un nuoto a 3 diventava un piano a 5.
        String singleTimes = disciplina == null || disciplina.isBlank() ? null
                : all.get("volte_" + timesKey(shortField(disciplina)));
        if (others.isEmpty() && raceGoal == null && singleTimes != null) {
            Integer one = whole(singleTimes, TextLimits.WHOLE_COUNT);
            if (one == null || one < 1 || one > app.myono.dto.GymBrief.MOST_DAYS) {
                return refused("trainingPlan.error.times", draft, redirect);
            }
            perWeek = one.shortValue();
        }
        if (!others.isEmpty() && raceGoal == null) {
            chosenMix = DisciplineMix.fromForm(mixed, one -> times.get(one.name()));
            if (chosenMix == null || !chosenMix.isMixed()) {
                return refused("trainingPlan.error.mix", draft, redirect);
            }
            discipline = chosenMix.parts().get(0).sport();
            perWeek = (short) chosenMix.total();
        }
        // A written sport that is one of our plan's tiles is that plan (12/12): «trail running» typed in «Altro» is the trail.
        // Any other name stays the written sport, with its own sessions and the gym and run that prepare it.
        String sportName = sport;
        if (discipline == null && others.isEmpty() && "ALTRO".equals(disciplina)) {
            Optional<SportType> ours = SportCardBrief.ours(sport).map(SportCardBrief.Ours::sport)
                    .filter(SportType.declarable()::contains);
            if (ours.isPresent()) {
                discipline = ours.get();
                sportName = null;
            }
        }
        // Il riquadro (05/11, Luca: «deve essere proprio solo un riquadro in cui l'utente può scrivere cose e la creazione del
        // piano le tiene in considerazione»): le parole lette una volta in un elenco chiuso, per le discipline del piano. I
        // giorni «no» vanno con quelli spuntati; il resto lo tiene il piano. Senza lettura il piano nasce lo stesso, e lo dice.
        List<SportType> planSports = chosenMix.isMixed()
                ? chosenMix.parts().stream().map(DisciplineMix.Part::sport).toList()
                // Un blocco verso una gara corre e fa palestra, e l'Hyrox ha le sue stazioni (05/11: il riquadro per ogni disciplina).
                : raceGoal == RaceGoal.HYROX ? List.of(SportType.RUNNING, SportType.STRENGTH, SportType.HYROX)
                : raceGoal != null ? List.of(SportType.RUNNING, SportType.STRENGTH)
                : discipline == null ? List.of() : List.of(discipline);
        app.myono.service.PlanNoteReader.Read read = noteReader == null || draft.note() == null || draft.note().isBlank()
                ? new app.myono.service.PlanNoteReader.Read(app.myono.dto.PlanWishes.NONE, null)
                : noteReader.read(userId, planSports, draft.note());
        // A race block writes its hard runs phase by phase (ProgrammeWriter): the turn asked in the box is not kept there, so
        // «Cosa ho capito» never ticks a rule the plan does not follow (20/12).
        app.myono.service.PlanNoteReader.Read note = raceGoal == null ? read
                : new app.myono.service.PlanNoteReader.Read(read.wishes().withoutRuns(), read.errorKey());
        java.util.Set<java.time.DayOfWeek> allOff = java.util.EnumSet.noneOf(java.time.DayOfWeek.class);
        allOff.addAll(off);
        allOff.addAll(note.wishes().off());
        PlanBookService.Request asked = new PlanBookService.Request(
                purposes, titolo, discipline,
                sportName, weeks, until, chosenRace, nomeGara, raceOn,
                RaceGoal.fromId(goal).orElse(null), perWeek, ProgrammeController.number(baselineKm),
                runPace(userId, whole(paceMin, TextLimits.TIME_BOX), whole(paceSec, TextLimits.TIME_BOX),
                        whole(paceFiveMin, TextLimits.TIME_BOX), whole(paceFiveSec, TextLimits.TIME_BOX)),
                // «Parto dalla prossima settimana» detto nel riquadro vale come «Inizia lunedì» (07/11).
                "next".equals(start) || note.wishes().nextWeek(), java.util.Set.copyOf(allOff),
                PlanBookService.Choice.from(conflitto), chosenMix,
                new PlanBookService.Gym(cards, alike, gymForm == null ? null : gymForm.readForAPlan()), note.wishes());
        // «Mettile lo stesso» detto sotto una proposta, e riportato dal modulo dopo «No, cambio qualcosa» (01/12, revisione):
        // un valore che non è una scelta vale come nessuno.
        PlanBookService.Request request = BesideChoice.of(all.get("accanto") == null ? "" : all.get("accanto"))
                .map(asked::beside).orElse(asked);
        if (proposals == null) {
            String answer = createNow(userId, request, draft, note, cards, fromEvent, locale, redirect);
            if (!answer.startsWith("redirect:/piani/nuovo")) {
                saveIntake(userId, typedIntake);
            }
            return answer;
        }
        // La proposta prima della conferma (06/11): la creazione si prova e si annulla, e un rifiuto o la domanda sul piano
        // aperto tornano al modulo come prima.
        var outcome = proposals.outcomeOf(userId, request);
        if (outcome.asks()) {
            redirect.addFlashAttribute("draft", draft);
            redirect.addFlashAttribute("conflict", outcome.conflict());
            return fromEvent != null ? "redirect:/piani/nuovo?evento=" + fromEvent
                    : "redirect:/piani/nuovo#conflitto";
        }
        if (!outcome.created()) {
            if (fromEvent != null) {
                redirect.addAttribute("evento", fromEvent);
            }
            return refused(outcome.error(), draft, redirect);
        }
        saveIntake(userId, typedIntake);
        // La sessione dalla richiesta, non dalla firma: le prove chiamano questo metodo a mano, e senza proposta non serve.
        ((org.springframework.web.context.request.ServletRequestAttributes) org.springframework.web.context.request
                .RequestContextHolder.currentRequestAttributes()).getRequest().getSession()
                .setAttribute(PENDING, new PendingPlan(userId, request, draft, note, List.copyOf(cards), fromEvent));
        cardsOf(userId, request, cards);
        return "redirect:/piani/proposta";
    }

    /**
     * La proposta del piano (06/11, Davide: «"visiona proposta del piano" [...] "conferma e metti a calendario"»): le sue
     * settimane come le scriverebbe la conferma, e niente nel calendario. Si ricalcola a ogni apertura, gratis; senza una
     * proposta in attesa si torna al modulo.
     */
    @GetMapping("/piani/proposta")
    public String proposal(jakarta.servlet.http.HttpSession session, Locale locale, Model model,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PendingPlan pending = proposals == null ? null : pendingOf(session, userId);
        if (pending == null) {
            return "redirect:/piani/nuovo";
        }
        // Myono's gym cards come with the proposal (16/12), and the coach reads the whole plan (28/12): meanwhile the page is the
        // waiting screen of the plan. A finished job is taken before it, because its calendar says the cards and the days
        // (23/12); a job starts only after it, once the plan can be created.
        var cards = pending.ready() ? java.util.Optional.<app.myono.service.ProposalJobs.Job<
                app.myono.service.PlanCardDrafts.Ask, app.myono.service.PlanReviewer.Prepared>>empty()
                : cardsOf(userId, pending.request(), pending.cards(), false);
        if (cards.isPresent() && cards.get().done()) {
            pending = pending.with(cards.get());
            session.setAttribute(PENDING, pending);
        }
        var proposal = proposals.propose(userId, pending.request(), pending.drafted(), locale);
        if (!proposal.created()) {
            session.removeAttribute(PENDING);
            return refusedPending(proposal.outcome().error(), pending.request(), pending.draft(), redirect);
        }
        if (!pending.ready()) {
            cards = cardsOf(userId, pending.request(), pending.cards());
        }
        if (cards.isPresent() && cards.get().done() && !pending.ready()) {
            // Written at once, with nothing to wait for: the proposal again, with them in its calendar.
            pending = pending.with(cards.get());
            session.setAttribute(PENDING, pending);
            proposal = proposals.propose(userId, pending.request(), pending.drafted(), locale);
        }
        if (cards.isPresent() && !cards.get().done()) {
            model.addAttribute("planWait", true);
            model.addAttribute("draftProgress", cards.get().progress());
            model.addAttribute("planCardNow", cardNow(cards.get().progress(), cards.get().brief().count()));
            model.addAttribute("readyFrom", 1);
            model.addAttribute("readyTo", cardsReady(cards.get().progress(), cards.get().brief().count(), false));
            // The plan's other cards (running, Hyrox...), written by the server at once: their notebooks are there from the
            // start, and the gym ones count after them (18/12, Luca: «E per schede di altre discipline ovviamente»).
            List<String> others = proposal.runCards().stream()
                    .map(card -> app.myono.model.SportType.iconFor(card.sport().name())).toList();
            model.addAttribute("otherReady", others);
            model.addAttribute("readyOffset", others.size());
            return "training/plan-proposal-wait";
        }
        model.addAttribute("proposal", proposal);
        model.addAttribute("myonoCards", programme.isAvailable()
                ? PlanBookService.myonoCardsOf(pending.request(), pending.cards()) : 0);
        model.addAttribute("planCards", pending.drafted() == null ? null : pending.drafted());
        // «Cosa ho capito» (16/12, the mock): what the plan took from the box, or that the box could not be read.
        if (pending.note() != null && pending.note().failed()) {
            model.addAttribute("planNoteKey", pending.note().errorKey());
        } else if (pending.note() != null && !pending.note().wishes().isEmpty()) {
            model.addAttribute("planNoteSaid", PlanNoteSaid.of(pending.note().wishes(), locale));
        }
        model.addAttribute("generatorOn", programme.isAvailable());
        return "training/plan-proposal";
    }

    /**
     * The poller of the waiting screen (16/12): itself again with the bar while the cards are written, and a reload of the
     * proposal when they are there - or when there is nothing to wait for any more.
     */
    @GetMapping("/piani/proposta/schede")
    public String proposalCards(@RequestParam(name = "fine", required = false) String last,
            @RequestParam(name = "pronte", required = false) Integer shownBefore,
            @RequestParam(name = "altre", required = false) Integer others,
            jakarta.servlet.http.HttpSession session, Model model, jakarta.servlet.http.HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        PendingPlan pending = proposals == null ? null : pendingOf(session, userId);
        var job = pending == null || pending.ready() || cardDrafts == null || last != null
                ? java.util.Optional.<app.myono.service.ProposalJobs.Job<app.myono.service.PlanCardDrafts.Ask,
                        app.myono.service.PlanReviewer.Prepared>>empty()
                : cardDrafts.peek(userId);
        if (job.isPresent()) {
            model.addAttribute("planWait", true);
            // The notebooks the page has not shown yet (18/12): the poll says how many it has.
            int before = shownBefore == null || shownBefore < 0 ? 0 : shownBefore;
            model.addAttribute("readyFrom", before + 1);
            model.addAttribute("readyOffset", others == null ? 0 : Math.max(0, others.intValue()));
            model.addAttribute("readyTo", cardsReady(job.get().progress(), job.get().brief().count(), job.get().done()));
            // The cards are there: the last words, «Scrivo il piano di allenamento», while the proposal is drawn (Luca, 16/12).
            if (job.get().done()) {
                model.addAttribute("planFinal", true);
                model.addAttribute("draftProgress", job.get().progress());
                return "training/plan-proposal-wait :: polled";
            }
            model.addAttribute("draftProgress", job.get().progress());
            model.addAttribute("planCardNow", cardNow(job.get().progress(), job.get().brief().count()));
            return "training/plan-proposal-wait :: polled";
        }
        response.setHeader("HX-Refresh", "true");
        response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_NO_CONTENT);
        return null;
    }

    /**
     * «Rifai solo le schede palestra» under the proposal (18/12, Luca: «io volevo solo rifare le schede»): Myono's gym cards
     * are written again - from the ones shown and the words under them, or from scratch without words - and the rest of
     * the proposal stays as it is. The words join the plan's gym answers, so the cards written at the yes, if these are not
     * there, are the same. A second tap while they are written does not pay twice ({@code ProposalJobs.start}).
     */
    @PostMapping("/piani/proposta/schede/rifai")
    public String redoCards(@RequestParam(name = "cambia", required = false) String change,
            jakarta.servlet.http.HttpSession session) {
        UUID userId = currentUser.get().id();
        PendingPlan pending = proposals == null ? null : pendingOf(session, userId);
        if (pending == null) {
            return "redirect:/piani/nuovo";
        }
        int missing = PlanBookService.myonoCardsOf(pending.request(), pending.cards());
        if (cardDrafts == null || missing <= 0 || !programme.isAvailable()) {
            return "redirect:/piani/proposta";
        }
        String words = change == null ? "" : change.strip();
        if (words.length() > app.myono.dto.TextLimits.GYM_PREFERENCES) {
            words = words.substring(0, app.myono.dto.TextLimits.GYM_PREFERENCES);
        }
        app.myono.dto.GymBrief before = PlanBookService.gymAskedOf(pending.request());
        app.myono.dto.GymBrief asked = (before == null ? app.myono.dto.GymBrief.forAPlan(missing) : before)
                .withMoreWords(words);
        PlanBookService.Request request = pending.request().withGymAsked(asked);
        List<app.myono.dto.GymCard> shown = pending.drafted() == null || pending.drafted().failed()
                ? List.of() : pending.drafted().cards();
        String said = words;
        cardDrafts.take(userId);
        var ask = new app.myono.service.PlanCardDrafts.Ask(missing, pending.cards(), asked, request);
        cardDrafts.start(userId, ask, reads(request), () -> readBy(userId, ask, shown.isEmpty() || said.isEmpty()
                ? gymBuilder.draftForAPlan(userId, missing, pending.cards(), asked)
                : gymBuilder.revise(userId, asked.forThePlan(missing), shown, said)));
        session.setAttribute(PENDING, new PendingPlan(pending.userId(), request, pending.draft(), pending.note(),
                pending.cards(), pending.fromEvent()));
        return "redirect:/piani/proposta";
    }

    /**
     * How many of the cards are ready, for the notebooks of the waiting screen (18/12, Luca: «quando una scheda è pronta fai
     * apparire un mini taccuino»): the parts written count towards the cards, a card in two halves is ready with both, and a
     * finished job has them all.
     */
    static int cardsReady(app.myono.service.GymProgress.Shown shown, int cards, boolean done) {
        if (done) {
            return cards;
        }
        if (shown.parts() <= 0) {
            return 0;
        }
        return Math.min(cards, shown.partsDone() * cards / shown.parts());
    }

    /**
     * Which card the waiting screen says is being written, «Scrivo la scheda 2» (Luca, 16/12): the cards are written in parts
     * that run together, and a single card can be written in two halves, so the parts done count towards the cards.
     */
    static int cardNow(app.myono.service.GymProgress.Shown shown, int cards) {
        if (cards <= 1 || shown.parts() <= 0) {
            return 1;
        }
        return Math.min(cards, shown.partsDone() * cards / shown.parts() + 1);
    }

    /** Whether the coach will read this plan. */
    private boolean reads(PlanBookService.Request request) {
        return reviewer != null && reviewer.reads(request);
    }

    /** The cards just written, or null for a plan with none, and the whole plan read by the coach (28/12). */
    private app.myono.service.PlanReviewer.Prepared readBy(UUID userId, app.myono.service.PlanCardDrafts.Ask ask,
            app.myono.dto.GymDraft drafted) {
        return reviewer == null ? new app.myono.service.PlanReviewer.Prepared(drafted, app.myono.dto.PlanReview.NONE)
                : reviewer.review(userId, ask.plan(), drafted, ask.brief());
    }

    /**
     * The job of this proposal, which writes Myono's gym cards and has the coach read the plan: started if there is none, or if
     * the finished one was asked for something else; empty when there is no card to write and nobody to read it.
     */
    private java.util.Optional<app.myono.service.ProposalJobs.Job<app.myono.service.PlanCardDrafts.Ask,
            app.myono.service.PlanReviewer.Prepared>> cardsOf(UUID userId, PlanBookService.Request request, List<UUID> cards) {
        return cardsOf(userId, request, cards, true);
    }

    /** The same, starting a job only when {@code start}: without it, the one that is there for this proposal or nothing. */
    private java.util.Optional<app.myono.service.ProposalJobs.Job<app.myono.service.PlanCardDrafts.Ask,
            app.myono.service.PlanReviewer.Prepared>> cardsOf(UUID userId, PlanBookService.Request request, List<UUID> cards,
                    boolean start) {
        int missing = programme.isAvailable() ? PlanBookService.myonoCardsOf(request, cards) : 0;
        if (cardDrafts == null || missing <= 0 && !reads(request)) {
            return java.util.Optional.empty();
        }
        var ask = new app.myono.service.PlanCardDrafts.Ask(missing, cards, PlanBookService.gymAskedOf(request), request);
        var job = cardDrafts.take(userId);
        if (job.isPresent() && (!job.get().done() || ask.equals(job.get().brief()))) {
            return job;
        }
        if (!start) {
            return java.util.Optional.empty();
        }
        // The plan changed and its gym cards did not: the ones just written are read in the new plan, not written again.
        app.myono.dto.GymDraft written = job.filter(one -> ask.sameCards(one.brief())).map(one -> one.draft().cards())
                .filter(one -> !one.failed()).orElse(null);
        return java.util.Optional.of(cardDrafts.start(userId, ask, reads(request), () -> readBy(userId, ask,
                ask.count() <= 0 ? null : written != null ? written
                        : gymBuilder.draftForAPlan(userId, ask.count(), ask.alongside(), ask.asked()))));
    }

    /** «Conferma e metti a calendario»: la richiesta della proposta, scritta davvero (06/11). */
    @PostMapping("/piani/conferma")
    public String confirm(jakarta.servlet.http.HttpSession session, Locale locale, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        PendingPlan pending = pendingOf(session, userId);
        if (pending == null) {
            return "redirect:/piani/nuovo";
        }
        session.removeAttribute(PENDING);
        return createNow(userId, pending.request(), pending.draft(), pending.note(), pending.cards(), pending.fromEvent(),
                pending.drafted(), locale, redirect);
    }

    /**
     * «Mettile lo stesso» e «Saltale» sotto la proposta (30/11, Luca: «più che un vietare metterei un alert [...] magari
     * l'utente voleva creare due piani»): la stessa richiesta con le sedute anche nei giorni che hanno già altri allenamenti,
     * o no, e la proposta si rifà; e «Non metterle» sotto i giorni con due dure insieme, che le salta. {@code si} è una
     * {@link BesideChoice}, il resto un 404. Niente si scrive finché non arriva il sì.
     */
    @PostMapping("/piani/proposta/accanto")
    public String beside(@RequestParam("si") String yes, jakarta.servlet.http.HttpSession session,
            RedirectAttributes redirect) {
        BesideChoice choice = BesideChoice.of(yes).orElseThrow(() -> new app.myono.exception.NotFoundException("scelta"));
        UUID userId = currentUser.get().id();
        PendingPlan pending = proposals == null ? null : pendingOf(session, userId);
        if (pending == null) {
            return "redirect:/piani/nuovo";
        }
        PlanBookService.Request remade = pending.request().beside(choice);
        var outcome = proposals.outcomeOf(userId, remade);
        if (!outcome.created()) {
            session.removeAttribute(PENDING);
            return refusedPending(outcome.error(), remade, pending.draft(), redirect);
        }
        session.setAttribute(PENDING, pending.withRequest(remade));
        return "redirect:/piani/proposta";
    }

    /**
     * L'interruttore «Accanto agli altri allenamenti» della pagina del piano (30/11, Luca: cambiare idea dopo, senza rifare
     * il piano): la scelta e le settimane riscritte da oggi ({@link PlanBookService#beside}), e la pagina dice com'è andata con
     * le righe di dopo il sì. {@code si} è una {@link BesideChoice}, il resto un 404; un piano che non è dell'atleta, chiuso,
     * in pausa o di schede, «Il piano non c'è più».
     */
    @PostMapping("/piani/{planId}/accanto")
    public String besideOnThePlan(@PathVariable UUID planId, @RequestParam("si") String yes, Locale locale,
            RedirectAttributes redirect) {
        BesideChoice choice = BesideChoice.of(yes).orElseThrow(() -> new app.myono.exception.NotFoundException("scelta"));
        var written = book.beside(currentUser.get().id(), planId, choice);
        if (written.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani/" + planId;
        }
        sayWhatWasWritten(written.get(), choice.beside(), locale, redirect);
        redirect.addFlashAttribute("besideSaved", true);
        return "redirect:/piani/" + planId;
    }

    /**
     * Quante sedute sono entrate, quante no e quante scritte a mano contano, per le righe della pagina del piano; e per un
     * piano accanto agli altri cosa c'è nei loro giorni (30/11), che prende il posto della riga «negli altri giorni hai già
     * altri allenamenti».
     */
    private static void sayWhatWasWritten(PlanCalendar.Written written, boolean beside, Locale locale,
            RedirectAttributes redirect) {
        redirect.addFlashAttribute("writtenCount", written.written());
        redirect.addFlashAttribute("droppedCount", written.dropped());
        redirect.addFlashAttribute("countedCount", written.counted());
        if (beside) {
            redirect.addFlashAttribute("beside", app.myono.service.PlanProposals.Beside.of(true, true, written.alongside(), locale));
        }
    }

    /** La proposta in attesa di questo atleta, o null: una della sessione di un altro non vale. */
    private static PendingPlan pendingOf(jakarta.servlet.http.HttpSession session, UUID userId) {
        Object found = session == null ? null : session.getAttribute(PENDING);
        return found instanceof PendingPlan pending && pending.userId().equals(userId) ? pending : null;
    }

    /**
     * Il piano scritto: la creazione, le schede che Myono scrive per le palestre che mancano, e la pagina del piano con le sue
     * frasi. La strada di «Conferma e metti a calendario» (06/11), e del modulo quando la proposta non c'è.
     */
    private String createNow(UUID userId, PlanBookService.Request request, PlanDraft draft,
            app.myono.service.PlanNoteReader.Read note, List<UUID> cards, UUID fromEvent, Locale locale,
            RedirectAttributes redirect) {
        return createNow(userId, request, draft, note, cards, fromEvent, null, locale, redirect);
    }

    /** The same, with the gym cards the proposal showed: saved as they were seen, not written again (16/12). */
    private String createNow(UUID userId, PlanBookService.Request request, PlanDraft draft,
            app.myono.service.PlanNoteReader.Read note, List<UUID> cards, UUID fromEvent, app.myono.dto.GymDraft drafted,
            Locale locale, RedirectAttributes redirect) {
        var outcome = book.create(userId, request);

        if (outcome.asks()) {
            redirect.addFlashAttribute("draft", draft);
            redirect.addFlashAttribute("conflict", outcome.conflict());
            return fromEvent != null ? "redirect:/piani/nuovo?evento=" + fromEvent
                    : "redirect:/piani/nuovo#conflitto";
        }
        if (!outcome.created()) {
            if (fromEvent != null) {
                redirect.addAttribute("evento", fromEvent);
            }
            return refused(outcome.error(), draft, redirect);
        }
        redirect.addFlashAttribute("successKey", "trainingPlan.created");
        if (welcome != null) {
            welcome.done(userId);
        }
        // Cosa il piano ha preso dal riquadro, detto sotto la frase: o che non l'ha potuto leggere (05/11).
        if (note.failed()) {
            redirect.addFlashAttribute("planNoteKey", note.errorKey());
        } else if (!note.wishes().isEmpty()) {
            redirect.addFlashAttribute("planNoteSaid", PlanNoteSaid.of(note.wishes(), locale));
        } else if (draft.note() != null && !draft.note().isBlank()) {
            redirect.addFlashAttribute("planNoteKey", "trainingPlan.note.nothingForTheDays");
        }
        // Le schede di palestra che mancano le scrive Myono come schede vere (02/11, DA-FARE §65 passo 4): «Nuove», o meno
        // schede spuntate che palestre a settimana. Dopo il piano e fuori dalla sua transazione, perché chiamano il modello
        // (il ripiego di Java senza): se non si scrivono, le palestre restano quelle del generatore.
        PlanCalendar.Written written = new PlanCalendar.Written(outcome.written(), outcome.dropped(), outcome.counted(),
                outcome.alongside());
        int missing = PlanBookService.myonoCardsOf(request, cards);
        if (missing > 0 && programme.isAvailable()) {
            // The cards of the proposal go in as they were seen, on the days they were seen (PlanProposals#writeCards); without
            // them Myono writes the missing ones now, beside those the athlete ticked (03/11: «hai Gambe → scrive una parte alta»).
            written = (drafted != null && !drafted.failed() && !drafted.cards().isEmpty()
                    ? proposals.writeCards(userId, outcome.planId(), drafted)
                    : book.attachMyonoCards(userId, outcome.planId(),
                            gymBuilder.writeForAPlan(userId, missing, cards, PlanBookService.gymAskedOf(request)))).orElse(written);
        }
        // Dalla configurazione ancora aperta (31/10, la sezione «Il tuo allenamento»): il piano nasce e si torna lì, a
        // finirla. Senza, l'atleta restava sulla pagina del piano con la configurazione aperta alle spalle.
        if (onboarding.isOpen(userId)) {
            return "redirect:/welcome/" + app.myono.model.OnboardingStep.PLAN.id() + "#piano";
        }
        // Quante sedute sono entrate nel calendario, e quante no: a generatore spento non ne entra nessuna
        // per scelta, e la frase «i giorni erano di un altro piano» direbbe il falso.
        if (programme.isAvailable()) {
            sayWhatWasWritten(written, request.besideOthers(), locale, redirect);
        }
        // La carta grande «Il tuo piano si adatta a te» (04/11, Luca: «Quando creo un nuovo piano deve essere scritto bello
        // grande che si riadatterà ogni volta alle mie disponibilità»), e con il piano che parte da questa settimana anche i
        // giorni di questa settimana: le sedute sono già nei giorni senza sapere i suoi, e da adesso si sistemano (mock B).
        redirect.addFlashAttribute("planAdapts", true);
        redirect.addFlashAttribute("planThisWeek", !request.fromNextWeek());
        return "redirect:/piani/" + outcome.planId() + "?collega=true";
    }

    /**
     * «Nuovo piano» con le schede della creazione guidata gia' spuntate e le volte a settimana dei suoi passi (03/11): dove
     * porta «Mettila anche in calendario» quando l'atleta non ha un piano con la palestra ({@link #create}).
     */
    public static String newPlanWith(List<UUID> cards, int times) {
        StringBuilder url = new StringBuilder("/piani/nuovo?sedute=").append(times);
        cards.forEach(card -> url.append("&scheda=").append(card));
        return url.toString();
    }

    /** Il piano: le sue date, la sua durata, le sue settimane una alla volta, e quello che si puo' fare. */
    @GetMapping("/piani/{planId}")
    public String plan(@PathVariable UUID planId, @RequestParam(required = false) String collega,
            @RequestParam(required = false) String elimina,
            @RequestParam(required = false) Integer settimana, @RequestParam(required = false) Integer mese,
            Locale locale, Model model, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        var card = book.card(userId, planId, locale);
        if (card.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        if (card.get().ofSchedules()) {
            // Un piano fatto di schede ha la sua pagina (mock 4 dell'08/10): la settimana e lo stato di ogni seduta.
            // Inoltrato e non rimandato: lo stesso indirizzo, e il flash di «Metti in calendario» arriva con lui.
            return "forward:/piani/" + planId + "/schede";
        }
        model.addAttribute("plan", card.get());
        // Accanto agli altri, con il sì (30/11, Luca: «il sì vale per sempre, ma si dice»): i giorni con due dure insieme,
        // letti dalle righe a ogni visita, con «Non metterle». Dopo il sì o l'interruttore li dice già il flash.
        if (card.get().beside() == BesideChoice.ON && model.getAttribute("beside") == null && card.get().open()) {
            List<String> hard = book.hardTogether(userId, planId, locale);
            if (!hard.isEmpty()) {
                model.addAttribute("besideNow",
                        new app.myono.service.PlanProposals.Beside(true, true, 0, hard, List.of()));
            }
        }
        // Il piano appena nato da questa settimana: i giorni di questa settimana nella carta grande, da oggi.
        if (Boolean.TRUE.equals(model.getAttribute("planAdapts")) && Boolean.TRUE.equals(model.getAttribute("planThisWeek"))) {
            java.time.LocalDate today = athlete.now().today();
            java.time.LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
            model.addAttribute("adaptsWeek", weekDays.week(userId, monday));
            model.addAttribute("adaptsMonday", monday);
            model.addAttribute("adaptsToday", today);
        }
        var candidates = book.candidatesFor(userId, planId, locale);
        model.addAttribute("candidates", candidates);
        // Il foglio si apre da solo dopo «Crea il piano», e solo se c'e' qualcosa da collegare: un
        // foglio con zero scelte e un bottone «No» e' una domanda a cui si risponde per forza di no.
        model.addAttribute("linkOpen", collega != null && card.get().open() && !candidates.isEmpty());
        // Le date che se ne andrebbero con il piano (05/11): con almeno una, il cestino apre il foglio «Eliminare il piano?» che
        // chiede se toglierle o tenerle; senza, chiede come sempre. Con ?elimina il foglio arriva aperto, anche senza script.
        var going = events.goingWithThePlan(userId, planId);
        model.addAttribute("eraseEvents", going);
        model.addAttribute("eraseOpen", elimina != null && !going.isEmpty());
        // Le settimane scritte nel calendario, una alla volta (?settimana=N): una pagina con cinquantadue
        // settimane aperte e' una pagina che non si legge. A generatore spento resta «Proponi la settimana».
        model.addAttribute("generatorOn", programme.isAvailable());
        book.week(userId, planId, settimana, locale).ifPresent(week -> model.addAttribute("planWeek", week));
        // Il calendario del mese, quello delle attività (03/11, Luca: «Dopo aver confermato un piano di allenamento, la
        // schermata che si apre deve mostrarmi anche il calendario del mese»): lo stesso mese, con le date segnate sopra, e
        // senza ?mese quello di oggi, come il calendario.
        int centre = PlannedSessionController.centreMonth(mese);
        var month = planned.month(userId, centre);
        var marked = events.between(userId, month.cells().get(0).day(), month.cells().get(month.cells().size() - 1).day());
        model.addAttribute("month", month.withEvents(marked));
        model.addAttribute("monthOffset", centre);
        model.addAttribute("agendaWeekOffset", 0);
        // Le frecce del mese restano sul piano e sulla sua settimana.
        model.addAttribute("monthBase", "/piani/" + planId);
        model.addAttribute("monthWeek", model.getAttribute("planWeek") instanceof app.myono.dto.PlanWeekView week
                ? week.number() : 1);
        return "training/plan";
    }

    /** «Collega»: le date e i piani spuntati. Due piani collegati diventano uno. */
    @PostMapping("/piani/{planId}/collega")
    public String link(@PathVariable UUID planId,
            @RequestParam(required = false) List<String> eventi,
            @RequestParam(required = false) List<String> piani,
            RedirectAttributes redirect) {
        var survivor = book.link(currentUser.get().id(), planId, uuids(eventi), uuids(piani));
        if (survivor.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        redirect.addFlashAttribute("successKey",
                piani != null && !piani.isEmpty() ? "trainingPlan.merged" : "trainingPlan.linked");
        return "redirect:/piani/" + survivor.get();
    }

    /** Toglie una data dal piano: la data resta sul calendario. */
    @PostMapping("/piani/{planId}/scollega")
    public String unlink(@PathVariable UUID planId, @RequestParam(required = false) String evento,
            RedirectAttributes redirect) {
        book.unlink(currentUser.get().id(), planId, uuid(evento));
        redirect.addFlashAttribute("successKey", "trainingPlan.unlinked");
        return "redirect:/piani/" + planId;
    }

    /** Chiude il piano: le sedute che doveva ancora fare escono dal calendario ({@code PlanBookService.close}). */
    @PostMapping("/piani/{planId}/chiudi")
    public String close(@PathVariable UUID planId, RedirectAttributes redirect) {
        boolean closed = book.close(currentUser.get().id(), planId);
        redirect.addFlashAttribute(closed ? "successKey" : "planError",
                closed ? "trainingPlan.closed" : "trainingPlan.error.gone");
        return "redirect:/piani";
    }

    /**
     * «Togli dal calendario» delle schede senza un piano (31/10): le sedute ancora da fare se ne vanno, le altre restano.
     * Luca, con le palestre in calendario e nessun piano da chiudere: *«Il piano palestra non appare quindi non posso
     * cancellarlo»*.
     */
    @PostMapping("/piani/schede-sciolte/togli")
    public String forgetLooseCards(RedirectAttributes redirect) {
        planned.forgetLooseCards(currentUser.get().id());
        redirect.addFlashAttribute("successKey", "trainingPlan.loose.done");
        return "redirect:/piani";
    }

    /**
     * Elimina il piano e le sedute che aveva scritto, tranne quelle fatte: la regola di
     * {@link ProgrammeService#deletePlan}, che fino al 03/10 era la X della carta dei piani su «Gare, eventi e
     * obiettivi».
     *
     * <p>E le date collegate che l'atleta spunta (05/11, Luca: «eliminando un piano si deve chiedere se eliminare anche gli eventi
     * correlati o tenerli per integrarli in piani futuri», e poi: «deve sempre chiedere di selezionare eventi del piano da
     * eliminare. Diversamente devono rimanere»): gli {@code evento} spuntati se ne vanno prima ({@link
     * AthleteEventService#forgetWithThePlan}), perché i legami se ne vanno con il piano; quelli non spuntati, e tutti senza una
     * spunta, restano. Un valore che non è un id si ignora.
     *
     * <p>Prima di tutto l'esito del piano ({@link app.myono.service.PlanOutcomes#beforeDeleting}, 26/12): dopo, le date spuntate e
     * il legame delle sedute fatte non ci sono più.
     */
    @PostMapping("/piani/{planId}/elimina")
    public String delete(@PathVariable UUID planId, @RequestParam(required = false) List<String> evento,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        List<UUID> chosen = evento == null ? List.of() : evento.stream().map(PlanBookController::uuid)
                .filter(java.util.Objects::nonNull).distinct().toList();
        // The outcome first, while the plan still has its race, its tests and its done sessions (26/12).
        if (outcomes != null) {
            outcomes.beforeDeleting(userId, planId);
        }
        int forgotten = chosen.isEmpty() ? 0 : events.forgetWithThePlan(userId, planId, chosen);
        int removed = programme.deletePlan(userId, planId);
        redirect.addFlashAttribute(removed < 0 ? "planError" : "successKey", removed < 0 ? "trainingPlan.error.gone"
                : forgotten > 0 ? "programme.plans.deletedWithEvents" : "programme.plans.deleted");
        return "redirect:/piani";
    }

    /**
     * La risposta al foglio «colleghi questa gara a un piano?» dopo una data nuova.
     *
     * <p>Tre risposte: un piano aperto (il suo id), {@code nuovo} - il modulo «Nuovo piano» con la data
     * gia' scelta - o {@code no}, che non scrive niente.
     */
    @PostMapping("/piani/collega-evento")
    public String linkEvent(@RequestParam(required = false) String evento,
            @RequestParam(required = false) String scelta, RedirectAttributes redirect) {
        UUID eventId = uuid(evento);
        if (eventId == null || scelta == null || "no".equals(scelta)) {
            return "redirect:/programma#gare";
        }
        if ("nuovo".equals(scelta)) {
            return "redirect:/piani/nuovo?evento=" + eventId;
        }
        UUID planId = uuid(scelta);
        var survivor = planId == null ? java.util.Optional.<UUID>empty()
                : book.link(currentUser.get().id(), planId, List.of(eventId), List.of());
        if (survivor.isEmpty()) {
            redirect.addFlashAttribute("planError", "trainingPlan.error.gone");
            return "redirect:/piani";
        }
        redirect.addFlashAttribute("successKey", "trainingPlan.linked");
        return "redirect:/piani/" + survivor.get();
    }

    // ---------- lettura dei campi ----------

    private static String refused(String why, PlanDraft draft, RedirectAttributes redirect) {
        redirect.addFlashAttribute("planError", why);
        // Il passo del modulo a cui torna (30/11): quello della domanda sbagliata.
        redirect.addFlashAttribute("planStep", stepOf(why, draft));
        // Il tetto dei piani aperti dice il numero: senza, la frase usciva «Hai già {0} piani aperti» (04/11).
        if ("trainingPlan.error.tooMany".equals(why)) {
            redirect.addFlashAttribute("planErrorArg", PlanBookService.MOST_OPEN);
        }
        redirect.addFlashAttribute("draft", draft);
        return "redirect:/piani/nuovo";
    }

    /**
     * Il passo di «Nuovo piano» che fa la domanda di un rifiuto (30/11, il modulo a passi): con lo script il modulo si riapre
     * lì, e il rifiuto si legge accanto a quello che lo ha causato. Una tabella e non un pezzo del nome: indovinato da
     * «race» o «event», il Pro dei piani verso una gara (lo scopo, al passo 1) e le troppe date (un tetto, non una domanda)
     * riaprivano «Che gara?». Una chiave che non c'è torna all'ultimo passo; {@code TheRefusalOpensItsStepTest} chiede
     * che ogni rifiuto del modulo ci sia.
     */
    static int stepOf(String why) {
        return why == null ? LAST_STEP : STEP_OF_A_REFUSAL.getOrDefault(why, LAST_STEP);
    }

    /**
     * Like {@link #stepOf(String)}, with the draft's purpose: towards a race «duration» is the race day (past, or too far),
     * which sits in «La gara nuova», not in the weeks.
     */
    static int stepOf(String why, PlanDraft draft) {
        if ("trainingPlan.error.duration".equals(why) && draft != null && draft.is(PlanPurpose.RACE.name())) {
            return STEP_NEW_RACE;
        }
        return stepOf(why);
    }

    /** La chiave delle volte di una tessera: lo sport, e per «Un altro sport» (ALTRO) OTHER, come la casella. */
    static String timesKey(String discipline) {
        return "ALTRO".equals(discipline) ? "OTHER" : discipline;
    }

    /** Le tre domande, salvate quando il modulo le ha mandate e il piano è proposto. */
    private void saveIntake(UUID userId, app.myono.dto.AthleteIntake typed) {
        if (users == null || typed == null) {
            return;
        }
        app.myono.dto.AthleteIntakeForm intake = new app.myono.dto.AthleteIntakeForm();
        intake.setIntent(typed.intent());
        intake.setLimitations(typed.limitations());
        intake.setDietConditions(typed.dietConditions());
        intake.setNoDietConditions(typed.noDietConditions());
        users.saveIntake(userId, intake);
    }

    /**
     * Un rifiuto di un piano già proposto (la proposta, la nota, «Accanto»): torna al modulo con la bozza e con le domande
     * della palestra com'erano, dalla richiesta in attesa - senza, tornavano alle scelte di partenza.
     */
    private static String refusedPending(String why, PlanBookService.Request request, PlanDraft draft,
            RedirectAttributes redirect) {
        GymBriefForm asked = request == null || request.gym() == null ? null : GymBriefForm.of(request.gym().asked());
        if (asked != null) {
            redirect.addFlashAttribute("gymForm", asked);
        }
        return refused(why == null ? "trainingPlan.error.gone" : why, draft, redirect);
    }

    /** The last step of «Nuovo piano»: the summary and «Visiona proposta del piano» (one question per step since 12/12). */
    static final int LAST_STEP = 24;

    /** «La gara nuova»: its name and day. */
    static final int STEP_NEW_RACE = 3;

    /** The refusals of «Nuovo piano» and the step that asks their question ({@code training/plan-new.html}). */
    static final java.util.Map<String, Integer> STEP_OF_A_REFUSAL = java.util.Map.ofEntries(
            java.util.Map.entry("trainingPlan.error.purpose", 1),
            java.util.Map.entry(app.myono.service.PlanFeatures.Feature.RACE_PLANS.messageKey(), 1),
            java.util.Map.entry("trainingPlan.error.event", 2),
            java.util.Map.entry("trainingPlan.error.notOpened", 2),
            java.util.Map.entry("trainingPlan.error.raceDate", STEP_NEW_RACE),
            java.util.Map.entry("trainingPlan.error.mix", 5),
            java.util.Map.entry("trainingPlan.error.times", 5),
            java.util.Map.entry("trainingPlan.error.duration", 7),
            java.util.Map.entry("trainingPlan.error.noDays", 9),
            java.util.Map.entry("trainingPlan.error.cards", 14),
            java.util.Map.entry("trainingPlan.error.cards.tooMany", 14),
            java.util.Map.entry("trainingPlan.error.tooMany", LAST_STEP),
            java.util.Map.entry("trainingPlan.error.incomplete", LAST_STEP),
            java.util.Map.entry("event.error.tooFast", LAST_STEP));


    private static UUID uuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * I giorni di riposo, dai giorni spuntati in «Scegli i giorni in cui puoi allenarti» (dal 13/11; dal 03/11 il modulo
     * chiedeva il contrario, «I giorni in cui non puoi allenarti»): quelli della settimana che non sono spuntati. Il modulo
     * manda sempre anche un valore vuoto, che c'è con tutte le caselle tolte; senza il campo (una richiesta che non viene
     * dal modulo) non c'è nessun riposo. Un valore manomesso si ignora: una casella sbagliata non ferma il piano.
     */
    static Set<java.time.DayOfWeek> daysOff(List<String> on) {
        if (on == null) {
            return Set.of();
        }
        Set<java.time.DayOfWeek> days = java.util.EnumSet.allOf(java.time.DayOfWeek.class);
        for (String one : on) {
            if (one == null || one.isBlank()) {
                continue;
            }
            try {
                days.remove(java.time.DayOfWeek.valueOf(one.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException notADay) {
                // ignorato
            }
        }
        return Set.copyOf(days);
    }

    /** Gli id riconosciuti, al piu' quanti il foglio ne offre: una richiesta scritta a mano non gonfia niente. */
    private static List<UUID> uuids(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<UUID> found = new ArrayList<>();
        for (String one : raw) {
            UUID id = uuid(one);
            if (id != null && !found.contains(id)) {
                found.add(id);
            }
            if (found.size() >= PlanBookService.MOST_CANDIDATES + PlanBookService.MOST_OPEN) {
                break;
            }
        }
        return found;
    }

    /**
     * Un giorno del modulo: dal 03/10 il calendario del telefono manda {@code 2026-11-16}, e una richiesta
     * scritta a mano o una pagina aperta prima del rilascio puo' mandare «16/11/2026». La lettura e' quella
     * del profilo, che li legge tutti e due; illeggibile vale come non detto.
     */
    private static LocalDate date(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return ProfileController.readDate(raw.strip());
        } catch (java.time.format.DateTimeParseException notADate) {
            return null;
        }
    }

    /**
     * Un numero intero scritto con il tastierino - le settimane, i minuti e i secondi del passo: niente
     * segni, niente virgole, al piu' le cifre che la pagina lascia scrivere ({@code TextLimits}, la stessa
     * costante del campo). Illeggibile vale come non detto, e chi chiama decide se e' un rifiuto (le
     * settimane) o il ripiego del generatore (il passo, come era in {@code /programma}).
     */
    private static Integer whole(String raw, int most) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.strip();
        if (!trimmed.matches("[0-9]{1," + most + "}")) {
            return null;
        }
        return Integer.valueOf(trimmed);
    }

    /**
     * Un campo corto rimandato nel modulo - un numero, un giorno, un id, una scelta: tagliato a
     * quaranta caratteri, che ne tengono uno qualunque, perche' viaggia nella sessione.
     */
    private static String shortField(String raw) {
        return raw == null ? null : TextLimits.clip(raw, 40);
    }

    /**
     * Una regola che il piano ha preso dal riquadro di «Nuovo piano» (05/11), come la frase sotto «Piano creato» la dice: la
     * chiave ({@code trainingPlan.note.rule.*}), il giorno già scritto nella lingua dell'atleta, e la chiave della
     * disciplina quando c'è. Nel flash, quindi serializzabile.
     *
     * @param kinds the keys of the hard runs of the turn asked in the box ({@code run.write.kind.*}), in their order; empty
     *              for every other rule
     */
    public record PlanNoteSaid(String key, String day, String sportKey, List<String> kinds) implements Serializable {

        public PlanNoteSaid {
            kinds = kinds == null ? List.of() : List.copyOf(kinds);
        }

        public PlanNoteSaid(String key, String day, String sportKey) {
            this(key, day, sportKey, List.of());
        }

        /**
         * Le regole nell'ordine dei giorni: i giorni «no», poi le discipline, poi i giorni senza sedute dure, poi i «mai»; in
         * fondo il turno delle sedute dure di corsa, quando c'è.
         */
        static List<PlanNoteSaid> of(app.myono.dto.PlanWishes wishes, Locale locale) {
            List<PlanNoteSaid> said = new ArrayList<>();
            for (java.time.DayOfWeek day : java.time.DayOfWeek.values()) {
                if (wishes.off().contains(day)) {
                    said.add(new PlanNoteSaid("trainingPlan.note.rule.off", dayName(day, locale), null));
                }
                if (wishes.sports().containsKey(day)) {
                    said.add(new PlanNoteSaid("trainingPlan.note.rule.sport", dayName(day, locale),
                            "sport." + wishes.sports().get(day).name().toLowerCase(Locale.ROOT)));
                }
                if (wishes.easy().contains(day)) {
                    said.add(new PlanNoteSaid("trainingPlan.note.rule.easy", dayName(day, locale), null));
                }
                for (app.myono.model.SportType sport : java.util.EnumSet.copyOf(
                        wishes.never().getOrDefault(day, java.util.EnumSet.noneOf(app.myono.model.SportType.class)))) {
                    said.add(new PlanNoteSaid("trainingPlan.note.rule.never", dayName(day, locale),
                            "sport." + sport.name().toLowerCase(Locale.ROOT)));
                }
            }
            if (!wishes.runs().isEmpty()) {
                said.add(new PlanNoteSaid("trainingPlan.note.rule.runs", null, null,
                        wishes.runs().stream().map(run -> "run.write.kind." + run.name()).toList()));
            }
            return List.copyOf(said);
        }

        private static String dayName(java.time.DayOfWeek day, Locale locale) {
            String name = day.getDisplayName(java.time.format.TextStyle.FULL, locale == null ? Locale.ITALIAN : locale);
            return name.isEmpty() ? name : name.substring(0, 1).toUpperCase(locale == null ? Locale.ITALIAN : locale)
                    + name.substring(1);
        }
    }

    /**
     * Il modulo com'era scritto, per rimetterlo nei campi dopo un rifiuto o la domanda «collegali o
     * sostituisci?». Testi gia' tagliati alla loro misura: sta nella sessione fino alla pagina dopo.
     */
    public record PlanDraft(String purpose, String title, String discipline, String sport,
            String mode, String weeks, String until, String event, String race, String raceName,
            String raceOn, String goal, Short daysPerWeek, String baselineKm, String paceMin,
            String paceSec, String start, List<String> others, Map<String, String> times, String gymSource,
            List<String> cards, String alike, List<String> off, String note, String paceFiveMin, String paceFiveSec)
            implements Serializable {

        /** Le collezioni copiate: vedi il commento dentro. */
        public PlanDraft {
            // Copiate (13/11, SpotBugs EI_EXPOSE_REP): questo record esce dalla richiesta che lo crea - in sessione o in
            // una cache - e chi gli ha passato una collezione non deve poterla cambiare sotto a chi la legge dopo. Un
            // null resta null e un elemento null resta: cards nullo è «non risposto».
            cards = cards == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(cards));
            off = off == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(off));
            others = others == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(others));
            times = times == null ? null : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(times));
        }

        /** Senza il riquadro di «Nuovo piano»: com'era il modulo fino al 05/11. */
        public PlanDraft(String purpose, String title, String discipline, String sport, String mode, String weeks,
                String until, String event, String race, String raceName, String raceOn, String goal, Short daysPerWeek,
                String baselineKm, String paceMin, String paceSec, String start, List<String> others,
                Map<String, String> times, String gymSource, List<String> cards, String alike, List<String> off) {
            this(purpose, title, discipline, sport, mode, weeks, until, event, race, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, paceMin, paceSec, start, others, times, gymSource, cards, alike, off, null, null, null);
        }

        /** Senza il passo sui 5 km: com'era il modulo fino al 26/11. */
        public PlanDraft(String purpose, String title, String discipline, String sport, String mode, String weeks,
                String until, String event, String race, String raceName, String raceOn, String goal, Short daysPerWeek,
                String baselineKm, String paceMin, String paceSec, String start, List<String> others,
                Map<String, String> times, String gymSource, List<String> cards, String alike, List<String> off,
                String note) {
            this(purpose, title, discipline, sport, mode, weeks, until, event, race, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, paceMin, paceSec, start, others, times, gymSource, cards, alike, off, note, null, null);
        }

        /** Senza le altre discipline e senza la palestra: com'era il modulo fino al 31/10. */
        public PlanDraft(String purpose, String title, String discipline, String sport, String mode, String weeks,
                String until, String event, String race, String raceName, String raceOn, String goal, Short daysPerWeek,
                String baselineKm, String paceMin, String paceSec, String start) {
            this(purpose, title, discipline, sport, mode, weeks, until, event, race, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, paceMin, paceSec, start, List.of(), Map.of(), null, null, null, List.of());
        }

        /**
         * Lo stesso modulo con il passo sul km già scritto (26/11, Luca: il passo detto alla registrazione arriva in «Nuovo
         * piano», precompilato, e l'atleta lo cambia se è migliorato).
         */
        PlanDraft withPace(String minutes, String seconds, String fiveMinutes, String fiveSeconds) {
            return new PlanDraft(purpose, title, discipline, sport, mode, weeks, until, event, race, raceName, raceOn, goal,
                    daysPerWeek, baselineKm, minutes, seconds, start, others, times, gymSource, cards, alike, off, note,
                    fiveMinutes, fiveSeconds);
        }

        /** Se il giorno ({@code MONDAY}...) è un riposo, cioè non spuntato in «Scegli i giorni in cui puoi allenarti». */
        public boolean isOff(String day) {
            return off != null && off.contains(day);
        }

        /** «Nuove, me le scrive Myono» scelto: le righe delle schede si spengono. Il modulo nuovo parte da «Uso le mie». */
        public boolean newCards() {
            return "nuove".equals(gymSource);
        }

        /**
         * Se la scheda in posizione {@code index} è spuntata: com'era scritto dopo un rifiuto, e nel modulo nuovo le prime,
         * quante le palestre a settimana che il modulo propone (lo script le rispunta quando cambiano).
         */
        public boolean ticked(java.util.UUID id, int index) {
            if (cards != null) {
                return cards.contains(id.toString());
            }
            return index < Integer.parseInt(timesOf(SportType.STRENGTH.name()));
        }

        /** La risposta a «Due attività uguali di fila»: quella scritta, o quella di prima ({@code si}, {@code mai}, {@code chiedi} o null). */
        public String alikeOr(String before) {
            return alike != null ? alike : before;
        }

        /**
         * I menu delle altre discipline da rimettere nel modulo: quelle scelte, o un menu vuoto. Il vuoto serve a chi non
         * ha lo script, che senza il «+» non potrebbe aggiungerne nessuna; con lo script si toglie.
         */
        public List<String> otherMenus() {
            return others == null || others.isEmpty() ? java.util.Collections.singletonList("") : others;
        }

        /** I giorni a settimana scelti per una disciplina; due quando non c'è niente, la pastiglia accesa all'inizio. */
        public String timesOf(String sport) {
            String written = times == null ? null : times.get(sport);
            return written == null || written.isBlank() ? "2" : written;
        }

        /**
         * Il modulo vuoto, con lo scopo che la data da cui si arriva suggerisce: una gara o un test
         * sono «Gara», un rientro un rientro, un intervento il rientro da un infortunio; un'altra data
         * nessuno, e il menu dice «Scegli». Si cambia in un tocco; vuoto, chi arriva da «Crea un piano per questo rientro» dovrebbe dire due volte la
         * stessa cosa.
         *
         * <p>I giorni in cui si può allenare partono tutti spenti (25/11, Luca: <i>«sembra che devi selezionare ma in realtà
         * li stai togliendo, sarebbe meglio averli tutti disattivati»</i>): l'atleta accende quelli che vuole, e senza
         * nessuno il server lo dice invece di fare un piano senza giorni.
         */
        public static PlanDraft fresh(EventKind from) {
            String purpose = from == null ? null : switch (from) {
                case RACE, TEST -> PlanPurpose.RACE.name();
                case RETURN -> PlanPurpose.ACTIVITY_RETURN.name();
                case SURGERY -> PlanPurpose.INJURY_RETURN.name();
                case OTHER -> null;
            };
            return new PlanDraft(purpose, null, null, null, "settimane", "8", null, null, null, null,
                    null, null, (short) 5, null, null, null, null, List.of(), Map.of(), null, null, null, NO_DAY_CHOSEN);
        }

        /** Ogni giorno della settimana come riposo: nessun giorno spuntato in «Scegli i giorni in cui puoi allenarti». */
        private static final List<String> NO_DAY_CHOSEN =
                Arrays.stream(DayOfWeek.values()).map(Enum::name).toList();

        /**
         * Il modulo per le schede appena create dalla creazione guidata (03/11): la palestra, migliorare nello sport, le volte
         * a settimana dei passi di prima (da 2 a 7 come le pastiglie) e le schede spuntate sotto «Uso le mie». I giorni partono
         * spenti, come nel modulo vuoto ({@link #fresh}).
         */
        public static PlanDraft forTheCards(List<String> cards, Integer times) {
            int perWeek = times == null ? PlanBookService.MOST_CARDS_PER_GYM_DAY : Math.max(2, Math.min(7, times));
            return new PlanDraft(PlanPurpose.IMPROVE_SPORT.name(), null, SportType.STRENGTH.name(), null, "settimane", "8",
                    null, null, null, null, null, null, (short) perWeek, null, null, null, null, List.of(),
                    // Uno sport solo: le volte della tessera sono quelle chieste, fino a sette (dal 30/11 vincono su «Giorni a
                    // settimana»; con il tetto del mix, cinque, un piano di sei palestre nasceva da cinque).
                    Map.of(SportType.STRENGTH.name(), Integer.toString(perWeek)), "mie", List.copyOf(cards), null,
                    NO_DAY_CHOSEN);
        }

        public boolean is(String wanted) {
            return wanted.equals(purpose);
        }

        public boolean byDate() {
            return "data".equals(mode);
        }
    }
}
