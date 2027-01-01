package app.myono.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteEventView;
import app.myono.dto.PlanCard;
import app.myono.dto.RaceCourse;
import app.myono.dto.TextLimits;
import app.myono.model.BesideChoice;
import app.myono.model.CycleStatus;
import app.myono.model.EventKind;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleCard;
import app.myono.model.PlanEvent;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlanEventRepository;
import app.myono.repository.TrainingPlanRepository;
import app.myono.repository.UserAccountRepository;

/**
 * I piani di allenamento come elenco, e i loro legami con le date e fra loro.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«l'utente deve poter creare un evento senza per forza
 * creare un piano o collegarlo a un piano esistente; allo stesso modo deve poter creare un piano
 * generico senza collegarlo a un evento o a un altro piano. Ogni volta che crea un nuovo evento o un
 * nuovo piano gli deve venire chiesto se vuole collegarli tra di loro o no.»</i> Prima un piano nasceva
 * solo dal foglio della gara, e solo verso maratona, mezza o Hyrox.
 *
 * <p><b>Due tipi di piano, una tabella, e tutte le settimane scritte subito.</b> Un piano con una gara del
 * generatore ({@link MacroCycle#isRaceBlock()}) e' il blocco di sempre: lo apre {@link
 * MacroCycleService#openBlock} e le settimane le conta {@code ProgrammeWriter}. Ogni altro piano - rientrare,
 * migliorare, una gara di un'altra distanza - le ha da {@link PlanWriter}. Tutti e due finiscono nel
 * calendario appena il piano nasce ({@link PlanCalendar}): <i>«quando approvo un piano non mi deve chiedere
 * di proporre una settimana [...] deve gia' creare tutte le settimane»</i> (Luca, 03/10). Niente qui chiama
 * il modello.
 *
 * <p><b>Collegare.</b> Un piano e una data: una riga in {@code plan_events}, che la pagina mostra. Due piani: diventano uno ({@link #merge}). Non collegare due piani vuol
 * dire tenerli separati; lo smistamento delle sedute fra due piani che le scrivono tutti e due e'
 * una regola di Davide, e per questo i blocchi verso una gara aperti restano uno: un secondo si
 * collega al primo o lo sostituisce, e lo sceglie l'atleta ({@link Choice}).
 *
 * <p><b>Tetti.</b> Al piu' {@link #MOST_OPEN} piani aperti, {@link #MOST_EVENTS_PER_PLAN} date per
 * piano, un anno di durata per i piani senza gara: ogni riga qui cresce con gli atleti per il tempo, e
 * una pagina che elenca tutto deve restare una pagina. Le scritture le conta anche il secchio di
 * {@code /events}, nel controller.
 */
@Service
public class PlanBookService {

    /** Quanti piani aperti insieme. Sei e' gia' piu' di quanti una persona ne segue davvero. */
    public static final int MOST_OPEN = 6;

    /** Quante date in un piano: una gara con le sue tappe, e un margine largo. */
    public static final int MOST_EVENTS_PER_PLAN = 20;

    /** Quante settimane, al piu', per un piano scelto a settimane. */
    public static final int MOST_WEEKS = 52;

    /** Quanto avanti puo' finire un piano: due anni, la stessa finestra di una data segnata. */
    static final int MOST_DAYS_AHEAD = 731;

    /** Quante date offre il foglio «lo colleghi?»: le piu' vicine, il resto si collega dopo. */
    public static final int MOST_CANDIDATES = 20;

    /** Quanto avanti guarda il foglio per le date da offrire. */
    private static final int CANDIDATE_DAYS_AHEAD = 366;

    private final MacroCycleRepository plans;
    private final PlanEventRepository links;
    private final MacroCycleService cycles;
    private final ProgrammeService programme;
    private final AthleteEventService events;
    private final PlannedSessionService agenda;
    private final PlanCalendar calendar;
    private final AthleteClock clock;
    private final MessageSource messages;
    private final MacroCycleCardRepository planCards;
    private final TrainingPlanRepository schedules;
    private final TrainingPlanService library;
    private final SessionLoads loads;
    private final UserAccountRepository users;
    private MuscleWork muscles;

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    public PlanBookService(MacroCycleRepository plans, PlanEventRepository links,
            MacroCycleService cycles, ProgrammeService programme, AthleteEventService events,
            PlannedSessionService agenda, PlanCalendar calendar, AthleteClock clock, MessageSource messages,
            MacroCycleCardRepository planCards, TrainingPlanRepository schedules, TrainingPlanService library,
            SessionLoads loads, UserAccountRepository users) {
        this.planCards = planCards;
        this.schedules = schedules;
        this.library = library;
        this.loads = loads;
        this.users = users;
        this.plans = plans;
        this.links = links;
        this.cycles = cycles;
        this.programme = programme;
        this.events = events;
        this.agenda = agenda;
        this.calendar = calendar;
        this.clock = clock;
        this.messages = messages;
    }

    /** The figures of the athlete's cards in the plan's form (28/12); without them a card has only its words. */
    @org.springframework.beans.factory.annotation.Autowired
    void drawWith(MuscleWork muscles) {
        this.muscles = muscles;
    }

    /** Cosa fare quando c'e' gia' un blocco verso una gara e se ne chiede un secondo. */
    public enum Choice {
        /** Non ancora chiesto: la pagina lo chiede. */
        ASK,
        /** «Collegali»: il blocco che c'e' prende la gara nuova come una delle sue date. */
        MERGE,
        /** «Sostituisci»: quello che c'e' si chiude, come ha sempre fatto il generatore. */
        REPLACE;

        public static Choice from(String raw) {
            if ("unisci".equals(raw)) {
                return MERGE;
            }
            if ("sostituisci".equals(raw)) {
                return REPLACE;
            }
            return ASK;
        }
    }

    /**
     * Un piano chiesto con le due domande di «Nuovo piano» ({@link PlanFromAnswers}), non ancora controllato.
     *
     * @param eventId la gara gia' segnata che il piano prepara (da «Crea un piano per questa gara», o
     *     scelta nel modulo), o null
     * @param raceName il nome di una gara nuova, quando la gara non e' ancora sul calendario
     * @param raceOn il giorno di quella gara nuova
     * @param goal la gara che il generatore sa contare, o null: allora niente blocco
     * @param review what the coach changed after reading the proposal ({@link PlanReviewer}); nothing before that
     * @param race   what the athlete said of the race, beside its name and its day (29/12)
     */
    public record Request(Set<PlanPurpose> purposes, String title, SportType discipline,
            String sportName, Integer weeks, LocalDate until, UUID eventId, String raceName,
            LocalDate raceOn, RaceGoal goal, Short daysPerWeek, BigDecimal baselineKm, Short pace,
            boolean fromNextWeek, Set<DayOfWeek> daysOff, Choice choice, app.myono.dto.DisciplineMix mix,
            Gym gym, app.myono.dto.PlanWishes wishes, boolean besideOthers, boolean hardBesideOk,
            app.myono.dto.PlanReview review, app.myono.dto.RaceBrief race) implements java.io.Serializable {

        /** Gli scopi in un EnumSet nuovo, nell'ordine dell'enum. */
        private static java.util.EnumSet<app.myono.model.PlanPurpose> inEnumOrder(Set<PlanPurpose> purposes) {
            java.util.EnumSet<app.myono.model.PlanPurpose> copy = java.util.EnumSet.noneOf(app.myono.model.PlanPurpose.class);
            copy.addAll(purposes);
            return copy;
        }

        /** Le collezioni copiate: vedi il commento dentro. */
        public Request {
            // Copiate: questo record esce dalla richiesta (sessione o cache). Il perché in DECISIONI 2026-11-13 (10).
            // Gli scopi non ammettono un null: EnumSet.addAll lo rifiuta, e PlanPurpose.parse non ne mette.
            daysOff = daysOff == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(daysOff));
            // Copiati in un EnumSet, per tenere l'ordine dell'enum. Chi legge riceve una vista immutabile, che non è un
            // EnumSet: EnumSet.copyOf(request.purposes()) su un insieme vuoto lancia un'eccezione, quindi lo si chiama
            // solo dopo aver controllato che non sia vuoto (come fanno oggi create e MacroCycle.describe). In una riga
            // sola, non dentro un if: con un if SpotBugs non vedeva la copia (13/11).
            purposes = purposes == null ? null : java.util.Collections.unmodifiableSet(inEnumOrder(purposes));
            review = review == null ? app.myono.dto.PlanReview.NONE : review;
            race = race == null ? app.myono.dto.RaceBrief.NONE : race;
        }

