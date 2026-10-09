package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.SchedulePlanComposer;
import app.hybrx.dto.SchedulePlanView;
import app.hybrx.dto.TextLimits;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.MacroCycleDay;
import app.hybrx.model.PlanEvent;
import app.hybrx.model.PlanKind;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.MacroCycleDayRepository;
import app.hybrx.repository.MacroCycleRepository;
import app.hybrx.repository.PlanEventRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * <b>La vita di un piano fatto di schede</b> (DA-FARE §37 L2): nasce dalla settimana tipo dell'atleta, si legge sulla
 * sua pagina.
 *
 * <p><b>Chiesto cosi'</b> (Luca, 08/10): <i>«vorrei fare si' che un piano di allenamento non sia altro che una o piu'
 * schede protratte nel tempo per x settimane o per un tempo indefinito e che volendo possano portare ad un
 * obiettivo»</i>. Il mock 3 e' la pagina che lo compone, il mock 4 quella che lo segue.
 *
 * <p><b>Le regole</b> (decisioni dell'08/10): ogni giorno zero, una o due schede (5); un piano di schede aperto per volta,
 * accanto ai piani di Hybrx (1, 7); quattro, otto o dodici settimane, o fino a una gara segnata, con la settimana della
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
     */
    public record Request(String title, List<Entry> entries, Integer weeks, UUID eventId, boolean grows) {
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
        int weeks = request.weeks() == null ? WEEKS_IF_UNSAID : request.weeks();
        if (!WEEK_CHOICES.contains(weeks)) {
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
        }
        LocalDate start = startOf(today, weeks, race == null ? null : race.eventOn());
        LocalDate end = race != null ? race.eventOn() : start.plusWeeks(weeks).minusDays(1);

        plans.lockThePlansOf("plans:" + userId);
        book.finishThePast(userId, today);
        if (plans.countByUserIdAndStatusAndKind(userId, CycleStatus.ACTIVE, PlanKind.SCHEDULES) > 0) {
            return Outcome.refused("schedulePlan.error.oneOpen");
        }
        if (plans.countByUserIdAndStatus(userId, CycleStatus.ACTIVE) >= PlanBookService.MOST_OPEN) {
            return Outcome.refused("trainingPlan.error.tooMany");
        }

        MacroCycle plan = plans.save(MacroCycle.ofSchedules(userId, start, end, request.grows()));
        String title = TextLimits.clip(request.title(), TextLimits.TRAINING_PLAN_TITLE);
        plan.describe(Set.of(race != null ? PlanPurpose.RACE : PlanPurpose.IMPROVE_SPORT),
                title != null ? title : race != null ? race.title()
                        : say("schedulePlan.defaultTitle", LocaleHolder.current()), null, null);
        Map<DayOfWeek, Integer> slots = new EnumMap<>(DayOfWeek.class);
        days.saveAll(entries.stream()
                .sorted(java.util.Comparator.comparing(Entry::day))
                .map(entry -> new MacroCycleDay(userId, plan.getId(), entry.day(),
                        slots.merge(entry.day(), 1, Integer::sum), entry.scheduleId()))
                .toList());
        if (race != null) {
            links.save(new PlanEvent(userId, plan.getId(), race.id()));
        }
        plans.flush();
        PlanCalendar.ScheduleWritten written = calendar.writeSchedules(userId, plan, LocaleHolder.current());
        return new Outcome(plan.getId(), null, written.written(), written.busy(), written.capped());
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
    public SchedulePlanComposer composer(UUID userId, List<Entry> entries, Integer weeks, UUID eventId,
            Locale locale) {
        LocalDate today = clock.now(userId).today();
        List<TrainingPlanView> library = schedules.library(userId);
        Map<UUID, TrainingPlanView> byId = library.stream()
                .collect(Collectors.toMap(TrainingPlanView::id, Function.identity()));
        List<SchedulePlanComposer.Entry> shown = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            if (byId.containsKey(entry.scheduleId())) {
                shown.add(new SchedulePlanComposer.Entry(index, entry.day().getDisplayName(TextStyle.SHORT, locale),
                        entry.value(), byId.get(entry.scheduleId())));
            }
        }
        shown.sort(java.util.Comparator.comparing(one -> entries.get(one.index()).day()));
        DateTimeFormatter format = DateTimeFormatter.ofPattern(SPAN_DAY, locale);
        List<SchedulePlanComposer.WeekOption> options = WEEK_CHOICES.stream().map(count -> {
            LocalDate start = startOf(today, count, null);
            return new SchedulePlanComposer.WeekOption(count, format.format(start),
                    format.format(start.plusWeeks(count).minusDays(1)));
        }).toList();
        List<SchedulePlanComposer.RaceOption> races = races(userId, today).stream()
                .map(race -> new SchedulePlanComposer.RaceOption(race.id(), race.title(),
                        race.eventOn().format(DateTimeFormatter.ofPattern("EEE d MMMM", locale)),
                        format.format(race.eventOn()),
                        WEEK_CHOICES.stream().map(count -> format.format(startOf(today, count, race.eventOn())))
                                .toList()))
                .toList();
        int chosen = weeks != null && WEEK_CHOICES.contains(weeks) ? weeks : WEEKS_IF_UNSAID;
        SchedulePlanComposer.RaceOption race = races.stream().filter(one -> one.id().equals(eventId)).findFirst()
                .orElse(null);
        SchedulePlanComposer.WeekOption option = options.get(WEEK_CHOICES.indexOf(chosen));
        return new SchedulePlanComposer(shown, library, options, races,
                race != null ? race.fromByWeeks().get(WEEK_CHOICES.indexOf(chosen)) : option.from(),
                race != null ? race.to() : option.to());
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
        int week = today.isBefore(firstMonday) ? 0
                : (int) Math.min(weeks, ChronoUnit.WEEKS.between(firstMonday, today.with(DayOfWeek.MONDAY)) + 1);
        LocalDate monday = firstMonday.plusWeeks(Math.max(0, week - 1));
        LocalDate sunday = monday.plusDays(6);
        boolean open = plan.getStatus() == CycleStatus.ACTIVE && !plan.getRaceOn().isBefore(today);
        Long daysToRace = plan.getPurposes().contains(PlanPurpose.RACE) && !plan.getRaceOn().isBefore(today)
                ? ChronoUnit.DAYS.between(today, plan.getRaceOn()) : null;

        Map<UUID, TrainingPlanView> library = library(userId);
        List<PlannedSession> shown = sessions.findByUserIdAndMacroCycleIdAndPlannedOnBetweenOrderByPlannedOnAscIdAsc(
                userId, plan.getId(), monday, sunday);
        List<SchedulePlanView.Row> rows = shown.stream().map(one -> rowOf(one, library, today, locale)).toList();

        // I posti di questa settimana senza la loro seduta. Una seduta spostata in un'altra settimana il posto lo tiene:
        // si cercano per il giorno per cui sono scritte, non per quello in cui stanno.
        Set<ScheduleWeeks.Kept> written = sessions.findByUserIdAndMacroCycleId(userId, plan.getId()).stream()
                .filter(one -> one.getPlanDay() != null && !one.getPlanDay().isBefore(monday)
                        && !one.getPlanDay().isAfter(sunday))
                .map(one -> new ScheduleWeeks.Kept(one.getPlanDay(), one.getPlanId()))
                .collect(Collectors.toSet());
        Set<LocalDate> busy = sessions.between(userId, monday, sunday).stream()
                .filter(one -> !plan.getId().equals(one.getMacroCycleId()))
                .filter(one -> one.getStatus() != PlannedStatus.SKIPPED)
                .map(PlannedSession::getPlannedOn).collect(Collectors.toSet());
        LocalDate raceDay = plan.getPurposes().contains(PlanPurpose.RACE) ? plan.getRaceOn() : null;
        List<SchedulePlanView.Missing> missing = new ArrayList<>();
        for (MacroCycleDay slot : days.week(userId, plan.getId())) {
            LocalDate on = monday.plusDays(slot.getDay().getValue() - 1L);
            TrainingPlanView schedule = library.get(slot.getPlanId());
            if (schedule == null || on.isBefore(plan.getStartedOn()) || on.isAfter(plan.getRaceOn())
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
                : say("schedulePlan.defaultTitle", locale), weeks, week, daysToRace, format.format(plan.getStartedOn()),
                format.format(plan.getRaceOn()), open, rows, missing, plan.grows() ? growthOf(week) : null);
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
        return new SchedulePlanView.Row(one.getId(), dayOf(one.getPlannedOn(), locale), SportType.iconFor(sport), name,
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
