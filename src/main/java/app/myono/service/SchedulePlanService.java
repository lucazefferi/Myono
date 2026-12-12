package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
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
import app.myono.dto.SchedulePlanComposer;
import app.myono.dto.SchedulePlanView;
import app.myono.dto.TextLimits;
import app.myono.dto.TrainingPlanView;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.MacroCycleDay;
import app.myono.model.PlanEvent;
import app.myono.model.PlanKind;
import app.myono.model.PlanPurpose;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleDayRepository;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlanEventRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * <b>La vita di un piano fatto di schede</b> (DA-FARE §37 L2): nasce dalla settimana tipo dell'atleta, si legge sulla
 * sua pagina.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 08/10): <i>«vorrei fare si' che un piano di allenamento non sia altro che una o piu'
 * schede protratte nel tempo per x settimane o per un tempo indefinito e che volendo possano portare ad un
 * obiettivo»</i>. Il mock 3 e' la pagina che lo compone, il mock 4 quella che lo segue.
 *
 * <p><b>Le regole</b> (decisioni dell'08/10): ogni giorno zero, una o due schede (5); un piano di schede aperto per volta,
 * accanto ai piani di Myono (1, 7); quattro, otto o dodici settimane, o fino a una gara segnata, con la settimana della
 * gara di scarico e i due giorni prima facili (9). Il piano comincia lunedi' - oggi, se oggi e' lunedi' - e con una gara
 * finisce li': le settimane scelte sono quelle che portano alla gara, meno se la gara e' piu' vicina.
 *
 * <p>Il controllo e' qui e non nella pagina: le schede sono dell'atleta (la query le cerca con lui dentro), i giorni e
 * le durate da elenchi chiusi, la gara sua e davanti. Le settimane le scrive {@link PlanCalendar#writeSchedules}.
 * Niente modello.
 */
@Service
public class SchedulePlanService {

    /** Quante schede in una settimana tipo: sette giorni, due per giorno. */
    public static final int MOST_ENTRIES = 14;

    /** Quante schede in un giorno (decisione 5: «zero, una o due»). */
    public static final int MOST_PER_DAY = 2;

    /** Le durate che il modulo offre, in settimane. «Sempre» arriva con la finestra mobile (L4). */
    public static final List<Integer> WEEK_CHOICES = List.of(4, 8, 12);

    /**
     * Come si scrive un giorno nella riga «Da … a …»: con il giorno della settimana. «Dal 12 ottobre al 8 novembre» non
     * e' italiano (all'8, all'11), e il giorno della settimana dice anche che il piano comincia di lunedi'.
     */
    static final String SPAN_DAY = "EEEE d MMMM";

    /** La durata con cui la pagina si apre, quella del mock. */
    public static final int WEEKS_IF_UNSAID = 8;

    private final MacroCycleRepository plans;
    private final MacroCycleDayRepository days;
    private final PlanEventRepository links;
    private final PlannedSessionRepository sessions;
    private final TrainingPlanService schedules;
    private final AthleteEventService events;
    private final PlanBookService book;
    private final PlanCalendar calendar;
    private final AthleteClock clock;
    private final MessageSource messages;

    /**
     * Cosa può il piano dell'atleta: un piano con la gara è del Pro (22/11, lotto 6; del Premium fino al 24/11). Tutto aperto nelle prove che
     * costruiscono la classe a mano, come {@link PlanBookService}.
     */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    public SchedulePlanService(MacroCycleRepository plans, MacroCycleDayRepository days, PlanEventRepository links,
            PlannedSessionRepository sessions, TrainingPlanService schedules, AthleteEventService events,
            PlanBookService book, PlanCalendar calendar, AthleteClock clock, MessageSource messages) {
        this.plans = plans;
        this.days = days;
        this.links = links;
        this.sessions = sessions;
        this.schedules = schedules;
        this.events = events;
        this.book = book;
        this.calendar = calendar;
        this.clock = clock;
        this.messages = messages;
    }

    /** Una scheda in un giorno della settimana tipo. */
    public record Entry(DayOfWeek day, UUID scheduleId) {

        /** Come viaggia nel modulo: {@code MONDAY:id}. Illeggibile e' null. */
        public static Entry parse(String raw) {
            if (raw == null) {
                return null;
            }
            int colon = raw.indexOf(':');
            if (colon <= 0) {
                return null;
            }
            try {
                return new Entry(DayOfWeek.valueOf(raw.substring(0, colon).strip()),
                        UUID.fromString(raw.substring(colon + 1).strip()));
            } catch (IllegalArgumentException unreadable) {
                return null;
            }
        }

        public String value() {
            return day.name() + ":" + scheduleId;
        }
    }

    /**
     * Un piano chiesto dalla pagina, letto ma non controllato.
     *
     * @param weeks   quattro, otto o dodici; con una gara, quante settimane portano alla gara
     * @param eventId la gara o il test che e' la fine del piano, o null
     * @param grows   «Carico che cresce» ({@link LoadGrowth})
     * @param forever «Sempre» (L4): senza una fine, finche' l'atleta non lo ferma; con una gara, fino alla gara
     */
    public record Request(String title, List<Entry> entries, Integer weeks, UUID eventId, boolean grows,
            boolean forever) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Request {
            entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
        }
    }

    /**
     * Com'e' andata.
     *
     * @param error la chiave della frase di rifiuto, o null
     * @param busy  le sedute saltate perche' il giorno era gia' occupato
     * @param capped le sedute rimaste fuori per il tetto delle sedute aperte
     */
    public record Outcome(UUID planId, String error, int written, int busy, int capped) {

        static Outcome refused(String key) {
            return new Outcome(null, key, 0, 0, 0);
        }

        public boolean created() {
            return planId != null;
        }
    }

    /**
     * Perche' una settimana tipo non si puo' scrivere, o null: troppe schede, troppe in un giorno, la stessa due volte
     * nello stesso giorno. Vale per «Aggiungi» come per «Metti in calendario», cosi' la pagina non tiene una
     * settimana che poi rifiuterebbe.
     */
    public static String refusalOf(List<Entry> entries) {
        if (entries.size() > MOST_ENTRIES) {
            return "schedulePlan.error.tooMany";
        }
        Map<DayOfWeek, Set<UUID>> byDay = new EnumMap<>(DayOfWeek.class);
        for (Entry entry : entries) {
            Set<UUID> day = byDay.computeIfAbsent(entry.day(), any -> new HashSet<>());
            if (!day.add(entry.scheduleId())) {
                return "schedulePlan.error.twice";
            }
            if (day.size() > MOST_PER_DAY) {
                return "schedulePlan.error.dayFull";
            }
        }
        return null;
    }

    /**
     * Crea il piano, la sua settimana tipo e la riga della gara, e lo mette in calendario.
     *
     * <p><b>Uno aperto per volta</b> (decisione 7): il lucchetto dei piani dell'atleta fa aspettare un secondo invio
     * nello stesso istante, che poi legge il primo e riceve la frase; l'indice unico di V150 resta la garanzia.
     *
     * <p>Con una gara è un piano gara, del Pro ({@link #racePlansAllowed}): per gli altri la frase del piano.
     */
    @Transactional
    public Outcome create(UUID userId, Request request) {
        if (userId == null || request == null || request.entries() == null) {
            return Outcome.refused("schedulePlan.error.empty");
        }
        List<Entry> entries = request.entries().stream().filter(java.util.Objects::nonNull).toList();
        if (entries.isEmpty()) {
            return Outcome.refused("schedulePlan.error.empty");
        }
        String refusal = refusalOf(entries);
        if (refusal != null) {
            return Outcome.refused(refusal);
        }
        Map<UUID, TrainingPlanView> mine = library(userId);
        if (!entries.stream().allMatch(entry -> mine.containsKey(entry.scheduleId()))) {
            return Outcome.refused("schedulePlan.error.schedule");
        }
        int weeks = request.forever() ? PlanBookService.MOST_WEEKS
                : request.weeks() == null ? WEEKS_IF_UNSAID : request.weeks();
        if (!request.forever() && !WEEK_CHOICES.contains(weeks)) {
            return Outcome.refused("schedulePlan.error.weeks");
        }
        LocalDate today = clock.now(userId).today();
        AthleteEventView race = null;
        if (request.eventId() != null) {
            race = races(userId, today).stream().filter(one -> one.id().equals(request.eventId())).findFirst()
                    .orElse(null);
            if (race == null) {
                return Outcome.refused("schedulePlan.error.race");
            }
            if (!racePlansAllowed(userId)) {
                return Outcome.refused(PlanFeatures.Feature.RACE_PLANS.messageKey());
            }
        }
        boolean openEnded = request.forever() && race == null;
        LocalDate start = startOf(today, weeks, race == null ? null : race.eventOn());
        // «Sempre» finisce, per ora, dove arriva la finestra: la scrittura sposta la fine con lei (V152).
        LocalDate end = race != null ? race.eventOn()
                : openEnded ? today.plusDays(PlanCalendar.WINDOW_DAYS) : start.plusWeeks(weeks).minusDays(1);

        plans.lockThePlansOf("plans:" + userId);
        book.finishThePast(userId, today);
        if (plans.countByUserIdAndStatusInAndKind(userId, OPEN, PlanKind.SCHEDULES) > 0) {
            return Outcome.refused("schedulePlan.error.oneOpen");
        }
        if (plans.countByUserIdAndStatusIn(userId, OPEN) >= PlanBookService.MOST_OPEN) {
            return Outcome.refused("trainingPlan.error.tooMany");
        }

        MacroCycle plan = plans.save(MacroCycle.ofSchedules(userId, start, end, request.grows(), openEnded));
        String title = TextLimits.clip(request.title(), TextLimits.TRAINING_PLAN_TITLE);
        plan.describe(Set.of(race != null ? PlanPurpose.RACE : PlanPurpose.IMPROVE_SPORT),
                title != null ? title : race != null ? race.title()
                        : say("schedulePlan.defaultTitle", LocaleHolder.current()), null, null);
        writeTheWeek(userId, plan.getId(), entries);
        if (race != null) {
            links.save(new PlanEvent(userId, plan.getId(), race.id()));
        }
        plans.flush();
        PlanCalendar.ScheduleWritten written = calendar.writeSchedules(userId, plan, LocaleHolder.current());
        return new Outcome(plan.getId(), null, written.written(), written.busy(), written.capped());
    }

    /** La fine di un piano di {@code weeks} settimane da {@code start}, con le settimane gia' passate in pausa. */
    static LocalDate endOf(LocalDate start, int weeks, int pausedWeeks) {
        return start.plusWeeks((long) weeks + pausedWeeks).minusDays(1);
    }

    /** Gli stati di un piano aperto: in corso, o in pausa (V152). */
    static final List<CycleStatus> OPEN = List.of(CycleStatus.ACTIVE, CycleStatus.PAUSED);

    /**
     * Quante settimane senza una seduta fatta prima che un piano «Sempre» si fermi da solo (decisione 6: «il piano si
     * ferma da solo dopo qualche settimana senza sedute fatte»). Tre, finche' Davide non dice altro.
     */
    static final int STOP_AFTER_WEEKS = 3;

    /** La settimana tipo, scritta nell'ordine dei giorni: il primo e il secondo posto di ogni giorno. */
    private void writeTheWeek(UUID userId, UUID planId, List<Entry> entries) {
        Map<DayOfWeek, Integer> slots = new EnumMap<>(DayOfWeek.class);
        days.saveAll(entries.stream()
                .sorted(java.util.Comparator.comparing(Entry::day))
                .map(entry -> new MacroCycleDay(userId, planId, entry.day(),
                        slots.merge(entry.day(), 1, Integer::sum), entry.scheduleId()))
                .toList());
    }

    /**
     * Mette in pausa (decisione 8): le sedute da fare escono dal calendario - quelle fatte restano - e il piano non
     * scrive piu' niente finche' non riprende.
     *
     * @return false se il piano non e' dell'atleta, non e' fatto di schede o non e' in corso
     */
    @Transactional
    public boolean pause(UUID userId, UUID planId) {
        Optional<MacroCycle> found = schedulePlan(userId, planId).filter(plan -> plan.getStatus() == CycleStatus.ACTIVE);
        found.ifPresent(plan -> {
            calendar.forgetTheRest(userId, planId);
            plan.pause(clock.now(userId).today());
        });
        return found.isPresent();
    }

    /**
     * Riprende (decisione 8): le settimane ferme non contano per il carico, la fine si sposta (una gara no), e le
     * sedute si riscrivono da oggi.
     */
    @Transactional
    public boolean resume(UUID userId, UUID planId) {
        Optional<MacroCycle> found = schedulePlan(userId, planId).filter(plan -> plan.getStatus() == CycleStatus.PAUSED);
        found.ifPresent(plan -> {
            plan.resume(clock.now(userId).today(), plan.getPurposes().contains(PlanPurpose.RACE));
            plans.flush();
            calendar.writeSchedules(userId, plan, LocaleHolder.current());
        });
        return found.isPresent();
    }

    /**
     * «Modifica il piano» (decisione 8): il nome, la settimana tipo, la crescita, la durata e la gara (Luca, 09/10:
     * anche durata e gara, «Sì, adesso»). Cambia solo il futuro: le sedute da fare che nessuno ha toccato si
     * riscrivono, quelle spostate, saltate o fatte restano. L'inizio no: e' il giorno da cui le settimane si contano.
     * Un piano accorciato perde le sedute da fare non toccate dopo la fine nuova; uno allungato lo riempie la finestra.
     * Una gara su un piano che non lo era lo fa diventare un piano gara, del Pro ({@link #racePlansAllowed}); un piano
     * gara che c'è già cambia gara anche negli altri piani.
     */
    @Transactional
    public Outcome edit(UUID userId, UUID planId, Edit asked) {
        Optional<MacroCycle> found = schedulePlan(userId, planId).filter(plan -> OPEN.contains(plan.getStatus()));
        if (found.isEmpty() || asked == null) {
            return Outcome.refused("trainingPlan.error.gone");
        }
        List<Entry> entries = asked.entries() == null ? List.of()
                : asked.entries().stream().filter(java.util.Objects::nonNull).toList();
        if (entries.isEmpty()) {
            return Outcome.refused("schedulePlan.error.empty");
        }
        String refusal = refusalOf(entries);
        if (refusal != null) {
            return Outcome.refused(refusal);
        }
        Map<UUID, TrainingPlanView> mine = library(userId);
        if (!entries.stream().allMatch(entry -> mine.containsKey(entry.scheduleId()))) {
            return Outcome.refused("schedulePlan.error.schedule");
        }
        MacroCycle plan = found.get();
        LocalDate today = clock.now(userId).today();
        AthleteEventView race = null;
        if (asked.eventId() != null) {
            race = races(userId, today).stream().filter(one -> one.id().equals(asked.eventId())).findFirst()
                    .orElse(null);
            if (race == null || race.eventOn().isBefore(plan.getStartedOn())) {
                return Outcome.refused("schedulePlan.error.race");
            }
            // Un piano che diventa «Gara» qui è un piano gara nuovo: del Pro. Uno che lo era resta, e può cambiare
            // gara (le scelte prudenti del lotto 6: i piani gara che ci sono restano).
            if (!plan.getPurposes().contains(PlanPurpose.RACE) && !racePlansAllowed(userId)) {
                return Outcome.refused(PlanFeatures.Feature.RACE_PLANS.messageKey());
            }
        }
        boolean openEnded = asked.forever() && race == null;
        LocalDate end;
        if (race != null) {
            end = race.eventOn();
        } else if (openEnded) {
            LocalDate written = plan.getWrittenThrough() == null ? today : plan.getWrittenThrough();
            end = Collections.max(List.of(written, today.plusDays(PlanCalendar.WINDOW_DAYS), plan.getStartedOn()));
        } else {
            Integer weeks = asked.weeks();
            if (weeks == null || !WEEK_CHOICES.contains(weeks)) {
                return Outcome.refused("schedulePlan.error.weeks");
            }
            end = endOf(plan.getStartedOn(), weeks, plan.getPausedWeeks());
            if (end.isBefore(today)) {
                return Outcome.refused("schedulePlan.error.tooShort");
            }
        }
        plan.redescribe(TextLimits.clip(asked.title(), TextLimits.TRAINING_PLAN_TITLE), asked.grows());
        plan.reshape(end, openEnded, race != null ? PlanPurpose.RACE : PlanPurpose.IMPROVE_SPORT);
        // La gara del piano: quella di prima si scollega (resta sul calendario), quella scelta si collega.
        UUID kept = race == null ? null : race.id();
        links.findByUserIdAndCycleId(userId, planId).stream().map(PlanEvent::getEventId)
                .filter(eventId -> !eventId.equals(kept))
                .forEach(eventId -> links.unlink(userId, planId, eventId));
        if (kept != null && !links.existsByUserIdAndCycleIdAndEventId(userId, planId, kept)) {
            links.save(new PlanEvent(userId, planId, kept));
        }
        days.forgetTheWeek(userId, planId);
        writeTheWeek(userId, planId, entries);
        plans.flush();
        PlanCalendar.ScheduleWritten written = calendar.writeSchedules(userId, plan, LocaleHolder.current());
        return new Outcome(planId, null, written.written(), written.busy(), written.capped());
    }

    /**
     * Se il piano dell'atleta ha i piani gara ({@link PlanFeatures.Feature#RACE_PLANS}, da Pro). Lo chiede
     * {@link PlanBookService#create}, e la settimana tipo non passa da lì: un piano con la gara nasceva da «Nuovo piano»
     * con le schede, o diventava «Gara» da «Modifica il piano» (il campo {@code evento}), per ogni piano (revisione del
     * 22/11). Ora le due strade chiedono qui.
     */
    private boolean racePlansAllowed(UUID userId) {
        return features.allows(userId, PlanFeatures.Feature.RACE_PLANS);
    }

    /**
     * Quello che «Modifica il piano» chiede.
     *
     * @param weeks   quattro, otto o dodici, contate dall'inizio del piano
     * @param forever «Sempre»; con una gara vuol dire «fino alla gara»
     * @param eventId la gara che e' la fine del piano, o null
     */
    public record Edit(String title, List<Entry> entries, boolean grows, Integer weeks, boolean forever,
            UUID eventId) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Edit {
            entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
        }
    }

    /** Il piano com'e', per riempire «Modifica il piano»: vuoto se non e' dell'atleta o non e' aperto. */
    @Transactional(readOnly = true)
    public Optional<Edited> edited(UUID userId, UUID planId) {
        return schedulePlan(userId, planId).filter(plan -> OPEN.contains(plan.getStatus()))
                .map(plan -> {
                    UUID race = !plan.isOpenEnded() && plan.getPurposes().contains(PlanPurpose.RACE)
                            ? links.findByUserIdAndCycleId(userId, planId).stream().map(PlanEvent::getEventId)
                                    .findFirst().orElse(null)
                            : null;
                    LocalDate firstMonday = plan.getStartedOn().with(DayOfWeek.MONDAY);
                    int weeks = (int) ChronoUnit.WEEKS.between(firstMonday, plan.getRaceOn().with(DayOfWeek.MONDAY))
                            + 1 - plan.getPausedWeeks();
                    return new Edited(plan.getTitle(), days.week(userId, planId).stream()
                            .map(day -> new Entry(day.getDay(), day.getPlanId())).toList(), plan.grows(),
                            WEEK_CHOICES.contains(weeks) ? weeks : null, plan.isOpenEnded(), race,
                            plan.getStartedOn(), plan.getPausedWeeks());
                });
    }

    /**
     * Quello che «Modifica il piano» rimette nella pagina.
     *
     * @param weeks la durata, se e' una di quelle che la pagina offre; null con una gara o «Sempre»
     */
    public record Edited(String title, List<Entry> entries, boolean grows, Integer weeks, boolean forever,
            UUID eventId, LocalDate startedOn, int pausedWeeks) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Edited {
            entries = entries == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(entries));
        }
    }

    /**
     * Allunga la finestra mobile di un piano, se tocca (decisione 6): sotto il lucchetto della sua riga, cosi'
     * l'apertura della home e la notte insieme non scrivono le stesse sedute due volte. Un piano «Sempre» senza una
     * seduta fatta da {@link #STOP_AFTER_WEEKS} settimane, quando ne aveva, si chiude e toglie le sue sedute da fare.
     *
     * @return quante sedute sono entrate
     */
    @Transactional
    public int topUp(UUID userId, UUID planId) {
        Optional<MacroCycle> found = plans.lockOne(planId, userId)
                .filter(plan -> plan.isOfSchedules() && plan.getStatus() == CycleStatus.ACTIVE);
        if (found.isEmpty()) {
            return 0;
        }
        MacroCycle plan = found.get();
        LocalDate today = clock.now(userId).today();
        if (plan.isOpenEnded() && hasStopped(userId, plan, today)) {
            calendar.forgetTheRest(userId, planId);
            plan.close(CycleStatus.ABANDONED);
            return 0;
        }
        boolean due = plan.getWrittenThrough() == null
                || plan.getWrittenThrough().isBefore(today.plusDays(PlanCalendar.TOP_UP_BELOW_DAYS));
        boolean more = plan.isOpenEnded() || plan.getWrittenThrough() == null
                || plan.getWrittenThrough().isBefore(plan.getRaceOn());
        if (!due || !more) {
            return 0;
        }
        return calendar.topUpSchedules(userId, plan, LocaleHolder.current()).written();
    }

    /**
     * Allunga la finestra del piano di schede di questo atleta, se tocca: all'apertura della home. Una query quando
     * non tocca, che e' quasi sempre.
     */
    @Transactional
    public void topUpIfDue(UUID userId) {
        if (userId == null) {
            return;
        }
        LocalDate horizon = clock.now(userId).today().plusDays(PlanCalendar.TOP_UP_BELOW_DAYS);
        plans.dueForTheWindow(userId, horizon).forEach(planId -> topUp(userId, planId));
    }

    /**
     * Se un piano «Sempre» si e' fermato: nelle ultime {@link #STOP_AFTER_WEEKS} settimane aveva delle sedute, e
     * nessuna e' stata fatta. Senza sedute in quelle settimane - in pausa, o appena cominciato - non si ferma.
     */
    boolean hasStopped(UUID userId, MacroCycle plan, LocalDate today) {
        LocalDate from = today.minusWeeks(STOP_AFTER_WEEKS);
        if (plan.getStartedOn().isAfter(from)) {
            return false;
        }
        LocalDate to = today.minusDays(1);
        boolean had = sessions.existsByUserIdAndMacroCycleIdAndStatusInAndPlannedOnBetween(userId, plan.getId(),
                List.of(PlannedStatus.PLANNED, PlannedStatus.SKIPPED, PlannedStatus.DONE), from, to);
        boolean done = sessions.existsByUserIdAndMacroCycleIdAndStatusInAndPlannedOnBetween(userId, plan.getId(),
                List.of(PlannedStatus.DONE), from, to);
        return had && !done;
    }

    /**
     * Una scheda cambiata cambia le sedute future non fatte dei piani che la usano (decisione 2): dopo il salvataggio,
     * in una transazione sua, si riscrive il piano di schede in corso - le sedute toccate restano.
     */
    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void onScheduleSaved(ScheduleSaved event) {
        for (UUID planId : days.openPlansUsing(event.userId(), event.planId())) {
            schedulePlan(event.userId(), planId)
                    .ifPresent(plan -> calendar.writeSchedules(event.userId(), plan, LocaleHolder.current()));
        }
    }

    private Optional<MacroCycle> schedulePlan(UUID userId, UUID planId) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        return plans.findByIdAndUserId(planId, userId).filter(MacroCycle::isOfSchedules);
    }

    /**
     * Il primo giorno: lunedi' prossimo, o oggi se e' lunedi'. Con una gara, il lunedi' da cui le settimane scelte
     * finiscono alla gara - mai prima di quel primo giorno, e mai dopo la gara: una gara piu' vicina fa un piano piu'
     * corto, che comincia oggi se la gara e' questa settimana.
     */
    static LocalDate startOf(LocalDate today, int weeks, LocalDate raceOn) {
        LocalDate first = today.getDayOfWeek() == DayOfWeek.MONDAY ? today : today.with(DayOfWeek.MONDAY).plusWeeks(1);
        if (raceOn == null) {
            return first;
        }
        LocalDate fromTheRace = raceOn.with(DayOfWeek.MONDAY).minusWeeks(weeks - 1L);
        LocalDate start = fromTheRace.isAfter(first) ? fromTheRace : first;
        return start.isAfter(raceOn) ? today : start;
    }

    /**
     * La pagina «Nuovo piano» con le schede: quelle gia' messe nei giorni (nell'ordine della settimana), la libreria,
     * le durate e le gare con le date che il piano avrebbe. Le schede del modulo che non sono dell'atleta non ci sono.
     */
    @Transactional(readOnly = true)
    public SchedulePlanComposer composer(UUID userId, List<Entry> entries, Integer weeks, boolean forever,
            UUID eventId, Locale locale) {
        return composer(userId, entries, weeks, forever, eventId, null, 0, locale);
    }

    /**
     * La stessa pagina per «Modifica il piano»: l'inizio e' quello del piano, che non si sposta, e una durata conta
     * anche le settimane gia' passate in pausa.
     *
     * @param fixedStart l'inizio del piano che si modifica, o null per un piano nuovo
     */
    @Transactional(readOnly = true)
    public SchedulePlanComposer composer(UUID userId, List<Entry> entries, Integer weeks, boolean forever,
            UUID eventId, LocalDate fixedStart, int pausedWeeks, Locale locale) {
        LocalDate today = clock.now(userId).today();
        java.util.function.BiFunction<Integer, LocalDate, LocalDate> startFor = (count, raceOn) ->
                fixedStart != null ? fixedStart : startOf(today, count, raceOn);
        List<TrainingPlanView> library = schedules.library(userId);
        Map<UUID, TrainingPlanView> byId = library.stream()
                .collect(Collectors.toMap(TrainingPlanView::id, Function.identity()));
        // Nell'ordine dei giorni, e il numero di ogni riga e' la sua posizione in quell'ordine: i campi nascosti partono
        // cosi', e «togli-N» toglie l'N-esimo di quelli. Con il numero dell'ordine in cui erano state aggiunte, la X di
        // lunedi' toglieva il sabato aggiunto prima (verifica del 09/10).
        List<Entry> known = entries.stream().filter(entry -> byId.containsKey(entry.scheduleId()))
                .sorted(java.util.Comparator.comparing(Entry::day)).toList();
        List<SchedulePlanComposer.Entry> shown = new ArrayList<>();
        for (int index = 0; index < known.size(); index++) {
            Entry entry = known.get(index);
            shown.add(new SchedulePlanComposer.Entry(index, entry.day().getDisplayName(TextStyle.SHORT, locale),
                    entry.value(), byId.get(entry.scheduleId())));
        }
        DateTimeFormatter format = DateTimeFormatter.ofPattern(SPAN_DAY, locale);
        List<SchedulePlanComposer.WeekOption> options = WEEK_CHOICES.stream().map(count -> {
            LocalDate start = startFor.apply(count, null);
            return new SchedulePlanComposer.WeekOption(count, format.format(start),
                    format.format(endOf(start, count, pausedWeeks)));
        }).toList();
        List<SchedulePlanComposer.RaceOption> races = races(userId, today).stream()
                .map(race -> new SchedulePlanComposer.RaceOption(race.id(), race.title(),
                        race.eventOn().format(DateTimeFormatter.ofPattern("EEE d MMMM", locale)),
                        format.format(race.eventOn()),
                        java.util.stream.Stream.concat(WEEK_CHOICES.stream(), java.util.stream.Stream.of(
                                PlanBookService.MOST_WEEKS))
                                .map(count -> format.format(startFor.apply(count, race.eventOn()))).toList()))
                .toList();
        String foreverFrom = format.format(startFor.apply(PlanBookService.MOST_WEEKS, null));
        int chosen = weeks != null && WEEK_CHOICES.contains(weeks) ? weeks : WEEKS_IF_UNSAID;
        SchedulePlanComposer.RaceOption race = races.stream().filter(one -> one.id().equals(eventId)).findFirst()
                .orElse(null);
        SchedulePlanComposer.WeekOption option = options.get(WEEK_CHOICES.indexOf(chosen));
        if (forever) {
            return new SchedulePlanComposer(shown, library, options, races,
                    race != null ? race.fromByWeeks().get(WEEK_CHOICES.size()) : foreverFrom,
                    race != null ? race.to() : null, foreverFrom);
        }
        return new SchedulePlanComposer(shown, library, options, races,
                race != null ? race.fromByWeeks().get(WEEK_CHOICES.indexOf(chosen)) : option.from(),
                race != null ? race.to() : option.to(), foreverFrom);
    }

    /**
     * Le gare e i test che un piano di schede puo' preparare: davanti, non oggi, entro le settimane di un piano
     * ({@link PlanBookService#MOST_WEEKS}), le piu' vicine per prime.
     */
    private List<AthleteEventView> races(UUID userId, LocalDate today) {
        return events.between(userId, today.plusDays(1), today.plusWeeks(PlanBookService.MOST_WEEKS)).stream()
                .filter(race -> race.kind().deservesAPlan())
                .limit(PlanBookService.MOST_CANDIDATES)
                .toList();
    }

    /**
     * La pagina di un piano di schede: la settimana di oggi (la prima, prima che cominci) con le sedute come sono nel
     * calendario, e i posti della settimana tipo che non hanno la loro seduta - con il motivo, quando il giorno era
     * occupato. Vuoto se il piano non e' dell'atleta o non e' fatto di schede.
     */
    @Transactional(readOnly = true)
    public Optional<SchedulePlanView> page(UUID userId, UUID planId, Locale locale) {
        if (userId == null || planId == null) {
            return Optional.empty();
        }
        return plans.findByIdAndUserId(planId, userId)
                .filter(MacroCycle::isOfSchedules)
                .filter(plan -> plan.getStatus() != CycleStatus.MERGED)
                .map(plan -> viewOf(userId, plan, locale));
    }

    private SchedulePlanView viewOf(UUID userId, MacroCycle plan, Locale locale) {
        LocalDate today = clock.now(userId).today();
        LocalDate firstMonday = plan.getStartedOn().with(DayOfWeek.MONDAY);
        int weeks = (int) ChronoUnit.WEEKS.between(firstMonday, plan.getRaceOn().with(DayOfWeek.MONDAY)) + 1;
        int calendarWeek = today.isBefore(firstMonday) ? 0
                : (int) Math.min(weeks, ChronoUnit.WEEKS.between(firstMonday, today.with(DayOfWeek.MONDAY)) + 1);
        // Le settimane in pausa non contano (decisione 8): la settimana del piano e' quella del calendario meno queste.
        int week = calendarWeek == 0 ? 0 : Math.max(1, calendarWeek - plan.getPausedWeeks());
        LocalDate monday = firstMonday.plusWeeks(Math.max(0, calendarWeek - 1));
        LocalDate sunday = monday.plusDays(6);
        boolean open = plan.getStatus() == CycleStatus.PAUSED
                || plan.getStatus() == CycleStatus.ACTIVE && (plan.isOpenEnded() || !plan.getRaceOn().isBefore(today));
        Long daysToRace = !plan.isOpenEnded() && plan.getPurposes().contains(PlanPurpose.RACE)
                && !plan.getRaceOn().isBefore(today)
                ? ChronoUnit.DAYS.between(today, plan.getRaceOn()) : null;

        Map<UUID, TrainingPlanView> library = library(userId);
        List<PlannedSession> shown = sessions.findByUserIdAndMacroCycleIdAndPlannedOnBetweenOrderByPlannedOnAscIdAsc(
                userId, plan.getId(), monday, sunday);
        List<SchedulePlanView.Row> rows = shown.stream().map(one -> rowOf(one, library, today, locale)).toList();

        // I posti di questa settimana senza la loro seduta. Una seduta spostata in un'altra settimana il posto lo tiene:
        // si cercano per il giorno per cui sono scritte, non per quello in cui stanno.
        Set<ScheduleWeeks.Kept> written = sessions.findByUserIdAndMacroCycleIdAndPlanDayBetween(userId, plan.getId(),
                        monday, sunday).stream()
                .map(one -> new ScheduleWeeks.Kept(one.getPlanDay(), one.getPlanId()))
                .collect(Collectors.toSet());
        Set<LocalDate> busy = sessions.between(userId, monday, sunday).stream()
                .filter(one -> !plan.getId().equals(one.getMacroCycleId()))
                .filter(one -> one.getStatus() != PlannedStatus.SKIPPED)
                .map(PlannedSession::getPlannedOn).collect(Collectors.toSet());
        LocalDate raceDay = !plan.isOpenEnded() && plan.getPurposes().contains(PlanPurpose.RACE) ? plan.getRaceOn()
                : null;
        // In pausa i posti vuoti non sono «rimasti fuori»: il piano e' fermo.
        boolean paused = plan.getStatus() == CycleStatus.PAUSED;
        List<SchedulePlanView.Missing> missing = new ArrayList<>();
        for (MacroCycleDay slot : days.week(userId, plan.getId())) {
            LocalDate on = monday.plusDays(slot.getDay().getValue() - 1L);
            TrainingPlanView schedule = library.get(slot.getPlanId());
            // Oltre la finestra mobile un posto non e' «rimasto fuori»: non e' ancora stato scritto (un piano che comincia
            // fra piu' di quattro settimane, verifica del 09/10).
            boolean notYet = plan.getWrittenThrough() != null && on.isAfter(plan.getWrittenThrough());
            if (paused || notYet || schedule == null || on.isBefore(plan.getStartedOn()) || on.isAfter(plan.getRaceOn())
                    || LoadGrowth.raceDay(on, raceDay) == LoadGrowth.RaceDay.RACE
                    || written.contains(new ScheduleWeeks.Kept(on, slot.getPlanId()))) {
                continue;
            }
            String day = dayOf(on, locale);
            // In testa alla frase: «Ven: …», non «ven: …».
            missing.add(new SchedulePlanView.Missing(day.substring(0, 1).toUpperCase(locale) + day.substring(1),
                    schedule.name(), busy.contains(on)));
        }
        DateTimeFormatter format = DateTimeFormatter.ofPattern(SPAN_DAY, locale);
        return new SchedulePlanView(plan.getId(), plan.getTitle() != null ? plan.getTitle()
                : say("schedulePlan.defaultTitle", locale), plan.isOpenEnded() ? 0 : weeks - plan.getPausedWeeks(),
                week, daysToRace, format.format(plan.getStartedOn()), format.format(plan.getRaceOn()), open, rows,
                missing, plan.grows() ? growthOf(week) : null, plan.isOpenEnded(),
                plan.getStatus() == CycleStatus.PAUSED);
    }

    /**
     * Il carico della settimana {@code week} sulla prima, per la carta: il fattore della corsa, che e' quello di ogni
     * sport tranne il tetto del nuoto. Null prima che il piano cominci.
     */
    static SchedulePlanView.Growth growthOf(int week) {
        if (week < 1) {
            return null;
        }
        int percent = (int) Math.round((LoadGrowth.factor(week, SportType.RUNNING) - 1) * 100);
        int nextDeload = (week + LoadGrowth.BLOCK_WEEKS - 1) / LoadGrowth.BLOCK_WEEKS * LoadGrowth.BLOCK_WEEKS;
        return new SchedulePlanView.Growth(percent, LoadGrowth.isDeload(week), nextDeload);
    }

    private static SchedulePlanView.Row rowOf(PlannedSession one, Map<UUID, TrainingPlanView> library,
            LocalDate today, Locale locale) {
        TrainingPlanView schedule = one.getPlanId() == null ? null : library.get(one.getPlanId());
        String note = one.getNote() == null ? "" : one.getNote();
        int cut = note.indexOf(" · ");
        String name = schedule != null ? schedule.name() : cut > 0 ? note.substring(0, cut) : note;
        SchedulePlanView.State state = switch (one.getStatus()) {
            case DONE -> SchedulePlanView.State.DONE;
            case SKIPPED -> SchedulePlanView.State.SKIPPED;
            default -> one.getPlannedOn().isEqual(today) ? SchedulePlanView.State.TODAY
                    : one.getPlannedOn().isAfter(today) ? SchedulePlanView.State.TODO : SchedulePlanView.State.MISSED;
        };
        String sport = one.getSport() == null ? null : one.getSport().name().toLowerCase(Locale.ROOT);
        Integer exercises = schedule != null && !schedule.usesBlocks() ? schedule.exercises().size() : null;
        return new SchedulePlanView.Row(one.getId(), dayOf(one.getPlannedOn(), locale), SportType.iconFor(sport, one.getSportName()), name,
                sport, one.getDistanceKm(), one.getDurationMin(), one.getStations(), exercises, state,
                deltaOf(one, schedule));
    }

    /**
     * Quanto la seduta e' sopra o sotto la sua scheda: i chilometri se la scheda ha una distanza, se no i minuti. E' il
     * «(+1)» del mock 4, che dice al carico che cresce dove si vede.
     */
    static String deltaOf(PlannedSession one, TrainingPlanView schedule) {
        if (schedule == null || !schedule.usesBlocks()) {
            return null;
        }
        var sum = schedule.blockSummary();
        Integer written = one.getDistanceKm() == null ? null
                : one.getDistanceKm().movePointRight(3).setScale(0, java.math.RoundingMode.HALF_UP).intValue();
        if (sum.metres() > 0 && written != null) {
            return new LoadGrowth.Grown(written, null, written - sum.metres(), 0).delta();
        }
        if (sum.metres() == 0 && sum.minutes() != null && one.getDurationMin() != null) {
            return new LoadGrowth.Grown(null, (int) one.getDurationMin(), 0, one.getDurationMin() - sum.minutes())
                    .delta();
        }
        return null;
    }

    private static String dayOf(LocalDate day, Locale locale) {
        return day.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale).replace(".", "");
    }

    private Map<UUID, TrainingPlanView> library(UUID userId) {
        return schedules.library(userId).stream().collect(Collectors.toMap(TrainingPlanView::id, Function.identity()));
    }

    private String say(String key, Locale locale) {
        return messages.getMessage(key, null, key, locale);
    }

    /** La lingua della richiesta, per il nome di un piano senza nome. */
    private static final class LocaleHolder {
        static Locale current() {
            return org.springframework.context.i18n.LocaleContextHolder.getLocale();
        }
    }
}