        /** The same request with what the coach changed after reading the plan ({@link PlanReviewer}, 28/12). */
        public Request withReview(app.myono.dto.PlanReview changed) {
            return new Request(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal,
                    daysPerWeek, baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, wishes, besideOthers,
                    hardBesideOk, changed, race);
        }

        /** The same request, with what was said of its race. */
        public Request towards(app.myono.dto.RaceBrief said) {
            return new Request(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal,
                    daysPerWeek, baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, wishes, besideOthers,
                    hardBesideOk, review, said);
        }

        /** Before the coach has read it. */
        public Request(Set<PlanPurpose> purposes, String title, SportType discipline, String sportName, Integer weeks,
                LocalDate until, UUID eventId, String raceName, LocalDate raceOn, RaceGoal goal, Short daysPerWeek,
                BigDecimal baselineKm, Short pace, boolean fromNextWeek, Set<DayOfWeek> daysOff, Choice choice,
                app.myono.dto.DisciplineMix mix, Gym gym, app.myono.dto.PlanWishes wishes, boolean besideOthers,
                boolean hardBesideOk) {
            this(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, wishes, besideOthers, hardBesideOk, null, null);
        }

        /** La stessa richiesta con questa scelta per i giorni con altri allenamenti; tutto il resto com'era. */
        public Request beside(BesideChoice beside) {
            return new Request(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal,
                    daysPerWeek, baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, wishes, beside.beside(),
                    beside.hardOk(), review, race);
        }

        /** Senza «Mettile lo stesso» (30/11): i giorni con altri allenamenti restano fuori, come fino ad allora. */
        public Request(Set<PlanPurpose> purposes, String title, SportType discipline, String sportName, Integer weeks,
                LocalDate until, UUID eventId, String raceName, LocalDate raceOn, RaceGoal goal, Short daysPerWeek,
                BigDecimal baselineKm, Short pace, boolean fromNextWeek, Set<DayOfWeek> daysOff, Choice choice,
                app.myono.dto.DisciplineMix mix, Gym gym, app.myono.dto.PlanWishes wishes) {
            this(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, wishes, false, false);
        }

        /** Without the rules of the week an athlete asks for in their words. */
        public Request(Set<PlanPurpose> purposes, String title, SportType discipline, String sportName, Integer weeks,
                LocalDate until, UUID eventId, String raceName, LocalDate raceOn, RaceGoal goal, Short daysPerWeek,
                BigDecimal baselineKm, Short pace, boolean fromNextWeek, Set<DayOfWeek> daysOff, Choice choice,
                app.myono.dto.DisciplineMix mix, Gym gym) {
            this(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, pace, fromNextWeek, daysOff, choice, mix, gym, app.myono.dto.PlanWishes.NONE);
        }

