package app.myono.controller;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import app.myono.dto.AthleteEventView;
import app.myono.dto.WeekAtAGlance;
import app.myono.dto.SetupBanner;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import app.myono.dto.DailyCheckInForm;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.HealthSleepView;
import app.myono.dto.HealthStepsView;
import app.myono.dto.PhoneBehind;
import app.myono.dto.MemoryEntry;
import app.myono.security.CurrentUser;
import app.myono.util.RenderTrace;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteEventService;
import app.myono.service.DailyCheckInService;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.DashboardService;
import app.myono.service.LastSessionsService;
import app.myono.service.MacroCycleService;
import app.myono.service.MemoryService;
import app.myono.service.NextWorkoutService;
import app.myono.service.PlannedSessionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WeightLogService;
import app.myono.service.WorkoutSessionService;

/**
 * The first screen after sign-in (RF-09).
 *
 * <p>The figures come from one cached call ({@link DashboardService#summaryFor}), which is what keeps
 * the page inside the 300 ms budget even as an athlete's history grows (spec NFR-P1); everything
 * else on the page is a short read of its own, counted by {@code TheHomeCountsItsQueriesIT}.
 */
@Controller
public class DashboardController {

    private final DashboardService dashboard;
    private final MemoryService memory;
    private final NutritionCardModel cardModel;
    /**
     * Se la lettura dal telefono esiste per questo deploy.
     *
     * <p>Lo stesso valore che legge la pagina Connessioni, e per la stessa ragione: con il pilota
     * spento quella lettura non c'è, e una riga in fondo alla home che invita a collegarla sarebbe
     * una funzione presentata come disponibile quando non lo è.
     */
    @org.springframework.beans.factory.annotation.Value("${app.health.enabled:false}")
    private boolean healthEnabled;

    private final NextWorkoutService nextWorkout;
    private final PlannedSessionService planned;
    private final DailyEnergyService dailyEnergy;
    private final app.myono.service.HealthStepsService healthSteps;
    private final app.myono.service.HealthConsentService healthConsent;
    private final app.myono.service.HealthSleepService healthSleep;
    private final DailyCheckInService checkIns;
    private final LastSessionsService lastSessions;
    private final DashboardCommentService boxComments;
    private final WeightLogService weights;
    private final UserService users;
    private final TrainingPlanService plans;
    private final WorkoutSessionService workouts;

    private final CurrentUserProvider currentUserProvider;
    private final CurrentAthlete athlete;
    private final app.myono.service.RacesWaitingForAResult racesWaiting;
    private final AthleteEventService athleteEvents;
    private final MacroCycleService cycles;
    private final app.myono.service.HeavyLegs heavyLegs;
    private final app.myono.service.PainFollowUp painFollowUp;
    private final app.myono.service.SchedulePlanService schedulePlans;

    /**
     * How recent a note has to be for the dashboard to call it new.
     *
     * <p>There is no "seen" marker on a note and this is not the place to invent one: a column that
     * has to be written on every visit to /memory, to decide the wording of one line, costs more
     * than it is worth. A week is what the card means by lately, and the count says so.
     */
    private static final Duration NEW_NOTES_WINDOW = Duration.ofDays(7);

    /**
     * What the card «Nuove osservazioni» may show: a habit Myono worked out, born in the window, still open and not set
     * aside. Only habits: a chat summary or a note is what the athlete said, and they know it already (19/12, Luca: «deve
     * mostrare anteprima di quelle create da myono non i riassunti chat»). A habit hidden with «Non è così» leaves every
     * prompt and the home too (03/10).
     */
    static List<MemoryEntry> newNotesSince(List<MemoryEntry> memories, Instant since) {
        return savedNotes(memories).stream().filter(entry -> entry.createdAt().isAfter(since)).toList();
    }

    /**
     * What the Vetro card «Ultime osservazioni» previews: the habits Myono worked out, open and not set aside, whatever their
     * age. With the week of {@link #newNotesSince} the card left the home as soon as seven days passed without a new one
     * (Luca, 23/12: «Sono sparite le ultime osservazioni da sotto la home»).
     */
    static List<MemoryEntry> savedNotes(List<MemoryEntry> memories) {
        return memories.stream().filter(entry -> entry.isHabit() && entry.isOpen() && !entry.isHidden()).toList();
    }

    /** La settimana da impostare, che la carta della home chiede la domenica e il lunedì (29/10). */
    private final app.myono.service.WeekAvailabilityService weekAvailability;

    /** Le sedute del piano della settimana da sistemare, che la carta conta (31/10, F4). */
    private final app.myono.service.AdaptedWeekService adaptedWeeks;

    /** «Imposta il tuo piano», la carta grande in cima per chi non ha un piano (02/11). */
    private final app.myono.service.PlanNudge planNudge;
    /** I messaggi che il coach scrive da solo in chat (05/11): li scrive all'apertura della home, in sottofondo. */
    private final app.myono.service.CoachNudges nudges;
    /** «Quanto hai spinto?» sull'ultimo allenamento che non lo dice (07/11). */
    private final app.myono.service.EffortAsk efforts;
    /** Il percorso del test: un testo accettato che ha una versione nuova è una nota in cima (07/11). */
    private final app.myono.service.TesterAgreements agreements;

    /** La carta di benvenuto (07/11); null nelle prove che costruiscono la home senza, e allora la carta non c'è. */
    private app.myono.service.Welcome welcome;

    private app.myono.service.FeedService feed;

    /**
     * The feed of the home's «Feed» tab (14/12): drawn here only when the address opens that tab; otherwise home-tabs.js
     * fetches it as soon as the home is drawn. Drawn at every visit it cost the home a query per kind per author.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setFeed(app.myono.service.FeedService feed) {
        this.feed = feed;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWelcome(app.myono.service.Welcome welcome) {
        this.welcome = welcome;
    }

    private app.myono.service.PhoneHistoryService phoneHistory;

    /** The last seven days of the phone figures, for the lines on the new Bento's tiles (15/12); null in the tests that build the home without. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setPhoneHistory(app.myono.service.PhoneHistoryService phoneHistory) {
        this.phoneHistory = phoneHistory;
    }

    private app.myono.service.HomeNotices homeNotices;

    /** The X on the notices that open over the Home (23/12); null in the tests, and then they stay in the page. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHomeNotices(app.myono.service.HomeNotices homeNotices) {
        this.homeNotices = homeNotices;
    }

    private app.myono.service.MuscleRecovery recovery;

    /** The silhouette of the recovery, on the Vetro home (22/12). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRecovery(app.myono.service.MuscleRecovery recovery) {
        this.recovery = recovery;
    }

    /** I referti medici (20/11): la carta «Novità» per chi non ha ancora risposto; null nelle prove, e allora la carta non c'è. */
    private app.myono.service.MedicalReportService medicalReports;


    @org.springframework.beans.factory.annotation.Autowired
    public DashboardController(
            DashboardService dashboard,
            MemoryService memory,
            NutritionCardModel cardModel,
            NextWorkoutService nextWorkout,
            PlannedSessionService planned,
            DailyEnergyService dailyEnergy,
            app.myono.service.HealthStepsService healthSteps,
            app.myono.service.HealthConsentService healthConsent,
            app.myono.service.HealthSleepService healthSleep,
            DailyCheckInService checkIns,
            LastSessionsService lastSessions,
            DashboardCommentService boxComments,
            WeightLogService weights,
            UserService users,
            TrainingPlanService plans,
            WorkoutSessionService workouts,
            CurrentUserProvider currentUserProvider,
            CurrentAthlete athlete,
            app.myono.service.RacesWaitingForAResult racesWaiting,
            AthleteEventService athleteEvents,
            MacroCycleService cycles,
            app.myono.service.HeavyLegs heavyLegs,
            app.myono.service.PainFollowUp painFollowUp,
            app.myono.service.SchedulePlanService schedulePlans,
            app.myono.service.WeekAvailabilityService weekAvailability,
            app.myono.service.AdaptedWeekService adaptedWeeks,
            app.myono.service.PlanNudge planNudge,
            app.myono.service.CoachNudges nudges,
            app.myono.service.EffortAsk efforts,
            app.myono.service.TesterAgreements agreements, app.myono.service.MedicalReportService medicalReports) {
        this.medicalReports = medicalReports;
        this.agreements = agreements;
        this.efforts = efforts;
        this.nudges = nudges;
        this.planNudge = planNudge;
        this.weekAvailability = weekAvailability;
        this.adaptedWeeks = adaptedWeeks;
        this.schedulePlans = schedulePlans;
        this.dashboard = dashboard;
        this.memory = memory;
        this.cardModel = cardModel;
        this.nextWorkout = nextWorkout;
        this.planned = planned;
        this.dailyEnergy = dailyEnergy;
        this.healthSteps = healthSteps;
        this.healthConsent = healthConsent;
        this.healthSleep = healthSleep;
        this.checkIns = checkIns;
        this.lastSessions = lastSessions;
        this.boxComments = boxComments;
        this.weights = weights;
        this.users = users;
        this.plans = plans;
        this.workouts = workouts;
        this.cycles = cycles;
        this.currentUserProvider = currentUserProvider;
        this.athlete = athlete;
        this.racesWaiting = racesWaiting;
        this.athleteEvents = athleteEvents;
        this.heavyLegs = heavyLegs;
        this.painFollowUp = painFollowUp;
    }

