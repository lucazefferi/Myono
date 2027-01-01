package app.myono.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanWeekView;
import app.myono.dto.PlannedDay;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleCard;
import app.myono.model.PlanPurpose;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.RaceGoal;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.MacroCycleDayRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Porta nel calendario tutte le settimane di un piano, qualunque sia il suo scopo.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 03/10): <i>«quando approvo un piano non mi deve chiedere di proporre una
 * settimana, di programmare una settimana, ma deve gia' creare tutte le settimane [...] e metterli nel
 * calendario»</i>. Prima un blocco verso una gara aspettava «Metti in calendario», e un piano senza gara si
 * faceva proporre le settimane una alla volta dal modello.
 *
 * <p><b>Due generatori, una scrittura.</b> Un blocco verso maratona, mezza o Hyrox ha le sue settimane da
 * {@link ProgrammeWriter}, che resta la pagina del programma con il suo feedback; ogni altro piano da
 * {@link PlanWriter}. Le righe pero' si scrivono qui, nello stesso modo: una seduta per giorno, con la
 * disciplina, i numeri e la spiegazione nella nota ({@code planWorkout.*}), legata al piano che l'ha
 * scritta cosi' che riscrivere sostituisca invece di aggiungere.
 *
 * <p><b>Un giorno ha le sedute di un piano solo.</b> Un piano nuovo non scrive sui giorni che hanno gia'
 * una seduta da fare che non e' sua - di un altro piano, o scritta a mano (dal 30/10, {@link #othersOf}): il suo
 * generatore li tratta come giorni in cui l'atleta non c'e', e il blocco di una gara sposta la seduta su un giorno
 * libero della stessa settimana, o la lascia fuori. Quante restano fuori lo dice la pagina.
 *
 * <p><b>Una seduta scritta a mano della stessa disciplina conta fra le sedute del piano</b> (02/11, Luca: <i>«Le sedute
 * scritte a mano devono contare come piano, e se l'utente crea un piano di allenamento deve integrare quelle sedute se
 * sono della stessa disciplina del piano»</i>; `docs/lavoro/DA-FARE.md` §65, passo 2): un piano del generatore (non il blocco
 * di una gara) le legge con {@code PlannedSessionRepository.handWrittenBetween} e le passa a {@link MixedWeeks} come
 * fissate - quella settimana ne scrive di meno, le lascia sul loro giorno e le regole fra i giorni le vedono. Non le
 * adotta e non le cancella mai: restano di nessun piano, e la pagina del piano le mostra «Scritta da te» ({@link #week}).
 * La palestra e' {@code STRENGTH} soltanto: {@code TRAINING} come la stessa disciplina e' una domanda per Davide.
 *
 * <p><b>Un piano fatto di schede</b> (DA-FARE §37 L2) non ha generatore: le sue settimane sono la settimana tipo
 * dell'atleta ({@link #writeSchedules}), e per lui un giorno con una seduta scritta a mano e' occupato come quello di
 * un altro piano - si salta, e la pagina lo dice (decisione 7 dell'08/10).
 *
 * <p>Niente qui chiama il modello: e' un conto, gratis, e uguale ogni volta.
 */
@Service
public class PlanCalendar {

    /** Quanto puo' essere lunga una nota: la colonna e' {@code VARCHAR(300)}. */
    static final int MOST_NOTE = 300;

    /** Quando l'atleta non ha detto nulla: tre sedute, che e' quanto basta a qualunque scopo. */
    static final int SESSIONS_IF_UNSAID = 3;

    private final MacroCycleRepository plans;
    private final MacroCycleService cycles;
    private final PlannedSessionRepository sessions;
    private final PlannedSessionService agenda;
    private final UserDisciplineRepository disciplines;
    private final MacroCycleDayRepository days;
    private final TrainingPlanService schedules;
    private final AthleteClock clock;
    private final MessageSource messages;
    private final SessionLoads loads;
    private final UserAccountRepository users;
    private final MacroCycleCardRepository planCards;
    /** Le date dei test del piano (03/11): la seduta di test diventa anche una data «Test», come una gara. */
    private final PlanTests tests;
    /** La scheda del test di forza (06/11): la seduta del test la apre con «Esegui». Nulla nelle prove che non la chiedono. */
    private final StrengthTestCard strengthTestCard;
    /**
     * Le sedute di Hyrox e di CrossFit dal catalogo degli allenamenti, ognuna con la sua scheda (24/11, DA-FARE §108 lotto
     * 4). Nulla nelle prove che non le chiedono: lì una seduta resta la riga generica.
     */
    private final CatalogCards catalogCards;
    /** What a sport written by hand loads, for its days in the week (01/01). Null in the tests that do not ask. */
    private NamedSports namedSports;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setNamedSports(NamedSports namedSports) {
        this.namedSports = namedSports;
    }

    public PlanCalendar(MacroCycleRepository plans, MacroCycleService cycles, PlannedSessionRepository sessions,
            PlannedSessionService agenda, UserDisciplineRepository disciplines, MacroCycleDayRepository days,
            TrainingPlanService schedules, AthleteClock clock, MessageSource messages,
            SessionLoads loads, UserAccountRepository users, MacroCycleCardRepository planCards, PlanTests tests) {
        this(plans, cycles, sessions, agenda, disciplines, days, schedules, clock, messages, loads, users, planCards,
                tests, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PlanCalendar(MacroCycleRepository plans, MacroCycleService cycles, PlannedSessionRepository sessions,
            PlannedSessionService agenda, UserDisciplineRepository disciplines, MacroCycleDayRepository days,
            TrainingPlanService schedules, AthleteClock clock, MessageSource messages,
            SessionLoads loads, UserAccountRepository users, MacroCycleCardRepository planCards, PlanTests tests,
            StrengthTestCard strengthTestCard, CatalogCards catalogCards) {
        this.catalogCards = catalogCards;
        this.strengthTestCard = strengthTestCard;
        this.tests = tests;
        this.planCards = planCards;
        this.loads = loads;
        this.users = users;
        this.plans = plans;
        this.cycles = cycles;
        this.sessions = sessions;
        this.agenda = agenda;
        this.disciplines = disciplines;
        this.days = days;
        this.schedules = schedules;
        this.clock = clock;
        this.messages = messages;
    }

    /**
     * Quante sedute sono entrate, quante sono rimaste fuori perche' i giorni erano di un altro piano, e quante scritte a
     * mano dall'atleta il piano ha contato fra le sue; e, per un piano accanto agli altri, cosa è successo nei loro giorni.
     *
     * @param weeks the weeks as they were written, for the coach that reads a new plan ({@link PlanReviewer}, 28/12); empty for
     *              a race block, which follows its own phases
     */
    public record Written(int written, int dropped, int counted, Alongside alongside, List<MixedWeeks.Week> weeks) {

        static final Written NOTHING = new Written(0, 0, 0);

        /** Without its weeks: for who only wants the numbers. */
        public Written(int written, int dropped, int counted, Alongside alongside) {
            this(written, dropped, counted, alongside, List.of());
        }

        public Written(int written, int dropped, int counted) {
            this(written, dropped, counted, Alongside.NONE);
        }

        Written(int written, int dropped) {
            this(written, dropped, 0);
        }

        public Written {
            alongside = alongside == null ? Alongside.NONE : alongside;
            weeks = weeks == null ? List.of() : List.copyOf(weeks);
        }
    }

    /**
     * Un piano accanto agli altri allenamenti (30/11, «Mettile lo stesso», V264), dopo averlo scritto.
     *
     * @param sessions     quante sedute del piano stanno in un giorno che ha già un allenamento d'altri
     * @param hardTogether i giorni con una seduta dura del piano accanto a una dura d'altri: ci sono perché l'atleta le ha
     *                     approvate ({@code hard_beside_ok}) e non c'era un'altra disposizione; la proposta le elenca
     * @param hardSkipped  i giorni in cui una dura del piano non è entrata per la stessa ragione, senza il suo sì
     */
    public record Alongside(int sessions, List<LocalDate> hardTogether, List<LocalDate> hardSkipped) {

        public static final Alongside NONE = new Alongside(0, List.of(), List.of());

        public Alongside {
            hardTogether = hardTogether == null ? List.of() : List.copyOf(new java.util.TreeSet<>(hardTogether));
            hardSkipped = hardSkipped == null ? List.of() : List.copyOf(new java.util.TreeSet<>(hardSkipped));
        }
    }

    /**
     * Quante sedute di un piano di schede sono entrate, e quante no: per un giorno gia' occupato, o per il tetto delle
     * sedute aperte ({@link PlannedSessionService#MOST_OPEN_SESSIONS}).
     */
    public record ScheduleWritten(int written, int busy, int capped) {

        static final ScheduleWritten NOTHING = new ScheduleWritten(0, 0, 0);
    }

    /**
     * Scrive (o riscrive) le settimane di un piano aperto, da oggi in avanti.
     *
     * <p>Le sedute che il piano aveva gia' scritto da oggi in poi se ne vanno e si riscrivono: e' cosi' che
     * un piano fuso con un altro, o spostato verso una gara piu' lontana, si aggiorna. Il passato non si
     * riscrive, e nemmeno le sedute che l'atleta ha spostato a mano (30/11, {@code moved_by_hand}): restano sul loro giorno
     * e contano fra quelle del piano. A generatore spento non scrive niente: e' la via di ritorno di {@link MacroCycleService}. Un piano fatto
     * di schede non passa mai dal generatore, acceso o spento: lo scrive {@link #writeSchedules}.
     */
    @Transactional
    public Written write(UUID userId, UUID planId, Locale locale) {
        if (userId == null || planId == null) {
            return Written.NOTHING;
        }
        Optional<MacroCycle> found = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE);
        if (found.isEmpty()) {
            return Written.NOTHING;
        }
        MacroCycle plan = found.get();
        if (plan.isOfSchedules()) {
            ScheduleWritten written = writeSchedules(userId, plan, locale);
            return new Written(written.written(), written.busy() + written.capped());
        }
        if (!cycles.isAvailable()) {
            return Written.NOTHING;
        }
        return writeFrom(userId, plan, clock.now(userId).today(), locale);
    }

    /**
     * «Applica» sotto la proposta del passo nuovo dopo un test (03/11, «un test che ricalibra eventualmente tutto il piano»):
     * il piano si riscrive da oggi con il chilometro secco del test. Un piano che il passo lo tiene suo - scritto nel modulo,
     * o un blocco verso una gara, che non legge quello dichiarato - prende il passo nuovo: senza, la riscrittura usava
     * quello di prima, e «Applica» non cambiava una seduta. Il nuoto non ha passo nel piano: lo leggono le schede.
     *
     * @param runPace il chilometro secco nuovo, o null per un test che non è di corsa
     */
    @Transactional
    public Written recalibrate(UUID userId, UUID planId, Integer runPace, Locale locale) {
        if (runPace != null && runPace > 0) {
            plans.findByIdAndUserId(planId, userId)
                    .filter(plan -> plan.getBaselinePaceSecPerKm() != null || plan.isRaceBlock())
                    .ifPresent(plan -> plan.recalibratePace((short) Math.min(Short.MAX_VALUE, runPace)));
        }
        return write(userId, planId, locale);
    }

    /**
     * «Ripianificare il resto del blocco» (fase B2 della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §3.8): le settimane
     * di un piano del generatore si riscrivono da {@code monday}, con le fasi del blocco contate da lì ({@link
     * MacroCycle#replanFrom}) e la gara ferma. La settimana in corso resta com'è: è quella che l'atleta ha appena sistemato.
     *
     * @return quanto si è scritto, o niente quando il piano non è del generatore, non è aperto o il generatore è spento
     */
    @Transactional
    public Written replanFrom(UUID userId, UUID planId, LocalDate monday, Locale locale) {
        Optional<MacroCycle> found = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE && !plan.isOfSchedules());
        if (found.isEmpty() || !cycles.isAvailable() || !monday.isBefore(found.get().getRaceOn())) {
            return Written.NOTHING;
        }
        found.get().replanFrom(monday);
        return writeFrom(userId, found.get(), monday, locale);
    }

    /** Quante settimane prima di questa si guardano per contare quelle perse. */
    static final int LOOK_BACK_WEEKS = 3;

    /**
     * Quanto deve mancare alla gara, dal lunedì da cui si riscrive, perché ripianificare cambi qualcosa: due settimane. Con
     * meno resta lo scarico, che non si riscrive per recuperare (§3.8).
     */
    static final int LEAST_WEEKS_LEFT = 2;

    /**
     * Se «Ripianificare il resto del blocco» si può proporre quando una seduta chiave della settimana di {@code monday} salta
     * (§3.8: <i>«se le settimane perse sono più d'una, il piano si riscrive dalla settimana dopo»</i>). Un piano del generatore,
     * aperto, con il generatore acceso e la gara ad almeno {@link #LEAST_WEEKS_LEFT} settimane dal lunedì dopo; il blocco
     * riscritto con lo scarico e il picco lunghi come prima ({@link #keepsTheEnd}); e un'altra settimana persa fra le {@link
     * #LOOK_BACK_WEEKS} prima, oltre a questa: il lungo o le ripetute del piano saltati o non fatti. Un piano di schede non ha
     * fasi da ricontare, e non lo propone.
     */
    @Transactional(readOnly = true)
    public boolean canReplan(UUID userId, UUID planId, LocalDate monday) {
        if (userId == null || planId == null || !cycles.isAvailable()) {
            return false;
        }
        LocalDate next = monday.plusWeeks(1);
        boolean open = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.getStatus() == CycleStatus.ACTIVE && !plan.isOfSchedules()
                        && !next.plusWeeks(LEAST_WEEKS_LEFT).isAfter(plan.getRaceOn()) && keepsTheEnd(plan, next))
                .isPresent();
        if (!open) {
            return false;
        }
        LocalDate today = clock.now(userId).today();
        long lost = sessions.between(userId, monday.minusWeeks(LOOK_BACK_WEEKS), monday.minusDays(1)).stream()
                .filter(one -> planId.equals(one.getMacroCycleId())
                        && (one.getSessionKind() == SessionKind.LONG_RUN || one.getSessionKind() == SessionKind.QUALITY)
                        && (one.getStatus() == PlannedStatus.SKIPPED
                                || (one.getStatus() == PlannedStatus.PLANNED && one.getPlannedOn().isBefore(today))))
                .map(one -> one.getPlannedOn().with(DayOfWeek.MONDAY))
                .distinct().count();
        return lost >= 1;
    }

    /**
     * Se il blocco contato da {@code next} ha lo scarico e il picco lunghi come quello di adesso. Un blocco più corto li
     * accorcia ({@code Periodisation}: tre settimane di scarico per una maratona vogliono un blocco di dodici), e ripianificare
     * a sei settimane da una maratona scriveva 61 km due settimane prima della gara, con lo scarico ridotto alla settimana
     * della gara: visto con la prova, il 29/10. Ripianificare rimette la progressione, mai a spese della fine del blocco.
     */
    private static boolean keepsTheEnd(MacroCycle plan, LocalDate next) {
        List<app.myono.dto.CycleWeek> was = blockOf(plan, plan.periodisedFrom());
        List<app.myono.dto.CycleWeek> would = blockOf(plan, next);
        return weeksOf(was, app.myono.model.CyclePhase.TAPER) == weeksOf(would, app.myono.model.CyclePhase.TAPER)
                && weeksOf(was, app.myono.model.CyclePhase.PEAK) == weeksOf(would, app.myono.model.CyclePhase.PEAK);
    }

    private static List<app.myono.dto.CycleWeek> blockOf(MacroCycle plan, LocalDate from) {
        return plan.isRaceBlock() ? Periodisation.of(plan.getGoal(), from, plan.getRaceOn())
                : Periodisation.of(PlanWriter.OTHER_RACE_TAPER_WEEKS, from, plan.getRaceOn());
    }

    private static long weeksOf(List<app.myono.dto.CycleWeek> block, app.myono.model.CyclePhase phase) {
        return block.stream().filter(week -> week.phase() == phase).count();
    }

    /**
     * Sostituisce dei test con le sedute normali della loro disciplina (Luca, 07/11: «sostituisci le sedute previste [...] con
     * delle sedute di allenamento classico di forza e corsa», dopo cinque messaggi in chat per farlo). Il test di un piano: il
     * piano si riscrive da oggi con quel test già fatto nella sua settimana, e al suo posto c'è la seduta che il piano ci avrebbe
     * messo - per la palestra la sua scheda, non quella del test. Un test segnato a mano: la data se ne va e nel suo giorno
     * entra una seduta della stessa disciplina. Tutti o nessuno: un test che non c'è più, fatto o passato, ferma tutto.
     *
     * @return quanti test sono stati sostituiti: zero quando uno degli id non si può
     */
    @Transactional
    public int replaceTests(UUID userId, List<UUID> eventIds, Locale locale) {
        if (eventIds == null || eventIds.isEmpty()) {
            return 0;
        }
        LocalDate today = clock.now(userId).today();
        List<PlanTests.Replaceable> found = new ArrayList<>();
        for (UUID id : new java.util.LinkedHashSet<>(eventIds)) {
            Optional<PlanTests.Replaceable> one = tests.replaceable(userId, id, today);
            if (one.isEmpty()) {
                return 0;
            }
            found.add(one.get());
        }
        Map<UUID, Map<SportType, Set<LocalDate>>> byPlan = new java.util.LinkedHashMap<>();
        for (PlanTests.Replaceable test : found) {
            Optional<MacroCycle> plan = test.planId() == null ? Optional.empty()
                    : plans.findByIdAndUserId(test.planId(), userId).filter(one -> one.getStatus() == CycleStatus.ACTIVE
                            && !one.isOfSchedules());
            if (plan.isPresent() && test.sport() != null && cycles.isAvailable()) {
                byPlan.computeIfAbsent(plan.get().getId(), id -> new java.util.EnumMap<>(SportType.class))
                        .computeIfAbsent(test.sport(), sport -> new HashSet<>())
                        .add(test.day().with(java.time.DayOfWeek.MONDAY));
                continue;
            }
            tests.forget(userId, test.eventId());
            boolean already = test.sport() != null && !sessions.findByUserIdAndPlannedOnAndSportAndStatus(userId,
                    test.day(), test.sport(), PlannedStatus.PLANNED).isEmpty();
            if (test.sport() != null && !already) {
                agenda.adopt(userId, test.sport(), test.day(), null, null, null);
            }
        }
        byPlan.forEach((planId, done) -> plans.findByIdAndUserId(planId, userId)
                .ifPresent(plan -> writeFrom(userId, plan, today, locale, done)));
        return found.size();
    }

    /** Le settimane di un piano del generatore, da {@code from} in avanti: quelle che c'erano da lì se ne vanno. */
    private Written writeFrom(UUID userId, MacroCycle plan, LocalDate from, Locale locale) {
        return writeFrom(userId, plan, from, locale, Map.of());
    }

    /** Lo stesso, con dei test da considerare fatti nella loro settimana ({@link #replaceTests}). */
    private Written writeFrom(UUID userId, MacroCycle plan, LocalDate from, Locale locale,
            Map<SportType, Set<LocalDate>> alsoTested) {
        UUID planId = plan.getId();
        LocalDate today = from;
        List<PlannedSession> before = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(userId, planId,
                today);
        Set<LocalDate> hadDays = before.stream().map(PlannedSession::getPlannedOn).collect(Collectors.toSet());
        // Le sedute spostate a mano dall'atleta restano (30/11, Luca): il giorno l'ha scelto lui, e una riscrittura - il
        // mattino, un test, l'interruttore - non lo rifà. Le altre se ne vanno e si riscrivono, come sempre.
        // Solo quelle che stanno ancora nel piano: fino alla sua fine, e in uno dei suoi sport (revisione del 30/11: con la gara
        // anticipata o una disciplina tolta restavano nel calendario contate fra le sue).
        Set<SportType> planSports = keptSportsOf(plan);
        List<PlannedSession> kept = before.stream()
                .filter(one -> one.getStatus() == PlannedStatus.PLANNED && one.isMovedByHand())
                .filter(one -> plan.getRaceOn() == null || !one.getPlannedOn().isAfter(plan.getRaceOn()))
                .filter(one -> planSports.isEmpty() || planSports.contains(one.getSport()))
                .toList();
        sessions.deleteAll(before.stream().filter(one -> !kept.contains(one)).toList());
        // I test e le gare segnati che non sono del piano (05/11): il test vale come la seduta del suo giorno, e il piano non
        // scrive niente lì - né in un giorno di gara. Un test della disciplina del piano è anche il suo test di quella settimana.
        List<PlanTests.Marked> marked = tests.ofOthers(userId, planId, today, plan.getRaceOn());
        // «Mettile lo stesso» (30/11, V264): le sedute d'altri non chiudono il giorno, stanno accanto e pesano sulle regole
        // (MixedWeeks.Extras.beside, e raceBlock per un blocco verso una gara). I test e le gare d'altri restano giorni
        // chiusi: valgono come la seduta del loro giorno.
        Others others = othersOf(userId, plan, hadDays, today, plan.getRaceOn());
        Set<LocalDate> taken = new HashSet<>(others.taken());
        marked.forEach(one -> taken.add(one.day()));
        List<LocalDate> hardTogether = new ArrayList<>();
        List<LocalDate> hardSkipped = new ArrayList<>();

        List<PlannedSession> rows = new ArrayList<>();
        List<PlanTests.Test> testDays = new ArrayList<>();
        // I test che ci sono già stati: riscrivere da oggi non li rimette nella loro settimana (03/11).
        Map<SportType, Set<LocalDate>> tested = new java.util.EnumMap<>(SportType.class);
        tests.behind(userId, planId, today).forEach((sport, weeks) -> tested.put(sport, new HashSet<>(weeks)));
        marked.stream().filter(one -> one.isTest() && one.sport() != null).forEach(one -> tested
                .computeIfAbsent(one.sport(), sport -> new HashSet<>()).add(one.day().with(java.time.DayOfWeek.MONDAY)));
        // E un test fatto nei due mesi prima che il piano cominciasse, anche di un altro piano (07/11): il test d'inizio è
        // nella prima settimana, e quella settimana conta come già testata - il piano parte da lì.
        if (plan.getStartedOn() != null) {
            LocalDate firstWeek = plan.getStartedOn().with(java.time.DayOfWeek.MONDAY);
            tests.recentlyDone(userId, plan.getStartedOn()).forEach(sport -> tested
                    .computeIfAbsent(sport, one -> new HashSet<>()).add(firstWeek));
        }
        // E i test che l'atleta ha chiesto di sostituire con una seduta normale (07/11): la loro settimana è già testata.
        alsoTested.forEach((sport, weeks) -> tested.computeIfAbsent(sport, one -> new HashSet<>()).addAll(weeks));
        // E un test del piano spostato a mano (30/11): la seduta resta, la sua data «Test» con lei, e la sua settimana è
        // testata - il piano non ne scrive un altro.
        Set<LocalDate> keptTests = new HashSet<>();
        if (!kept.isEmpty()) {
            for (PlanTests.Marked test : tests.openOf(userId, planId, today)) {
                kept.stream().filter(one -> one.getPlannedOn().equals(test.day()) && one.getSport() == test.sport())
                        .findFirst().ifPresent(one -> {
                            keptTests.add(test.day());
                            // Testata la settimana dove sta e quella da cui è partita, dove conta (Kept.from): senza la
                            // seconda, spostato alla settimana dopo, lì se ne scriveva un altro (revisione del 30/11).
                            Set<LocalDate> weeks = tested.computeIfAbsent(test.sport(), sport -> new HashSet<>());
                            weeks.add(test.day().with(java.time.DayOfWeek.MONDAY));
                            if (one.getMovedFrom() != null) {
                                weeks.add(one.getMovedFrom().with(java.time.DayOfWeek.MONDAY));
                            }
                        });
            }
        }
        int dropped;
        int counted = 0;
        List<MixedWeeks.Week> asWritten = new ArrayList<>();
        // Le sedute di Hyrox e di CrossFit dal catalogo degli allenamenti (lotto 4): chi le sceglie e ne tiene le schede.
        CatalogCards.Writing catalog = catalogCards == null ? null : catalogCards.writing(userId, locale);
        if (plan.isRaceBlock()) {
            // Le sedute scritte a mano negli sport del blocco restano giorni chiusi, come prima: il blocco non le conta fra le
            // sue, e accanto sarebbero due corse, o due sedute di qualità, nello stesso giorno (revisione del 30/11).
            List<PlannedSession> aside = new ArrayList<>();
            for (PlannedSession one : others.beside()) {
                if (one.getMacroCycleId() == null && RACE_BLOCK_SPORTS.contains(one.getSport())) {
                    taken.add(one.getPlannedOn());
                } else {
                    aside.add(one);
                }
            }
            aside.removeIf(one -> taken.contains(one.getPlannedOn()));
            // E i giorni delle sue sedute spostate a mano: il blocco non ci scrive un'altra seduta.
            kept.forEach(one -> taken.add(one.getPlannedOn()));
            dropped = raceBlock(userId, plan, today, taken, tested, marked, locale, rows, testDays, catalog,
                    new RaceBeside(sessionsOf(userId, aside), others.hardOk(), hardTogether, hardSkipped), kept);
            others = new Others(others.taken(), aside, others.hardOk());
        } else {
            PlanWriter.Spec spec = specOf(userId, plan, today, taken).withTested(tested);
            // Una disciplina sola si incastra come le discipline di un piano misto quando ha sedute dell'atleta da contare:
            // lo stesso conto, con una parte sola (02/11, DA-FARE §65).
            DisciplineMix mix = plan.disciplineMix().isMixed() ? plan.disciplineMix()
                    : spec.discipline() == null ? DisciplineMix.NONE
                    : new DisciplineMix(List.of(new DisciplineMix.Part(spec.discipline(), spec.sessionsPerWeek())));
            List<PlanWriter.Session> pinned = new ArrayList<>(pinned(userId, plan, mix, today, plan.getRaceOn()));
            pinned.addAll(testsOf(marked, mix));
            Set<SportType> mine = mix.parts().stream().map(DisciplineMix.Part::sport).collect(Collectors.toSet());
            // Quelle scritte a mano nelle discipline del piano no: sono già fra le fissate (pinned), che il piano conta.
            List<PlanWriter.Session> aside = sessionsOf(userId, others.beside().stream()
                    .filter(one -> one.getMacroCycleId() != null || !mine.contains(one.getSport()) || !isOfThePlan(one, plan)).toList());
            Map<UUID, String> names = new java.util.HashMap<>();
            List<MixedWeeks.Card> cards = cardsOf(userId, plan.getId(), names);
            // Quello che l'atleta ha scritto sotto la proposta del piano (05/11): l'incastro di MixedWeeks lo sa tenere.
            app.myono.dto.PlanWishes wishes = plan.wishes();
            // And what the coach changed when it read the plan (28/12).
            app.myono.dto.PlanReview review = plan.review();
            List<PlanWriter.Session> keptRead = sessionsOf(userId, kept);
            List<MixedWeeks.Kept> keptSessions = new ArrayList<>();
            for (int i = 0; i < kept.size(); i++) {
                keptSessions.add(new MixedWeeks.Kept(keptRead.get(i), kept.get(i).getMovedFrom()));
            }
            // A written sport has no part for MixedWeeks, which would write nothing for it: it keeps the plain weeks.
            if (!mix.parts().isEmpty() && (plan.disciplineMix().isMixed() || !pinned.isEmpty() || !cards.isEmpty()
                    || !wishes.isEmpty() || !aside.isEmpty() || !keptSessions.isEmpty() || !review.days().isEmpty())) {
                // Più discipline (31/10, DA-FARE §55): l'incastro di MixedWeeks, e in coda alla nota il perché del giorno -
                // in coda, perché la riga del piano prende il titolo da quello che sta prima del primo « · » (rowOf).
                MixedWeeks.Extras extras = new MixedWeeks.Extras(pinned, alikeInARow(userId), cards, wishes,
                        alikeSaidNo(userId), aside, others.hardOk(), keptSessions, review, plan.getSportName() == null ? null
                                : new MixedWeeks.OwnSport(ownLoadOf(userId, plan.getSportName()),
                                        PlanWriter.ownMinutes(PlanWriter.Family.of(plan.getSportName()))));
                int keptCounted = 0;
                for (MixedWeeks.Week week : MixedWeeks.write(spec, mix, extras)) {
                    asWritten.add(week);
                    counted += week.counted();
                    keptCounted += week.kept();
                    hardSkipped.addAll(week.hardSkipped());
                    for (MixedWeeks.Placed placed : week.sessions()) {
                        PlanWriter.Session one = placed.session();
                        if (placed.hardBeside()) {
                            hardTogether.add(one.day());
                        }
                        if (one.scheduleId() != null) {
                            rows.add(marked(MixedWeeks.hard(one), cardRow(userId, plan.getId(), one, names.get(one.scheduleId()), week.deload(),
                                    placed.why(), locale)));
                            continue;
                        }
                        Optional<CatalogCards.Chosen> fromCatalog = catalog == null ? Optional.empty()
                                : catalog.sessionFor(one.sport(), one.workout(), week.number(), week.total(), week.deload());
                        if (fromCatalog.isPresent()) {
                            rows.add(marked(MixedWeeks.hard(one), catalogRow(userId, plan.getId(), one.day(), one.sport(), one.kind(),
                                    fromCatalog.get(), false, placed.why(), locale)));
                            continue;
                        }
                        String note = note(one.workout(), one.args(), locale, plan.getSportName());
                        if (PlanTests.Test.is(one.workout())) {
                            testDays.add(new PlanTests.Test(one.day(), one.sport(), one.workout(), one.args(), note));
                        }
                        if (placed.why() != null) {
                            note = note + " " + say(placed.why(), locale);
                            note = note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note;
                        }
                        rows.add(marked(MixedWeeks.hard(one), row(userId, plan.getId(), one.day(), one.sport(), one.kind(), one.km(), one.minutes(),
                                note)));
                    }
                }
                int wanted = MixedWeeks.write(withoutTaken(spec), mix).stream()
                        .mapToInt(week -> week.sessions().size()).sum();
                dropped = Math.max(0, wanted - rows.size() - counted - keptCounted);
            } else {
                for (PlanWriter.Week week : PlanWriter.write(spec)) {
                    boolean easyWeek = week.load() != PlanWriter.Load.LOAD && week.load() != PlanWriter.Load.START_TEST;
                    asWritten.add(new MixedWeeks.Week(week.number(), week.total(), week.sessions().stream()
                            .map(one -> new MixedWeeks.Placed(one, null)).toList(), 0, easyWeek, List.of(), 0));
                    for (PlanWriter.Session one : week.sessions()) {
                        Optional<CatalogCards.Chosen> fromCatalog = catalog == null ? Optional.empty()
                                : catalog.sessionFor(one.sport(), one.workout(), week.number(), week.total(), easyWeek);
                        if (fromCatalog.isPresent()) {
                            rows.add(marked(MixedWeeks.hard(one), catalogRow(userId, plan.getId(), one.day(), one.sport(), one.kind(),
                                    fromCatalog.get(), week.load() == PlanWriter.Load.TAPER
                                            || week.load() == PlanWriter.Load.RACE_WEEK, null, locale)));
                            continue;
                        }
                        String note = note(one.workout(), one.args(), locale, plan.getSportName());
                        if (PlanTests.Test.is(one.workout())) {
                            testDays.add(new PlanTests.Test(one.day(), one.sport(), one.workout(), one.args(), note));
                        }
                        rows.add(marked(MixedWeeks.hard(one), row(userId, plan.getId(), one.day(), one.sport(), one.kind(), one.km(),
                                one.minutes(), note)));
                    }
                }
                dropped = Math.max(0, count(PlanWriter.write(withoutTaken(spec))) - rows.size());
            }
        }
        // La seduta del test di forza apre la sua scheda (06/11): una per atleta, scritta la prima volta che serve.
        if (strengthTestCard != null && testDays.stream().anyMatch(PlanCalendar::isGymTest)) {
            strengthTestCard.idFor(userId, locale).ifPresent(card -> giveTheTestItsCard(rows, testDays, card));
        }
        // The sessions of a written sport carry its name (12/12): the calendar and the week show it, with its initial.
        rows.forEach(one -> one.nameTheSport(plan.getSportName()));
        sessions.saveAll(rows);
        // I test del piano anche come date «Test», come una gara (03/11): le sue da oggi senza risultato si rimettono, quelle
        // dei test spostati a mano restano.
        tests.mark(userId, planId, today, testDays, keptTests, locale);
        // Oggi e' stato cancellato e riscritto: se la seduta di oggi era gia' fatta, la riga nuova lo deve
        // sapere, o la home la chiamerebbe saltata (S-079).
        agenda.closeIfAlreadyDone(userId, today);
        agenda.agendaChanged(userId);
        Alongside alongside = Alongside.NONE;
        if (plan.isBesideOthers()) {
            Set<LocalDate> busy = others.beside().stream().map(PlannedSession::getPlannedOn).collect(Collectors.toSet());
            alongside = new Alongside((int) java.util.stream.Stream.concat(rows.stream(), kept.stream())
                    .filter(row -> busy.contains(row.getPlannedOn())).count(), hardTogether, hardSkipped);
        }
        // Le spostate a mano sono del piano e stanno nel calendario: contano fra le sue.
        return new Written(rows.size() + kept.size(), dropped, counted, alongside, asWritten);
    }

    /**
     * I giorni da oggi in cui una seduta dura del piano sta accanto a una dura d'altri, per un piano che le ha approvate
     * (30/11, Luca: «il sì vale per sempre, ma si dice»). Si leggono dalle righe ogni volta, non si salvano: una riscrittura
     * del mattino, un test che ricalibra, le schede di Myono dopo il sì, o una seduta d'altri spostata li cambiano, e una
     * lista salvata invecchierebbe mentendo. Dura come l'ha detto chi l'ha scritta (V265), e d'altri come la legge il
     * motore ({@link #sessionsOf}). Le sedute spostate a mano dall'atleta no: lì le ha messe lui. Vuoto per ogni altro piano;
     * le query sono una per il piano, una per le sedute e al più una per le schede.
     */
    @Transactional(readOnly = true)
    public List<LocalDate> hardTogetherFrom(UUID userId, UUID planId, LocalDate today) {
        if (userId == null || planId == null || today == null) {
            return List.of();
        }
        Optional<MacroCycle> found = plans.findByIdAndUserId(planId, userId)
                .filter(plan -> plan.isBesideOthers() && plan.isHardBesideOk() && plan.getRaceOn() != null
                        && !plan.getRaceOn().isBefore(today));
        if (found.isEmpty()) {
            return List.of();
        }
        List<PlannedSession> rows = sessions.between(userId, today, found.get().getRaceOn()).stream()
                .filter(one -> one.getStatus() == PlannedStatus.PLANNED).toList();
        List<PlannedSession> mine = rows.stream().filter(one -> planId.equals(one.getMacroCycleId())).toList();
        List<PlannedSession> others = rows.stream().filter(one -> !planId.equals(one.getMacroCycleId())).toList();
        if (mine.isEmpty() || others.isEmpty()) {
            return List.of();
        }
        Set<LocalDate> othersHard = MixedWeeks.hardDaysOf(sessionsOf(userId, others));
        Set<LocalDate> together = new java.util.TreeSet<>();
        List<PlannedSession> unmarked = new ArrayList<>();
        boolean block = found.get().isRaceBlock();
        for (PlannedSession one : mine) {
            // Una seduta spostata a mano lì l'ha messa l'atleta: «non c'era un altro modo» sarebbe falso, e «Non metterle» non
            // la sposta (revisione del 30/11).
            if (!othersHard.contains(one.getPlannedOn()) || one.isMovedByHand()) {
                continue;
            }
            if (one.getHard() != null) {
                if (one.getHard()) {
                    together.add(one.getPlannedOn());
                }
            } else if (block) {
                // Il blocco non segna la palestra e il circuito (raceMarked): dura come la conta lui.
                if (one.getSessionKind() != null && ProgrammeWriter.hard(one.getSessionKind())) {
                    together.add(one.getPlannedOn());
                }
            } else {
                unmarked.add(one);
            }
        }
        // Le righe scritte prima della V265 non lo dicono: si leggono come le legge il motore.
        together.addAll(MixedWeeks.hardDaysOf(sessionsOf(userId, unmarked)));
        return List.copyOf(together);
    }

    /**
     * Gli sport che un blocco verso una gara scrive ({@link #sportOf}, e l'Hyrox del catalogo): li tiene allineati
     * {@code ARaceBlockSitsBesideTheOthersTest.theBlockSportsAreTheOnesItWrites}.
     */
    static final Set<SportType> RACE_BLOCK_SPORTS = Set.of(SportType.RUNNING, SportType.STRENGTH, SportType.TRAINING,
            SportType.HYROX);

    /**
     * Gli sport delle sedute che il piano scrive: quelli del blocco verso una gara, o le discipline del piano ({@link
     * #sportsOf}); vuoto quando non si sa, e allora una seduta spostata a mano resta qualunque sia.
     */
    private static Set<SportType> keptSportsOf(MacroCycle plan) {
        return plan.isRaceBlock() ? RACE_BLOCK_SPORTS : sportsOf(plan);
    }

    /**
     * Quello che il calendario ha già, d'altri, per un piano che si scrive.
     *
     * @param taken  i giorni chiusi: il piano lì non scrive
     * @param beside le sedute che stanno accanto alle sue, e pesano sulle regole di carico
     * @param hardOk una dura del piano accanto a una dura di queste, dove non c'è un'altra disposizione, si scrive
     */
    private record Others(Set<LocalDate> taken, List<PlannedSession> beside, boolean hardOk) {

        Others {
            taken = Set.copyOf(taken);
            beside = List.copyOf(beside);
        }
    }

    /**
     * I giorni chiusi e le sedute accanto (30/11, V264). Un piano accanto agli altri non ne chiude nessuno: le sedute da
     * fare d'altri gli stanno accanto, le dure insieme come ha scelto l'atleta.
     *
     * <p>Un piano che non lo è chiude i giorni che hanno gia' una seduta da fare che non e' sua: di un altro piano, aperto o
     * chiuso (chiudere un piano lascia le sue sedute, V84), o senza un piano - scritta a mano, o una scheda messa in
     * calendario dalla creazione guidata. Fino al 30/10 contavano solo quelle di un altro piano: Luca, con la palestra delle
     * sue schede il martedì e il giovedì, ha avuto il piano di corsa negli stessi giorni (*«eppure me li ha organizzati con
     * corsa e palestra negli stessi giorni»*). Come i piani di schede ({@code ScheduleWeeks}), che la contavano gia'.
     *
     * <p>Salvo i giorni che aveva già e in cui si è messo accanto un piano creato dopo di lui: senza, riscriverlo - il controllo
     * del mattino, un test che ricalibra - gli toglieva quei giorni, e il piano accanto gli rubava le sedute. Lì le sedute
     * dell'altro gli stanno accanto, e due dure insieme solo se quel piano le ha approvate. Un piano accanto più vecchio no:
     * un piano che spegne l'interruttore lascia i giorni in cui si era messo accanto a lui (revisione del 30/11).
     *
     * @param hadDays i giorni in cui il piano aveva le sue sedute prima di riscriverle
     */
    private Others othersOf(UUID userId, MacroCycle plan, Set<LocalDate> hadDays, LocalDate from, LocalDate to) {
        if (to == null || to.isBefore(from)) {
            return new Others(Set.of(), List.of(), false);
        }
        List<PlannedSession> rows = sessions.between(userId, from, to).stream()
                .filter(one -> !plan.getId().equals(one.getMacroCycleId()))
                .filter(one -> one.getStatus() == PlannedStatus.PLANNED)
                .toList();
        if (plan.isBesideOthers()) {
            return new Others(Set.of(), rows, plan.isHardBesideOk());
        }
        boolean mayBeBeside = rows.stream()
                .anyMatch(one -> one.getMacroCycleId() != null && hadDays.contains(one.getPlannedOn()));
        Map<UUID, Boolean> besidePlans = new java.util.HashMap<>();
        if (mayBeBeside && plan.getCreatedAt() != null) {
            plans.besideOthersAfter(userId, plan.getCreatedAt())
                    .forEach(one -> besidePlans.put(one.getId(), Boolean.TRUE.equals(one.getHardBesideOk())));
        }
        Set<LocalDate> taken = new HashSet<>();
        List<PlannedSession> beside = new ArrayList<>();
        for (PlannedSession one : rows) {
            if (hadDays.contains(one.getPlannedOn()) && besidePlans.containsKey(one.getMacroCycleId())) {
                beside.add(one);
            } else {
                taken.add(one.getPlannedOn());
            }
        }
        // Un giorno che ha anche una seduta d'altro resta chiuso, come prima.
        beside.removeIf(one -> taken.contains(one.getPlannedOn()));
        // Due dure insieme solo se ogni piano accanto in quei giorni le ha approvate: con «Non metterle» la sua scelta vale
        // anche quando a riscriversi è l'altro (revisione del 30/11).
        boolean hardOk = beside.stream().allMatch(one -> besidePlans.get(one.getMacroCycleId()));
        return new Others(taken, beside, hardOk);
    }

    /**
     * Le sedute scritte a mano nelle discipline del piano, da oggi alla fine, come le legge {@link MixedWeeks}: il giorno,
     * la disciplina, il tipo, e per la palestra il carico della sua scheda - o «non si sa», senza scheda. Una query per le
     * sedute e una per tutte le loro schede.
     */
    private List<PlanWriter.Session> pinned(UUID userId, MacroCycle plan, DisciplineMix mix, LocalDate from, LocalDate to) {
        if (mix.parts().isEmpty() || to.isBefore(from)) {
            return List.of();
        }
        List<SportType> sports = mix.parts().stream().map(DisciplineMix.Part::sport).toList();
        List<PlanWriter.Session> done = doneThisWeek(userId, mix, from);
        List<PlannedSession> mine = sessions.handWrittenBetween(userId, from, to, sports).stream()
                .filter(one -> isOfThePlan(one, plan)).toList();
        if (mine.isEmpty()) {
            return done;
        }
        Set<UUID> cards = mine.stream().filter(one -> one.getSport() == SportType.STRENGTH && one.getPlanId() != null)
                .map(PlannedSession::getPlanId).collect(Collectors.toSet());
        java.util.Map<UUID, SessionLoads.Load> read = cards.isEmpty() ? java.util.Map.of() : loads.ofPlans(userId, cards);
        return mine.stream().map(one -> {
            SessionLoads.Load load = one.getSport() == SportType.OTHER ? ownLoadOf(userId, plan.getSportName())
                    : one.getSport() != SportType.STRENGTH ? null
                    : one.getPlanId() == null ? SessionLoads.Load.UNKNOWN
                    : read.getOrDefault(one.getPlanId(), SessionLoads.Load.UNKNOWN);
            return new PlanWriter.Session(one.getPlannedOn(), one.getSport(), one.getSessionKind(),
                    one.getSport() == SportType.OTHER ? PlanWriter.Workout.OTHER_OWN
                            : MixedWeeks.workoutOf(one.getSport(), one.getSessionKind()), one.getDistanceKm(),
                    one.getDurationMin() == null ? null : Integer.valueOf(one.getDurationMin()), List.of(), load,
                    one.getPlanId());
        }).collect(Collectors.collectingAndThen(Collectors.toList(), handWritten -> {
            List<PlanWriter.Session> all = new ArrayList<>(done);
            all.addAll(handWritten);
            return List.copyOf(all);
        }));
    }

    /** Whether a session of a sport of the plan is its own: one of «Altro» is where its name is the plan's sport. */
    private static boolean isOfThePlan(PlannedSession one, MacroCycle plan) {
        return one.getSport() != SportType.OTHER || plan.getSportName() != null
                && java.util.Objects.equals(NamedSports.keyOf(one.getSportName()), NamedSports.keyOf(plan.getSportName()));
    }

    /** What a session of a written sport loads, read once from its name ({@link NamedSports}). */
    private SessionLoads.Load ownLoadOf(UUID userId, String name) {
        return namedSports == null || name == null ? SessionLoads.Load.UNKNOWN
                : namedSports.of(userId, name).map(SportLoad::inAPlan).orElse(SessionLoads.Load.UNKNOWN);
    }

    /**
     * Le sedute che stanno accanto a quelle del piano ({@link #othersOf}) come le legge {@link MixedWeeks}: il giorno, la
     * disciplina, il tipo, e per la palestra il carico della sua scheda, o «non si sa». Una query per le loro schede. Anche per
     * il giorno di un test rimesso in piano ({@code TestPlacement}), che guarda le sedute attorno con le stesse regole.
     */
    List<PlanWriter.Session> sessionsOf(UUID userId, List<PlannedSession> others) {
        if (others.isEmpty()) {
            return List.of();
        }
        Set<UUID> cards = others.stream().filter(one -> one.getSport() == SportType.STRENGTH && one.getPlanId() != null)
                .map(PlannedSession::getPlanId).collect(Collectors.toSet());
        java.util.Map<UUID, SessionLoads.Load> read = cards.isEmpty() ? java.util.Map.of() : loads.ofPlans(userId, cards);
        return others.stream().map(one -> {
            SportLoad named = namedSports == null || one.getSport() != SportType.OTHER || one.getSportName() == null ? null
                    : namedSports.of(userId, one.getSportName()).orElse(null);
            return new PlanWriter.Session(one.getPlannedOn(), one.getSport(), one.getSessionKind(),
                    named != null ? PlanWriter.Workout.OTHER_OWN : workoutOf(one), one.getDistanceKm(),
                    one.getDurationMin() == null ? null : Integer.valueOf(one.getDurationMin()), List.of(),
                    named != null ? named.inAPlan() : one.getSport() != SportType.STRENGTH ? null
                            : one.getPlanId() != null ? read.getOrDefault(one.getPlanId(), SessionLoads.Load.UNKNOWN)
                            : Boolean.FALSE.equals(one.getHard()) ? null : SessionLoads.Load.UNKNOWN,
                    null);
        }).toList();
    }

    /**
     * Il tipo di una seduta come lo legge {@link MixedWeeks}: dalla disciplina e dal tipo, e leggera quando il piano che l'ha
     * scritta l'ha contata leggera (V265). Senza, una palestra del generatore senza scheda - di volume, accessoria - si
     * leggeva sempre pesante, e accanto a lei nessuna dura del piano nuovo.
     */
    static PlanWriter.Workout workoutOf(PlannedSession one) {
        PlanWriter.Workout workout = MixedWeeks.workoutOf(one.getSport(), one.getSessionKind());
        if (!Boolean.FALSE.equals(one.getHard()) || !workout.hard()) {
            return workout;
        }
        PlanWriter.Workout easy = one.getSport() == SportType.STRENGTH ? PlanWriter.Workout.GYM_VOLUME
                : MixedWeeks.workoutOf(one.getSport(), SessionKind.EASY_RUN);
        return easy.hard() ? PlanWriter.Workout.HYB_AEROBIC : easy;
    }

    /**
     * I test segnati delle discipline del piano come sedute fissate di {@link MixedWeeks} (05/11, Luca: «Il test vale come
     * allenamento e in più si riportano i risultati. Quindi non può assolutamente stare assieme a una seduta dura»): contano
     * fra le sedute della settimana, restano sul loro giorno, e per i giorni vicini sono la seduta dura che sono.
     */
    static List<PlanWriter.Session> testsOf(List<PlanTests.Marked> marked, DisciplineMix mix) {
        List<PlanWriter.Session> out = new ArrayList<>();
        for (PlanTests.Marked one : marked) {
            if (!one.isTest() || one.sport() == null
                    || mix.parts().stream().noneMatch(part -> part.sport() == one.sport())) {
                continue;
            }
            PlanWriter.Workout workout = PlanTests.workoutOf(one.sport());
            out.add(new PlanWriter.Session(one.day(), one.sport(), workout.kind(), workout, null, null, List.of(),
                    one.sport() == SportType.STRENGTH ? SessionLoads.Load.UNKNOWN : null, null));
        }
        return out;
    }

    /**
     * Gli allenamenti già fatti nella settimana in cui il piano nasce, da lunedì a oggi, nelle discipline del piano (03/11,
     * Luca: «ho creato un piano de 3 palestra settimana e questa settimana avevo già una palestra [...] ha inserito tre palestre
     * per un totale di 4, no se ci sono attività già completate devono contare nel conteggio del piano per quella settimana»):
     * per {@link MixedWeeks} sono sedute fissate come quelle scritte a mano - contano, restano sul loro giorno e le regole fra i
     * giorni le vedono. Uno per giorno e disciplina; la disciplina si riconosce come la registra un dispositivo
     * ({@link SportType#recordedAs}). Della palestra fatta non si sa il carico.
     */
    private List<PlanWriter.Session> doneThisWeek(UUID userId, DisciplineMix mix, LocalDate today) {
        LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
        List<PlanWriter.Session> done = new ArrayList<>();
        agenda.doneSportsBetween(userId, monday, today).forEach((day, recorded) -> {
            for (DisciplineMix.Part part : mix.parts()) {
                // «Altro» recorded does not say which sport it was: a yoga is not their football.
                if (part.sport() != SportType.OTHER && recorded.stream().anyMatch(part.sport()::recordedAs)) {
                    done.add(new PlanWriter.Session(day, part.sport(), null, MixedWeeks.workoutOf(part.sport(), null), null,
                            null, List.of(), part.sport() == SportType.STRENGTH ? SessionLoads.Load.UNKNOWN : null, null));
                }
            }
        });
        return done;
    }

    /**
     * Le schede di palestra dell'atleta che il piano usa (V193), lette da {@link SessionLoads#ofCards}: una query per le
     * righe, una per gli esercizi di tutte, e la libreria per i nomi, che finiscono in {@code names}. Una scheda che non c'è
     * più (o di palestra non è più) resta fuori: la sua seduta la scrive il generatore.
     */
    private List<MixedWeeks.Card> cardsOf(UUID userId, UUID planId, Map<UUID, String> names) {
        // La scheda del test di forza non è una palestra del piano (06/11): spuntata prima che il modulo la togliesse, la si
        // ignora qui, o il test tornerebbe ogni settimana.
        UUID testCard = strengthTestCard == null ? null : strengthTestCard.existing(userId).orElse(null);
        List<MacroCycleCard> rows = planCards.ofPlan(userId, planId).stream().filter(row -> !row.getPlanId().equals(testCard)).toList();
        List<UUID> ids = rows.stream().map(MacroCycleCard::getPlanId).distinct().toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        schedules.library(userId).stream().filter(view -> view.sport() == SportType.STRENGTH && ids.contains(view.id()))
                .forEach(view -> names.put(view.id(), view.name()));
        Map<UUID, SessionLoads.Card> read = loads.ofCards(userId, ids);
        return rows.stream().filter(row -> names.containsKey(row.getPlanId())).map(row -> {
            SessionLoads.Card card = read.get(row.getPlanId());
            return new MixedWeeks.Card(row.getPlanId(), card.load(), card.heavy(), card.heavyOn().size(), card.sets(), row.getWeekday());
        }).toList();
    }

    /**
     * La scheda del test di forza sulla seduta di palestra del giorno di un test di forza, perché «Esegui» la apra (06/11,
     * Davide: <i>«Quando programma un test di forza deve anche creare la scheda eseguibile corrispondente»</i>). Solo una
     * seduta del generatore, senza una scheda sua: quella di una scheda dell'atleta resta com'è.
     */
    static void giveTheTestItsCard(List<PlannedSession> rows, List<PlanTests.Test> testDays, UUID cardId) {
        Set<LocalDate> gymTests = testDays.stream().filter(PlanCalendar::isGymTest).map(PlanTests.Test::day)
                .collect(Collectors.toSet());
        for (PlannedSession row : rows) {
            if (row.getSport() == SportType.STRENGTH && row.getPlanId() == null && gymTests.contains(row.getPlannedOn())) {
                row.openWith(cardId);
            }
        }
    }

    private static boolean isGymTest(PlanTests.Test test) {
        return test.workout() == PlanWriter.Workout.GYM_TEST;
    }

    /**
     * La seduta di una scheda dell'atleta: la palestra, legata alla scheda ({@code plan_id}) e al piano, e nella nota il
     * nome della scheda - con lo scarico e il perché del giorno dopo il punto, dove la pagina del piano e il calendario
     * mostrano la spiegazione. I numeri sono quelli della scheda: niente minuti né chilometri. Nella settimana di scarico la
     * seduta lo sa ({@link PlannedSession#lightenTheLoads}, V195): «Esegui» di quella scheda, quel giorno, mette i carichi
     * più leggeri da solo, e la nota lo dice senza il numero (03/11).
     */
    private PlannedSession cardRow(UUID userId, UUID planId, PlanWriter.Session one, String name, boolean deload,
            String why, Locale locale) {
        List<String> how = new ArrayList<>();
        if (deload) {
            how.add(messages.getMessage("planCards.note.deload", null, "planCards.note.deload", locale));
        }
        if (why != null) {
            how.add(say(why, locale));
        }
        String note = how.isEmpty() ? name : name + " · " + String.join(" ", how);
        PlannedSession session = new PlannedSession(userId);
        session.describe(SportType.STRENGTH, one.day(), null, null, one.scheduleId(),
                note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note);
        session.writtenBy(planId);
        session.classify(SessionKind.STRENGTH);
        if (deload) {
            session.lightenTheLoads();
        }
        return session;
    }

    /**
     * La seduta di un allenamento del catalogo (24/11, DA-FARE §108 lotto 4): la disciplina e il tipo del generatore, i
     * minuti della versione dell'atleta, la scheda con cui si esegue ({@code plan_id}), e nella nota il nome
     * dell'allenamento, quanto dura e a cosa serve - «Corsa e slitte · 40' · La corsa dopo le slitte…», come «Forza · 55' ·
     * …» della palestra: dopo il primo punto la pagina del piano e il calendario mostrano la spiegazione - con il perché
     * del giorno in coda. In una settimana di scarico i minuti sono due terzi e la nota lo dice per prima cosa - e
     * nell'avvicinamento alla gara ({@code taper}) lo dice con le sue parole, perché non è uno scarico: la scheda resta
     * intera, ed è l'atleta a fermarsi prima. I chilometri sono la corsa e le stazioni della versione (25/11).
     */
    private PlannedSession catalogRow(UUID userId, UUID planId, LocalDate day, SportType sport, SessionKind kind,
            CatalogCards.Chosen chosen, boolean taper, String why, Locale locale) {
        boolean english = "en".equals(locale.getLanguage());
        String note = (english ? chosen.workout().nameEn() : chosen.workout().nameIt()) + " · "
                + chosen.minutes() + "' · " + shareNote(chosen, taper, locale)
                + (english ? chosen.workout().whyEn() : chosen.workout().whyIt())
                + (why == null ? "" : " " + say(why, locale));
        PlannedSession session = row(userId, planId, day, sport, kind, chosen.km(), chosen.minutes(),
                note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note);
        session.openWith(chosen.cardId());
        // La corsa dentro la seduta, solo per l'Hyrox (V254): la settimana di corsa la conta, fatta la seduta.
        if (sport == SportType.HYROX) {
            session.runInside(chosen.runKm());
        }
        return session;
    }

    /**
     * Quanto fare della scheda, che resta intera: niente per la versione intera; due terzi in scarico e verso la gara (25/11);
     * e con il volume del blocco spostato da «Meno volume» o «Più volume», la parte in percento (Luca, 25/11: <i>«Perche
     * sparisce meno volume e più volume?»</i>).
     */
    private String shareNote(CatalogCards.Chosen chosen, boolean taper, Locale locale) {
        if (Math.abs(chosen.volume() - 1f) > 0.001f) {
            return messages.getMessage(chosen.eased() ? "planCatalog.note.volume.easy" : "planCatalog.note.volume",
                    new Object[] {Math.round(chosen.share() * 100)}, locale) + " ";
        }
        if (!chosen.eased()) {
            return "";
        }
        return say(taper ? "planCatalog.note.taper" : "planCatalog.note.eased", locale) + " ";
    }

    /**
     * Se due palestre medie sullo stesso distretto possono stare in giorni di fila: solo se l'atleta ha detto «Si può»
     * (Luca, 02/11: <i>«se ha accettato sì, se non ha accettato no»</i>). Vuoto vale «no» per il piano; per la settimana
     * riorganizzata resta «si può», la regola di Davide del 30/10 ({@code UserService.WeekPreferences}).
     */
    private boolean alikeInARow(UUID userId) {
        return users.findById(userId).map(account -> Boolean.FALSE.equals(account.getAlikeDaysApart())).orElse(false);
    }

    /**
     * Se l'atleta ha detto «Mai» o «Quando approvo io» (06/11): allora due palestre uguali di fila costano la sua regola, non
     * una preferenza del piano ({@link MixedWeeks#ALIKE_SAID_NO}).
     */
    private boolean alikeSaidNo(UUID userId) {
        return users.findById(userId).map(account -> Boolean.TRUE.equals(account.getAlikeDaysApart())).orElse(false);
    }

    /**
     * Le discipline di un piano del generatore le cui sedute scritte a mano il piano conta fra le sue: quelle del mix, o la
     * sua. Nessuna per il blocco di una gara e per un piano di schede, che non le contano.
     */
    static Set<SportType> sportsOf(MacroCycle plan) {
        if (plan.isRaceBlock() || plan.isOfSchedules()) {
            return Set.of();
        }
        if (plan.disciplineMix().isMixed()) {
            return plan.disciplineMix().parts().stream().map(DisciplineMix.Part::sport).collect(Collectors.toSet());
        }
        return plan.getDiscipline() == null ? Set.of() : Set.of(plan.getDiscipline());
    }

    /**
     * Scrive le settimane di un piano di schede, da oggi alla fine (DA-FARE §37 L2): la settimana tipo ripetuta, una
     * seduta per scheda, legata alla scheda ({@code plan_id}), al piano ({@code macro_cycle_id}) e al giorno per cui e'
     * scritta ({@code plan_day}).
     *
     * <p><b>Riscrivere non perde niente di quello che l'atleta ha fatto.</b> Se ne vanno solo le sedute ancora da fare
     * da oggi in avanti che nessuno ha toccato (V152); una gia' fatta, saltata, spostata o passata tiene il suo posto, e
     * quel posto non si riscrive. Si scrive fino alla fine della finestra mobile ({@link #WINDOW_DAYS}): il resto lo
     * aggiunge {@link #topUpSchedules}. I giorni
     * occupati da una seduta da fare che non e' di questo piano - scritta a mano compresa - si saltano e si contano
     * ({@link ScheduleWeeks}). La seduta e' quella della scheda: i chilometri e i minuti dei suoi blocchi
     * ({@code BlockSummary}), cresciuti con la settimana se il piano lo chiede, e con lo scarico e i giorni facili prima
     * della gara ({@link LoadGrowth}); la palestra senza numeri, come quando la si mette in calendario a mano. Niente
     * modello: un conto, uguale ogni volta.
     */
    @Transactional
    public ScheduleWritten writeSchedules(UUID userId, MacroCycle plan, Locale locale) {
        if (!writable(userId, plan)) {
            return ScheduleWritten.NOTHING;
        }
        LocalDate today = clock.now(userId).today();
        // Se ne vanno solo le sedute da fare che nessuno ha toccato: una spostata, alleggerita o riaperta e' dell'atleta.
        List<PlannedSession> ahead = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(userId,
                plan.getId(), today).stream()
                .filter(one -> one.getStatus() == PlannedStatus.PLANNED && !one.isTouched())
                .toList();
        sessions.deleteAll(ahead);
        sessions.flush();
        LocalDate from = plan.getStartedOn().isAfter(today) ? plan.getStartedOn() : today;
        return fill(userId, plan, from, today, locale);
    }

    /**
     * La finestra mobile che va avanti (V152, decisione 6 dell'08/10): scrive i giorni dopo l'ultimo scritto fino a
     * {@link #WINDOW_DAYS} da oggi, senza toccare niente di quello che c'e'. Chi chiama decide quando
     * ({@code SchedulePlanService.topUp}), sotto il lucchetto del piano.
     */
    @Transactional
    public ScheduleWritten topUpSchedules(UUID userId, MacroCycle plan, Locale locale) {
        if (!writable(userId, plan)) {
            return ScheduleWritten.NOTHING;
        }
        LocalDate today = clock.now(userId).today();
        LocalDate after = plan.getWrittenThrough() == null ? today.minusDays(1) : plan.getWrittenThrough();
        LocalDate from = Collections.max(List.of(after.plusDays(1), today, plan.getStartedOn()));
        return fill(userId, plan, from, today, locale);
    }

    /** Quante settimane davanti tiene scritte un piano di schede: quattro (decisione 6). */
    public static final int WINDOW_DAYS = 28;

    /** Sotto quanti giorni scritti davanti la finestra si allunga: tre settimane, cosi' la notte ne aggiunge una. */
    public static final int TOP_UP_BELOW_DAYS = 21;

    private static boolean writable(UUID userId, MacroCycle plan) {
        return userId != null && plan != null && plan.isOfSchedules() && userId.equals(plan.getUserId())
                && plan.getStatus() == CycleStatus.ACTIVE;
    }

    /**
     * Scrive i posti della settimana tipo da {@code from} alla fine della finestra - oggi piu' {@link #WINDOW_DAYS}, o
     * la fine del piano se viene prima - e segna fin dove e' arrivato.
     *
     * <p>Le sedute del piano che ci sono gia' per quei giorni tengono il loro posto (giorno scritto e scheda), anche
     * spostate altrove: si leggono per {@code plan_day}, solo nella finestra.
     */
    private ScheduleWritten fill(UUID userId, MacroCycle plan, LocalDate from, LocalDate today, Locale locale) {
        LocalDate horizon = today.plusDays(WINDOW_DAYS);
        LocalDate to = plan.isOpenEnded() || horizon.isBefore(plan.getRaceOn()) ? horizon : plan.getRaceOn();
        java.util.Map<UUID, app.myono.dto.TrainingPlanView> library = schedules.library(userId).stream()
                .collect(Collectors.toMap(app.myono.dto.TrainingPlanView::id, one -> one));
        List<ScheduleWeeks.Day> week = days.week(userId, plan.getId()).stream()
                .filter(day -> library.containsKey(day.getPlanId()))
                .map(day -> new ScheduleWeeks.Day(day.getDay(), day.getSlot(), library.get(day.getPlanId())))
                .toList();
        Set<ScheduleWeeks.Kept> written = from.isAfter(to) ? Set.of()
                : sessions.findByUserIdAndMacroCycleIdAndPlanDayBetween(userId, plan.getId(), from, to).stream()
                .filter(one -> one.getPlanId() != null)
                .map(one -> new ScheduleWeeks.Kept(one.getPlanDay(), one.getPlanId()))
                .collect(Collectors.toSet());
        List<PlannedSession> others = from.isAfter(to) ? List.of()
                : sessions.between(userId, from, to).stream()
                        .filter(one -> !plan.getId().equals(one.getMacroCycleId()))
                        .filter(one -> one.getStatus() == PlannedStatus.PLANNED)
                        .toList();
        // Un piano creato dopo questo che si è messo accanto agli altri (30/11, V264) ha scelto di stare accanto ai suoi
        // giorni: non glieli chiude, o ogni settimana nuova della finestra perdeva le sue palestre (revisione del 30/11).
        Set<UUID> besideAfter = others.stream().noneMatch(one -> one.getMacroCycleId() != null) || plan.getCreatedAt() == null
                ? Set.of() : plans.besideOthersAfter(userId, plan.getCreatedAt()).stream()
                        .map(MacroCycleRepository.BesidePlan::getId).collect(Collectors.toSet());
        // Una seduta scritta a mano non ha un piano: Set.of(...).contains(null) solleva (src/main/java/CLAUDE.md).
        Set<LocalDate> busy = others.stream()
                .filter(one -> one.getMacroCycleId() == null || !besideAfter.contains(one.getMacroCycleId()))
                .map(PlannedSession::getPlannedOn).collect(Collectors.toSet());
        int room = PlannedSessionService.MOST_OPEN_SESSIONS
                - (int) sessions.countByUserIdAndStatus(userId, PlannedStatus.PLANNED);
        LocalDate raceDay = !plan.isOpenEnded() && plan.getPurposes().contains(PlanPurpose.RACE) ? plan.getRaceOn()
                : null;

        ScheduleWeeks.Weeks weeks = ScheduleWeeks.of(week, plan.getStartedOn(), from, to, raceDay, busy, written, room,
                plan.getPausedWeeks());
        List<PlannedSession> rows = weeks.slots().stream()
                .map(slot -> scheduleRow(userId, plan.getId(), slot, plan.grows(), locale)).toList();
        sessions.saveAll(rows);
        if (plan.getWrittenThrough() == null || to.isAfter(plan.getWrittenThrough())) {
            plan.writtenThrough(to);
        }
        agenda.closeIfAlreadyDone(userId, today);
        agenda.agendaChanged(userId);
        return new ScheduleWritten(rows.size(), weeks.busy(), weeks.capped());
    }

    /**
     * Il fattore di una seduta sulla scheda: lo scarico e i giorni facili verso la gara prevalgono; altrimenti la
     * settimana del piano, se il carico cresce (L3), o la scheda com'e'.
     */
    static double factorOf(ScheduleWeeks.Slot slot, boolean grows) {
        if (slot.raceDay() != LoadGrowth.RaceDay.NORMAL || !grows) {
            return LoadGrowth.raceFactor(slot.raceDay());
        }
        return LoadGrowth.factor(slot.week());
    }

    /**
     * La seduta di un posto: lo sport e i numeri della scheda, e nella nota il nome della scheda - con lo scarico o i
     * giorni facili detti dopo il punto, dove il calendario mostra la spiegazione di una seduta.
     */
    private PlannedSession scheduleRow(UUID userId, UUID planId, ScheduleWeeks.Slot slot, boolean grows,
            Locale locale) {
        app.myono.dto.TrainingPlanView schedule = slot.schedule();
        SportType sport = schedule.sport();
        app.myono.dto.BlockSummary sum = schedule.usesBlocks() ? schedule.blockSummary() : null;
        LoadGrowth.Grown grown = LoadGrowth.grow(sport, sum == null || sum.metres() == 0 ? null : sum.metres(),
                sum == null ? null : sum.minutes(), factorOf(slot, grows));
        BigDecimal km = grown.metres() == null || grown.metres() < 100 ? null
                : BigDecimal.valueOf(grown.metres()).divide(BigDecimal.valueOf(1000), 1, java.math.RoundingMode.HALF_UP)
                        .min(BigDecimal.valueOf(500));
        Short minutes = grown.minutes() == null ? null : (short) Math.max(5, Math.min(600, grown.minutes()));
        Short stations = null;
        if (sport == SportType.HYROX) {
            long withStation = schedule.blocks().stream().filter(block -> block.station() != null).count();
            stations = withStation == 0 ? null : (short) Math.min(8, withStation);
        }
        String note = switch (slot.raceDay()) {
            case TAPER -> schedule.name() + " · " + say("schedulePlan.note.taper", locale);
            case EASY -> schedule.name() + " · " + say("schedulePlan.note.easy", locale);
            case NORMAL, RACE -> schedule.name();
        };
        PlannedSession session = new PlannedSession(userId);
        session.describe(sport, slot.on(), km, minutes, schedule.id(),
                note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note, stations);
        session.writtenBy(planId, slot.on());
        return session;
    }

    /**
     * Il blocco aperto, riscritto: «Metti in calendario» sulla pagina del programma, dopo un feedback che
     * ha cambiato i numeri.
     */
    @Transactional
    public Written writeTheBlock(UUID userId, Locale locale) {
        return cycles.current(userId).map(block -> write(userId, block.getId(), locale))
                .orElse(Written.NOTHING);
    }

    /**
     * Toglie dal calendario le sedute che un piano doveva ancora fare, e tiene quelle fatte.
     *
     * <p>Per «Sostituisci il piano» e per «Chiudi il piano» (dall'11/10): chi sostituisce o chiude un piano non
     * vuole due programmi sullo stesso mese, che e' il difetto di sempre (<i>«piu' piani di allenamento generano
     * piu' allenamenti che si sovrappongono»</i>). Con le sedute se ne vanno le date dei suoi test senza risultato (03/11).
     */
    @Transactional
    public int forgetTheRest(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return 0;
        }
        LocalDate today = clock.now(userId).today();
        List<PlannedSession> ahead = sessions.findByUserIdAndMacroCycleIdAndPlannedOnGreaterThanEqual(userId,
                planId, today).stream().filter(one -> one.getStatus() != PlannedStatus.DONE).toList();
        sessions.deleteAll(ahead);
        tests.forget(userId, planId, today);
        agenda.agendaChanged(userId);
        return ahead.size();
    }

    /**
     * Una settimana del piano come la mostra la sua pagina: le sedute che sono davvero nel calendario,
     * spostate o saltate comprese, e non quelle che il generatore direbbe oggi.
     *
     * @param wanted la settimana chiesta, da 1; fuori misura vale la settimana di oggi
     */
    @Transactional(readOnly = true)
    public Optional<PlanWeekView> week(UUID userId, UUID planId, Integer wanted, Locale locale) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            LocalDate firstMonday = plan.getStartedOn().with(DayOfWeek.MONDAY);
            int total = (int) ChronoUnit.WEEKS.between(firstMonday, plan.getRaceOn().with(DayOfWeek.MONDAY)) + 1;
            LocalDate today = clock.now(userId).today();
            int current = today.isBefore(firstMonday) ? 1
                    : (int) Math.min(total, ChronoUnit.WEEKS.between(firstMonday, today.with(DayOfWeek.MONDAY)) + 1);
            int shown = wanted == null || wanted < 1 || wanted > total ? current : wanted;
            LocalDate monday = firstMonday.plusWeeks(shown - 1);
            // Le sue, e quelle scritte a mano nelle sue discipline, che conta fra le sue: una query sulla settimana.
            Set<SportType> sports = sportsOf(plan);
            List<PlannedSession> mine = sessions.between(userId, monday, monday.plusDays(6)).stream()
                    .filter(one -> planId.equals(one.getMacroCycleId())
                            || one.getMacroCycleId() == null && sports.contains(one.getSport()))
                    .toList();
            // Le schede dell'atleta (e quelle che Myono ha scritto per il piano) dicono i loro esercizi e si aprono: le
            // schede di questa settimana e le righe del piano, solo quando la settimana ne ha una. Solo quelle, e non la
            // libreria intera: la proposta di un piano legge ogni settimana, e da quando le sedute di Hyrox e CrossFit hanno
            // una scheda ogni settimana ne ha. Lette per atleta: una scheda che non è sua non si trova, e la riga non porta
            // da nessuna parte.
            Map<UUID, app.myono.dto.TrainingPlanView> cards = new java.util.HashMap<>();
            Set<UUID> byMyono = new java.util.HashSet<>();
            if (mine.stream().anyMatch(one -> one.getPlanId() != null)) {
                schedules.withIds(userId, mine.stream().map(PlannedSession::getPlanId)
                        .filter(java.util.Objects::nonNull).collect(Collectors.toSet()))
                        .forEach(view -> cards.put(view.id(), view));
                planCards.ofPlan(userId, planId).stream().filter(MacroCycleCard::isMyonoWrote)
                        .forEach(card -> byMyono.add(card.getPlanId()));
            }
            List<PlanWeekView.Row> rows = mine.stream()
                    .map(one -> rowOf(one, planId.equals(one.getMacroCycleId()),
                            one.getPlanId() == null ? null : cards.get(one.getPlanId()),
                            one.getPlanId() != null && byMyono.contains(one.getPlanId()), locale))
                    .toList();
            DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM", locale);
            return new PlanWeekView(shown, total, current, format.format(monday), format.format(monday.plusDays(6)),
                    rows);
        });
    }

    // ---------- il blocco di una gara ----------

    /**
     * Le sedute d'altri accanto a un blocco verso una gara (30/11, V264: «Scelta completa»), e dove il blocco annota i giorni
     * delle dure insieme e di quelle saltate. Le regole del giorno le legge da {@link MixedWeeks}, che le ha per tutti i piani.
     */
    static final class RaceBeside {

        /** I giorni con una dura d'altri: una dura del blocco lì no, se c'è un altro giorno. */
        final Set<LocalDate> hard;
        /** I giorni dopo una seduta d'altri pesante per le gambe: una dura del blocco lì no, se c'è un altro giorno. */
        final Set<LocalDate> afterLegs;
        final boolean hardOk;
        final List<LocalDate> together;
        final List<LocalDate> skipped;

        RaceBeside(List<PlanWriter.Session> sessions, boolean hardOk, List<LocalDate> together, List<LocalDate> skipped) {
            this.hard = MixedWeeks.hardDaysOf(sessions);
            this.afterLegs = MixedWeeks.afterLegsHeavyOf(sessions);
            this.hardOk = hardOk;
            this.together = together;
            this.skipped = skipped;
        }

        /** Un giorno che una dura del blocco eviterebbe. */
        boolean wantsAnother(LocalDate day) {
            return hard.contains(day) || afterLegs.contains(day);
        }

        /** Un giorno a meno di {@link ProgrammeWriter#HARD_DAYS_APART} giorni da una dura d'altri, il suo escluso. */
        boolean near(LocalDate day) {
            return hard.stream().anyMatch(other -> {
                long apart = Math.abs(java.time.temporal.ChronoUnit.DAYS.between(other, day));
                return apart > 0 && apart < ProgrammeWriter.HARD_DAYS_APART;
            });
        }

        /** I giorni presi, più quelli che una dura evita: dove una dura spostata non va. */
        Set<LocalDate> closedToHard(Set<LocalDate> taken) {
            Set<LocalDate> closed = new HashSet<>(taken);
            closed.addAll(hard);
            closed.addAll(afterLegs);
            return closed;
        }
    }

    /**
     * Le sedute del blocco, da {@link ProgrammeWriter}, con le spiegazioni dello stesso catalogo dei piani; la corsa sotto
     * fatica e il circuito di un blocco di Hyrox sono allenamenti del catalogo con la loro scheda ({@link CatalogCards}).
     * Una seduta su un giorno di un altro piano si sposta su un giorno libero della stessa settimana, o
     * resta fuori.
     *
     * <p>Accanto agli altri (30/11, {@code beside}) i loro giorni non sono presi: una seduta leggera ci sta, una dura cerca un
     * altro giorno della settimana se lì c'è una dura d'altri o il giorno prima una seduta pesante per le gambe, con le
     * stesse distanze fra le dure ({@link #spacedDayNear}, che conta anche quelle d'altri). Senza un altro giorno, dopo una
     * seduta per le gambe resta dov'è, come in {@link MixedWeeks}; accanto a una dura resta se l'atleta l'ha approvato, e
     * se no salta, e il giorno si annota.
     *
     * <p>Le sedute del blocco spostate a mano dall'atleta ({@code kept}, 30/11) restano dove sono: il loro giorno è preso, e
     * nella loro settimana il blocco non scrive la prima seduta dello stesso tipo, che è lei.
     *
     * @return quante sono rimaste fuori
     */
    private int raceBlock(UUID userId, MacroCycle plan, LocalDate today, Set<LocalDate> taken,
            Map<SportType, Set<LocalDate>> tested, List<PlanTests.Marked> marked, Locale locale, List<PlannedSession> rows,
            List<PlanTests.Test> testDays, CatalogCards.Writing catalog, RaceBeside beside, List<PlannedSession> kept) {
        // I giorni «no» del piano sono la regola dello scheletro, per tutte le sue settimane (13/11): fino ad allora vi si
        // aggiungevano i riposi della settimana tipo di «Stile di vita e orari». Un giorno tolto in «Riorganizza» vale per la
        // sua settimana sola, e lo sistema «Riorganizza», non lo scheletro.
        var setup = ProgrammeService.setupOf(plan);
        var weeks = ProgrammeWriter.write(plan.getGoal(),
                Periodisation.of(plan.getGoal(), plan.periodisedFrom(), plan.getRaceOn()), plan.getRaceOn(), setup,
                plan.wishes(), plan.review().runs());
        // I giorni senza sedute dure chiesti sotto la proposta (05/11): né il test né una dura spostata ci vanno.
        Set<DayOfWeek> easy = plan.wishes().easy();
        Set<LocalDate> closedToHard = beside.closedToHard(taken);
        // Il test è una seduta dura: non è la prima del piano in un giorno che una dura evita.
        StartTest start = StartTest.of(plan.getGoal(), weeks, plan.getStartedOn(), setup.baselineKmPerWeek(),
                levelsOf(disciplines.findFor(userId)).running(), tested, closedToHard, easy);
        Set<LocalDate> used = new HashSet<>();
        // Le spostate a mano (30/11): il loro giorno è usato, e ognuna prende il posto della prima seduta dello stesso tipo
        // della sua settimana, che il blocco non scrive.
        Set<LocalDate> keptFor = new HashSet<>();
        for (PlannedSession one : kept) {
            used.add(one.getPlannedOn());
            // Nella settimana da cui è partita, e mai al posto di un giorno già passato, che il blocco non riscrive comunque
            // (revisione del 30/11: prendeva il lento di martedì, passato, e il venerdì si riscriveva accanto alla spostata).
            LocalDate from = one.getMovedFrom() == null ? one.getPlannedOn() : one.getMovedFrom();
            LocalDate monday = from.with(DayOfWeek.MONDAY);
            weeks.stream().filter(week -> week.week().monday().equals(monday))
                    .flatMap(week -> week.days().stream()).map(start::moved)
                    .filter(day -> one.getSessionKind() != null && day.kind() == one.getSessionKind()
                            && !day.day().isBefore(today) && !keptFor.contains(day.day()))
                    .findFirst().ifPresent(day -> keptFor.add(day.day()));
        }
        // I giorni delle sedute dure come il blocco li scrive, il test compreso: una seduta dura spostata da un giorno occupato
        // non va a meno di ProgrammeWriter.HARD_DAYS_APART da un'altra (05/11, le ripetute di sabato e di lunedì).
        Set<LocalDate> hardDays = new HashSet<>();
        // E i test e le gare segnati fuori dal piano (05/11): un test è una seduta dura anche lui.
        marked.forEach(one -> hardDays.add(one.day()));
        // E le spostate a mano che sono dure, al posto di quelle che sostituiscono.
        kept.stream().filter(one -> Boolean.TRUE.equals(one.getHard()) || one.getHard() == null
                && one.getSessionKind() != null && ProgrammeWriter.hard(one.getSessionKind()))
                .forEach(one -> hardDays.add(one.getPlannedOn()));
        for (var week : weeks) {
            for (PlannedDay planned0 : week.days()) {
                PlannedDay day = start.moved(planned0);
                if (keptFor.contains(day.day())) {
                    continue;
                }
                if (start.isTest(day.day()) || ProgrammeWriter.hard(day.kind())) {
                    hardDays.add(day.day());
                }
            }
        }
        int dropped = 0;
        for (var week : weeks) {
            for (PlannedDay planned0 : week.days()) {
                PlannedDay day = start.moved(planned0);
                if (keptFor.contains(day.day())) {
                    continue;
                }
                if (start.isTest(day.day())) {
                    if (day.day().isBefore(today)) {
                        continue;
                    }
                    LocalDate on = hardDayFor(day.day(), today, plan.getRaceOn(), taken, used, setup.unavailable(),
                            week.days(), hardDays, easy, beside);
                    if (on == null) {
                        dropped++;
                        continue;
                    }
                    used.add(on);
                    String note = note(start.workout(), start.args(), locale);
                    testDays.add(new PlanTests.Test(on, start.sport(), start.workout(), start.args(), note));
                    rows.add(marked(true, row(userId, plan.getId(), on, start.sport(), start.workout().kind(), start.km(),
                            start.minutes(), note)));
                    continue;
                }
                SportType sport = sportOf(day.kind());
                if (day.day().isBefore(today) || sport == null) {
                    continue;
                }
                LocalDate on = day.day();
                if (ProgrammeWriter.hard(day.kind())) {
                    on = hardDayFor(on, today, plan.getRaceOn(), taken, used, setup.unavailable(), week.days(), hardDays,
                            easy, beside);
                } else if (taken.contains(on)) {
                    on = freeDayNear(on, today, plan.getRaceOn(), taken, used, setup.unavailable(), week.days());
                }
                if (on == null) {
                    dropped++;
                    continue;
                }
                used.add(on);
                // La corsa sotto fatica e il circuito di un blocco verso una gara di Hyrox sono allenamenti del catalogo, con
                // la loro scheda, come nei piani (25/11, Luca: «fallo»): la settimana e la fase le dà il blocco.
                Optional<CatalogCards.Chosen> fromCatalog = catalog == null || plan.getGoal() != RaceGoal.HYROX
                        ? Optional.empty()
                        : catalog.sessionFor(SportType.HYROX, CatalogSessions.ofTheBlock(day.kind()), week.week().number(),
                                weeks.size(), CatalogCards.easy(week.week()));
                if (fromCatalog.isPresent()) {
                    // Con il volume del blocco, come le sedute dello scheletro (ProgrammeWriter): «Meno volume» e «Più
                    // volume» toccano anche queste (25/11).
                    rows.add(raceMarked(day.kind(), catalogRow(userId, plan.getId(), on, SportType.HYROX, day.kind(),
                            fromCatalog.get().withVolume(setup.volumeFactor()),
                            week.week().phase() == app.myono.model.CyclePhase.TAPER, null, locale)));
                    continue;
                }
                rows.add(raceMarked(day.kind(), row(userId, plan.getId(), on, sport, day.kind(), day.km(),
                        day.minutes() == null ? null : day.minutes(), noteFor(plan.getGoal(), day, locale))));
            }
        }
        return dropped;
    }

    /**
     * Il test d'inizio di un blocco verso una gara (03/11, Luca: «il test deve stare sempre anche a inizio piano,
     * tipicamente la prima seduta di ogni disciplina»): la prima seduta del blocco dal giorno in cui comincia diventa il test
     * della sua gara - i 5 km cronometrati per maratona e mezza, il circuito di riferimento per Hyrox - e la seduta dura di
     * quella settimana prende il suo giorno, così la settimana resta con una seduta dura sola. Niente test quando la prima
     * settimana è già lo scarico o la gara (lì il test è la gara), o quando il test di quella settimana c'è già stato.
     *
     * <p>{@link ProgrammeWriter} resta com'è: è anche la pagina del programma, e il test è una cosa del calendario.
     */
    record StartTest(LocalDate testOn, LocalDate movedTo, PlannedDay moved, SportType sport, PlanWriter.Workout workout,
            List<Object> args, BigDecimal km, Integer minutes) {

        static final StartTest NONE = new StartTest(null, null, null, null, null, List.of(), null, null);

        static StartTest of(RaceGoal goal, List<app.myono.dto.WeekProgramme> weeks, LocalDate start, BigDecimal weeklyKm,
                Map<SportType, Set<LocalDate>> tested) {
            return of(goal, weeks, start, weeklyKm, tested, Set.of());
        }

        /**
         * Con i giorni già di un altro piano ({@code taken}): una seduta che sta su uno di quelli non è la prima del piano
         * (05/11, Luca: «il primo allenamento nei piani deve sempre essere un test»). Creato un giovedì con venerdì,
         * sabato e domenica già di un altro piano, il test cadeva su un giorno occupato, non trovava posto e se ne andava,
         * e il piano cominciava il lunedì con le ripetute: ora è il test la prima seduta che il piano scrive davvero.
         */
        static StartTest of(RaceGoal goal, List<app.myono.dto.WeekProgramme> weeks, LocalDate start, BigDecimal weeklyKm,
                Map<SportType, Set<LocalDate>> tested, Set<LocalDate> taken) {
            return of(goal, weeks, start, weeklyKm, tested, taken, Set.of());
        }

        /**
         * Lo stesso, senza mettere il test su un giorno che l'atleta ha voluto senza sedute dure sotto la proposta del piano
         * (05/11, {@code easy}): il test è una seduta dura, e va sulla prima seduta della settimana in un altro giorno; solo
         * se non ce n'è nessuna, sulla prima come prima.
         */
        static StartTest of(RaceGoal goal, List<app.myono.dto.WeekProgramme> weeks, LocalDate start, BigDecimal weeklyKm,
                Map<SportType, Set<LocalDate>> tested, Set<LocalDate> taken, Set<DayOfWeek> easy) {
            return of(goal, weeks, start, weeklyKm, null, tested, taken, easy);
        }

        /** The same, with the running band that sets the test's distance (16/12, {@link PlanWriter#runTestKm}). */
        static StartTest of(RaceGoal goal, List<app.myono.dto.WeekProgramme> weeks, LocalDate start, BigDecimal weeklyKm,
                app.myono.model.Experience running, Map<SportType, Set<LocalDate>> tested, Set<LocalDate> taken,
                Set<DayOfWeek> easy) {
            if (goal == null || start == null) {
                return NONE;
            }
            Set<LocalDate> busy = taken == null ? Set.of() : taken;
            for (var week : weeks) {
                List<PlannedDay> sessions = week.days().stream()
                        .filter(one -> sportOf(one.kind()) != null && !one.day().isBefore(start)
                                && !busy.contains(one.day())).toList();
                if (sessions.isEmpty()) {
                    continue;
                }
                if (week.week().isRaceWeek() || week.week().phase() == app.myono.model.CyclePhase.TAPER) {
                    return NONE;
                }
                boolean hybrid = !goal.isEndurance();
                SportType sport = hybrid ? SportType.HYROX : SportType.RUNNING;
                if (tested.getOrDefault(sport, Set.of()).contains(week.week().monday())) {
                    return NONE;
                }
                Set<DayOfWeek> gentle = easy == null ? Set.of() : easy;
                PlannedDay first = sessions.stream().filter(one -> !gentle.contains(one.day().getDayOfWeek())).findFirst()
                        .orElse(sessions.get(0));
                SessionKind hard = hybrid ? SessionKind.COMPROMISED : SessionKind.QUALITY;
                PlannedDay quality = sessions.stream().filter(one -> one.kind() == hard).findFirst().orElse(null);
                boolean swap = quality != null && !quality.day().equals(first.day());
                if (hybrid) {
                    return new StartTest(first.day(), swap ? quality.day() : null, swap ? first : null, sport,
                            PlanWriter.Workout.HYB_TEST, List.of(), null, 45);
                }
                BigDecimal km = PlanWriter.runTestKm(running, weeklyKm);
                return new StartTest(first.day(), swap ? quality.day() : null, swap ? first : null, sport,
                        PlanWriter.Workout.RUN_TEST, List.of(km), km, null);
            }
            return NONE;
        }

        boolean isTest(LocalDate day) {
            return day.equals(testOn);
        }

        /** La giornata come la scrive il calendario: la seduta che ha lasciato il giorno al test va in quello della dura. */
        PlannedDay moved(PlannedDay day) {
            if (movedTo == null || !day.day().equals(movedTo)) {
                return day;
            }
            return moved.on(movedTo);
        }
    }

    /**
     * Un giorno libero per una seduta dura: come {@link #freeDayNear}, e prima a non meno di {@link
     * ProgrammeWriter#HARD_DAYS_APART} giorni dalle altre dure del blocco (05/11, Luca: «Non ha senso mettere ripetute così
     * vicine tra loro»); se non ce n'è uno, il più vicino che c'è, come prima. Il giorno preso diventa duro anche lui.
     * <b>E non un giorno che l'atleta ha voluto senza sedute dure</b> ({@code easy}, le parole sotto la proposta, 05/11:
     * «Risolvi anche blocchi di gara»): fra i due, vince il giorno detto dall'atleta - una dura vicina a un'altra è il prezzo
     * dei giorni, una dura nel giorno in cui ha detto che arriva distrutto no. Solo senza nessun altro giorno ci va lo stesso.
     */
    static LocalDate spacedDayNear(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week, Set<LocalDate> hardDays,
            Set<DayOfWeek> easy) {
        return spacedDayNear(wanted, today, raceOn, taken, used, unavailable, week, hardDays, easy, Set.of());
    }

    /**
     * Lo stesso, tenendo le distanze anche dalle dure d'altri accanto al blocco (30/11, {@code othersHard}): non sono del
     * blocco, quindi non si spostano e restano fra le dure anche quando la seduta da spostare era nel loro giorno.
     */
    static LocalDate spacedDayNear(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week, Set<LocalDate> hardDays,
            Set<DayOfWeek> easy, Set<LocalDate> othersHard) {
        return spacedDayNear(wanted, today, raceOn, taken, used, unavailable, week, hardDays, easy, othersHard, false);
    }

    /**
     * Lo stesso; con {@code strict} solo un giorno a {@link ProgrammeWriter#HARD_DAYS_APART} giorni da ogni dura, del blocco
     * e d'altri, e non fra quelli senza sedute dure dell'atleta, o null: per una dura che non deve lasciare il suo giorno,
     * ma che si allontana da una dura d'altri se la settimana ha un giorno migliore (30/11, Luca: «Spostale anche lì»). Senza,
     * i passi dopo il primo accettano un giorno più vicino, e lo spostamento non migliorerebbe niente.
     */
    static LocalDate spacedDayNear(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week, Set<LocalDate> hardDays,
            Set<DayOfWeek> easy, Set<LocalDate> othersHard, boolean strict) {
        Set<LocalDate> others = new HashSet<>(hardDays);
        others.remove(wanted);
        others.addAll(othersHard);
        Set<LocalDate> tooNear = new HashSet<>(used);
        for (LocalDate hard : others) {
            for (int d = -(ProgrammeWriter.HARD_DAYS_APART - 1); d < ProgrammeWriter.HARD_DAYS_APART; d++) {
                tooNear.add(hard.plusDays(d));
            }
        }
        Set<LocalDate> gentle = new HashSet<>();
        LocalDate monday = wanted.with(DayOfWeek.MONDAY);
        for (int i = 0; i < 7 && easy != null; i++) {
            if (easy.contains(monday.plusDays(i).getDayOfWeek())) {
                gentle.add(monday.plusDays(i));
            }
        }
        Set<LocalDate> spacedAndNotGentle = new HashSet<>(tooNear);
        spacedAndNotGentle.addAll(gentle);
        Set<LocalDate> notGentle = new HashSet<>(used);
        notGentle.addAll(gentle);
        LocalDate on = freeDayNear(wanted, today, raceOn, taken, spacedAndNotGentle, unavailable, week);
        if (on == null && !strict) {
            on = freeDayNear(wanted, today, raceOn, taken, notGentle, unavailable, week);
        }
        if (on == null && !strict) {
            on = freeDayNear(wanted, today, raceOn, taken, tooNear, unavailable, week);
        }
        if (on == null && !strict) {
            on = freeDayNear(wanted, today, raceOn, taken, used, unavailable, week);
        }
        if (on != null) {
            hardDays.remove(wanted);
            hardDays.add(on);
        }
        return on;
    }

    /**
     * Il giorno di una seduta dura del blocco: il suo, se è libero e nessuna seduta d'altri accanto lo sconsiglia; se no uno
     * vicino ({@link #spacedDayNear}) fuori dai giorni presi e da quelli che una dura evita. Senza un altro giorno: null se
     * il suo era preso, il suo dopo una seduta per le gambe d'altri, e accanto a una dura d'altri il suo se l'atleta l'ha
     * approvato (annotato in {@code beside.together}), null se no (annotato in {@code beside.skipped}). E a meno di {@link
     * ProgrammeWriter#HARD_DAYS_APART} giorni da una dura d'altri (30/11, Luca: «Spostale anche lì»): un giorno della
     * settimana distanziato da tutte le dure, se c'è, o il suo, senza chiedere niente.
     */
    static LocalDate hardDayFor(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week, Set<LocalDate> hardDays,
            Set<DayOfWeek> easy, RaceBeside beside) {
        boolean takenDay = taken.contains(wanted);
        if (!takenDay && !beside.wantsAnother(wanted)) {
            if (!beside.near(wanted)) {
                return wanted;
            }
            LocalDate spaced = spacedDayNear(wanted, today, raceOn, beside.closedToHard(taken), used, unavailable, week,
                    hardDays, easy, beside.hard, true);
            return spaced == null ? wanted : spaced;
        }
        LocalDate moved = spacedDayNear(wanted, today, raceOn, beside.closedToHard(taken), used, unavailable, week,
                hardDays, easy, beside.hard);
        if (moved != null || takenDay) {
            return moved;
        }
        if (!beside.hard.contains(wanted)) {
            return wanted;
        }
        if (beside.hardOk) {
            beside.together.add(wanted);
            return wanted;
        }
        beside.skipped.add(wanted);
        return null;
    }

    /** Un giorno libero della stessa settimana: non passato, non di un altro piano, non occupato dal blocco. */
    private static LocalDate freeDayNear(LocalDate wanted, LocalDate today, LocalDate raceOn, Set<LocalDate> taken,
            Set<LocalDate> used, Set<DayOfWeek> unavailable, List<PlannedDay> week) {
        Set<LocalDate> busy = week.stream().filter(one -> !one.isRest()).map(PlannedDay::day)
                .collect(Collectors.toCollection(HashSet::new));
        LocalDate monday = wanted.with(DayOfWeek.MONDAY);
        for (int distance = 1; distance < 7; distance++) {
            for (int sign : new int[] {1, -1}) {
                LocalDate day = wanted.plusDays((long) sign * distance);
                if (day.isBefore(monday) || day.isAfter(monday.plusDays(6)) || day.isBefore(today)
                        || !day.isBefore(raceOn.minusDays(2)) || taken.contains(day) || used.contains(day)
                        || busy.contains(day) || unavailable.contains(day.getDayOfWeek())) {
                    continue;
                }
                return day;
            }
        }
        return null;
    }

    /**
     * Che disciplina diventa una giornata del blocco. Nulla per il riposo e per la gara, che sul calendario
     * c'e' gia' come evento: scriverla anche qui vorrebbe dire due righe per lo stesso giorno.
     */
    static SportType sportOf(SessionKind kind) {
        return switch (kind) {
            case EASY_RUN, LONG_RUN, QUALITY, COMPROMISED -> SportType.RUNNING;
            case STRENGTH -> SportType.STRENGTH;
            case METCON -> SportType.TRAINING;
            case RACE, REST -> null;
        };
    }

    /**
     * La nota di una giornata del blocco, con le parole del catalogo dei piani. A marathon or half day says its session
     * (20/12): the threshold in minutes, the fartlek, the hills, the strides, the recovery and medium-long runs and the
     * long run with a race-pace finish; before, every quality day was written as intervals and every easy run alike.
     */
    private String noteFor(RaceGoal goal, PlannedDay day, Locale locale) {
        if (day.hasSession()) {
            return switch (day.session()) {
                case EASY -> note(PlanWriter.Workout.RUN_EASY, List.of(day.km(), day.pace()), locale);
                case RECOVERY -> note(PlanWriter.Workout.RUN_RECOVERY, List.of(day.km(), day.pace()), locale);
                case MEDIUM -> note(PlanWriter.Workout.RUN_MEDIUM, List.of(day.km(), day.pace()), locale);
                case STRIDES -> note(PlanWriter.Workout.RUN_STRIDES, List.of(day.km(), day.pace(), day.reps()), locale);
                case LONG -> note(PlanWriter.Workout.RUN_LONG, List.of(day.km(), day.pace()), locale);
                case LONG_FINISH -> note(PlanWriter.Workout.RUN_LONG_FINISH, List.of(day.km(), day.pace(),
                        day.finishKm(), day.finishPace()), locale);
                case THRESHOLD -> note(PlanWriter.Workout.RUN_THRESHOLD, List.of(day.reps(), day.repMinutes(),
                        day.pace(), day.recoverySec()), locale);
                case INTERVALS -> note(PlanWriter.Workout.RUN_INTERVALS, List.of(day.reps(),
                        metres(day.repMetres()), day.pace(), day.recoverySec()), locale);
                case FARTLEK -> note(PlanWriter.Workout.RUN_FARTLEK, List.of(day.reps(), day.pace()), locale);
                case HILLS -> note(PlanWriter.Workout.RUN_HILLS, List.of(day.reps()), locale);
            };
        }
        return switch (day.kind()) {
            case EASY_RUN -> note(PlanWriter.Workout.RUN_EASY, List.of(day.km(), day.pace()), locale);
            case LONG_RUN -> note(PlanWriter.Workout.RUN_LONG, List.of(day.km(), day.pace()), locale);
            case QUALITY -> note(PlanWriter.Workout.RUN_INTERVALS, List.of(day.reps(),
                    metres(day.repMetres()), day.pace(), day.recoverySec()), locale);
            case COMPROMISED -> note(PlanWriter.Workout.HYB_COMPROMISED, List.of(day.reps(), day.pace(),
                    day.stations().stream()
                            .map(station -> say("programme.station." + station.messageSuffix(), locale))
                            .collect(Collectors.joining(", "))), locale);
            case STRENGTH -> note(goal == RaceGoal.HYROX ? PlanWriter.Workout.HYB_STRENGTH
                    : PlanWriter.Workout.RUN_STRENGTH, List.of(day.minutes()), locale);
            case METCON -> note(PlanWriter.Workout.HYB_METCON, List.of(day.minutes()), locale);
            case RACE, REST -> null;
        };
    }

    private static String metres(Integer metres) {
        if (metres == null) {
            return "";
        }
        return metres >= 1000 ? (metres / 1000) + "." + String.format("%03d", metres % 1000) : String.valueOf(metres);
    }

    // ---------- un piano qualunque ----------

    /** The running method of this athlete's plan (21/12, {@link RunMethod}), or null for a plan that does not run. */
    public RunMethod runMethodOf(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId)
                .map(plan -> RunMethod.of(specOf(userId, plan, clock.today(userId), Set.of())))
                .orElse(null);
    }

    /**
     * Il piano come lo legge {@link PlanWriter}, con i ripieghi qui e in nessun altro posto: quello che il
     * modulo ha chiesto, poi la settimana tipo dell'atleta, poi un valore prudente.
     */
    PlanWriter.Spec specOf(UUID userId, MacroCycle plan, LocalDate today, Set<LocalDate> taken) {
        List<AthleteDiscipline> mine = disciplines.findFor(userId);
        SportType discipline = plan.getDiscipline();
        PlanWriter.Family family = null;
        if (discipline == null && plan.getSportName() != null) {
            family = PlanWriter.Family.of(plan.getSportName());
        } else if (discipline == null) {
            discipline = mine.stream()
                    .filter(row -> SportType.declarable().contains(row.sport()))
                    .max(Comparator.comparingInt(row -> row.weeklySessions() == null ? 0 : row.weeklySessions()))
                    .map(AthleteDiscipline::sport)
                    .orElse(SportType.RUNNING);
        }
        AthleteDiscipline row = rowFor(mine, discipline);
        AthleteDiscipline running = rowFor(mine, SportType.RUNNING);

        int perWeek = plan.getDaysPerWeek() != null ? plan.getDaysPerWeek()
                : row != null && row.weeklySessions() != null && row.weeklySessions() > 0 ? row.weeklySessions()
                : SESSIONS_IF_UNSAID;
        BigDecimal weeklyKm = plan.getBaselineKmPerWeek();
        if (weeklyKm == null) {
            AthleteDiscipline kmRow = discipline == SportType.HIKING ? row : running;
            weeklyKm = kmRow != null && kmRow.weeklyKm() != null && kmRow.weeklyKm().signum() > 0 ? kmRow.weeklyKm()
                    : discipline == SportType.HIKING ? BigDecimal.valueOf(15)
                    : PlanWriter.kmIfUnsaid(levelsOf(mine).running(), runsOf(plan.disciplineMix(), discipline, perWeek));
        }
        // Il passo scritto nel modulo, poi quello dell'atleta - detto per la corsa, o ricavato dal tempo di Hyrox: la regola
        // dei modelli e delle schede del catalogo (ScheduleTemplates.paceFor), perché piano e scheda dicano lo stesso.
        int pace = plan.getBaselinePaceSecPerKm() != null ? plan.getBaselinePaceSecPerKm() : ScheduleTemplates.paceFor(mine);
        boolean novice = row != null && row.level() != null && Integer.valueOf(0).equals(row.level().yearsTraining());
        PlanPurpose purpose = leading(plan.getPurposes());
        // A written sport is there once a week too: the gym and the run beside it fill the other days.
        int sessions = Math.max(plan.getSportName() == null ? 2 : 1, Math.min(7, perWeek));
        return new PlanWriter.Spec(purpose, discipline, family, plan.periodisedFrom(),
                plan.getStartedOn().isAfter(today) ? plan.getStartedOn() : today, plan.getRaceOn(),
                purpose == PlanPurpose.RACE ? plan.getRaceOn() : null, sessions,
                // I giorni «no» del piano, e solo loro (13/11): la regola di raceBlock.
                ProgrammeService.readDays(plan.getUnavailableDays()),
                taken, weeklyKm,
                pace, novice, Map.of(), levelsOf(mine),
                // The hard runs named in the box (20/12), or the turn the coach gave them (28/12): at every rewrite.
                PlanWriter.hardRunsOf(plan.wishes().runs().isEmpty() ? plan.review().runs() : plan.wishes().runs()));
    }

    /**
     * Il livello dichiarato nelle discipline che non sono la corsa (V190, «Cosa alleni»; DA-FARE §60): il passo sui 100 m del
     * nuoto, il tempo dell'Hyrox come passo della corsa di gara, il livello di CrossFit e OCR. Tutte, anche quelle che non
     * sono del piano: un piano misto le usa insieme. Il nuoto salvato prima del 31/10 aveva il passo sul km: diviso dieci,
     * come nei modelli delle schede.
     */
    static PlanWriter.Levels levelsOf(List<AthleteDiscipline> mine) {
        AthleteDiscipline swim = rowFor(mine, SportType.SWIMMING);
        Integer hundred = null;
        if (swim != null && swim.level() != null) {
            hundred = swim.level().paceHundredM() != null ? swim.level().paceHundredM()
                    : swim.level().paceOneKm() != null ? Integer.valueOf(swim.level().paceOneKm() / 10) : null;
        }
        AthleteDiscipline hyrox = rowFor(mine, SportType.HYROX);
        Integer race = hyrox == null || hyrox.level() == null ? null
                : PlanWriter.hyroxRunPace(hyrox.level().hyroxFull(), hyrox.level().hyroxHalf());
        Map<SportType, app.myono.model.SkillLevel> skills = new java.util.EnumMap<>(SportType.class);
        for (SportType sport : List.of(SportType.CROSSFIT, SportType.OCR)) {
            AthleteDiscipline row = rowFor(mine, sport);
            if (row != null && row.level() != null && row.level().skill() != null) {
                skills.put(sport, row.level().skill());
            }
        }
        // Da quanto corre (16/12): la corsa, o il trail per chi corre solo lì. Dice la distanza del test.
        AthleteDiscipline run = rowFor(mine, SportType.RUNNING);
        run = run != null ? run : rowFor(mine, SportType.TRAIL);
        return new PlanWriter.Levels(hundred, race, skills, run == null || run.level() == null ? null : run.level().band());
    }

    /**
     * Lo scopo che comanda in un piano che ne ha piu' d'uno (un piano fuso da «collegali»): il piu' prudente.
     * Chi rientra da un infortunio rientra, qualunque altra cosa voglia.
     */
    static PlanPurpose leading(Set<PlanPurpose> purposes) {
        for (PlanPurpose one : List.of(PlanPurpose.INJURY_RETURN, PlanPurpose.ACTIVITY_RETURN, PlanPurpose.RACE)) {
            if (purposes.contains(one)) {
                return one;
            }
        }
        return PlanPurpose.IMPROVE_SPORT;
    }

    private static AthleteDiscipline rowFor(List<AthleteDiscipline> mine, SportType sport) {
        return sport == null ? null : mine.stream().filter(one -> one.sport() == sport).findFirst().orElse(null);
    }

    /** The runs of a week of this plan: the mix's running and trail, or every session of a plan of one of them; else three. */
    private static int runsOf(app.myono.dto.DisciplineMix mix, SportType discipline, int perWeek) {
        int mixed = mix.parts().stream().filter(part -> part.sport() == SportType.RUNNING || part.sport() == SportType.TRAIL)
                .mapToInt(app.myono.dto.DisciplineMix.Part::times).sum();
        return mixed > 0 ? mixed : discipline == SportType.RUNNING || discipline == SportType.TRAIL ? perWeek : 3;
    }

    private static PlanWriter.Spec withoutTaken(PlanWriter.Spec spec) {
        return new PlanWriter.Spec(spec.purpose(), spec.discipline(), spec.family(), spec.planStart(),
                spec.writeFrom(), spec.end(), spec.raceDay(), spec.sessionsPerWeek(), spec.unavailable(), Set.of(),
                spec.weeklyKm(), spec.flatPace(), spec.novice(), spec.tested(), spec.levels(), spec.hardRuns());
    }

    private static int count(List<PlanWriter.Week> weeks) {
        return weeks.stream().mapToInt(week -> week.sessions().size()).sum();
    }

    // ---------- le righe ----------

    /**
     * Una seduta del blocco verso una gara, segnata come la conta il blocco (V265) - tranne la palestra e il circuito, che
     * restano senza segno: per il blocco non sono dure fra le distanze delle ripetute, ma per le gambe pesano, e con il segno
     * «leggera» un piano accanto avrebbe messo le ripetute il giorno dopo (revisione del 30/11). Senza segno si leggono dal
     * tipo, pesanti, come prima.
     */
    private static PlannedSession raceMarked(SessionKind kind, PlannedSession row) {
        if (kind != SessionKind.STRENGTH && kind != SessionKind.METCON) {
            row.markHard(ProgrammeWriter.hard(kind));
        }
        return row;
    }

    /** La seduta, con quello che il piano ne dice: dura o no (V265), per chi la legge dopo dalla riga. */
    private static PlannedSession marked(boolean hard, PlannedSession row) {
        row.markHard(hard);
        return row;
    }

    private static PlannedSession row(UUID userId, UUID planId, LocalDate day, SportType sport, SessionKind kind,
            BigDecimal km, Integer minutes, String note) {
        PlannedSession session = new PlannedSession(userId);
        session.describe(sport, day, km, minutes == null ? null : minutes.shortValue(), null, note);
        session.writtenBy(planId);
        // Il tipo, quando c'e': riorganizzare la settimana ne ha bisogno per sapere cosa si accorcia e cosa
        // non va il giorno dopo un lungo (V106).
        session.classify(kind);
        return session;
    }

    /**
     * La nota di una seduta: il titolo, i numeri e cosa fare, dal catalogo {@code planWorkout.*}. Il
     * segnaposto della stazione e la famiglia di uno sport diventano parole qui, nella lingua dell'atleta.
     */
    String note(PlanWriter.Workout workout, List<Object> args, Locale locale) {
        return note(workout, args, locale, null);
    }

    /** The same, with the name of the plan's written sport where the note says it (12/12), or «your sport» without. */
    String note(PlanWriter.Workout workout, List<Object> args, Locale locale, String sportName) {
        List<Object> words = new ArrayList<>(args.size());
        for (Object arg : args) {
            if (PlanWriter.STATION_ANY.equals(arg)) {
                words.add(say("planWorkout.station.any", locale));
            } else if (PlanWriter.OWN_SPORT.equals(arg)) {
                words.add(sportName != null && !sportName.isBlank() ? sportName : say("planWorkout.sport.own", locale));
            } else if (arg instanceof PlanWriter.Turn turn) {
                words.add(say(turn.messageKey(), locale));
            } else if (arg instanceof PlanWriter.TurnTitle title) {
                words.add(say(title.messageKey(), locale));
            } else {
                words.add(arg);
            }
        }
        // Con un default Spring non risponde null; requireNonNullElse lo dice anche a chi legge il tipo (13/11, SpotBugs).
        String note = java.util.Objects.requireNonNullElse(messages.getMessage("planWorkout." + workout.messageSuffix(),
                words.toArray(), workout.messageSuffix(), locale), workout.messageSuffix());
        return note.length() > MOST_NOTE ? note.substring(0, MOST_NOTE - 1) + "…" : note;
    }

    /** The title and the numbers of a session, in English, for the coach that reads the plan: «Long run · 12 km at 6:00/km».
     *
     * @param sportName the plan's written sport, or null */
    String inShort(PlanWriter.Session one, String sportName) {
        String note = note(one.workout(), one.args(), Locale.ENGLISH, sportName);
        int title = note.indexOf(" · ");
        int numbers = title < 0 ? -1 : note.indexOf(" · ", title + 3);
        String said = numbers < 0 ? note : note.substring(0, numbers);
        return said.length() > MOST_IN_SHORT ? said.substring(0, MOST_IN_SHORT) : said;
    }

    /** As long as a session's title and numbers need, for {@link #inShort}. */
    private static final int MOST_IN_SHORT = 170;

    private String say(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    /**
     * I primi esercizi di una scheda, «Squat, Stacco rumeno, Pressa e altri 3 esercizi.»: la riga è la scheda, e si apre
     * (03/11). Fino ad allora quella di Myono diceva anche «La trovi con le tue schede, e la cambi quando vuoi», e la riga
     * non portava da nessuna parte - Luca: <i>«Non vanno bene le schede così»</i>.
     */
    private String exercisesOf(app.myono.dto.TrainingPlanView card, Locale locale) {
        List<String> names = card.exercises().stream().map(app.myono.dto.PlanExerciseView::name).toList();
        if (names.isEmpty()) {
            return say("trainingPlan.weeks.card.empty", locale);
        }
        String first = String.join(", ", names.subList(0, Math.min(CARD_NAMES_SHOWN, names.size())));
        return messages.getMessage("trainingPlan.weeks.card",
                new Object[] {first, Math.max(0, names.size() - CARD_NAMES_SHOWN)}, "", locale);
    }

    /** Quanti esercizi di una scheda nomina la sua riga sulla pagina del piano: gli altri si contano. */
    static final int CARD_NAMES_SHOWN = 3;

    /**
     * Una seduta della settimana sulla pagina del piano. Una scritta a mano ({@code ours} falso) dice chi l'ha scritta al
     * posto della disciplina, e cosa ne fa il piano al posto della spiegazione; senza nota, il titolo e' la disciplina. Una
     * scheda del piano ({@code card}) dice i suoi primi esercizi prima della spiegazione, e quella che Myono ha scritto
     * per il piano lo dice al posto della disciplina, «Scritta da Myono». Ogni seduta con una scheda dell'atleta - del
     * piano, di Myono o messa a mano - porta la scheda, e la riga la apre (03/11). Una scheda a blocchi - la seduta di un
     * allenamento del catalogo (lotto 4) - non ha esercizi da elencare: la riga dice a cosa serve, e si apre lo stesso.
     */
    private PlanWeekView.Row rowOf(PlannedSession one, boolean ours, app.myono.dto.TrainingPlanView card,
            boolean byMyono, Locale locale) {
        String note = one.getNote() == null ? "" : one.getNote();
        int cut = note.indexOf(" · ");
        String title = cut > 0 ? note.substring(0, cut) : note;
        String how = cut > 0 ? note.substring(cut + 3) : "";
        String day = one.getPlannedOn().getDayOfWeek().getDisplayName(TextStyle.SHORT, locale) + " "
                + one.getPlannedOn().getDayOfMonth();
        String sport = one.getSport() == null ? null : one.getSport().name().toLowerCase(Locale.ROOT);
        String tag = null;
        if (!ours) {
            tag = "trainingPlan.weeks.byYou";
            how = say("trainingPlan.weeks.byYou.how", locale);
            if (title.isBlank() && sport != null) {
                title = say("sport." + sport, locale);
            }
        } else if (card != null && !card.usesBlocks()) {
            tag = byMyono ? "trainingPlan.weeks.byMyono" : null;
            String exercises = exercisesOf(card, locale);
            how = how.isEmpty() ? exercises : exercises + " " + how;
        }
        return new PlanWeekView.Row(one.getId(), day, sport, SportType.iconFor(sport, one.getSportName()), title, how,
                one.getStatus() == PlannedStatus.DONE, one.getStatus() == PlannedStatus.SKIPPED, tag,
                card == null ? null : card.id(), one.getSportName(), one.getPlannedOn(),
                ours ? PlannedSessionCards.amount(messages, note).orElse(null) : null);
    }

}
