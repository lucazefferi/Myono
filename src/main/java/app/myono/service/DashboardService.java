package app.myono.service;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.config.CacheConfig;
import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.DashboardSummary;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * Builds the dashboard figures (RF-09).
 *
 * <p>Cached for fifteen minutes per athlete. What is cached is a handful of computed numbers, not
 * entities: recomputing them is pure arithmetic over the database, so a stale or missing cache is
 * only ever a matter of speed, never of correctness. The entry is also dropped the moment an
 * import completes, so new data shows up immediately rather than up to fifteen minutes later.
 */
@Service
public class DashboardService {

    /** Weeks of history the coach reads, and the legend takes its disciplines from. */
    private static final int VOLUME_WEEKS = 8;

    /**
     * Recent sessions listed under the widgets, and the ones the chat reads line by line: the chat's
     * rule on how far its memory goes says this number in words, and {@code CoachPromptTest} keeps
     * the two in step (it said «the last 7 days» over five sessions until 04/10).
     */
    static final int RECENT_ACTIVITIES = 5;

    /** Days in the by-day chart: a week, which is the unit the athlete plans and reviews in. */
    private static final int DAYS_ON_SCREEN = 7;

    /**
     * Rows read to fill those seven days.
     *
     * <p>Forty is five or six workouts a day for a week, which nobody does. It is a ceiling on the
     * query rather than on the athlete, and it is bounded on purpose: this runs on every dashboard.
     */
    private static final int DAY_ROWS = 40;

    private static final DateTimeFormatter WEEK_LABEL = DateTimeFormatter.ofPattern("dd/MM");

    /** How many fluo bar colours the stylesheet defines. See ".vol-c1" and friends in app.css. */
    private static final int COLOUR_VARIANTS = 7;

    private final ActivityQueryRepository activities;
    private final UserDisciplineRepository disciplines;
    private final PlannedSessionRepository calendar;
    private final AthleteClock clock;

    /** I giorni allenati per sport, normalizzati e uniti: per contare quello fatto fuori calendario. */
    private final app.myono.repository.WeekProgressRepository weekProgress;

    /**
     * Il sonno, il check-up, i passi, e dal 07/11 i dolori e gli infortuni, che l'anello sottrae dal 29/10. Un fornitore e
     * non la classe: le sue letture passano da servizi che svuotano questa cache, e un cerchio fra bean non fa partire
     * l'applicazione ({@code src/main/java/CLAUDE.md}).
     */
    private final ObjectProvider<Condition> condition;

    /** Quanto è costato ogni allenamento degli ultimi giorni (07/11, la condizione nuova), o null nelle prove. */
    private final WorkoutCosts costs;

    /** L'età e lo stile di vita, per il ritmo del recupero (07/11), o null nelle prove. */
    private final app.myono.repository.UserAccountRepository accounts;

    /** Cosa vale uno sport «Altro» per il nome scritto (14/11); null nelle prove che costruiscono il servizio a mano. */
    private final NamedSports namedSports;