    /** Senza i messaggi del coach in chat: le prove che costruiscono il controller a mano. */
    public DashboardController(
            DashboardService dashboard,
            MemoryService memory,
            NutritionCardModel cardModel,
            NextWorkoutService nextWorkout,
            PlannedSessionService planned,
            DailyEnergyService dailyEnergy,
            app.myono.service.HealthStepsService healthSteps,
            app.myono.service.HealthConsentService healthConsent,
            app.myono.service.HealthSleepService healthSleep,
            DailyCheckInService checkIns,
            LastSessionsService lastSessions,
            DashboardCommentService boxComments,
            WeightLogService weights,
            UserService users,
            TrainingPlanService plans,
            WorkoutSessionService workouts,
            CurrentUserProvider currentUserProvider,
            CurrentAthlete athlete,
            app.myono.service.RacesWaitingForAResult racesWaiting,
            AthleteEventService athleteEvents,
            MacroCycleService cycles,
            app.myono.service.HeavyLegs heavyLegs,
            app.myono.service.PainFollowUp painFollowUp,
            app.myono.service.SchedulePlanService schedulePlans,
            app.myono.service.WeekAvailabilityService weekAvailability,
            app.myono.service.AdaptedWeekService adaptedWeeks,
            app.myono.service.PlanNudge planNudge) {
        this(dashboard, memory, cardModel, nextWorkout, planned, dailyEnergy, healthSteps, healthConsent, healthSleep, checkIns, lastSessions, boxComments, weights, users, plans, workouts, currentUserProvider, athlete, racesWaiting, athleteEvents, cycles, heavyLegs, painFollowUp, schedulePlans, weekAvailability, adaptedWeeks, planNudge, null, null, null, null);
    }

    /**
     * Quante settimane avanti e indietro si puo' scorrere la striscia.
     *
     * <p>Un trimestre per parte. Oltre, la striscia non e' piu' il programma della settimana ma un
     * archivio, e per quello ci sono lo storico e il calendario del mese. Serve anche a chiudere la
     * porta a {@code ?week=100000}, che altrimenti sarebbe una lettura su un intervallo assurdo
     * chiesta da chiunque sappia scrivere un indirizzo.
     */
    private static final int FURTHEST_WEEK = 12;

    /** How many observations the Vetro home previews (22/12, Luca: «anteprima ultime 2/3 osservazioni salvate»). */
    private static final int LAST_NOTES = 3;

