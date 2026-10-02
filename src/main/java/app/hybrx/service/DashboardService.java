package app.hybrx.service;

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
import java.util.Objects;
import java.util.UUID;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.ActivityFilter;
import app.hybrx.dto.ActivitySummary;
import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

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

    /** Weeks of history in the volume chart (spec RF-09). */
    private static final int VOLUME_WEEKS = 8;

    /** Recent sessions listed under the widgets. */
    private static final int RECENT_ACTIVITIES = 5;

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

    /** How many sessions the per-session chart draws, and how far back it looks for the sport. */
    private static final int SESSION_BARS = 8;
    private static final int SESSION_BAR_DAYS = 90;

    /** How many fluo bar colours the stylesheet defines. See ".vol-c1" and friends in app.css. */
    private static final int COLOUR_VARIANTS = 7;

    private final ActivityQueryRepository activities;
    private final UserDisciplineRepository disciplines;
    private final PlannedSessionRepository calendar;
    private final AthleteClock clock;

    /** I giorni allenati per sport, normalizzati e uniti: per contare quello fatto fuori calendario. */
    private final app.hybrx.repository.WeekProgressRepository weekProgress;

    public DashboardService(ActivityQueryRepository activities,
            UserDisciplineRepository disciplines, PlannedSessionRepository calendar, AthleteClock clock,
            app.hybrx.repository.WeekProgressRepository weekProgress) {
        this.activities = activities;
        this.weekProgress = weekProgress;
        this.disciplines = disciplines;
        this.calendar = calendar;
        this.clock = clock;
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

        // One zone for the whole card: the weeks are grouped in it and the labels are printed in
        // it. Read once rather than per row - it is a profile lookup, and the bars would otherwise
        // do one each.
        ZoneId weekZone = clock.zoneOf(userId);
        // Only the sports the athlete set a kilometre target for. The bar is compared against that
        // target, so anything else in it is a figure measured against a yardstick it does not
        // belong to - which is how 14 km of running plus a 1.5 km walk came to read 16 against a
        // 12 km running goal.
        // Read once and reused three times below: the sports whose distance counts, the bars to
        // draw, and the target each bar is measured against.
        List<AthleteDiscipline> declared = disciplines.findFor(userId);
        List<String> countedSports = declared.stream()
                .filter(discipline -> discipline.weeklyKm() != null)
                .map(discipline -> discipline.sport().id())
                .toList();
        var weeks = activities.weeklyVolumes(userId, VOLUME_WEEKS, weekZone, countedSports);
        // Bars are scaled against the busiest week shown, so the shape reads the same whether the
        // athlete covers 10 km or 100 km a week.
        double busiestWeekMeters = weeks.stream()
                .mapToDouble(ActivityQueryRepository.WeeklyVolume::distanceMeters)
                .max()
                .orElse(0);

        DashboardSummary.VolumeBasis basis = volumeBasis(userId, weeks);

        // The target is part of the scale, not something drawn on top of it. The chart now carries a
        // line at the weekly goal, and scaled to the busiest week alone that line would sit above the
        // top of the chart for exactly the athlete who most needs to see it - the one who has not
        // reached the goal in eight weeks. Including it also stops the chart rescaling itself: a 60%
        // week stays a 60%-high bar instead of filling the box because it happened to be the best.
        double targetMeters = basis.fromTarget() ? basis.weeklyKm() * 1000 : 0;
        double volumeScale = Math.max(busiestWeekMeters, targetMeters);

        Map<Instant, List<DashboardSummary.DisciplineBar>> perDiscipline =
                disciplineBars(userId, declared, weekZone);

        List<DashboardSummary.WeeklyVolumePoint> volumes = weeks.stream()
                .map(week -> new DashboardSummary.WeeklyVolumePoint(
                        // In the athlete's zone, like the grouping that produced it. Printed in
                        // UTC, a week starting at Rome's Monday midnight rendered as the Sunday.
                        WEEK_LABEL.format(week.weekStart().atZone(weekZone)),
                        week.distanceMeters() / 1000.0,
                        week.sessions(),
                        volumeScale > 0 ? week.distanceMeters() * 100.0 / volumeScale : 0,
                        basis.exists()
                                ? (int) Math.round(week.distanceMeters() / 10.0 / basis.weeklyKm())
                                : null,
                        perDiscipline.getOrDefault(week.weekStart(), List.of())))
                .toList();

        var recent = activities.findNewest(userId, ActivityFilter.none(), RECENT_ACTIVITIES);

        return new DashboardSummary(acute, ratio, volumes, basis, recent,
                lastSevenDays(userId, weekZone, coloursFor(declared)), plannedWeek(userId));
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
     * <p>Read by the weekly chart's split bars and by the amounts under each day. A card that gave the
     * gym a different colour from the card beneath it would be two legends for one athlete, and the
     * one under the weekly chart is the only one there is room to print.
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
     * non mi alleno rimane vuoto o scrivi riposo". The weekly bars answer "how has the month gone"; a
     * week of days answers "what have I done", which is the question an athlete asks on a Thursday
     * evening, and neither answers the other.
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
        for (ActivitySummary activity : recent) {
            LocalDate day = activity.startTime().atZone(zone).toLocalDate();
            if (day.isBefore(from) || day.isAfter(today)) {
                continue;
            }
            SportType sport = SportType.normalize(activity.sportType());
            byDay.computeIfAbsent(day, key -> new ArrayList<>())
                    .add(new DashboardSummary.DayEntry(
                            sport.name().toLowerCase(Locale.ROOT), amountOf(activity, sport),
                            colourOf.getOrDefault(sport.id(), 0)));
            int minutes = activity.durationSeconds() == null ? 0 : activity.durationSeconds() / 60;
            effortByDay.merge(day,
                    minutes * WorkoutEnergyEstimate.metFor(sport).doubleValue(), Double::sum);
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
     * 100% e l'avviso «piu' del previsto» torna a poter scattare.
     */
    private DashboardSummary.PlannedWeek plannedWeek(UUID userId) {
        ZoneId zone = clock.zoneOf(userId);
        LocalDate monday = LocalDate.now(zone).with(DayOfWeek.MONDAY);

        var programmed = calendar.countBySportBetween(userId, monday, monday.plusDays(6));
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

        var doneBySport = activities.weekTotalsBySportSince(
                userId, monday.atStartOfDay(zone).toInstant(), zone);

        List<DashboardSummary.DisciplineProgress> rows = new ArrayList<>();
        for (AthleteDiscipline discipline : declared) {
            var done = doneBySport.get(discipline.sport().id());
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
     * La settimana del calendario: una riga per sport, in sedute, fatte su programmate.
     *
     * <p>Nell'ordine delle discipline dell'atleta (lo sport principale in testa, come per gli
     * obiettivi: la riga che si vede senza aprire niente non deve cambiare da un giorno all'altro), poi
     * gli altri sport del calendario, il piu' presente prima.
     */
    private DashboardSummary.PlannedWeek calendarWeek(UUID userId, LocalDate monday, ZoneId zone,
            List<app.hybrx.dto.PlannedWeekCount> programmed) {
        List<String> order = disciplines.findForWeek(userId, monday).stream()
                .map(discipline -> discipline.sport().id())
                .toList();
        // E quello fatto fuori calendario conta come in piu' (Luca, 02/10: «Conta come in piu'»). Fino
        // ad allora una corsa non programmata non spostava niente - ne' la casella, ne' il tetto
        // dell'anello, ne' l'avviso «piu' del previsto», che con le sole sedute del calendario non
        // poteva piu' scattare. Per sport: il piu' grande fra le sedute chiuse e i giorni con un
        // allenamento di quello sport ({@code WeekProgressRepository.since}, che conta i giorni e ci mette
        // anche le sedute chiuse). Un giorno in piu' alza il conto; due sedute chiuse nello stesso
        // giorno restano due. Uno sport che in calendario non c'e' non ha una riga: resta fuori dalla
        // percentuale, e il coach lo vede nell'elenco degli allenamenti.
        // Normalizzato: «Run» e «TrailRun» sono la stessa corsa, e un giorno con tutte e due e' un giorno.
        var trained = weekProgress.since(userId, monday.atStartOfDay(zone).toInstant(), zone);
        return new DashboardSummary.PlannedWeek(programmed.stream()
                .filter(count -> count.total() > 0)
                .sorted(java.util.Comparator
                        .comparingInt((app.hybrx.dto.PlannedWeekCount count) -> {
                            int at = order.indexOf(count.sport().id());
                            return at < 0 ? Integer.MAX_VALUE : at;
                        })
                        .thenComparing(java.util.Comparator.comparingLong(
                                app.hybrx.dto.PlannedWeekCount::total).reversed())
                        .thenComparing(count -> count.sport().id()))
                .map(count -> {
                    var days = trained.get(count.sport());
                    long done = Math.max(count.done(), days == null ? 0 : days.days());
                    return new DashboardSummary.DisciplineProgress(count.sport(),
                            DashboardSummary.DisciplineProgress.Unit.SESSIONS, done, count.total());
                })
                .toList());
    }

    /**
     * Drops an athlete's cached figures.
     *
     * <p>Called when their data changes - a completed import, a deleted activity - so the next
     * page load recomputes instead of showing numbers that no longer match the database.
     */
    @CacheEvict(value = "dashboardSummary", key = "#userId")
    public void invalidate(UUID userId) {
        // The annotation does the work; the empty body is the clearest way to express it.
    }

    /**
     * A bar per declared discipline, per week, keyed by the week it belongs to.
     *
     * <p>Requested as running beside lifting rather than one total. The height cannot be the raw
     * amount - kilometres beside minutes is a chart about nothing, which is why this card used to
     * show a single sport - so each bar is its discipline's percentage of <em>its own</em> weekly
     * target, and the absolute figure goes underneath in the unit that discipline is counted in.
     *
     * <p>Scaled against the tallest bar on the whole chart rather than per week, so the same
     * percentage is the same height everywhere: a week where running hit 60% and one where it hit
     * 120% have to look different, and rescaling each week would flatten both to full height.
     *
     * <p>The colour index is the discipline's position in the athlete's own list, fixed for as long
     * as that list is, so running does not change colour between two weeks or two visits. Zero for
     * an athlete with a single discipline, which the stylesheet reads as "use the chosen accent".
     *
     * <p>Empty for an athlete who has declared no discipline: there is nothing to split, and the
     * single-total bars are what they see.
     */
    private Map<Instant, List<DashboardSummary.DisciplineBar>> disciplineBars(
            UUID userId, List<AthleteDiscipline> declared, ZoneId zone) {

        if (declared.size() < 2) {
            // One discipline is what the total bars already show, and splitting it would draw the
            // same chart twice. The request was to compare disciplines with each other.
            return Map.of();
        }
        List<String> sportIds = declared.stream().map(discipline -> discipline.sport().id()).toList();
        var rows = activities.weeklyVolumesBySport(userId, VOLUME_WEEKS, zone, sportIds);
        if (rows.isEmpty()) {
            return Map.of();
        }

        Map<String, AthleteDiscipline> bySport = new HashMap<>();
        Map<String, Integer> colourOf = coloursFor(declared);
        for (AthleteDiscipline discipline : declared) {
            bySport.put(discipline.sport().id(), discipline);
        }

        // Every bar's standing first, so the tallest is known before any height is worked out.
        Map<ActivityQueryRepository.SportWeek, Integer> standing = new LinkedHashMap<>();
        for (var row : rows) {
            standing.put(row, percentOfTarget(bySport.get(row.sportType()), row));
        }
        double tallest = standing.values().stream()
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .max()
                .orElse(0);

        Map<Instant, List<DashboardSummary.DisciplineBar>> byWeek = new LinkedHashMap<>();
        standing.forEach((row, percent) -> {
            AthleteDiscipline discipline = bySport.get(row.sportType());
            boolean byDistance = discipline != null && discipline.weeklyKm() != null;
            // 100 is in the scale whether or not anybody reached it, for the same reason as the
            // total chart above: the target line is drawn at 100% and has to be somewhere the chart
            // can show it. It also means a bar's height says the same thing every week - 100% is the
            // line, 50% is half of it - instead of meaning "compared with my best week".
            double scale = Math.max(tallest, 100);
            double height = percent == null ? 0 : percent * 100.0 / scale;
            byWeek.computeIfAbsent(row.weekStart(), week -> new ArrayList<>())
                    .add(new DashboardSummary.DisciplineBar(
                            row.sportType(),
                            byDistance,
                            row.distanceMeters() / 1000.0,
                            row.sessions(),
                            percent,
                            height,
                            colourOf.getOrDefault(row.sportType(), 1)));
        });
        return byWeek;
    }

    /**
     * One discipline's week against its own target, or null when it has not set one.
     *
     * <p>Kilometres where a distance target exists, sessions where the target is a count. A
     * discipline with no target at all gets no bar height and no percentage - drawing it against a
     * denominator we invented would be the same fault as the volume total measuring a walk against
     * a running goal.
     */
    private static Integer percentOfTarget(
            AthleteDiscipline discipline, ActivityQueryRepository.SportWeek week) {

        if (discipline == null) {
            return null;
        }
        if (discipline.weeklyKm() != null && discipline.weeklyKm().doubleValue() > 0) {
            return (int) Math.round(week.distanceMeters() / 10.0 / discipline.weeklyKm().doubleValue());
        }
        if (discipline.weeklySessions() != null && discipline.weeklySessions() > 0) {
            // Days, not rows: two walks on one Monday are one day of the target (scan, giro 3, S-167).
            return (int) Math.round(week.days() * 100.0 / discipline.weeklySessions());
        }
        return null;
    }

    /**
     * What this athlete's weeks are measured against.
     *
     * <p>Their declared weekly distance target when they set one — that is what they are aiming at,
     * so it is the honest denominator for "how did this week go". Only the distance sports carry
     * one; a target of three gym sessions is not kilometres and cannot be added to any.
     *
     * <p>Otherwise the median of their completed weeks. The median rather than the mean because one
     * enormous week or one week off would drag an average enough to make every other week's
     * percentage wrong, and the current week is excluded because it is still happening — comparing
     * Tuesday against a full week says nothing useful.
     *
     * @return a basis, possibly with a zero distance when there is neither a target nor a history
     */
    private DashboardSummary.VolumeBasis volumeBasis(
            UUID userId, List<ActivityQueryRepository.WeeklyVolume> weeks) {

        double declared = disciplines.findFor(userId).stream()
                .filter(discipline -> discipline.weeklyKm() != null)
                .mapToDouble(discipline -> discipline.weeklyKm().doubleValue())
                .sum();
        if (declared > 0) {
            return new DashboardSummary.VolumeBasis(declared, true);
        }

        double[] completed = weeks.stream()
                .limit(Math.max(0, weeks.size() - 1))
                .mapToDouble(week -> week.distanceMeters() / 1000.0)
                .sorted()
                .toArray();
        if (completed.length == 0) {
            return new DashboardSummary.VolumeBasis(0, false);
        }
        double median = completed.length % 2 == 1
                ? completed[completed.length / 2]
                : (completed[completed.length / 2 - 1] + completed[completed.length / 2]) / 2;
        return new DashboardSummary.VolumeBasis(median, false);
    }

    /**
     * The last handful of sessions in the athlete's main sport, as bars.
     *
     * <p>Reuses {@link DashboardSummary.WeeklyVolumePoint} because the two charts are drawn by the
     * same markup and differ only in what one bar means. It carries no effort percentage: a target
     * is a weekly quantity and dividing it by a session would be a number with no meaning.
     *
     * <p>Not part of the cached summary: it is one indexed query, and keeping it out means the
     * summary's shape does not change for a view most visits never open.
     */
    public List<DashboardSummary.WeeklyVolumePoint> recentSessionVolumes(UUID userId) {
        var sessions = activities.recentSessionDistances(userId, SESSION_BARS, SESSION_BAR_DAYS);
        double furthest = sessions.stream()
                .mapToDouble(ActivityQueryRepository.SessionDistance::distanceMeters)
                .max().orElse(0);
        // Newest first from the database so the LIMIT lands on the right end; drawn oldest first,
        // like the weekly chart beside it, so time runs the same way in both.
        // The athlete's day, like the weekly chart beside it: in UTC a run at half past midnight in
        // Rome carried the day before (scan, giro 3, S-165).
        ZoneId zone = clock.zoneOf(userId);
        List<DashboardSummary.WeeklyVolumePoint> bars = new ArrayList<>();
        for (var session : sessions) {
            bars.add(0, new DashboardSummary.WeeklyVolumePoint(
                    WEEK_LABEL.format(session.startedAt().atZone(zone)),
                    session.distanceMeters() / 1000.0,
                    1,
                    furthest > 0 ? session.distanceMeters() * 100.0 / furthest : 0,
                    null,
                    // One bar per session, never split by discipline: this view is already one
                    // discipline's sessions, so splitting it again would mean nothing.
                    List.of()));
        }
        return bars;
    }

}