    /** Senza i costi letti né il profilo: le prove che costruiscono il servizio a mano. */
    public DashboardService(ActivityQueryRepository activities,
            UserDisciplineRepository disciplines, PlannedSessionRepository calendar, AthleteClock clock,
            app.myono.repository.WeekProgressRepository weekProgress, ObjectProvider<Condition> condition) {
        this(activities, disciplines, calendar, clock, weekProgress, condition, null, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DashboardService(ActivityQueryRepository activities,
            UserDisciplineRepository disciplines, PlannedSessionRepository calendar, AthleteClock clock,
            app.myono.repository.WeekProgressRepository weekProgress, ObjectProvider<Condition> condition,
            WorkoutCosts costs, app.myono.repository.UserAccountRepository accounts, NamedSports namedSports) {
        this.namedSports = namedSports;
        this.costs = costs;
        this.accounts = accounts;
        this.condition = condition;
        this.activities = activities;
        this.weekProgress = weekProgress;
        this.disciplines = disciplines;
        this.calendar = calendar;
        this.clock = clock;
    }

    /** The sports whose distance counts towards the weekly volume: those with a kilometre target. */
    private static List<String> countedSports(List<AthleteDiscipline> declared) {
        return declared.stream()
                .filter(discipline -> discipline.weeklyKm() != null)
                .map(discipline -> discipline.sport().id())
                .toList();
    }

    /**
     * Six months of weekly kilometres, oldest week first: the coach's long memory of the volume.
     *
     * <p>Decided by Luca on 03/10 - the last six months as a <b>summary</b>, never row by row. The
     * same query and the same counted sports as the home's chart, over {@link LongMemory#WEEKS}
     * weeks instead of eight, reduced to one number per week: twenty-six figures the coach reads in
     * a line (`LongMemory.volumeLine`) instead of a hundred and fifty sessions. Not cached: one
     * grouped query per prompt, read with the chart's own index.
     */
    @Transactional(readOnly = true)
    public List<Double> weeklyKmOverSixMonths(UUID userId) {
        // La serie del repository e' chiusa ai due estremi - le settimane indietro piu' questa - e la
        // riga del prompt dice «26 settimane»: ventisei numeri, non ventisette (analisi del 03/10).
        return activities.weeklyVolumes(userId, LongMemory.WEEKS - 1, clock.zoneOf(userId),
                        countedSports(disciplines.findFor(userId))).stream()
                .map(week -> week.distanceMeters() / 1000.0)
                .toList();
    }

    /**
     * @param userId the athlete, always resolved server-side; it is also the cache key, which is
     *     what keeps one athlete's dashboard from ever being served to another
     */
    @Cacheable(value = "dashboardSummary", key = "#userId")
    @Transactional(readOnly = true)
    public DashboardSummary summaryFor(UUID userId) {
        double acute = activities.trainingLoadOverLastDays(userId, 7);
        double chronicTotal = activities.trainingLoadOverLastDays(userId, 28);
        // Chronic load is a weekly average, so the two numbers are directly comparable.
        double chronic = chronicTotal / 4.0;

        // Without a baseline the ratio is meaningless rather than zero - a first week of training
        // is not "infinitely" harder than nothing.
        Double ratio = chronic > 0 ? acute / chronic : null;

        // One zone for the whole summary: the weeks are grouped in it and the labels are printed in
        // it. Read once rather than per row - it is a profile lookup.
        ZoneId weekZone = clock.zoneOf(userId);
        // Only the sports the athlete set a kilometre target for: a week's kilometres measured against
        // a running goal must not count a walk - which is how 14 km of running plus a 1.5 km walk came
        // to read 16 against a 12 km running goal.
        // Read once and reused below: the sports whose distance counts, and the legend's disciplines.
        List<AthleteDiscipline> declared = disciplines.findFor(userId);
        List<String> countedSports = countedSports(declared);
        var weeks = activities.weeklyVolumes(userId, VOLUME_WEEKS, weekZone, countedSports);

        Map<Instant, List<DashboardSummary.DisciplineBar>> perDiscipline =
                disciplineBars(userId, declared, weekZone);

        List<DashboardSummary.WeeklyVolumePoint> volumes = weeks.stream()
                .map(week -> new DashboardSummary.WeeklyVolumePoint(
                        // In the athlete's zone, like the grouping that produced it. Printed in
                        // UTC, a week starting at Rome's Monday midnight rendered as the Sunday.
                        WEEK_LABEL.format(week.weekStart().atZone(weekZone)),
                        week.distanceMeters() / 1000.0,
                        week.sessions(),
                        perDiscipline.getOrDefault(week.weekStart(), List.of())))
                .toList();

        var recent = activities.findNewest(userId, ActivityFilter.none(), RECENT_ACTIVITIES);

        List<DashboardSummary.DayPoint> days = lastSevenDays(userId, weekZone, coloursFor(declared));
        // La condizione nuova (07/11): il costo di ogni allenamento degli ultimi giorni e il ritmo di recupero di questo
        // atleta, dall'età e dallo stile di vita. Né il piano né il rapporto fra le settimane.
        List<app.myono.dto.WorkoutCost> spent = costs == null ? null : costs.recent(userId, Instant.now());
        app.myono.dto.RecoveryPace pace = accounts == null ? null : accounts.findById(userId)
                .map(account -> app.myono.dto.RecoveryPace.of(account.getBirthDate(), account.getLifestyle(),
                        clock.today(userId)))
                .orElse(null);
        return new DashboardSummary(acute, ratio, volumes, recent, days, plannedWeek(userId),
                condition.getObject().today(userId), spent, pace);
    }

    /**
     * The athlete's recent running form, for the coach's prompt.
     *
     * <p>A passthrough, and deliberately not part of {@link #summaryFor}: nothing on the page draws
     * these figures, so putting them in the cached summary would read four extra rows on every
     * dashboard paint to feed a prompt that is written once. The advice asks for them when it is
     * being written.
     *
     * <p>Reported from production. The coach kept saying the cadence was at the lower limit while the
     * recent runs were well inside the range, because it had never been shown a cadence at all and was
     * quoting a note written months before. See {@link RunningFormTrend} for what is made of these.
     */
    @Transactional(readOnly = true)
    public List<ActivityQueryRepository.RunningForm> recentRunningForm(UUID userId, int sessions) {
        return activities.recentRunningForm(userId, sessions);
    }

    /**
     * One colour per discipline, and the same one everywhere it appears.
     *
     * <p>Read by the legend and by the amounts under each day.
     *
     * <p>Wrapping at {@link #COLOUR_VARIANTS}: seven fluo variants exist and nobody trains eight
     * disciplines, but wrapping is cheaper than a chart with a colourless bar in it.
     */
    private static Map<String, Integer> coloursFor(List<AthleteDiscipline> declared) {
        Map<String, Integer> colourOf = new HashMap<>();
        for (int i = 0; i < declared.size(); i++) {
            colourOf.put(declared.get(i).sport().id(), (i % COLOUR_VARIANTS) + 1);
        }
        return colourOf;
    }

    /**
     * The last seven days, one row each, with what was trained on them.
     *
     * <p>Asked for by Davide: the weekly chart, but by day, and saying what was actually done - "dove
     * non mi alleno rimane vuoto o scrivi riposo". A week of days answers "what have I done", which is
     * the question an athlete asks on a Thursday evening.
     *
     * <p>Built from the activity rows the dashboard already reads rather than from a new aggregate
     * query, and that is not only cheapness: the table holds every source - imported runs, files, and
     * the companion row a gym session writes when it finishes - so one list is the whole week's
     * training. An aggregate would be a second definition of "what counts".
     *
     * <p>{@link #DAY_ROWS} rows are fetched for seven days. Somebody training four times a day for a
     * week would lose the oldest of them; the alternative is an unbounded read on every dashboard, and
     * the honest trade is a bounded query with a ceiling nobody reaches.
     *
     * <p>Heights are minutes weighted by how hard the minute was, not kilometres and not raw
     * wall-clock time. Kilometres were never an option: they are the only figure a run and an hour of
     * lifting do not share. Raw minutes were the first answer and the wrong one, reported from
     * production - "per un giorno in cui e' prevista una sessione di pesi la colonna e' piena al
     * massimo, per una corsa di cinque chilometri la colonna e' molto bassa, non c'e' coerenza". It
     * was right: an hour in a gym is mostly the rest between sets, so it stood two and a half times
     * taller than a five-kilometre run that cost more.
     *
     * <p>So each activity's minutes are multiplied by its MET - the same table the calorie estimate
     * uses, deliberately, because two opinions about what an hour of the gym is worth would give one
     * athlete two answers on one screen. What the column now means is effort, which is what somebody
     * comparing their Tuesday with their Thursday is actually asking about. The amount printed beside
     * each entry is unchanged, and still in that discipline's own unit.
     */
    private List<DashboardSummary.DayPoint> lastSevenDays(UUID userId, ZoneId zone,
            Map<String, Integer> colourOf) {
        LocalDate today = clock.today(userId);
        LocalDate from = today.minusDays(DAYS_ON_SCREEN - 1L);

        Map<LocalDate, List<DashboardSummary.DayEntry>> byDay = new HashMap<>();
        // What the columns are drawn from: minutes priced by how hard they were.
        Map<LocalDate, Double> effortByDay = new HashMap<>();
        // Oldest first inside a day. The query hands them back newest first, which is right for the
        // "recent activities" list it was written for and backwards here: a day reads as the morning
        // run and then the evening gym session, in the order the athlete lived it.
        List<ActivitySummary> recent = new ArrayList<>(
                activities.findNewest(userId, ActivityFilter.none(), DAY_ROWS));
        recent.sort(java.util.Comparator.comparing(ActivitySummary::startTime));
        // Uno sport «Altro» scritto dall'atleta col suo nome (il titolo) vale il MET del nome, come nelle calorie (14/11).
        List<String> names = namedSports == null ? List.of() : recent.stream()
                .filter(activity -> NamedSports.namedByTheAthlete(activity.sportType(), activity.source()))
                .map(ActivitySummary::title).filter(java.util.Objects::nonNull).toList();
        Map<String, SportLoad> named = names.isEmpty() ? Map.of() : namedSports.of(userId, names);
        for (ActivitySummary activity : recent) {
            LocalDate day = activity.startTime().atZone(zone).toLocalDate();
            if (day.isBefore(from) || day.isAfter(today)) {
                continue;
            }
            SportType sport = SportType.normalize(activity.sportType());
            int minutes = activity.durationSeconds() == null ? 0 : activity.durationSeconds() / 60;
            // Lo stesso MET con cui l'allenamento è stato salvato: le parole note, poi la lettura (NamedSports.metOf).
            java.math.BigDecimal met = NamedSports.namedByTheAthlete(activity.sportType(), activity.source())
                    ? NamedSports.metOf(NamedSports.readFor(named, activity.title()), activity.title())
                            .orElseGet(() -> WorkoutEnergyEstimate.metFor(sport))
                    : WorkoutEnergyEstimate.metFor(sport);
            double effort = minutes * met.doubleValue();
            byDay.computeIfAbsent(day, key -> new ArrayList<>())
                    .add(new DashboardSummary.DayEntry(
                            sport.name().toLowerCase(Locale.ROOT), amountOf(activity, sport),
                            colourOf.getOrDefault(sport.id(), 0), effort));
            effortByDay.merge(day, effort, Double::sum);
        }

        double hardest = effortByDay.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
        List<DashboardSummary.DayPoint> days = new ArrayList<>();
        for (int back = DAYS_ON_SCREEN - 1; back >= 0; back--) {
            LocalDate day = today.minusDays(back);
            double effort = effortByDay.getOrDefault(day, 0.0);
            days.add(new DashboardSummary.DayPoint(day, hardest > 0 ? effort * 100.0 / hardest : 0,
                    List.copyOf(byDay.getOrDefault(day, List.of()))));
        }
        return List.copyOf(days);
    }

    /**
     * What to print beside a workout: its distance, or its duration when distance means nothing.
     *
     * <p>Decided here rather than in the view for the reason the rest of this class exists: which unit
     * a discipline is counted in is a rule, and a rule in a template is a rule nobody can test. It is
     * the same rule the weekly targets use - {@link SportType#isDistanceBased()} - so an athlete never
     * meets kilometres in one place and minutes in another for the same sport.
     */
    private static String amountOf(ActivitySummary activity, SportType sport) {
        if (sport.isDistanceBased() && activity.distanceMeters() != null
                && activity.distanceMeters() > 0) {
            return String.format(Locale.ROOT, "%.1f km", activity.distanceMeters() / 1000.0)
                    .replace('.', ',');
        }
        if (activity.durationSeconds() != null && activity.durationSeconds() >= 60) {
            return (activity.durationSeconds() / 60) + " min";
        }
        return "";
    }

    /**
     * This week against the week the athlete said they would have.
     *
     * <p>The reason this exists is a number an athlete rejected, correctly. The acute:chronic ratio
     * divides the last seven days by the average of the last twenty-eight, which is a sound measure
     * until the last twenty-eight are nearly empty. Coming back from an injury layoff, two easy runs
     * divided by almost nothing read as <b>162% of your usual week</b>, with a readiness of 10 and a
     * warning to ease off — discouraging precisely the return it should have supported.
     *
     * <p>Their disciplines page already said what a normal week is: three gym sessions and three
     * runs. Two out of six is 33%. No history required, and it is the answer they would give
     * themselves.
     *
     * <p>Counted in sessions, because sessions are the unit the target is written in. Only in the
     * sports they declared: a bike ride is training, but it is not progress against a plan that
     * does not mention cycling, and letting it count would make the percentage unfalsifiable.
     *
     * <p>From the athlete's own Monday, because a weekly target resets weekly. That does mean
     * Monday morning reads 0%, which is true — the week has not happened yet.
     *
     * <p><b>Il calendario prima degli obiettivi</b> (01/10). Luca, con la home che diceva 17% e «0 / 3
     * Camminata» in una settimana con tre corse del piano per la 10k gia' fatte: <i>«qualsiasi
     * allenamento programmato da qualsiasi sezione deve venire conteggiato»</i>. La casella guardava
     * solo gli obiettivi della pagina Discipline, e le corse del piano non erano fra quelli. Quindi,
     * quando la settimana ha sedute in calendario - dal piano di una gara, dall'agenda, da «Programma
     * una settimana» - la percentuale e' fatte su programmate, sport per sport ({@link #calendarWeek});
     * gli obiettivi contano solo a calendario vuoto. Una seduta saltata resta fra le programmate e
     * non fra le fatte (la risposta di Luca: «conta come non fatta»). E dal 02/10 un allenamento fuori
     * calendario, in uno sport che nel calendario c'e', conta come in piu': la casella puo' passare il
     * 100% e l'avviso «piu' del previsto» torna a poter scattare. Dal 05/10 conta anche uno sport che in
     * calendario non c'e' (piu'), e dall'08/10 si aggiunge alle fatte: la settimana passa il 100%.
     */
    private DashboardSummary.PlannedWeek plannedWeek(UUID userId) {
        ZoneId zone = clock.zoneOf(userId);
        LocalDate monday = LocalDate.now(zone).with(DayOfWeek.MONDAY);

        // E i test della settimana senza una seduta loro (07/11): un test è una seduta del programma come le altre.
        var programmed = withTheTests(calendar.countBySportBetween(userId, monday, monday.plusDays(6)),
                calendar.testsWithoutTheirSessionBetween(userId, monday, monday.plusDays(6)));
        if (!programmed.isEmpty()) {
            return calendarWeek(userId, monday, zone, programmed);
        }

        /*
          I bersagli DI QUESTA SETTIMANA, non quelli di adesso.

          "Oggi ho cambiato i miei obiettivi durante la pianificazione della settimana prossima,
          aumentando a 3 sedute di camminata, e lui lo ha applicato anche alla settimana passata
          seppure quella era pianificata con due camminate."

          Questa percentuale e' un giudizio su una settimana gia' vissuta in gran parte, e
          giudicarla contro un numero deciso stamattina cambia il passato: "manca una camminata"
          diventava "ne mancano due" senza che l'atleta avesse fatto niente di diverso. findForWeek
          da' quelli in vigore al lunedi' - che sono quelli correnti per chiunque non abbia cambiato
          niente questa settimana, cioe' quasi sempre.
        */
        var declared = disciplines.findForWeek(userId, monday).stream()
                .filter(AthleteDiscipline::hasTarget)
                .toList();
        if (declared.isEmpty()) {
            return DashboardSummary.PlannedWeek.none();
        }

        // La stessa lettura della settimana del calendario e di «cosa manca» (NextWorkoutService): lo sport normalizzato,
        // un giorno per giorno, e un allenamento che ha chiuso una seduta con lo sport della seduta. E il gemello che
        // l'atleta non ha dichiarato conta per lo sport dichiarato (16/10, Luca: «trail running deve valere come una
        // corsa [...] allinea tutto»): «3 corse a settimana» prende i giorni e i km di trail, come il calendario dal 13/10.
        var doneBySport = weekProgress.since(userId, monday.atStartOfDay(zone).toInstant(), zone);
        java.util.Set<SportType> named = java.util.EnumSet.noneOf(SportType.class);
        declared.forEach(discipline -> named.add(discipline.sport()));

        List<DashboardSummary.DisciplineProgress> rows = new ArrayList<>();
        for (AthleteDiscipline discipline : declared) {
            var done = app.myono.repository.WeekProgressRepository.WeekTotals.forTarget(doneBySport,
                    discipline.sport(), named);
            // Sessions when they named a number of them, kilometres when they named a distance.
            // Both when they named both, because a runner who says "three runs, fifteen kilometres"
            // has said two things and the tile used to keep only one of them - the sessions, so the
            // distance vanished, and for a runner with no session count the whole sport did.
            if (discipline.weeklySessions() != null && discipline.weeklySessions() > 0) {
                rows.add(new DashboardSummary.DisciplineProgress(
                        discipline.sport(), DashboardSummary.DisciplineProgress.Unit.SESSIONS,
                        done == null ? 0 : done.days(), discipline.weeklySessions()));
            }
            if (discipline.weeklyKm() != null && discipline.weeklyKm().signum() > 0) {
                rows.add(new DashboardSummary.DisciplineProgress(
                        discipline.sport(), DashboardSummary.DisciplineProgress.Unit.KILOMETRES,
                        done == null ? 0 : done.distanceMeters() / 1000.0,
                        discipline.weeklyKm().doubleValue()));
            }
        }
        return new DashboardSummary.PlannedWeek(rows);
    }

    /**
     * Le sedute in calendario con i test che non ne hanno una, sport per sport (07/11): un test dei 5 km segnato per sabato è
     * una corsa in programma, e la settimana non è al 100% finché non si corre.
     */
    static List<app.myono.dto.PlannedWeekCount> withTheTests(List<app.myono.dto.PlannedWeekCount> sessions,
            List<app.myono.dto.PlannedWeekCount> tests) {
        if (tests == null || tests.isEmpty()) {
            return sessions;
        }
        java.util.Map<SportType, long[]> bySport = new java.util.LinkedHashMap<>();
        for (var list : List.of(sessions, tests)) {
            for (var count : list) {
                long[] sum = bySport.computeIfAbsent(count.sport(), sport -> new long[2]);
                sum[0] += count.total();
                sum[1] += count.done();
            }
        }
        return bySport.entrySet().stream()
                .map(entry -> new app.myono.dto.PlannedWeekCount(entry.getKey(), entry.getValue()[0], entry.getValue()[1]))
                .toList();
    }

    /**
     * La settimana del calendario: una riga per sport, in sedute, fatte su programmate.
     *
     * <p>Nell'ordine delle discipline dell'atleta (lo sport principale in testa, come per gli
     * obiettivi: la riga che si vede senza aprire niente non deve cambiare da un giorno all'altro), poi
     * gli altri sport, il piu' presente prima. Uno sport fatto e non in calendario ha la sua riga, «in
     * piu'» (05/10, 08/10), e alza la percentuale: le sedute in piu' sulle programmate, sopra la media.
     */
    private DashboardSummary.PlannedWeek calendarWeek(UUID userId, LocalDate monday, ZoneId zone,
            List<app.myono.dto.PlannedWeekCount> programmed) {
        List<String> order = disciplines.findForWeek(userId, monday).stream()
                .map(discipline -> discipline.sport().id())
                .toList();
        // E quello fatto fuori calendario conta come in piu' (Luca, 02/10: «Conta come in piu'»). Fino
        // ad allora una corsa non programmata non spostava niente - ne' la casella, ne' il tetto
        // dell'anello, ne' l'avviso «piu' del previsto», che con le sole sedute del calendario non
        // poteva piu' scattare. Per sport: il piu' grande fra le sedute chiuse e i giorni con un
        // allenamento di quello sport ({@code WeekProgressRepository.since}, che conta i giorni e ci mette
        // anche le sedute chiuse). Un giorno in piu' alza il conto; due sedute chiuse nello stesso
        // giorno restano due.
        // Normalizzato: «Run» e «running» sono la stessa corsa, e un giorno con tutte e due e' un giorno; un trail che ha chiuso
        // la corsa in programma conta come corsa (13/10, WeekProgressRepository.since).
        var trained = weekProgress.since(userId, monday.atStartOfDay(zone).toInstant(), zone);
        List<DashboardSummary.DisciplineProgress> rows = new ArrayList<>();
        java.util.Set<SportType> inCalendar = java.util.EnumSet.noneOf(SportType.class);
        programmed.stream().filter(count -> count.total() > 0).forEach(count -> inCalendar.add(count.sport()));
        // Il gemello che il calendario non ha conta per lo sport che ce l'ha (13/10, Luca: «Non considera il trail running
        // come corsa», con «0 / 3 Corsa» e «1 Trail running in più»): la corsa in calendario prende i giorni di trail, la
        // camminata quelli di trekking. Giorni uniti, non sommati: corsa e trail lo stesso lunedì sono un giorno.
        java.util.Set<SportType> absorbed = java.util.EnumSet.noneOf(SportType.class);
        for (var count : programmed) {
            if (count.total() <= 0) {
                continue;
            }
            SportType twin = count.sport().twin();
            if (twin != null && !inCalendar.contains(twin) && trained.get(twin) != null) {
                absorbed.add(twin);
            }
            var together = app.myono.repository.WeekProgressRepository.WeekTotals.forTarget(trained, count.sport(),
                    inCalendar);
            long done = Math.max(count.done(), together == null ? 0 : together.days());
            rows.add(new DashboardSummary.DisciplineProgress(count.sport(),
                    DashboardSummary.DisciplineProgress.Unit.SESSIONS, done, count.total()));
        }
        // E uno sport fatto che in calendario non c'e' entra lo stesso, come fatto in piu' (Luca, 05/10: «Cancellare
        // un'attivita' programmata non deve rendere invisibili le altre», e alla domanda: «Il fatto conta
        // sempre»). Fino ad allora restava fuori dalla media (02/10): con una camminata programmata e fatta la
        // casella diceva 33%, cancellata la seduta già superata diceva 0%, con i 16 km della giornata spariti.
        // Con zero sedute programmate, non fatte su fatte: dal 05/10 all'08/10 era una riga al 100%, e la
        // settimana non poteva passare il 100% (Luca, 08/10: «se faccio più del previsto supero il 100%»). La
        // percentuale del calendario e' la media degli sport in calendario piu' le sedute in piu' sulle programmate
        // (PlannedWeek.ratio, pooled).
        trained.forEach((sport, days) -> {
            if (!inCalendar.contains(sport) && !absorbed.contains(sport) && days.days() > 0) {
                rows.add(new DashboardSummary.DisciplineProgress(sport,
                        DashboardSummary.DisciplineProgress.Unit.SESSIONS, days.days(), 0));
            }
        });
        rows.sort(java.util.Comparator
                .comparingInt((DashboardSummary.DisciplineProgress row) -> {
                    int at = order.indexOf(row.sport().id());
                    return at < 0 ? Integer.MAX_VALUE : at;
                })
                .thenComparing(java.util.Comparator.comparingDouble(
                        DashboardSummary.DisciplineProgress::planned).reversed())
                .thenComparing(row -> row.sport().id()));
        return new DashboardSummary.PlannedWeek(rows, true);
    }


    /**
     * Drops an athlete's cached figures.
     *
     * <p>Called when their data changes - a completed import, a deleted activity - so the next
     * page load recomputes instead of showing numbers that no longer match the database. Dal 29/10 anche un check-up, la
     * notte e i passi dal telefono e un pasto: l'anello li sottrae ({@link Condition}), e senza l'anello restava fermo
     * fino a quindici minuti dopo il check-up appena salvato.
     */
    @Caching(evict = {
            @CacheEvict(value = "dashboardSummary", key = "#userId"),
            @CacheEvict(value = CacheConfig.YEAR_RECAP, key = "#userId"),
            @CacheEvict(value = CacheConfig.YEAR_RECAP_DUE, key = "#userId")})
    public void invalidate(UUID userId) {
        // The annotations do the work; the empty body is the clearest way to express it.
    }

    /**
     * Each declared discipline, per week, keyed by the week it belongs to: what the legend is made of.
     *
     * <p>They were the bars of the weekly volume chart, each its discipline's percentage of its own
     * target; the chart left the home on 28/09, and on 03/10 the heights and the percentages left too.
     *
     * <p>The colour index is the discipline's position in the athlete's own list, fixed for as long
     * as that list is, so running does not change colour between two weeks or two visits. Zero for
     * an athlete with a single discipline, which the stylesheet reads as "use the chosen accent".
     *
     * <p>Empty for an athlete who has declared fewer than two disciplines: there is nothing to tell
     * apart.
     */
    private Map<Instant, List<DashboardSummary.DisciplineBar>> disciplineBars(
            UUID userId, List<AthleteDiscipline> all, ZoneId zone) {

        // La disciplina scritta a mano (28/11, V261) non ha una barra sua: con lei chi corre e basta passava alle barre
        // per disciplina, e la barra «Altro» prendeva anche le attività importate che nessuno sport riconosce.
        List<AthleteDiscipline> declared = all.stream().filter(one -> one.sport() != SportType.OTHER).toList();
        if (declared.size() < 2) {
            return Map.of();
        }
        List<String> sportIds = declared.stream().map(discipline -> discipline.sport().id()).toList();
        var rows = activities.weeklyVolumesBySport(userId, VOLUME_WEEKS, zone, sportIds);
        if (rows.isEmpty()) {
            return Map.of();
        }

        Map<String, Integer> colourOf = coloursFor(declared);
        Map<Instant, List<DashboardSummary.DisciplineBar>> byWeek = new LinkedHashMap<>();
        for (var row : rows) {
            byWeek.computeIfAbsent(row.weekStart(), week -> new ArrayList<>())
                    .add(new DashboardSummary.DisciplineBar(
                            row.sportType(),
                            colourOf.getOrDefault(row.sportType(), 1)));
        }
        return byWeek;
    }

}