    /**
     * Renders the home.
     *
     * <p>Each embedded section is the same fragment its standalone route uses, so this method's
     * job is simply to supply what those fragments expect. The dashboard figures come from one
     * cached call; everything else is a short read of its own, counted by
     * {@code TheHomeCountsItsQueriesIT}.
     */
    // Only /dashboard now: "/" is the public page, and LandingController sends an athlete who is
    // already signed in here. Two mappings for one screen would have meant the sales page and the
    // dashboard both claiming the root.
    @GetMapping("/dashboard")
    public String dashboard(Model model, jakarta.servlet.http.HttpServletRequest request,
            @RequestParam(name = "week", required = false) Integer week) {
        CurrentUser user = currentUserProvider.get();
        // La finestra mobile del piano di schede si allunga all'apertura dell'app (DA-FARE §37, decisione 6): prima di
        // leggere la settimana, cosi' la home mostra le sedute appena scritte. Una query quando non tocca.
        schedulePlans.topUpIfDue(user.id());
        // I messaggi che il coach scrive da solo in chat (05/11, CoachNudges): prima di disegnare la home, che accende il pallino
        // del fumetto per quello che ha appena scritto (06/11, Davide: «non è apparso il pallino delle notifiche» - in
        // sottofondo si accendeva alla pagina dopo). Al più un giro ogni dieci minuti per atleta, e un errore lì non tocca la
        // pagina: la home si disegna senza i messaggi, che il giro dopo riprende.
        if (nudges != null && nudges.homeMayCatchUp(user.id())) {
            try {
                if (nudges.catchUp(user.id(), org.springframework.context.i18n.LocaleContextHolder.getLocale()) > 0) {
                    model.addAttribute("coachUnread", true);
                }
            } catch (RuntimeException failed) {
                org.slf4j.LoggerFactory.getLogger(DashboardController.class).warn("Coach nudges not written: {}",
                        failed.getClass().getSimpleName());
            }
        }
        // Where a slow render went, logged only when it was slow. A load test found this page at a
        // p95 of fourteen seconds with about a second and a half of database behind it, no pool
        // contention and 281 ms of garbage collection across three minutes: nine tenths of the time
        // was in none of the things that had been measured. This is what names the phase, from
        // production, before anything is rewritten on a guess.
        RenderTrace trace = RenderTrace.start();
        // Lasciata sulla richiesta perche' SlowRequestLog la ritrovi: quel filtro misura tutta la
        // richiesta, questa traccia misura solo il controller, e la differenza fra le due e' la
        // risposta - il tempo sta nel costruire il modello, o dopo, nel rendere la pagina.
        trace.leaveOn(request);

        model.addAttribute("displayName", user.displayName());
        // «Imposta il tuo piano» (Luca, 02/11): la carta grande sotto «Oggi» (dal 06/12; era sotto il saluto), a chi non ha un
        // piano aperto né una seduta scritta a mano ancora davanti, finché non la tocca e di nuovo sette giorni esatti dopo il tocco se il piano non c'è
        // ancora (PlanNudge). Una query: la riga dell'account e un EXISTS sui piani e uno sulle sedute. Letto solo dal template.
        // Il benvenuto (07/11, Welcome): finché c'è, «Imposta il tuo piano» no - due carte grandi per la stessa cosa.
        app.myono.service.Welcome.Card welcomeCard = welcome == null ? null : welcome.showsFor(user.id()).orElse(null);
        model.addAttribute("welcome", welcomeCard);
        // La novità dei referti medici (V238, 20/11): una carta sola alla volta con il benvenuto e «Imposta il tuo piano», e solo
        // a chi non ha risposto né dato il consenso. Una query sulla riga dell'account.
        model.addAttribute("reportNotice", welcomeCard == null && medicalReports != null
                && medicalReports.noticeDue(user.id()));
        // One pop-up at a time, from one read of the account: on the first day the phone and the guide to the first plan (28/12),
        // then the new phone reading and the research question (25/12).
        boolean phoneHere = healthEnabled && NativeAppAdvice.isNative(request.getHeader("User-Agent"));
        app.myono.model.UserAccount.HomeAsk homeAsk = users.homeAskOf(user.id(), phoneHere);
        if (homeAsk == app.myono.model.UserAccount.HomeAsk.PLAN_GUIDE
                || homeAsk == app.myono.model.UserAccount.HomeAsk.PLAN_GUIDE_AGAIN) {
            if (planNudge.hasAPlan(user.id(), athlete.now())) {
                users.endThePlanGuide(user.id());
                homeAsk = users.homeAskOf(user.id(), phoneHere);
            }
        }
        boolean firstDay = homeAsk == app.myono.model.UserAccount.HomeAsk.PHONE_CHOICE
                || homeAsk == app.myono.model.UserAccount.HomeAsk.PLAN_GUIDE
                || homeAsk == app.myono.model.UserAccount.HomeAsk.PLAN_GUIDE_AGAIN;
        model.addAttribute("firstDay", firstDay ? homeAsk.name() : null);
        app.myono.service.PlanNudge.Ask planAsk = firstDay || welcomeCard != null ? null : planNudge.asksFor(user.id(), athlete.now());
        model.addAttribute("planNudge", planAsk != null && planAsk.shown());
        model.addAttribute("planFinished", planAsk != null && planAsk.finished() != null ? planAsk : null);
        boolean phoneReadsNews = homeAsk == app.myono.model.UserAccount.HomeAsk.PHONE_READS;
        model.addAttribute("phoneReadsNews", phoneReadsNews);
        model.addAttribute("researchAsk", homeAsk == app.myono.model.UserAccount.HomeAsk.RESEARCH);
        if (phoneReadsNews) {
            model.addAttribute("phoneNewsStore", NativeAppAdvice.storeOf(request.getHeader("User-Agent")));
        }
        // Un testo del percorso del test cambiato (07/11): una riga dall'indice delle accettazioni, nessuna nota quasi sempre.
        model.addAttribute("agreementChanges", agreements == null ? java.util.List.of() : agreements.changed(user.id()));
        // La data dell'atleta, in cima alla pagina (l'ora c'e' stata fino al 04/11). Chiesta dopo una sera in cui i coach
        // hanno sbagliato giorno in quattro modi diversi: "metti in alto in homepage la data
        // corrente". Serve a chi legge - la settimana di allenamento finisce domenica notte, e
        // saperlo cambia come si legge tutto il resto della pagina - e serve a chi indaga, perche'
        // e' LO STESSO valore che entra nei prompt del coach, da CurrentAthlete.now(). Se un giorno
        // il coach sbagliasse ancora data, la riga in cima dice subito se ha sbagliato lui o se
        // l'applicazione intera crede di essere in un altro giorno.
        model.addAttribute("todayLabel", athlete.now()
                .readable(org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        DashboardSummary summary = dashboard.summaryFor(user.id());
        model.addAttribute("summary", summary);
        // «Sistema la settimana»: la domenica la prossima, il lunedì questa, finché non è sistemata in «Riorganizza» (Luca,
        // 29/10; dal 13/11 la carta porta lì, e senza un piano non compare). Una lettura, e solo in quei due giorni.
        java.time.LocalDate dayOfTheCard = app.myono.service.AthleteClock.noticeDayOf(athlete.now());
        // Before 04:00 the notices of the new day wait (31/12): the weight and today's schedule are asked in the morning.
        boolean newDayStarted = dayOfTheCard.equals(athlete.now().today());
        // La settimana dei giorni e l'ultimo check-up, letti una volta per tutta la pagina (20/11, DA-FARE §83): la carta qui,
        // la sua settimana del piano, i giorni di riposo dei riquadri e la riga dei DOMS li leggevano ognuno per sé.
        var pageReads = app.myono.service.OnePageReads.of(user.id(), weekAvailability, checkIns);
        weekAvailability.toAskOnTheHome(user.id(), dayOfTheCard, pageReads).ifPresent(toSet -> {
            model.addAttribute("weekToSet", toSet);
            model.addAttribute("weekToSetIsNext", toSet.isAfter(dayOfTheCard));
            // Quante sedute del piano e quante chiave (31/10, F4): con nessuna, la carta non compare.
            model.addAttribute("weekToSetPlan", adaptedWeeks.plannedOf(user.id(), toSet, pageReads));
        });
        trace.mark("summary");
        // A selected local weekday produces one top-level reminder until the weight row itself was
        // updated today. It is derived on every render, so there is no stale dismissed flag.
        //
        // Letto da gatherBanners, in Java, e non da un template: il 22/09 una pulizia che cercava gli
        // attributi solo nei template l'ha dato per morto e l'ha tolto, e il promemoria e' sparito
        // dalla home senza che niente andasse rosso. TheHomeBannersAreLitTest esegue il controller.
        model.addAttribute("weightReminderDue", newDayStarted && weights.reminderDue(user.id()));

        // Five subjective signals for the athlete's current waking day. A flashed form wins after
        // invalid input, otherwise today's existing answers prefill the editor. The separate model
        // attribute keeps this self-report visibly and semantically apart from the load score above.
        var dailyCheckIn = checkIns.today(user.id()).orElse(null);
        model.addAttribute("dailyCheckIn", dailyCheckIn);
        // E il commento in testa lo sa senza rileggerlo (01/12): al mattino aspetta il check-up (DashboardCommentService).
        pageReads.checkUpRead(dailyCheckIn != null);
        // «Come stai oggi?» (03/11): i giri di oggi, in cima al foglio che la home apre sul posto.
        model.addAttribute("checkUpThread", CheckUpTalkController.turnsOf(request.getSession(false), user.id(),
                checkIns.day(user.id())));
        if (!model.containsAttribute("checkInForm")) {
            model.addAttribute("checkInForm", dailyCheckIn == null
                    ? new DailyCheckInForm()
                    : DailyCheckInForm.from(dailyCheckIn));
        }

        // What the week still owes: the verdict under the seven columns of the week card, and "rest"
        // when the load says so. Until it existed the athlete read four cards of figures and decided
        // for themselves. Arithmetic over rows we already hold - no model call, and nothing new
        // stored anywhere.
        //
        // effectiveRatio, not acuteChronicRatio. This card was left on the old figure when the
        // tile moved onto the athlete's declared plan, so on the same screen the tile read "0% of
        // the 3 sessions you set yourself" and this card read "the week is well above your average,
        // the honest next session is rest". Both from the same summary, four centimetres apart.
        model.addAttribute("nextWorkout",
                nextWorkout.forAthlete(user.id(), summary.effectiveRatio()));
        trace.mark("checkIn");
        /*
          QUALE GIORNO E' APERTO quando la pagina si apre, prima che si tocchi qualunque colonna.

          La giornata programmata piu' vicina, che e' esattamente quella di cui il riquadro parlava
          quando ce n'era uno solo: chi non tocca niente vede quello che vedeva prima.

          Solo il GIORNO, non le sedute: quelle le porta weekPlans, che le ha gia' per tutti e
          ventuno i riquadri. Passarle anche qui vorrebbe dire la stessa giornata letta due volte e
          due posti in cui puo' diventare diversa.
        */
        LocalDate openDay = planned.next(user.id()).stream()
                .map(app.myono.dto.PlannedSessionView::plannedOn)
                .findFirst()
                .orElse(null);
        model.addAttribute("openDay", openDay);
        /*
          La seduta di cui chiedere il perche', o null.

          Una sola, la piu' vecchia fra quelle che nessuno ha ne' fatto ne' dichiarato saltate. Tre
          schede aperte insieme sono un modulo, e un modulo lo si chiude senza leggerlo; una domanda
          sola si risponde. Le altre tornano domani, se ci sono ancora.
        */
        model.addAttribute("skipAsk", planned.missed(user.id()).stream()
                .filter(session -> session.isOverdue(dayOfTheCard)).findFirst().orElse(null));
        // I giorni su cui «l'ho fatta un altro giorno» puo' spostarla: da oggi, dell'atleta, fino
        // all'ultimo che lo spostamento accetta.
        model.addAttribute("skipMoveFrom", athlete.now().today());
        model.addAttribute("skipMoveTo", PlannedSessionService.lastMovableDay(athlete.now().today()));
        /*
          Le date che l'atleta ha segnato: una gara, un test, un rientro, un intervento.

          Con i giorni gia' contati, perche' "fra 23 giorni" e "23 giorni fa" sono la stessa
          sottrazione con il segno opposto ed e' il segno la cosa che si perde. Il coach aveva
          chiamato "in arrivo" una gara del giorno prima, leggendo una nota che diceva "oggi".

          Lette UNA VOLTA e usate due: le colonne della settimana e le righe sotto di lei. Due letture
          della stessa tabella nella stessa pagina sono due risposte che un giorno non coincidono.
        */
        List<AthleteEventView> marked = athleteEvents.forTheDashboard(user.id());
        /*
          Le gare finite che aspettano il loro risultato.

          UNA QUERY, e bastano gli indici che ci sono gia': la finestra e' di tre giorni, quindi il
          database legge al massimo quattro righe per l'indice (user_id, event_on) e ne scarta
          quelle che hanno gia' un risultato con un NOT EXISTS sull'indice della chiave esterna. Su
          questa pagina - la piu' aperta dell'applicazione - una query per riga sarebbe la forma che
          arriva in produzione sembrando a posto.

          Quella di oggi si chiede quando e' arrivata la sua corsa, se no da domani (29/12): l'ora di
          partenza non si chiede piu'.
        */
        List<app.myono.dto.ResultPrompt> waiting = racesWaiting.waitingFor(user.id(), athlete.now());
        model.addAttribute("racesWaiting", waiting);
        /*
          E la prossima, che sta sotto la striscia della settimana: SENZA le gare che «Com'e'
          andata?» sta gia' chiedendo, e senza quelle di oggi gia' finite.

          La sera di una gara la stessa gara e' due cose - finita, e ancora "oggi", che conta come
          prossima - e fino al 26/09 finiva due volte sulla stessa schermata; scritto il tempo, poi,
          tornava fra le prossime con «oggi · Modifica», come se dovesse ancora cominciare
          (verifiche del 26/09). Una gara finita non e' "la prossima": o aspetta il suo risultato, e
          lo chiede «Oggi», o l'ha avuto, e sulla home non ha piu' niente da dire. Tolta dalle
          prossime e non dalle colonne della settimana: la gara di oggi resta segnata sul suo giorno.
        */
        java.util.Set<java.util.UUID> asked = waiting.stream()
                .map(app.myono.dto.ResultPrompt::eventId)
                .collect(Collectors.toSet());
        java.util.Set<java.util.UUID> over = athleteEvents.overToday(user.id(), marked);
        List<AthleteEventView> ahead = marked.stream()
                .filter(event -> !asked.contains(event.id()) && !over.contains(event.id()))
                .toList();
        // Quella verso cui si sta andando, o null. "Oggi" conta come prossima: il giorno della gara
        // e' il giorno in cui la riga serve di piu'.
        model.addAttribute("nextEvent", AthleteEventView.nextOf(ahead));
        // E tutte quelle dietro di lei: "+ altre X in caso ci siano piu' eventi o gare programmati".
        // Dalla stessa lista gia' letta, non da una seconda interrogazione - vedi il commento sopra.
        model.addAttribute("upcomingEvents", AthleteEventView.upcomingOf(ahead));
        // La gara della settimana ha la sua carta sopra «In programma», da sette giorni prima (Luca, 03/10).
        AthleteEventView raceCard = AthleteEventView.raceCardOf(ahead);
        model.addAttribute("raceCard", raceCard);
        // E il test, come una gara (03/11, Luca: «crea una card apposita in "in programma" [...] e trattalo come fosse una gara»),
        // ogni test della settimana con la sua carta (06/11): il test di corsa di domani, dopo quello di forza di oggi. Nel
        // modello più giù, senza quelli annullati con la loro seduta (10/11), che si vedono solo con la settimana letta.
        List<AthleteEventView> testCards = AthleteEventView.testCardsOf(ahead);
        /*
          La striscia, e le due settimane che le stanno accanto.

          "Scorrendo a sinistra si deve poter vedere la settimana seguente, scorrendo a destra devo
          poter retrocedere e vedere la settimana passata." Quello che si scorre col dito e' roba
          gia' nella pagina: un carosello che va a prendere il pannello mentre lo si trascina mostra
          un buco. Costano una lettura sola in tutto - vedi weeksAround.

          Con addosso le date segnate: "rendi evidente dove ho fissato un evento". Una gara di
          domenica cambia il mercoledi', e si deve vedere anche scorrendo avanti di una settimana.
        */
        int centre = Math.max(-FURTHEST_WEEK, Math.min(FURTHEST_WEEK, week == null ? 0 : week));
        /*
          E, se c'e' un blocco di preparazione aperto, dove cade ognuna delle tre dentro il blocco:
          "il riquadro «Programma settimanale» deve mostrare in che punto del viaggio si trova
          l'atleta". Letto una volta per tutte e tre - e' un conto su due date, non una query per
          settimana - e vuoto per chi non sta preparando niente, che e' la pagina di sempre.
        */
        List<app.myono.dto.CycleWeek> block = cycles.blockFor(user.id());
        List<WeekAtAGlance> bare = planned.weeksAround(user.id(), centre - 1, centre + 1);
        // E le gare già corse da una corsa registrata (01/11): sono fatte, e la corsa è la gara, non un'attività in più.
        // Solo quelle dei giorni che la striscia mostra: le date della home arrivano a sessanta giorni indietro.
        java.time.LocalDate firstShown = bare.isEmpty() ? null : bare.get(0).monday();
        java.time.LocalDate lastShown = bare.isEmpty() ? null : bare.get(bare.size() - 1).monday().plusDays(6);
        java.util.Set<java.util.UUID> racesRun = firstShown == null ? java.util.Set.of()
                : athleteEvents.racesRun(user.id(), marked.stream()
                        .filter(event -> !event.eventOn().isBefore(firstShown) && !event.eventOn().isAfter(lastShown))
                        .toList(), athlete.now().today());
        List<WeekAtAGlance> window = bare.stream()
                .map(seven -> seven.withEvents(marked, racesRun).inCycle(block))
                .toList();
        model.addAttribute("weekOffset", centre);
        model.addAttribute("weekWindow", window);
        /*
          ---------- e cosa c'e' in programma, giorno per giorno ----------

          "Cliccando le varie giornate nella home deve aprirmi un box uguale a quello «in programma
          oggi» ma con scritto «in programma mercoledi'» coi dettagli dell'attivita' programmata."

          Le colonne dicono COSA e SE - una sagoma in un cerchio, una spunta - e non hanno posto per
          dire QUANTO: in quaranta pixel "Palestra 60 min" non ci sta. Il riquadro sotto lo diceva
          per un giorno solo, il piu' vicino, quindi per sapere cosa c'era giovedi' bisognava aprire
          un'altra pagina.

          TUTTI I GIORNI DELLA FINESTRA e non solo quelli della settimana al centro: si scorre di una
          settimana e si tocca il mercoledi' di quella, e una colonna che non apre niente e' un
          comando morto. Ventuno riquadri, uno solo visibile, nessuno script.

          UNA LETTURA SOLA per tutti e ventuno: e' la stessa interrogazione per intervallo che la
          striscia fa gia', su un intervallo di tre settimane - vedi shownBetween, che dal 05/12 mostra
          una seduta sola per allenamento, come l'agenda.
        */
        List<WeekAtAGlance.Day> windowDays =
                window.stream().flatMap(seven -> seven.days().stream()).toList();
        java.time.LocalDate windowFrom = windowDays.get(0).day();
        java.time.LocalDate windowTo = windowDays.get(windowDays.size() - 1).day();
        // Una seduta per allenamento, come l'agenda (05/12, PlannedSessionService.shownBetween).
        var byDay = planned.shownBetween(user.id(), windowFrom, windowTo).stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        app.myono.dto.PlannedSessionView::plannedOn));
        List<app.myono.dto.DayPlan> weekPlans = windowDays.stream()
                .map(column -> new app.myono.dto.DayPlan(column.day(),
                        byDay.getOrDefault(column.day(), List.of())))
                .toList();
        model.addAttribute("weekPlans", weekPlans);
        /*
          In «In programma» la seduta di test non ha una carta sua: la carta del test è lei (03/11). Le giornate senza i test,
          e la prima con una seduta da fare che resta: quella del test, se aveva solo il test, lascia il posto alla dopo.
        */
        List<app.myono.dto.DayPlan> programmePlans = weekPlans.stream().map(day -> day.withoutTests(marked)).toList();
        java.time.LocalDate programmeDay = openDay == null ? null
                : programmePlans.stream().filter(day -> openDay.equals(day.day()) && !day.sessions().isEmpty())
                        .findFirst().map(app.myono.dto.DayPlan::day)
                        .orElseGet(() -> app.myono.dto.DayPlan.after(programmePlans, openDay));
        model.addAttribute("programmePlans", programmePlans);
        // Un test con la sua seduta annullata non è più da fare (10/11, Luca: «Test corsa è stato annullato ma rimane la card
        // in programma»): niente carta, né nella fila né nella riga della testata. La data resta, e torna con la seduta.
        // E un test fatto non è più da fare (26/12): la sua seduta spuntata, e la carta con «Inizia il test» restava fino a domani.
        List<AthleteEventView> liveTests = testCards.stream()
                .filter(test -> !app.myono.dto.DayPlan.testCalledOff(byDay, test)
                        && !app.myono.dto.DayPlan.testDone(byDay, test)).toList();
        model.addAttribute("testCards", liveTests);
        AthleteEventView liveTest = liveTests.isEmpty() ? null : liveTests.get(0);
        model.addAttribute("testCard", liveTest);
        // «Inizia il test» sulla carta del test (06/11): la seduta del test, quella che le giornate qui sopra non mostrano.
        model.addAttribute("testSession", app.myono.dto.DayPlan.testSessionOf(weekPlans, liveTest).orElse(null));
        // E la seduta di ogni carta di test, per «Inizia il test» su ciascuna.
        java.util.Map<java.util.UUID, app.myono.dto.PlannedSessionView> testSessions = new java.util.HashMap<>();
        liveTests.forEach(test -> app.myono.dto.DayPlan.testSessionOf(weekPlans, test)
                .ifPresent(session -> testSessions.put(test.id(), session)));
        model.addAttribute("testSessions", testSessions);
        /*
          LA FILA (07/11, Luca: «i test devono valere come un allenamento normale [...] Se oggi c'è un test, mi dice oggi c'è il
          test, prossima seduta, o l'allenamento che c'è dopo, o l'eventuale test che c'è dopo»): in cima la cosa più vicina,
          test o sedute, e sotto quella dopo. Gli altri test non hanno una carta: fino a qui ce l'avevano tutti, e sotto la
          palestra e la corsa c'erano altri due test.
          DIETRO IL CHECK-UP UNA SOLA (06/12, Luca: «quella del check-up che prende il primo posto e sotto rimane solo la prossima
          in programma finché non è fatto, appena fatto sparisce e tornano la prossima e quella dopo»): le carte sotto la
          settimana, in «Piano di allenamento», restano due.
          Fino al 06/12 qui c'era anche la riga della testata «In programma» (ComingUpLine), che con la testata se n'è andata.
        */
        app.myono.dto.ComingUp.Order queue = app.myono.dto.ComingUp.order(liveTests, programmePlans, programmeDay);
        if (dailyCheckIn == null) {
            queue = queue.behindTheCheckUp();
        }
        model.addAttribute("queue", queue);
        model.addAttribute("programmeDay", queue.leadDay());
        model.addAttribute("nextDay", queue.nextDay());
        // Il carosello di «Oggi» (06/12): la gara di oggi (18/12), le sedute di oggi, o il riposo, e poi le prossime da fare, dai giorni già letti qui sopra.
        List<app.myono.dto.DayPlan.Slide> todaySlides = app.myono.dto.DayPlan.slides(weekPlans, athlete.now().today(), marked,
                workoutsOf(summary.recentActivities(), athlete.now().zone(), athlete.now().today()));
        model.addAttribute("todaySlides", todaySlides);
        // How many of them are today: the «+N» beside «Check-up» in Bento until it is done (17/12).
        model.addAttribute("todaySessions", app.myono.dto.DayPlan.sessionsToday(todaySlides, athlete.now().today()));
        model.addAttribute("completedToday", completedToday(byDay.getOrDefault(athlete.now().today(), List.of()),
                summary.recentActivities(), athlete.now().zone(), athlete.now().today()));
        // L'impronta dell'atleta per la riga della corsa non salvata, dentro al contenuto della pagina, che uno scambio senza
        // ricarica sostituisce (la testata no: dopo un cambio d'account restava quella di prima). «Inizia l'attivita'» non
        // legge piu' niente qui dal 06/11: e' un modulo della seduta (PlannedSessionController.start).
        model.addAttribute("draftOwner", LiveWorkoutController.draftOwnerOf(user.id()));
        trace.mark("planned");
        // Gambe pesanti oggi e una corsa dura domani (o oggi): letto qui, disegnato da gatherBanners.
        // Dal 20/11 la carta si chiude con «Va bene» e non torna (Davide): chiusa per quella scheda e quel giorno.
        // E non solo le gambe: ogni zona che la scheda di oggi carica e che pesa (un dolore, un infortunio, i DOMS).
        app.myono.service.HeavyLegs.Notice legsToday = !newDayStarted ? null : heavyLegs.noticeForToday(user.id(), athlete.now().today(),
                java.time.Instant.now(), org.springframework.context.i18n.LocaleContextHolder.getLocale()).orElse(null);
        model.addAttribute("gymNoticeToday",
                legsToday != null && heavyLegs.noticeIsSeen(user.id(), legsToday, athlete.now().today()) ? null : legsToday);

        // Two days: the last one the athlete trained and the one before it. Reported from a phone,
        // twice - the card drew the newest workout of all, then the newest workout in each sport,
        // and neither is how training is remembered. A day is. Each workout carries its own zone,
        // its own grade and, for a session tracked here, the sets that were ticked off.
        //
        // The grades are read, never generated: a workout with none carries the request that asks
        // for one after the page has painted, so opening the dashboard never costs a completion.
        //
        // And the races that have ended, on their day (04/10: «le gare completate devono apparire in
        // allenamenti»), from the dates already read above - the same list, not a second read - and
        // by the same moment that took them out of the ones ahead.
        model.addAttribute("trainingDays", lastSessions.forAthlete(user.id(), athlete.now(), marked,
                athlete.profile().orElse(null)));
        trace.mark("lastSessions");
        // The memory list, for the notes shown lower down the page.
        List<MemoryEntry> memories = memory.listAll(user.id());
        // E l'impronta dei riquadri prende da qui le note aperte, invece di rileggerle (30/11).
        pageReads.notesRead(memories);
        trace.mark("memory");

        // The fourth tile in the load grid: what today actually cost, as base + training rather
        // than one opaque number. An athlete cannot act on "2480 kcal" without knowing which part
        // of it they earned - or which part of it was measured at all.
        //
        // This used to be computed here, from the recent-activities list and a UTC day. Both were
        // wrong in ways that looked the same from outside - a figure that would not move - and the
        // reasoning now lives in DailyEnergyService with the queries that fixed it.
        DailyEnergy energy = dailyEnergy.today(user.id(), athlete.profile().orElse(null));
        model.addAttribute("energy", energy);
        // I passi dal telefono, quando ce ne sono: una riga sola, dall'indice con cui la tabella
        // e' nata. Stanno accanto a "bruciato allenandoti" e non dentro: la spesa della giornata
        // resta quello che l'allenamento e' costato, e i passi restano quello che la giornata ha
        // avuto fuori. Sommarli sarebbe una stima, e una stima messa dove c'era un numero misurato
        // non si distingue piu' da lui. Vuoto quando il pilota e' spento o quando non ne sono stati
        // importati - e allora la casella non c'e', invece di esserci vuota.
        // I passi del giorno che comincia alle 04:00, zero finché di oggi non arriva niente (Luca, 21/10).
        LocalDate eatingDay = app.myono.service.AthleteClock.dayOfEatingAt(athlete.now().moment());
        HealthStepsView todaySteps = healthSteps.forTheHome(user.id(), eatingDay).orElse(null);
        model.addAttribute("todaySteps", todaySteps);
        // L'ultima notte importata, accanto ai passi e con la stessa regola: mostrata e basta.
        HealthSleepView lastNight = healthSleep.latest(user.id()).orElse(null);
        model.addAttribute("lastNight", lastNight);
        model.addAttribute("homeLines", phoneHistory == null ? app.myono.dto.HomeLines.none()
                : phoneHistory.homeLines(user.id(), athlete.now()));
        model.addAttribute("phoneShapes", phoneHistory == null ? app.myono.dto.PhoneShapes.none()
                : phoneHistory.shapes(user.id(), athlete.now()));
        // E da quanto non si leggono, per la sincronizzazione all'apertura in fondo alla pagina.
        // Una riga per atleta dalla chiave primaria, e nemmeno quella con il pilota spento.
        model.addAttribute("healthConsent", healthConsent.state(user.id()));
        // Le letture spente da «I tuoi consensi» (23/10), che la lettura all'apertura salta.
        String readsOff = healthConsent.switchedOffIds(user.id());
        model.addAttribute("phoneReadsOff", readsOff);
        // Cosa di oggi non è ancora arrivato dal telefono (26/10): la notte di ieri non si mostra più come quella di
        // stanotte, e una riga sotto alle caselle dice di fare il refresh dell'app del dispositivo di rilevamento. Dai valori già letti: nessuna query.
        model.addAttribute("phoneBehind", PhoneBehind.of(todaySteps, lastNight, energy, readsOff, eatingDay));
        // E se quella lettura esiste, per la riga in fondo alla pagina.
        model.addAttribute("healthEnabled", healthEnabled);
        // Today's advice under each box. Read only: a box with nothing written for today renders a
        // placeholder that asks for it once the page has painted, so the athlete never waits on a
        // provider to see their numbers, and a dashboard opened ten times in a day costs the same
        // completions it cost the first time - one per box on it. The eating box is on it again since
        // 27/09, with the monitor, and it asks by the rule /diet asks (needingAdvice): the morning advice is
        // written once, on whichever of the two pages is opened first after 04:00.
        //
        // The advice, and nothing else. The questions asked under a box used to be put on the model
        // here too, so every card carried its last exchange for the rest of the day: a card about
        // one workout ended up holding a question from the night before and its whole answer, and
        // the figures it exists to comment on were pushed off the screen. An answer is shown once,
        // in the reply to asking for it, and lives afterwards in the chat's recap - where the
        // section it came from is a label rather than a location. See ChatController.
        trace.mark("energy");
        // «Come va?» prima del coach (14/10): il dolore aperto il cui ultimo numero non è di oggi. Finché c'è, nessun
        // consiglio del giorno si chiede - Luca: «Il coach non deve caricare nessun consiglio del giorno finché l'utente
        // non ha compilato il report sui dolori [...] evitiamo il doppio calcolo» -: detto il numero, i consigli si
        // scrivono con il dolore di oggi dentro (l'impronta dei consigli porta i dolori, OpenInjuries). La carta sta al
        // posto di «Myono dice» (readiness-hero). Una lettura sola, sull'indice dei dolori, e la stessa lista serve alle
        // righe qui sotto.
        var openPains = painFollowUp.open(user.id());
        var painAsk = painFollowUp.dueFor(openPains, athlete.now(),
                org.springframework.context.i18n.LocaleContextHolder.getLocale()).orElse(null);
        model.addAttribute("painAsk", painAsk);
        model.addAttribute("fallbackPains", painFollowUp.openZones(openPains,
                org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        // «Quanto hai spinto?» (07/11): l'ultimo allenamento delle 48 ore che non lo dice, uno alla volta; una riga
        // dall'indice degli allenamenti. Dopo i dolori, che chiedono per primi.
        if (efforts != null) {
            EffortController.forTheHome(efforts, user.id(), athlete.now(), request.getSession(false),
                    athlete.profile().map(profile -> profile.sex() == app.myono.model.Sex.FEMALE).orElse(null))
                    .ifPresent(card -> {
                        model.addAttribute("effortAsk", card);
                        model.addAttribute("effortBack", EffortController.HOME);
                    });
        }
        if (painAsk != null) {
            // «Dolore 2 di 3» (15/10): quelli già detti nel giro di oggi, e quelli che aspettano ancora.
            int answered = PainRoundController.answeredToday(request.getSession(false), dayOfTheCard);
            model.addAttribute("painAskStep", answered + 1);
            model.addAttribute("painAskOf", answered + painFollowUp.dueCount(openPains, athlete.now()));
        }
        // Le righe dei riquadri lette una volta, per quello che si mostra e per quello che si riscrive (19/10).
        var onFile = boxComments.onFile(user.id());
        // E le schede una volta, per il coach dei riquadri e per la carta della palestra, e solo se una delle due le chiede
        // (23/10: erano un conto e tre letture la' e tre letture qui sotto).
        var allPlans = org.springframework.util.function.SingletonSupplier.of(() -> plans.all(user.id()));
        var shownAdvice = boxComments.stored(user.id(), onFile);
        // Il mattino prima del check-up (01/12, Davide: «il commento del giorno non deve essere il commento del giorno»): il
        // commento di ieri non resta, e il suo posto è vuoto - l'invito è l'avviso «Check-up da fare» sopra (20/12, Luca:
        // «Togli questa box sotto alle info che è inutile»).
        // Dopo «Come va?», che chiede per primo.
        if (painAsk == null && boxComments.awaitsTheCheckUp(user.id(), summary, pageReads)) {
            shownAdvice.remove(app.myono.model.DashboardBox.LOAD);
            model.addAttribute("awaitsCheckUp", true);
        }
        model.addAttribute("boxComments", shownAdvice);
        model.addAttribute("boxPending", painAsk != null || painFollowUp.coachWaits(openPains, athlete.now()) ? java.util.EnumSet.noneOf(app.myono.model.DashboardBox.class)
                : boxComments.needingAdvice(user.id(), summary, onFile, openPains, pageReads));
        trace.mark("advice");

        // Gym routine. On the home page only on a day the athlete planned to lift, and reachable
        // every other day from the fourth icon in the bottom bar.
        //
        // It used to be shown to anyone who trains strength, or has a schedule, or has ever logged a
        // workout - which in practice is everybody, every day. Davide asked for it off the home and
        // onto its day: "falla apparire solo il giorno in cui e' prevista una sessione di pesi. Per
        // il resto rimarra' accessibile tramite menu rapido in basso." The home page is what to do
        // today; a library of schedules is not that on the five days a week it is not opened.
        //
        // The condition is a planned session, not a discipline or a preference, so nothing is
        // hidden that the athlete asked to see today - and nothing is lost, because the bar is on
        // every screen.
        // L'allenamento aperto: la riga subito sotto l'anello, dentro alla sua carta e sopra al coach
        // (readiness-hero :: hero), con il suo orologio e la via per rientrarci. Uno solo, perche' uno solo puo' essercene - "Esegui" rifiuta di partire quando
        // ce n'e' gia' uno. Nullo quasi sempre, che e' il motivo per cui e' un controllo e non una
        // carta.
        model.addAttribute("runningWorkout", workouts.inProgress(user.id()).orElse(null));

        trace.mark("volumes");
        var gymToday = planned.gymToday(user.id()).orElse(null);
        boolean showPlan = gymToday != null;
        model.addAttribute("showPlan", showPlan);
        // Which session put it there, so the card can name the day rather than merely appearing.
        model.addAttribute("gymToday", gymToday);
        // La riga del dolore sulla scheda di oggi (lotto 2, 06/10 - 09/12) non c'è più: ripeteva la carta «Attenzione alla
        // scheda di oggi» appena sopra (Luca, 09/12: «Elimina questo messaggio che è di troppo ora»).
        // «Come va?» (lotto 3, 06/10) e i dolori aperti sono letti sopra, prima dei consigli del coach (14/10).
        // E i DOMS del check-up su una seduta di oggi o di domani fuori dalla palestra: la riga, e la proposta in chat.
        model.addAttribute("domsLine", painFollowUp.domsLine(user.id(), athlete.now(),
                org.springframework.context.i18n.LocaleContextHolder.getLocale(), pageReads).orElse(null));
        // E le sedute aggiunte dopo l'ultimo numero di un dolore, che si possono alleggerire (06/10): la riga, e la
        // proposta in chat. Nessuna lettura senza un dolore da 3 in su.
        model.addAttribute("painAdded", painFollowUp.addedFor(user.id(), openPains, athlete.now(),
                org.springframework.context.i18n.LocaleContextHolder.getLocale()).orElse(null));

        // Dal 03/10 Hyrox, OCR e CrossFit sono discipline, e una loro seduta ha la sua foto (PlannedSessionView.photo).
        // Resta aperta la strada di `trainingPhoto` ("hyrox" | "crossfit"), che darebbe quelle foto anche a una seduta
        // di palestra di chi ha l'obiettivo: oggi nessuno la mette, e la palestra ha la sua.
        // La foto delle carte, diversa da una carta all'altra e da un giorno all'altro, non da un'apertura all'altra
        // (Luca, 03/10).
        model.addAttribute("photoDeck", new app.myono.dto.PhotoDeck(user.id(), athlete.now().today(),
                athlete.profile().map(app.myono.dto.AthleteProfile::sex).orElse(null)));

        /*
          LE CASELLE DI UNA SEDUTA, ANCHE QUI (06/10). La piega di una carta del giorno ha le sei caselle del pannello
          dell'agenda (Luca, sul mock: «usa bento box come per quando stai visualizzando una seduta»), e ognuna apre il suo
          foglio sulla home: i fogli si rendono una volta per seduta (week-strip :: sessionSheets) e vogliono quello che
          vogliono sull'agenda - le discipline e TUTTE le schede, o la tendina della scheda perderebbe quella della seduta
          e salvare la cambierebbe. Tre letture (@BatchSize, non una per scheda), e solo se nelle tre settimane c'e' una
          seduta da toccare: senza, nessuna casella apre un foglio. Le tre letture di prima per l'elenco della carta
          palestra (le tre recenti, l'ultima eseguita, quante in tutto) e il conto degli allenamenti non ci sono piu':
          l'elenco e' diventato «Le altre schede», un collegamento.

          planSizes: quanti esercizi ha ogni scheda, per la riga «Scheda Gambe · 6 esercizi» sotto il titolo della carta.
        */
        boolean sessionsToTouch = weekPlans.stream().flatMap(day -> day.sessions().stream())
                .anyMatch(session -> !session.isDone());
        if (sessionsToTouch || showPlan) {
            // Tutte le schede, con il loro sport: la tendina «Scheda» dei fogli mostra quelle della disciplina della
            // seduta (V149, 09/10). Il conto degli esercizi solo per la palestra: una scheda a blocchi non ne ha.
            var all = allPlans.obtain();
            model.addAttribute("plans", all);
            model.addAttribute("planSizes", all.stream().filter(plan -> !plan.usesBlocks()).collect(Collectors.toMap(
                    app.myono.dto.TrainingPlanView::id, DashboardController::exerciseCount)));
        }
        model.addAttribute("sports", app.myono.model.SportType.plannable());
        model.addAttribute("sheetsOnTheHome", true);

        // The food of the day: the monitor of /diet, whole and open (Luca, 27/09: «E rimetti il monitor
        // nutrizionale esteso in homepage»; from 26/09 it had been a door here). The same filler as that
        // page, with the training already read above, so today's energy is not read twice; the advice of
        // its coach card is in boxComments and whether it is due in boxPending, with the rule /diet asks.
        // Its sheets open from the address without a script (?obiettivi, ?settimana, ?correggi=id), like
        // every sheet the server sends open, and ?pasto the fold where a meal is logged here (27/09); a
        // refusal comes back to its own.
        trace.mark("plans");
        cardModel.putOnTheHome(model, user.id(), energy, users.getGoals(user.id()));
        java.util.Map<String, String> address = new java.util.HashMap<>();
        request.getParameterMap().forEach((name, values) -> address.put(name, values.length == 0 ? "" : values[0]));
        String nutritionSheet = NutritionCardModel.sheetToOpen(model, address);
        if ("settimana".equals(nutritionSheet)) {
            cardModel.putTrendOn(model, user.id(), address);
        }
        String sheet = nutritionSheet != null ? nutritionSheet : sessionSheet(address);
        // IL PASSO DI SCELTA DOPO «AGGIUNGI ATTIVITA'» (08/10): ?aggiungi lo manda aperto, e ?inserisci manda aperto
        // «Registra un'attivita'» - la seconda riga della scelta e' un collegamento, come il «+» dello storico. Qualunque
        // valore apre, e il foglio del cibo o della seduta, quando c'e', vince: uno per volta.
        // E ?dati=id il foglio del «+» di un allenamento (13/10, «Carica i dati dell'allenamento»): l'id si legge come id, e
        // il foglio c'e' solo per un allenamento della carta, che sono dell'atleta; un id che non e' li' non apre niente.
        model.addAttribute("openSheet", sheet != null ? sheet
                : address.containsKey("aggiungi") ? "add-activity"
                : addDataSheet(address.get("dati")));
        // Dice da dove parte il foglio del manuale (come sullo storico): il salvataggio torna sulla home, «Attivita' recenti».
        model.addAttribute("manualBack", "/dashboard");
        model.addAttribute("manualOpen", address.containsKey("inserisci") && sheet == null);
        trace.mark("nutrition");

        // The notes card: one note and a count, not a list.
        //
        // Rendering the whole memory here - every note ever written, each with its edit form - is
        // what made this card most of the page on an account a few months old. Nothing is dropped;
        // /memory still holds all of it. Here the question is only "has the coach noticed anything
        // lately", and one answer plus "2 more" is the whole of it.
        //
        // Reuses the list already read above for the last-session insight, so this costs no query.
        List<MemoryEntry> newNotes = newNotesSince(memories, Instant.now().minus(NEW_NOTES_WINDOW));
        model.addAttribute("newestNote", newNotes.isEmpty() ? null : newNotes.get(0));
        model.addAttribute("otherNewNotes", Math.max(0, newNotes.size() - 1));
        // The silhouette: on the card of Vetro, and since 30/12 in the condition sheet of both styles.
        if (recovery != null) {
            boolean female = athlete.profile().map(app.myono.dto.AthleteProfile::sex).orElse(null)
                    == app.myono.model.Sex.FEMALE;
            model.addAttribute("recoveryAnatomy",
                    athlete.profile().map(app.myono.dto.AthleteProfile::anatomicalFigure).orElse(false));
            model.addAttribute("recovery", recovery.of(user.id(), female, athlete.now().today(), Instant.now(),
                    openPains, pageReads).withFever(summary.condition() != null && summary.condition().fever()));
            trace.mark("recovery");
        }
        // Vetro shows the last three saved, of any age, with the count of the rest (22/12).
        if (app.myono.model.LookStyle.GALASSIA.id().equals(model.getAttribute("style"))) {
            List<MemoryEntry> saved = savedNotes(memories);
            int shown = Math.min(LAST_NOTES, saved.size());
            model.addAttribute("lastNotes", saved.subList(0, shown));
            model.addAttribute("moreNotes", saved.size() - shown);
        }

        String tab = homeTab(address);
        model.addAttribute("homeTab", tab);
        if ("feed".equals(tab) && feed != null) {
            model.addAttribute("feed", feed.page(user.id(), app.myono.service.FeedService.View.of(address.get("vista")),
                    app.myono.dto.Pages.read(address.get("pagina"))));
        }

        gatherBanners(model);
        // The notices that ask for something open over the Home until settled, or until the X of today (23/12).
        model.addAttribute("noticesPop", !firstDay && homeNotices != null && app.myono.service.HomeNotices.asks(model)
                && !homeNotices.closedToday(user.id(), dayOfTheCard));
        return "dashboard/index";
    }

    /**
     * Gli avvisi della home entrano nella stessa pila di quelli della configurazione.
     *
     * <p>Chiesto per poterli piegare: <i>"gli allert in home se sono piu' di due deve avere la
     * classica +1 o +x espandi"</i>. Piegarli vuol dire contarli, e contarli vuol dire che stiano in
     * un posto solo: fino a qui erano due gruppi disegnati in due punti diversi - questi nella pagina
     * e quelli del profilo nel telaio - e nessuno dei due sapeva quanti fossero in tutto. Per chi
     * guarda erano sempre stati una pila sola.
     *
     * <p>Riletti dal model invece di essere ricalcolati: sono gia' stati decisi sopra, a caro prezzo
     * di query, e chiederli una seconda volta sarebbe pagarli due volte per disegnarli una.
     *
     * <p>In coda a quelli della configurazione, non in testa: "il tuo profilo e' incompleto" viene
     * prima di "oggi tocca pesarti", perche' il primo dice che meta' di quello che si legge sotto e'
     * una stima e il secondo e' il compito di oggi.
     */
    private void gatherBanners(Model model) {
        List<SetupBanner> banners = new ArrayList<>();
        Object fromSetup = model.getAttribute("setupBanners");
        if (fromSetup instanceof List<?> existing) {
            existing.forEach(banner -> banners.add((SetupBanner) banner));
        }
        if (Boolean.TRUE.equals(model.getAttribute("weightReminderDue"))) {
            banners.add(new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder",
                    "dashboard.weightReminder.action", "/weight?pesa=true#pesa"));
        }
        // «Attenzione alle gambe» non è più un avviso di questa fila: è una carta sua, con «Va bene» (dashboard/index.html,
        // `gymNoticeToday`), perché si chiude invece di portare altrove (Davide, 20/11).
        model.addAttribute("setupBanners", List.copyOf(banners));
        // Sulla home la pila sta sotto «Oggi» (06/12, Luca: «Confermo avvisi sotto alla scheda con condizione»): la disegna la
        // pagina, e il telaio la salta.
        model.addAttribute("bannersBelowToday", true);
    }

    /**
     * Il tocco sulla carta «Imposta il tuo piano»: la spegne per sette giorni, anche se il piano non viene creato, e porta
     * alla creazione del piano - «Piani di allenamento» con la scelta «Come vuoi costruirlo?» aperta, cioè il primo passo
     * dell'editor (Luca, 02/11: <i>«Una volta toccato questo messaggio, rimanda direttamente all'editor del piano di
     * allenamento e quando l'utente lo tocca sparisce»</i>).
     *
     * <p>Un modulo semplice, senza htmx: il rimando lo segue il browser ({@code src/main/resources/templates/CLAUDE.md}).
     * L'atleta è quello della sessione; il modulo non manda niente oltre al gettone.
     */
    @PostMapping("/dashboard/imposta-piano")
    public String planNudgeTapped(@RequestParam(required = false) UUID finito) {
        planNudge.tapped(currentUserProvider.get().id(), athlete.now());
        return "redirect:" + (finito == null ? PLAN_EDITOR : FinishedPlanController.PAGE + finito);
    }

    /**
     * The guide to the first plan (28/12, V308): {@code piano} goes to «Nuovo piano», {@code dopo} puts it off, which the page
     * offers only from the second time on. A plain form; the athlete is the session's.
     */
    @PostMapping("/dashboard/guida-piano")
    public String planGuideAnswered(@RequestParam(name = "vai", required = false) String go) {
        UUID userId = currentUserProvider.get().id();
        if ("piano".equals(go)) {
            users.followThePlanGuide(userId);
            return "redirect:" + PLAN_EDITOR;
        }
        if ("dopo".equals(go) && users.homeAskOf(userId, false) == app.myono.model.UserAccount.HomeAsk.PLAN_GUIDE_AGAIN) {
            users.endThePlanGuide(userId);
        }
        return "redirect:/dashboard";
    }

    /**
     * «Va bene» sulla carta «Attenzione alle gambe» (20/11, Davide: «sparisce l'avviso dopo aver accettato»): la chiude per
     * quella scheda e quel giorno, e torna alla Home. Un modulo semplice, senza htmx; l'atleta è quello della sessione.
     */
    @PostMapping("/dashboard/gambe-ok")
    public String legsNoticeSeen() {
        UUID userId = currentUserProvider.get().id();
        var today = athlete.now().today();
        heavyLegs.noticeForToday(userId, today, java.time.Instant.now(),
                org.springframework.context.i18n.LocaleContextHolder.getLocale())
                .ifPresent(notice -> heavyLegs.noticeSeen(userId, notice, today));
        return "redirect:/dashboard";
    }

    /**
     * The X on the notices open over the Home (23/12, Luca: «mettici una X per chiuderlo ma se non soddisfatto il giorno
     * dopo torna»): closed for the athlete's day, they stay in the page. A plain form; the athlete is the session's.
     */
    @PostMapping("/dashboard/avvisi-chiusi")
    public String noticesClosed() {
        if (homeNotices != null) {
            homeNotices.closeForToday(currentUserProvider.get().id(),
                    app.myono.service.AthleteClock.noticeDayOf(athlete.now()));
        }
        return "redirect:/dashboard";
    }

    /**
     * Un comando della carta di benvenuto (07/11): la spegne per sempre e porta dove dice - «Nuovo piano», il check-up, o la
     * home. Un valore che la carta non manda torna alla home senza toccare niente. L'atleta è quello della sessione.
     */
    @PostMapping("/benvenuto")
    public String welcomeTapped(@org.springframework.web.bind.annotation.RequestParam(name = "vai", required = false) String vai) {
        var go = app.myono.service.Welcome.Go.of(vai);
        if (welcome == null || go.isEmpty()) {
            return "redirect:/dashboard";
        }
        return "redirect:" + welcome.tapped(currentUserProvider.get().id(), go.get());
    }

    /**
     * Dove porta la carta: «Nuovo piano». Fino al 02/11 era il foglio «Come lo vuoi costruire?» su {@code /piani}, che non
     * c'è più: una strada sola (DA-FARE §65).
     */
    static final String PLAN_EDITOR = "/piani/nuovo";

    /**
     * Il foglio del «+» di un allenamento, da {@code ?dati=id} (13/10): «carica-» e l'id, se l'id e' un id. Che sia
     * dell'atleta lo dice la pagina, che rende il foglio solo per gli allenamenti della sua carta.
     */
    static String addDataSheet(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return "carica-" + java.util.UUID.fromString(id.trim());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * The home's tabs (14/12), by the word in the address, in their order: «Oggi» first, the one a page opens on. The row of
     * tabs, the cells of Vetro's bar and the slides follow it; the order is Davide's (01/01).
     */
    public static final List<String> HOME_TABS = List.of("oggi", "allenamenti", "alimentazione", "piano", "feed");

    /**
     * The tab the home opens on: the one the address asks for, or the one that holds the sheet or the fold the address
     * opens, so that a sheet sent open without a script is not inside a hidden tab; «Oggi» for anything else.
     */
    static String homeTab(java.util.Map<String, String> address) {
        String asked = address.get("tab");
        if (asked != null && HOME_TABS.contains(asked)) {
            return asked;
        }
        for (String key : List.of("pasto", "obiettivi", "settimana", "correggi")) {
            if (address.containsKey(key)) {
                return "alimentazione";
            }
        }
        for (String key : List.of("seduta", "foglio", "aggiungi", "week")) {
            if (address.containsKey(key)) {
                return "piano";
            }
        }
        if (address.containsKey("inserisci") || address.containsKey("dati")) {
            return "allenamenti";
        }
        return "oggi";
    }

    /**
     * Il foglio di una casella di una seduta chiesto dall'indirizzo ({@code ?seduta=ID&foglio=quando}), o null: senza
     * script la casella porta qui, e un foglio respinto torna qui ({@code PlannedSessionController.refuseAtHome}). Il
     * foglio e' uno dei tre e la seduta un id: il foglio che si apre e' quello di una seduta che la pagina ha reso, cioe'
     * dell'atleta - con l'id di un'altra non si apre niente. Il foglio del cibo, quando c'e', vince: uno per volta.
     */
    static String sessionSheet(java.util.Map<String, String> asked) {
        String sheet = asked.get("foglio");
        String session = asked.get("seduta");
        if (sheet == null || session == null || !PlannedSessionController.SESSION_SHEETS.contains(sheet)) {
            return null;
        }
        try {
            return sheet + "-" + java.util.UUID.fromString(session.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * Le sedute di oggi chiuse da un allenamento scritto a mano, letto da una foto o arrivato da un dispositivo: la festa
     * «Allenamento completato!» alla prossima apertura della home, e la loro carta esce da «In programma» (Luca, 10/10:
     * <i>«se inserisco o arriva da fuori un allenamento della stessa disciplina in programma per il giorno, alla prossima
     * riapertura deve apparire in animazione festosa "allenamento completato!" e sparire la scheda dell'attività prevista
     * quel giorno»</i>).
     *
     * <p>Non quelle chiuse con «Esegui»: il loro riepilogo ha già fatto «Allenamento chiuso!», e due feste per la stessa
     * seduta sono una di troppo. Si riconoscono da un allenamento fatto qui, di oggi, della disciplina che chiude la
     * seduta, fra quelli che la home ha già letto: nessuna query in più.
     */
    public static List<app.myono.dto.PlannedSessionView> completedToday(List<app.myono.dto.PlannedSessionView> today,
            List<app.myono.dto.ActivitySummary> recent, java.time.ZoneId zone, java.time.LocalDate day) {
        List<app.myono.dto.ActivitySummary> doneHere = workoutsOf(recent, zone, day).stream()
                .filter(activity -> app.myono.model.Activity.SOURCE_IN_APP.equals(activity.source())).toList();
        return today.stream()
                .filter(app.myono.dto.PlannedSessionView::isDone)
                .filter(session -> doneHere.stream().noneMatch(activity -> app.myono.model.SportType
                        .normalize(activity.sportType()).closes(session.sport())))
                .toList();
    }

    /** The workouts of a day, among the ones the home has read already. */
    private static List<app.myono.dto.ActivitySummary> workoutsOf(List<app.myono.dto.ActivitySummary> recent,
            java.time.ZoneId zone, java.time.LocalDate day) {
        return recent == null ? List.of() : recent.stream().filter(activity -> activity.startTime() != null
                && activity.startTime().atZone(zone).toLocalDate().equals(day)).toList();
    }

    /** Gli esercizi di una scheda, zero se non ne ha (13/11, SpotBugs: la lista di una vista può arrivare nulla). */
    private static int exerciseCount(app.myono.dto.TrainingPlanView plan) {
        java.util.List<?> exercises = plan.exercises();
        return exercises == null ? 0 : exercises.size();
    }
}