        /** Un piano di una disciplina sola, com'erano tutti fino al 31/10. */
        public Request(Set<PlanPurpose> purposes, String title, SportType discipline, String sportName, Integer weeks,
                LocalDate until, UUID eventId, String raceName, LocalDate raceOn, RaceGoal goal, Short daysPerWeek,
                BigDecimal baselineKm, Short pace, boolean fromNextWeek, Set<DayOfWeek> daysOff, Choice choice) {
            this(purposes, title, discipline, sportName, weeks, until, eventId, raceName, raceOn, goal, daysPerWeek,
                    baselineKm, pace, fromNextWeek, daysOff, choice, app.myono.dto.DisciplineMix.NONE, Gym.NONE,
                    app.myono.dto.PlanWishes.NONE);
        }
    }

    /**
     * Quello che il modulo chiede quando il piano ha la palestra (02/11, DA-FARE §65 passo 3).
     *
     * @param alike       la risposta a «Due attività uguali di fila», con la parola del modulo: {@code si}, {@code mai},
     *                    {@code chiedi} («Quando approvo io», 05/11), o null non risposto (la scelta di prima resta)
     * @param days        what the athlete decided of the gym (29/12): their cards, with a day or without, and what Myono's are about
     * @param asked       quello che l'atleta ha chiesto alle schede che scrive Myono (30/11, il modulo a passi): l'obiettivo,
     *                    la durata, la divisione, l'esperienza, dove, gli esercizi; null, decide Myono
     */
    public record Gym(String alike, app.myono.dto.GymBrief asked, app.myono.dto.GymDays days) implements java.io.Serializable {

        private static final long serialVersionUID = 1L;

        public static final Gym NONE = new Gym(null, null, app.myono.dto.GymDays.NONE);

        public Gym {
            days = days == null ? app.myono.dto.GymDays.NONE : days;
        }
    }

    /** Quante schede dell'atleta al più per palestra a settimana: il doppio fa la settimana A e la settimana B. */
    public static final int MOST_CARDS_PER_GYM_DAY = 2;

    /** Le righe di un piano al più: il doppio di sette palestre (il {@code CHECK} di V193, da 0 a 13). */
    public static final int MOST_CARD_ROWS = 14;

    /**
     * Com'e' andata.
     *
     * @param planId il piano creato, o quello in cui la richiesta e' confluita
     * @param error la chiave della frase di rifiuto, o null
     * @param conflict il blocco aperto che la pagina deve nominare chiedendo «collegali o
     *     sostituisci?», o null
     * @param counted le sedute scritte a mano dall'atleta che il piano conta fra le sue (DA-FARE §65)
     * @param alongside per un piano accanto agli altri (30/11), quante sedute stanno nei loro giorni e dove due dure sono
     *     insieme o sono saltate
     * @param weeks     the weeks as they were written, for the coach that reads them ({@link PlanReviewer}); empty for a race block
     */
    public record Outcome(UUID planId, String error, PlanCard conflict, int written, int dropped, int counted,
            PlanCalendar.Alongside alongside, List<MixedWeeks.Week> weeks) {

        /** Without its weeks: for who only wants to know how it went. */
        public Outcome(UUID planId, String error, PlanCard conflict, int written, int dropped, int counted,
                PlanCalendar.Alongside alongside) {
            this(planId, error, conflict, written, dropped, counted, alongside, List.of());
        }

        public Outcome(UUID planId, String error, PlanCard conflict) {
            this(planId, error, conflict, 0, 0, 0);
        }

        public Outcome(UUID planId, String error, PlanCard conflict, int written, int dropped, int counted) {
            this(planId, error, conflict, written, dropped, counted, PlanCalendar.Alongside.NONE);
        }

        public Outcome {
            alongside = alongside == null ? PlanCalendar.Alongside.NONE : alongside;
            weeks = weeks == null ? List.of() : List.copyOf(weeks);
        }

        static Outcome refused(String key) {
            return new Outcome(null, key, null);
        }

        /** The same plan, with the numbers of its weeks written again. */
        Outcome with(PlanCalendar.Written weeks) {
            return new Outcome(planId, error, conflict, weeks.written(), weeks.dropped(), weeks.counted(), weeks.alongside(),
                    weeks.weeks());
        }

        public boolean created() {
            return planId != null;
        }

        /** Created with nothing in it, and nothing on those days either: no day of the plan comes before its race. */
        public boolean empty() {
            return created() && written == 0 && dropped == 0 && counted == 0;
        }

        public boolean asks() {
            return conflict != null;
        }
    }

    /**
     * Crea un piano. Se e' verso una gara che il generatore conta, apre il blocco; altrimenti salva il
     * piano e basta.
     *
     * <p><b>Il controllo e' qui, non nella pagina</b>: gli scopi da un elenco chiuso, la durata dentro
     * un anno (due per una gara), la gara di questo atleta e non ancora passata, i testi tagliati
     * dove li taglia il modulo, il tetto dei piani aperti.
     *
     * <p><b>Una gara del piano sta sul calendario.</b> «Quando creo un programma per una gara si deve
     * automaticamente creare la gara fissata in quel giorno» (la regola del vecchio {@code /programma/apri},
     * che resta): un piano con lo scopo «Gara» e senza una gara gia' segnata la segna, e la collega.
     */
    @Transactional
    public Outcome create(UUID userId, Request request) {
        if (userId == null || request == null) {
            return Outcome.refused("trainingPlan.error.incomplete");
        }
        Set<PlanPurpose> purposes = request.purposes() == null ? Set.of() : request.purposes();
        // Uno, e uno solo: il modulo e' un menu a tendina (Luca, 03/10). Due valori arrivano solo da una
        // richiesta scritta a mano, e un piano non nasce con una scelta che la pagina non sa fare.
        if (purposes.size() != 1) {
            return Outcome.refused("trainingPlan.error.purpose");
        }
        // Un piano verso una gara, con avvicinamento e scarico, è del Pro (22/11, lotto 6, quando era del Premium; dal 24/11 il Pro; DECISIONI 2026-11-21 (7) e
        // 2026-11-07 (27)): qui, perché la proposta e la conferma passano tutte e due da create. I piani gara che ci sono
        // restano, con le loro sedute: si chiude solo il nuovo.
        if (purposes.contains(PlanPurpose.RACE) && !features.allows(userId, PlanFeatures.Feature.RACE_PLANS)) {
            return Outcome.refused(PlanFeatures.Feature.RACE_PLANS.messageKey());
        }
        LocalDate today = clock.now(userId).today();

        AthleteEventView race = null;
        if (request.eventId() != null) {
            race = events.view(userId, request.eventId(), today)
                    .filter(found -> !found.isPast())
                    .orElse(null);
            if (race == null) {
                return Outcome.refused("trainingPlan.error.event");
            }
        }
        boolean forARace = purposes.contains(PlanPurpose.RACE);

        // Una gara o un test e' la fine del piano; un rientro, un intervento o «altro» sono date che il
        // piano tiene, ma la durata la sceglie l'atleta: un piano di rientro comincia, non finisce, il
        // giorno del rientro.
        LocalDate end;
        boolean raceAlreadyMarked = race != null && race.kind().deservesAPlan();
        // «Parti da lunedi'», chiesto quando la settimana ha gia' delle sedute: vale per ogni piano. Un blocco
        // lo passa a openBlock; per gli altri e' il giorno da cui le settimane si contano.
        LocalDate start = request.fromNextWeek() ? today.with(DayOfWeek.MONDAY).plusWeeks(1) : today;
        if (raceAlreadyMarked) {
            end = race.eventOn();
        } else if (forARace) {
            // «Gara» senza una gara gia' segnata: il giorno della gara nuova e' la fine del piano.
            if (request.raceOn() == null) {
                return Outcome.refused("trainingPlan.error.raceDate");
            }
            end = request.raceOn();
        } else if (request.until() != null) {
            end = request.until();
        } else if (request.weeks() != null) {
            int weeks = Math.max(1, Math.min(MOST_WEEKS, request.weeks()));
            end = start.with(DayOfWeek.MONDAY).plusWeeks(weeks).minusDays(1);
        } else {
            return Outcome.refused("trainingPlan.error.duration");
        }
        if (end.isBefore(today) || end.isAfter(today.plusDays(MOST_DAYS_AHEAD))) {
            return Outcome.refused("trainingPlan.error.duration");
        }
        // Un piano che finirebbe prima di lunedi' prossimo comincia oggi: il vincolo di V82 (fine dopo
        // l'inizio) rifiuterebbe la riga, e un piano di pochi giorni non aspetta una settimana.
        if (start.isAfter(end)) {
            start = today;
        }
        // Un anno al piu' per un piano senza una gara: oltre non e' un piano, e' un proposito.
        if (!forARace && end.isAfter(today.plusWeeks(MOST_WEEKS))) {
            return Outcome.refused("trainingPlan.error.duration");
        }

        String title = TextLimits.clip(request.title(), TextLimits.TRAINING_PLAN_TITLE);
        String sport = TextLimits.clip(request.sportName(), TextLimits.TRAINING_PLAN_SPORT);
        RaceGoal goal = forARace && cycles.isAvailable() ? request.goal() : null;

        // Le schede spuntate valgono per un piano del generatore che ha la palestra: senza script le righe si vedono anche
        // per un piano di corsa, o verso una maratona, e lì il server le ignora come il mix (DA-FARE §65).
        Gym gym = request.gym() == null ? Gym.NONE : request.gym();
        List<UUID> cards = goal == null && gymDaysOf(request) > 0 ? gym.days().theirs() : List.of();
        if (!cards.isEmpty()) {
            String refusal = refuseCards(userId, request, cards);
            if (refusal != null) {
                return Outcome.refused(refusal);
            }
        }

        Optional<MacroCycle> block = goal == null ? Optional.empty()
                : plans.findByUserIdAndStatusAndGoalIsNotNull(userId, CycleStatus.ACTIVE);
        Choice choice = request.choice() == null ? Choice.ASK : request.choice();

        MacroCycle plan;
        if (block.isPresent() && choice == Choice.ASK) {
            return new Outcome(null, null, cardOf(block.get(), today, List.of(),
                    LocaleHolder.current()));
        }
        if (block.isPresent() && choice == Choice.MERGE) {
            // La gara nuova diventa una data del blocco che c'e'. Cosa vuol dire una tappa per le
            // sedute dei giorni attorno - lo scarico prima, la ripresa dopo - e' una regola di Davide.
            plan = block.get();
            MacroCycle asked = new MacroCycle(userId, null, today, end);
            asked.describe(purposes, null, request.discipline(), sport);
            plan.absorb(asked);
            // Una gara piu' lontana diventa il traguardo, e quella di prima la tappa: «la mezza come
            // tappa verso la maratona». Una piu' vicina entra come tappa e non sposta niente.
            plan.retarget(goal, end);
        } else {
            finishThePast(userId, today);
            if (plans.countByUserIdAndStatusIn(userId, SchedulePlanService.OPEN) >= MOST_OPEN
                    && !(block.isPresent() && choice == Choice.REPLACE)) {
                return Outcome.refused("trainingPlan.error.tooMany");
            }
            if (block.isPresent() && choice == Choice.REPLACE) {
                // «Sostituisci»: le sedute ancora da fare del blocco di prima escono dal calendario, o il
                // mese avrebbe due programmi uno sopra l'altro.
                calendar.forgetTheRest(userId, block.get().getId());
            }
            if (goal != null) {
                plan = cycles.openBlock(userId, goal, end, request.daysPerWeek(), request.race().targetS(),
                        request.baselineKm(), request.pace(), request.fromNextWeek()).orElse(null);
                if (plan == null) {
                    return Outcome.refused("trainingPlan.error.notOpened");
                }
                programme.setUnavailable(userId,
                        request.daysOff() == null ? Set.of() : request.daysOff());
            } else {
                plan = plans.save(new MacroCycle(userId, null, start, end));
                plan.startFrom(request.daysPerWeek(), request.race().targetS(), request.baselineKm(), request.pace());
                plan.setUnavailableDays(ProgrammeService.daysColumn(request.daysOff()));
                // Più discipline (31/10): il mix, e le sedute a settimana sono la somma (MixedWeeks le incastra).
                if (request.mix() != null && request.mix().isMixed()) {
                    plan.setDisciplineMix(request.mix());
                }
                // Le schede dell'atleta al posto delle palestre del piano (V193), nell'ordine spuntato.
                List<DayOfWeek> on = List.copyOf(gym.days().cards().keySet());
                for (int i = 0; i < cards.size(); i++) {
                    planCards.save(new MacroCycleCard(userId, plan.getId(), cards.get(i), i, false, i < on.size() ? on.get(i) : null));
                }
            }
            plan.describe(purposes, title, request.discipline(), sport);
            // Quello che ha detto sotto la proposta (05/11): una disciplina in un giorno e i giorni senza sedute dure, che le settimane
            // rileggono a ogni riscrittura (MixedWeeks). I giorni «no» sono già fra quelli in cui non può (il controller).
            plan.setWishes(request.wishes());
            // What the coach changed when it read the proposal (28/12), read back at every rewriting like the wishes.
            plan.setReview(request.review());
            plan.setGymAsked(gym.asked());
            // «Mettile lo stesso» (30/11): le sedute anche nei giorni con altri allenamenti, per ogni piano, i blocchi verso
            // una gara compresi (PlanCalendar.raceBlock); e se due dure nello stesso giorno si mettono, chieste col sì.
            plan.setBesideOthers(request.besideOthers());
            plan.setHardBesideOk(request.besideOthers() && request.hardBesideOk());
        }

        UUID raceId = null;
        if (forARace && !raceAlreadyMarked) {
            raceId = events.markOnce(userId, end, EventKind.RACE,
                    raceNameFor(request, goal), null, sportOfTheRace(request, goal))
                    .orElse(null);
        }
        if (forARace) {
            events.tell(userId, race == null ? raceId : race.id(), request.race().sport(), request.race().course(),
                    request.race().details());
        }
        // La data da cui si e' partiti («Crea un piano per questo rientro») e la gara segnata qui
        // sono le date del piano: la risposta «collegali» e' gia' data.
        for (UUID dateId : new UUID[] {race == null ? null : race.id(), raceId}) {
            if (dateId != null && !links.existsByUserIdAndCycleIdAndEventId(userId, plan.getId(), dateId)) {
                links.save(new PlanEvent(userId, plan.getId(), dateId));
            }
        }
        // «Due attività uguali di fila», chiesta dal modulo con la palestra: la stessa scelta di «Organizza» (V188).
        if (gym.alike() != null) {
            users.findById(userId).ifPresent(account -> {
                account.setAlikeDaysApart(!UserService.ALIKE_YES.equals(gym.alike()));
                account.setAlikeAsks(UserService.ALIKE_ASK.equals(gym.alike()));
            });
        }
        PlanCalendar.Written written = calendar.write(userId, plan.getId(), LocaleHolder.current());
        return new Outcome(plan.getId(), null, null, written.written(), written.dropped(), written.counted(),
                written.alongside(), written.weeks());
    }

    /**
     * Le schede che Myono ha appena scritto per un piano (02/11, DA-FARE §65 passo 4: {@code GymBuilder.writeForAPlan}, fuori
     * da questa transazione perché chiama il modello) si attaccano al piano dopo quelle dell'atleta, segnate come sue
     * ({@code myono_wrote}), e le settimane si riscrivono: le palestre che erano del generatore diventano quelle schede. Solo un
     * piano aperto dell'atleta, del generatore e non verso una gara contata, e solo schede sue di palestra.
     *
     * @param on the weekdays of the first cards, in their order ({@link app.myono.dto.GymBrief#days}); the others go where the week has room
     * @return le sedute riscritte, o niente quando non si attacca niente
     */
    @Transactional
    public Optional<PlanCalendar.Written> attachMyonoCards(UUID userId, UUID planId, List<UUID> written, List<DayOfWeek> on) {
        Optional<MacroCycle> plan = openPlan(userId, planId).filter(one -> !one.isOfSchedules() && !one.isRaceBlock());
        if (plan.isEmpty() || written == null || written.isEmpty()) {
            return Optional.empty();
        }
        List<UUID> mine = schedules.findByUserIdAndIdIn(userId, written).stream()
                .filter(card -> card.getSport() == SportType.STRENGTH).map(app.myono.model.TrainingPlan::getId).toList();
        List<MacroCycleCard> there = planCards.ofPlan(userId, planId);
        Set<UUID> already = there.stream().map(MacroCycleCard::getPlanId).collect(Collectors.toCollection(java.util.HashSet::new));
        int position = there.size();
        for (int i = 0; i < written.size(); i++) {
            UUID id = written.get(i);
            if (mine.contains(id) && position < MOST_CARD_ROWS && already.add(id)) {
                planCards.save(new MacroCycleCard(userId, planId, id, position++, true, i < on.size() ? on.get(i) : null));
            }
        }
        return Optional.of(calendar.write(userId, planId, LocaleHolder.current()));
    }

    /**
     * Dove sono andate le schede della creazione guidata: il piano che ora le usa, con il suo nome, e quante sedute ha
     * riscritto.
     */
    public record GymDaysTaken(UUID planId, String title, int written) {
    }

    /**
     * Il piano a cui vanno le schede della creazione guidata con «Mettila anche in calendario» (03/11, Luca: <i>«Mettila
     * anche in calendario anche in guidata»</i>; DA-FARE §65, una strada sola): il piano aperto più recente scritto da Myono
     * che ha la palestra - non un piano di schede, non il blocco di una gara -, o vuoto. Una lettura sola, per l'atleta: la
     * pagina della proposta lo nomina ({@link #planWithGymTitle}), e {@link #takeTheGymDays} lo usa.
     */
    private Optional<MacroCycle> planWithGym(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        return plans.findByUserIdAndStatusOrderByRaceOnAsc(userId, CycleStatus.ACTIVE).stream()
                .filter(plan -> !plan.isOfSchedules() && !plan.isRaceBlock()
                        && PlanCalendar.sportsOf(plan).contains(SportType.STRENGTH))
                .max(java.util.Comparator.comparing(MacroCycle::getStartedOn));
    }

    /** Il nome del piano di {@link #planWithGym}, per la casella sotto la proposta: «Mettile nel tuo piano «…»». */
    @Transactional(readOnly = true)
    public Optional<String> planWithGymTitle(UUID userId, Locale locale) {
        return planWithGym(userId).map(plan -> titleOf(plan, plan.getPurposes(), locale));
    }

    /**
     * Le schede appena scritte dalla creazione guidata prendono le palestre del piano dell'atleta ({@link #planWithGym}),
     * come «Uso le mie»: diventano le sue schede ({@code macro_cycle_cards}, scritte da Myono), al posto di quelle che il
     * piano aveva - che restano nella libreria -, e le settimane si riscrivono da oggi: le sedute fatte prima di oggi e quelle
     * spostate a mano dall'atleta restano (dal 30/11; fino ad allora lo diceva questo commento, e se ne andavano). Più schede che palestre ruotano, settimana A e settimana B; oltre il doppio delle palestre restano
     * fuori ({@link #MOST_CARDS_PER_GYM_DAY}). Fino al 03/11 la casella creava un piano di schede nuovo
     * ({@code GymBuilder.putOnTheCalendar}), l'ultima porta di una strada che dal 02/11 non c'è più.
     *
     * @param cards le schede appena create, nell'ordine dei giorni; solo quelle di palestra dell'atleta contano
     * @return il piano che le usa, o vuoto quando l'atleta non ne ha uno con la palestra: allora le schede vanno in un piano
     *         nuovo, da «Nuovo piano»
     */
    @Transactional
    public Optional<GymDaysTaken> takeTheGymDays(UUID userId, List<UUID> cards) {
        Optional<MacroCycle> found = planWithGym(userId);
        if (found.isEmpty() || cards == null || cards.isEmpty()) {
            return Optional.empty();
        }
        MacroCycle plan = found.get();
        Set<UUID> strength = schedules.findByUserIdAndIdIn(userId, cards).stream()
                .filter(card -> card.getSport() == SportType.STRENGTH && !card.isStrengthTest())
                .map(app.myono.model.TrainingPlan::getId)
                .collect(Collectors.toSet());
        List<UUID> mine = cards.stream().filter(strength::contains).distinct()
                .limit(Math.min(MOST_CARD_ROWS, (long) MOST_CARDS_PER_GYM_DAY * gymDaysOf(plan))).toList();
        if (mine.isEmpty()) {
            return Optional.empty();
        }
        planCards.deleteAll(planCards.ofPlan(userId, plan.getId()));
        planCards.flush();
        for (int i = 0; i < mine.size(); i++) {
            planCards.save(new MacroCycleCard(userId, plan.getId(), mine.get(i), i, true));
        }
        PlanCalendar.Written written = calendar.write(userId, plan.getId(), LocaleHolder.current());
        return Optional.of(new GymDaysTaken(plan.getId(), titleOf(plan, plan.getPurposes(), LocaleHolder.current()),
                written.written()));
    }

    /** Le palestre a settimana di un piano aperto: la parte del mix, o le sedute di un piano di palestra. */
    private static int gymDaysOf(MacroCycle plan) {
        if (plan.disciplineMix().isMixed()) {
            return plan.disciplineMix().parts().stream().filter(part -> part.sport() == SportType.STRENGTH)
                    .mapToInt(app.myono.dto.DisciplineMix.Part::times).findFirst().orElse(0);
        }
        return plan.getDaysPerWeek() == null ? PlanCalendar.SESSIONS_IF_UNSAID : plan.getDaysPerWeek();
    }

    /**
     * Le schede spuntate si controllano qui, non nella pagina: al più il doppio delle palestre a settimana ({@link
     * #MOST_CARDS_PER_GYM_DAY}), e ogni scheda dell'atleta e di palestra, non quella del test di forza - una query per
     * tutte, con l'atleta dentro.
     *
     * @return la chiave del rifiuto, o null
     */
    private String refuseCards(UUID userId, Request request, List<UUID> cards) {
        if (cards.size() > MOST_CARDS_PER_GYM_DAY * gymDaysOf(request)) {
            return "trainingPlan.error.cards.tooMany";
        }
        Set<UUID> each = Set.copyOf(cards);
        long mine = schedules.findByUserIdAndIdIn(userId, each).stream()
                .filter(card -> card.getSport() == SportType.STRENGTH && !card.isStrengthTest()).count();
        return mine == each.size() ? null : "trainingPlan.error.cards";
    }

    /**
     * Quante schede scrive Myono per questa richiesta: le palestre a settimana meno le schede spuntate. Un conto solo per la
     * frase della proposta, la sua attesa e la conferma che le scrive (revisione del 29/11: erano due copie).
     */
    public static int myonoCardsOf(Request request, List<UUID> cards) {
        int gymDays = gymDaysOf(request);
        return Math.max(0, gymDays - Math.min(cards == null ? 0 : cards.size(), gymDays));
    }

    /**
     * What Myono's gym cards of this request are asked for: the answers of the form, null when there are none, and with other
     * sports in the plan their sessions of every week (23/12: with three runs in the plan the legs were in every card, and
     * nobody had told the coach). One place for the wait of the proposal, its cards written again and the yes.
     */
    public static app.myono.dto.GymBrief gymAskedOf(Request request) {
        app.myono.dto.GymBrief asked = request.gym() == null ? null : request.gym().asked();
        List<app.myono.dto.DisciplineMix.Part> others = request.mix() == null ? List.of() : request.mix().parts().stream()
                .filter(part -> part.sport() != SportType.STRENGTH).toList();
        if (others.isEmpty()) {
            return asked;
        }
        return (asked == null ? app.myono.dto.GymBrief.forAPlan(gymDaysOf(request)) : asked).withBeside(others);
    }

    /** The weekdays of the first cards Myono writes for this request, in their order: the days the athlete said what to train on. */
    public static List<DayOfWeek> daysOfMyonosCards(Request request) {
        return request.gym() == null ? List.of() : List.copyOf(request.gym().days().asked().keySet());
    }

    /**
     * Le palestre a settimana che il modulo ha chiesto: quelle della palestra nel mix, o le sedute di un piano di palestra;
     * zero per un piano senza palestra o verso una gara del generatore, che le schede non le usa.
     */
    public static int gymDaysOf(Request request) {
        if (request.goal() != null && request.purposes() != null && request.purposes().contains(PlanPurpose.RACE)) {
            return 0;
        }
        if (request.mix() != null && request.mix().isMixed()) {
            return request.mix().parts().stream().filter(part -> part.sport() == SportType.STRENGTH)
                    .mapToInt(app.myono.dto.DisciplineMix.Part::times).findFirst().orElse(0);
        }
        if (request.discipline() != SportType.STRENGTH) {
            return 0;
        }
        return request.daysPerWeek() == null ? PlanCalendar.SESSIONS_IF_UNSAID : request.daysPerWeek();
    }

    /**
     * La risposta di prima a «Due attività uguali di fila» ({@code users.alike_days_apart}, V188, e {@code alike_asks}, V204),
     * con la parola del modulo: {@code si}, {@code mai}, {@code chiedi}, o null mai data. Il modulo del piano la chiede di nuovo,
     * già scelta.
     */
    @Transactional(readOnly = true)
    public String alikeChoice(UUID userId) {
        return users.findById(userId).map(account -> new UserService.WeekPreferences(account.getSeparateRunAndGym(),
                account.getAlikeDaysApart(), account.isAlikeAsks()).alikeChoice()).orElse(null);
    }

    /**
     * Le schede di palestra dell'atleta per la domanda del modulo «Vuoi usare le tue schede o crearne di nuove?», con la
     * riga che dice che scheda è («Gambe · Forza», e quanti esercizi): la libreria e una lettura sola degli esercizi di
     * tutte ({@link SessionLoads#ofCards}). Nessuna soglia arriva a chi legge: solo i nomi della forma e dello scopo. La
     * scheda del test di forza non c'è: un test non si ripete ogni settimana. Since 28/12 grouped by who wrote them, each
     * with its day and its exercises ({@link app.myono.dto.PlanGymCard}).
     */
    @Transactional(readOnly = true)
    public List<app.myono.dto.PlanGymCard> gymCards(UUID userId, Locale locale) {
        List<app.myono.dto.TrainingPlanView> gym = gymOf(userId).stream()
                .sorted(java.util.Comparator.comparing(app.myono.dto.PlanGymCard.Origin::of)).toList();
        if (gym.isEmpty()) {
            return List.of();
        }
        Map<UUID, SessionLoads.Card> read = loads.ofCards(userId,
                gym.stream().map(app.myono.dto.TrainingPlanView::id).toList());
        Map<UUID, app.myono.dto.MuscleMap> drawn = muscles == null ? Map.of() : muscles.ofPlans(userId, gym);
        java.time.ZoneId zone = clock.now(userId).zone();
        DateTimeFormatter day = DateTimeFormatter.ofPattern("d MMM yyyy", locale);
        return gym.stream().map(view -> {
            SessionLoads.Card card = read.get(view.id());
            List<String> kind = new ArrayList<>();
            if (card.shapeKey() != null) {
                kind.add(say(card.shapeKey(), locale));
            }
            if (card.focusKey() != null) {
                kind.add(say(card.focusKey(), locale));
            }
            return new app.myono.dto.PlanGymCard(view.id(), view.name(), String.join(" · ", kind),
                    messages.getMessage("plan.exerciseCount", new Object[] {card.exercises()}, "", locale),
                    card.load().notYetRead().size(), app.myono.dto.PlanGymCard.Origin.of(view),
                    view.createdAt() == null ? null : day.format(view.createdAt().atZone(zone)), linesOf(view),
                    drawn.get(view.id()));
        }).toList();
    }

    /** The athlete's gym cards by their name, for who reads «lunedì la scheda A» ({@link PlanNoteReader}). */
    @Transactional(readOnly = true)
    public Map<String, UUID> gymCardNames(UUID userId) {
        Map<String, UUID> names = new java.util.LinkedHashMap<>();
        gymOf(userId).forEach(card -> names.putIfAbsent(card.name(), card.id()));
        return names;
    }

    /** La scheda del test di forza no (06/11): si esegue da sola, una volta, e il piano la mette solo nel giorno del test. */
    private List<app.myono.dto.TrainingPlanView> gymOf(UUID userId) {
        UUID testCard = schedules.findFirstByUserIdAndStrengthTestTrue(userId).map(app.myono.model.TrainingPlan::getId)
                .orElse(null);
        return library.library(userId).stream()
                .filter(view -> view.sport() == SportType.STRENGTH && !view.id().equals(testCard)).toList();
    }

    private static List<app.myono.dto.PlanGymCard.Line> linesOf(app.myono.dto.TrainingPlanView card) {
        return card.exercises() == null ? List.of() : card.exercises().stream().map(one -> {
            List<app.myono.dto.PlanSetView> sets = one.sets() == null ? List.of() : one.sets();
            return new app.myono.dto.PlanGymCard.Line(one.named(), sets.size(), sets.isEmpty() ? null : sets.get(0).reps());
        }).toList();
    }

    /** Una settimana del piano come la mostra la sua pagina: vedi {@link PlanCalendar#week}. */
    @Transactional(readOnly = true)
    public Optional<app.myono.dto.PlanWeekView> week(UUID userId, UUID planId, Integer wanted, Locale locale) {
        return calendar.week(userId, planId, wanted, locale);
    }

    /**
     * Riscrive il blocco aperto: «Metti in calendario» sulla pagina del programma, dopo un feedback.
     *
     * @return quante sedute sono entrate
     */
    @Transactional
    public int writeTheBlock(UUID userId, Locale locale) {
        return calendar.writeTheBlock(userId, locale).written();
    }

    /**
     * Collega a un piano delle date e degli altri piani: la risposta al foglio «lo colleghi?».
     *
     * <p>Le date si aggiungono fino al tetto, quelle che non sono dell'atleta non esistono. I piani
     * si fondono con {@link #merge}, e il piano che resta puo' non essere questo: se uno degli altri
     * e' il blocco verso una gara, resta lui.
     *
     * @return il piano che resta, o vuoto se questo piano non e' dell'atleta o non e' aperto
     */
    @Transactional
    public Optional<UUID> link(UUID userId, UUID planId, Collection<UUID> eventIds,
            Collection<UUID> planIds) {
        Optional<MacroCycle> found = openPlan(userId, planId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        UUID survivor = planId;
        if (planIds != null && !planIds.isEmpty()) {
            survivor = merge(userId, planId, planIds).orElse(planId);
        }
        addEvents(userId, survivor, eventIds);
        return Optional.of(survivor);
    }

    /** Toglie una data da un piano. La data resta sul calendario: si scollega e basta. */
    @Transactional
    public boolean unlink(UUID userId, UUID planId, UUID eventId) {
        if (userId == null || planId == null || eventId == null) {
            return false;
        }
        return links.unlink(userId, planId, eventId) > 0;
    }

    /**
     * Fonde dei piani in uno: «collegali», fra due piani.
     *
     * <p>Resta il blocco verso una gara, se fra loro ce n'e' uno - e' quello che il generatore conta,
     * e le sue settimane sono costruite verso la sua gara - altrimenti quello da cui si e' partiti.
     * Gli altri si chiudono come {@link CycleStatus#MERGED}, le loro date passano al piano che resta, e
     * le sedute che avevano scritto in agenda se ne vanno tranne quelle gia' fatte: erano la risposta
     * di un piano che non c'e' piu'. Quelle del piano che resta si riscrivono, con gli scopi di tutti. Le scritture dei chiusi vanno al database prima di toccare quello
     * che resta, come in {@link MacroCycleService#openBlock}.
     */
    @Transactional
    public Optional<UUID> merge(UUID userId, UUID planId, Collection<UUID> otherIds) {
        Optional<MacroCycle> first = openPlan(userId, planId);
        if (first.isEmpty()) {
            return Optional.empty();
        }
        // Un piano di schede non si fonde, ne' prende ne' da': le sue settimane sono la settimana tipo dell'atleta, e il
        // generatore che le riscriverebbe con gli scopi di tutti non le sa scrivere (DA-FARE §37 L2).
        if (first.get().isOfSchedules()) {
            return Optional.of(planId);
        }
        List<MacroCycle> all = new ArrayList<>();
        all.add(first.get());
        for (UUID otherId : new LinkedHashSet<>(otherIds)) {
            if (otherId == null || otherId.equals(planId)) {
                continue;
            }
            openPlan(userId, otherId).filter(other -> !other.isOfSchedules()).ifPresent(all::add);
        }
        if (all.size() < 2) {
            return Optional.of(planId);
        }
        MacroCycle survivor = all.stream().filter(MacroCycle::isRaceBlock).findFirst()
                .orElse(first.get());
        List<MacroCycle> absorbed = all.stream().filter(plan -> plan != survivor).toList();

        Set<UUID> moving = new LinkedHashSet<>();
        for (MacroCycle plan : absorbed) {
            links.findByUserIdAndCycleId(userId, plan.getId())
                    .forEach(link -> moving.add(link.getEventId()));
            plan.close(CycleStatus.MERGED);
            programme.dropSessionsOf(userId, plan.getId());
        }
        links.forgetPlans(userId, absorbed.stream().map(MacroCycle::getId).toList());
        plans.flush();
        absorbed.forEach(survivor::absorb);
        addEvents(userId, survivor.getId(), moving);
        // Il piano che resta ha preso gli scopi e le date degli altri: le sue settimane si riscrivono.
        calendar.write(userId, survivor.getId(), LocaleHolder.current());
        agenda.agendaChanged(userId);
        return Optional.of(survivor.getId());
    }

    /**
     * Chiude un piano. Finito se la sua fine e' passata, lasciato a meta' se era ancora davanti: le
     * due cose sono diverse per il coach.
     *
     * <p>Le sedute che doveva ancora fare escono dal calendario, come con «Sostituisci»; le fatte e le
     * passate restano. Fino all'11/10 restavano tutte (V84), e un piano
     * chiuso non aveva piu' «Elimina»: cinque piani chiusi lasciavano palestra e corsa su ogni giorno del
     * mese, due sedute sullo stesso martedi' (Luca: <i>«piani di allenamento eliminati rimangono
     * memorizzati nel calendario»</i>).
     */
    @Transactional
    public boolean close(UUID userId, UUID planId) {
        LocalDate today = userId == null ? null : clock.now(userId).today();
        return openPlan(userId, planId).map(plan -> {
            plan.close(plan.getRaceOn().isBefore(today) ? CycleStatus.FINISHED : CycleStatus.ABANDONED);
            calendar.forgetTheRest(userId, planId);
            return true;
        }).orElse(false);
    }

    /** Chiude il blocco verso una gara, se ce n'e' uno aperto: «Chiudi questo programma» su {@code /programma}. */
    @Transactional
    public boolean closeTheBlock(UUID userId) {
        return cycles.current(userId).map(block -> close(userId, block.getId())).orElse(false);
    }

    /** I piani della pagina: gli aperti, e una pagina dei chiusi. Mai i fusi, che vivono nell'altro. */
    @Transactional(readOnly = true)
    public Book book(UUID userId, int closedPage, Locale locale) {
        if (userId == null) {
            return new Book(List.of(), List.of(), 0);
        }
        LocalDate today = clock.now(userId).today();
        List<MacroCycle> mine = plans.findByUserIdOrderByRaceOnDesc(userId).stream()
                .filter(plan -> plan.getStatus() != CycleStatus.MERGED)
                .toList();
        List<MacroCycle> open = mine.stream().filter(plan -> isOpen(plan, today))
                .sorted(java.util.Comparator.comparing(MacroCycle::getRaceOn))
                .toList();
        List<MacroCycle> closed = mine.stream().filter(plan -> !isOpen(plan, today)).toList();
        int size = HistoryAndRecordsService.A_PAGE;
        int from = Math.min(closed.size(), Math.max(0, closedPage) * size);
        List<MacroCycle> closedShown = closed.subList(from, Math.min(closed.size(), from + size));

        List<MacroCycle> shown = new ArrayList<>(open);
        shown.addAll(closedShown);
        Map<UUID, List<AthleteEventView>> dates = datesOf(userId, shown);
        return new Book(
                open.stream().map(plan -> cardOf(plan, today, dates.getOrDefault(plan.getId(),
                        List.of()), locale)).toList(),
                closedShown.stream().map(plan -> cardOf(plan, today, dates.getOrDefault(plan.getId(),
                        List.of()), locale)).toList(),
                closed.size());
    }

    /** La pagina: i piani aperti, una pagina dei chiusi, e quanti chiusi in tutto per il pager. */
    public record Book(List<PlanCard> open, List<PlanCard> closed, int closedCount) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Book {
            closed = closed == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(closed));
            open = open == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(open));
        }
    }

    /** Un piano, con le sue date. Vuoto se non e' dell'atleta, o se e' stato fuso in un altro. */
    @Transactional(readOnly = true)
    public Optional<PlanCard> card(UUID userId, UUID planId, Locale locale) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        LocalDate today = clock.now(userId).today();
        return plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() != CycleStatus.MERGED)
                .map(plan -> cardOf(plan, today,
                        datesOf(userId, List.of(plan)).getOrDefault(plan.getId(), List.of()), locale));
    }

    /**
     * Cosa offre il foglio «lo colleghi?» dopo un piano nuovo: le date davanti che il piano non ha
     * ancora, le piu' vicine per prime, e gli altri piani aperti.
     */
    @Transactional(readOnly = true)
    public Candidates candidatesFor(UUID userId, UUID planId, Locale locale) {
        // Un piano di schede non ha il foglio: la sua gara la sceglie la pagina che lo compone, e non si fonde.
        if (userId == null || planId == null
                || openPlan(userId, planId).filter(plan -> !plan.isOfSchedules()).isEmpty()) {
            return new Candidates(List.of(), List.of());
        }
        LocalDate today = clock.now(userId).today();
        Set<UUID> already = links.findByUserIdAndCycleId(userId, planId).stream()
                .map(PlanEvent::getEventId).collect(Collectors.toSet());
        List<AthleteEventView> dates = events.between(userId, today, today.plusDays(CANDIDATE_DAYS_AHEAD))
                .stream()
                .filter(event -> !already.contains(event.id()))
                .limit(MOST_CANDIDATES)
                .toList();
        List<PlanCard> others = openPlans(userId, today, locale).stream()
                .filter(plan -> !plan.id().equals(planId) && !plan.ofSchedules())
                .toList();
        return new Candidates(dates, others);
    }

    /** Quello che il foglio offre. Vuoto tutti e due: il foglio non si apre. */
    public record Candidates(List<AthleteEventView> events, List<PlanCard> plans) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Candidates {
            events = events == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(events));
            plans = plans == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(plans));
        }

        public boolean isEmpty() {
            return events.isEmpty() && plans.isEmpty();
        }
    }

    /**
     * I piani aperti, per il foglio «colleghi questa gara?» dopo una data nuova e per quello qui sopra.
     * Senza le loro date: il foglio ne nomina solo il nome e la fine.
     */
    @Transactional(readOnly = true)
    public List<PlanCard> openPlans(UUID userId, Locale locale) {
        if (userId == null) {
            return List.of();
        }
        return openPlans(userId, clock.now(userId).today(), locale);
    }

    private List<PlanCard> openPlans(UUID userId, LocalDate today, Locale locale) {
        return plans.findByUserIdAndStatusOrderByRaceOnAsc(userId, CycleStatus.ACTIVE).stream()
                .filter(plan -> isOpen(plan, today))
                .map(plan -> cardOf(plan, today, List.of(), locale))
                .toList();
    }

    // ---------- dentro ----------

    private void addEvents(UUID userId, UUID planId, Collection<UUID> eventIds) {
        if (eventIds == null || eventIds.isEmpty()) {
            return;
        }
        Set<UUID> wanted = new LinkedHashSet<>(eventIds);
        wanted.remove(null);
        Set<UUID> mine = events.byIds(userId, wanted).stream().map(AthleteEventView::id)
                .collect(Collectors.toSet());
        long room = MOST_EVENTS_PER_PLAN - links.countByUserIdAndCycleId(userId, planId);
        for (UUID eventId : wanted) {
            if (room <= 0) {
                return;
            }
            if (!mine.contains(eventId)
                    || links.existsByUserIdAndCycleIdAndEventId(userId, planId, eventId)) {
                continue;
            }
            links.save(new PlanEvent(userId, planId, eventId));
            room--;
        }
    }

    /**
     * L'interruttore «Accanto agli altri allenamenti» della pagina del piano (30/11, Luca: cambiare idea dopo senza rifare il
     * piano): la scelta sul piano, e le sue settimane riscritte da oggi. Solo un piano dell'atleta in corso e del generatore,
     * con il generatore acceso: un piano in pausa non si riscrive, e uno di schede le sue settimane le prende dalla
     * settimana tipo.
     *
     * @return le sedute riscritte, o niente quando il piano non è uno di quelli
     */
    @Transactional
    public Optional<PlanCalendar.Written> beside(UUID userId, UUID planId, BesideChoice choice) {
        if (userId == null || planId == null || choice == null || !cycles.isAvailable()) {
            return Optional.empty();
        }
        Optional<MacroCycle> found = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE && !plan.isOfSchedules());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        found.get().setBesideOthers(choice.beside());
        found.get().setHardBesideOk(choice.hardOk());
        return Optional.of(calendar.write(userId, planId, LocaleHolder.current()));
    }

    /**
     * I giorni da oggi con una seduta dura del piano accanto a una dura d'altri, come li legge l'atleta («lun 30 nov»): la
     * pagina del piano li dice sempre, non solo dopo il sì (30/11, {@link PlanCalendar#hardTogetherFrom}).
     */
    @Transactional(readOnly = true)
    public List<String> hardTogether(UUID userId, UUID planId, Locale locale) {
        return PlanProposals.days(calendar.hardTogetherFrom(userId, planId, clock.now(userId).today()), locale);
    }

    private Optional<MacroCycle> openPlan(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        return plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE || plan.getStatus() == CycleStatus.PAUSED);
    }

    /**
     * Aperto vuol dire in corso, o in pausa (un piano di schede, V152): in pausa e' ancora il piano dell'atleta. Un blocco resta aperto anche dopo la sua gara, come ha sempre fatto
     * (lo chiude il blocco dopo); un piano senza gara finisce il giorno dopo la sua fine.
     *
     * <p>La stessa regola, in SQL, decide l'avviso «Imposta il tuo piano» della home ({@code PlanNudgeRepository.of}):
     * non privata perché {@code ThePlanNudgeIT} confronti le due su ogni forma di piano.
     */
    static boolean isOpen(MacroCycle plan, LocalDate today) {
        if (plan.getStatus() == CycleStatus.PAUSED) {
            return true;
        }
        return plan.getStatus() == CycleStatus.ACTIVE
                && (plan.isRaceBlock() || plan.isOpenEnded() || !plan.getRaceOn().isBefore(today));
    }

    /**
     * I piani senza gara la cui fine e' passata si scrivono finiti (un piano «Sempre» non ha fine: si ferma da solo,
     * {@code SchedulePlanService.topUp}): e' quello che la pagina mostra
     * gia', e il tetto dei piani aperti deve contare la stessa cosa. Lo fa la scrittura che lo conta.
     */
    void finishThePast(UUID userId, LocalDate today) {
        plans.findByUserIdAndStatusOrderByRaceOnAsc(userId, CycleStatus.ACTIVE).stream()
                .filter(plan -> !plan.isRaceBlock() && !plan.isOpenEnded() && plan.getRaceOn().isBefore(today))
                .forEach(plan -> plan.close(CycleStatus.FINISHED));
        plans.flush();
    }

    /** Le date di questi piani, con due query per tutti e non una per piano. */
    private Map<UUID, List<AthleteEventView>> datesOf(UUID userId, List<MacroCycle> some) {
        if (some.isEmpty()) {
            return Map.of();
        }
        Set<UUID> ids = some.stream().map(MacroCycle::getId).collect(Collectors.toSet());
        List<PlanEvent> mine = links.findByUserId(userId).stream()
                .filter(link -> ids.contains(link.getCycleId()))
                .toList();
        if (mine.isEmpty()) {
            return Map.of();
        }
        Map<UUID, AthleteEventView> byId = events.byIds(userId,
                        mine.stream().map(PlanEvent::getEventId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(AthleteEventView::id, Function.identity()));
        return mine.stream()
                .filter(link -> byId.containsKey(link.getEventId()))
                .collect(Collectors.groupingBy(PlanEvent::getCycleId,
                        Collectors.mapping(link -> byId.get(link.getEventId()),
                                Collectors.collectingAndThen(Collectors.toList(), list -> list.stream()
                                        .sorted(java.util.Comparator.comparing(AthleteEventView::eventOn))
                                        .toList()))));
    }

    PlanCard cardOf(MacroCycle plan, LocalDate today, List<AthleteEventView> dates, Locale locale) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM yyyy", locale);
        LocalDate firstMonday = plan.getStartedOn().with(DayOfWeek.MONDAY);
        LocalDate lastMonday = plan.getRaceOn().with(DayOfWeek.MONDAY);
        int weeks = (int) ChronoUnit.WEEKS.between(firstMonday, lastMonday) + 1;
        int week = today.isBefore(firstMonday) ? 0
                : (int) Math.min(weeks, ChronoUnit.WEEKS.between(firstMonday,
                        today.with(DayOfWeek.MONDAY)) + 1);
        Set<PlanPurpose> purposes = plan.getPurposes();
        return new PlanCard(plan.getId(), titleOf(plan, purposes, locale),
                purposes.stream().map(PlanPurpose::messageSuffix).toList(),
                plan.getDiscipline() == null ? null : plan.getDiscipline().name().toLowerCase(Locale.ROOT),
                plan.getSportName(),
                format.format(plan.getStartedOn()), format.format(plan.getRaceOn()),
                isOpen(plan, today), plan.isRaceBlock(), plan.isOfSchedules(),
                plan.getStatus() == CycleStatus.PAUSED, week,
                // «Sempre» non ha un numero di settimane: la sua fine e' solo dove e' arrivata la finestra (V152).
                plan.isOpenEnded() ? 0 : weeks, dates,
                plan.isBesideOthers() ? plan.isHardBesideOk() ? BesideChoice.ON : BesideChoice.WITHOUT_HARD
                        : BesideChoice.OFF);
    }

    /**
     * Il nome del piano: quello che l'atleta ha scritto, o quello della sua gara, o il primo scopo.
     * Mai vuoto: una riga senza nome in un elenco di piani e' un piano che non si riconosce.
     */
    private String titleOf(MacroCycle plan, Set<PlanPurpose> purposes, Locale locale) {
        if (plan.getTitle() != null) {
            return plan.getTitle();
        }
        if (plan.getGoal() != null) {
            return say("programme.goal." + plan.getGoal().messageSuffix(), locale);
        }
        PlanPurpose first = purposes.isEmpty() ? PlanPurpose.RACE
                : EnumSet.copyOf(purposes).iterator().next();
        String name = say("trainingPlan.purpose." + first.messageSuffix(), locale);
        if (plan.getDiscipline() != null) {
            return name + " · " + say("sport." + plan.getDiscipline().name().toLowerCase(Locale.ROOT),
                    locale);
        }
        if (plan.getSportName() != null) {
            return name + " · " + plan.getSportName();
        }
        return name;
    }

    /**
     * Il nome della gara che il piano segna: quello scritto, o il tipo di gara. Mai il nome del piano:
     * <i>«quello e' il nome che prendera' il piano di allenamento e sara' indipendente dal nome della
     * gara»</i> (Luca, 03/10), e un piano «Primavera» non deve mettere una gara «Primavera» sul calendario.
     */
    private String raceNameFor(Request request, RaceGoal goal) {
        String written = TextLimits.clip(request.raceName(), TextLimits.EVENT_TITLE);
        return written != null ? written : unnamedRace(goal, request.race().sport(), request.race().course());
    }

    /** What a race without a name is called, which is what it is: «Mezza maratona», «10 km», «Gara trail», «Gara OCR». */
    public String unnamedRace(RaceGoal goal, SportType sport, RaceCourse course) {
        Locale locale = LocaleHolder.current();
        if (goal != null) {
            return say("programme.goal." + goal.messageSuffix(), locale);
        }
        String km = course.kmAsWritten(locale);
        return sport == SportType.RUNNING && km != null ? km + " km"
                : say(sport == null ? "event.kind.race" : "race.card.name." + sport.name().toLowerCase(Locale.ROOT), locale);
    }

    /** The race's own sport: until 29/12 a Hyrox was marked as a run, and a race beside the gym as whatever came first. */
    private static SportType sportOfTheRace(Request request, RaceGoal goal) {
        return request.race().sport() != null ? request.race().sport()
                : goal == RaceGoal.HYROX ? SportType.HYROX : goal != null ? SportType.RUNNING : request.discipline();
    }

    private String say(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    /** La lingua della richiesta, per i nomi composti fuori da una pagina. */
    private static final class LocaleHolder {
        static Locale current() {
            return org.springframework.context.i18n.LocaleContextHolder.getLocale();
        }
    }
}
