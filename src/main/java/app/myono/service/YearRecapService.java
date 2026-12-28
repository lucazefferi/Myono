package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Period;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;

import app.myono.config.CacheConfig;
import app.myono.dto.AthleteNow;
import app.myono.dto.AthleteProfile;
import app.myono.dto.BeatenRecord;
import app.myono.dto.YearRecap;
import app.myono.model.RecordMeasure;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.TelemetryQueryRepository.HeartSeconds;
import app.myono.repository.YearRecapRepository;
import app.myono.repository.YearRecapRepository.RunRow;
import app.myono.repository.YearRecapRepository.SportRow;

/**
 * «Il tuo 2026» (27/12): when the year of an athlete is told, whether there is enough of it, and what it says.
 *
 * <p>Each number comes from where another page already takes it - the muscle map, the records page - so the recap
 * cannot contradict them. Nothing here reaches the model.
 *
 * <p>{@link #enough} and {@link #of} are kept in memory: call them from another bean, because a call from inside this class
 * skips the cache.
 */
@Service
public class YearRecapService {

    /** The recap is shown from here to {@link #LAST_DAY} included, across the new year. */
    static final MonthDay FIRST_DAY = MonthDay.of(12, 27);
    static final MonthDay LAST_DAY = MonthDay.of(1, 15);

    /** The workouts a year needs to be told: with fewer the stories are nearly empty. */
    static final int ENOUGH = 10;

    /** The workouts with a heart series the portrait needs: with fewer it would tell two or three outings as the year. */
    static final int ENOUGH_HEART = 5;

    /**
     * The years of heart series read at once, for the whole server. The card is on every Home from the same day: a few
     * readings of seconds each would take the connections every other page needs.
     */
    static final int HEART_READS_AT_ONCE = 2;

    /** The days a weekly average is made over, at least: one good week is not how much somebody trains. */
    static final int ENOUGH_DAYS = 28;

    static final int DISCIPLINES_SHOWN = 4;
    static final int DISTANCES_SHOWN = 4;
    static final int RECORDS_SHOWN = 4;

    private final Semaphore heartReads = new Semaphore(HEART_READS_AT_ONCE, true);
    private final YearRecapRepository year;
    private final TelemetryQueryRepository telemetry;
    private final HeartRateZoneCalculator heartRateZones;
    private final UserService users;
    private final MuscleWork muscles;
    private final HistoryAndRecordsService records;

    public YearRecapService(YearRecapRepository year, TelemetryQueryRepository telemetry, UserService users,
            HeartRateZoneCalculator heartRateZones, MuscleWork muscles, HistoryAndRecordsService records) {
        this.year = year;
        this.telemetry = telemetry;
        this.users = users;
        this.heartRateZones = heartRateZones;
        this.muscles = muscles;
        this.records = records;
    }

    /** The year told on this day of the athlete: in January the one before, and none outside the season. */
    public static OptionalInt yearToldOn(LocalDate today) {
        MonthDay day = MonthDay.from(today);
        if (!day.isAfter(LAST_DAY)) {
            return OptionalInt.of(today.getYear() - 1);
        }
        return day.isBefore(FIRST_DAY) ? OptionalInt.empty() : OptionalInt.of(today.getYear());
    }

    /**
     * Whether the year has enough workouts to be told. The Home asks at every opening of the season, so the answer is kept.
     * The key is the athlete alone, like that of {@link #of}: a season tells one year, and {@link #forget} drops both.
     */
    @Cacheable(value = CacheConfig.YEAR_RECAP_DUE, key = "#userId")
    public boolean enough(UUID userId, int toldYear, ZoneId zone) {
        return year.workoutsUpTo(userId, startOf(toldYear, zone), startOf(toldYear + 1, zone), ENOUGH) >= ENOUGH;
    }

    /**
     * The recap of the year told at this moment. Seconds of work for who has a watch, because of the heart series: kept in
     * memory. Not {@code sync}, which computes under the lock of the cache: {@link #forget} would wait for it with an import
     * open. Not in a transaction either, which would hold a connection all along.
     *
     * @throws java.util.NoSuchElementException outside the season: {@link #yearToldOn} is asked first
     */
    @Cacheable(value = CacheConfig.YEAR_RECAP, key = "#userId")
    public YearRecap of(UUID userId, AthleteNow now) {
        int told = yearToldOn(now.today()).orElseThrow();
        Instant from = startOf(told, now.zone());
        Instant to = startOf(told + 1, now.zone());
        AthleteProfile profile = users.getProfile(userId);
        Map<SportType, SportRow> sports = bySport(userId, from, to);
        LocalDate since = since(userId, told, now.zone());
        LocalDate last = lastDay(told, now.today());
        int elapsed = (int) ChronoUnit.DAYS.between(since, last) + 1;
        List<YearRecap.Discipline> disciplines = disciplines(sports);
        YearRecap.Totals totals = totals(userId, told, now, sports, elapsed, from, to);
        YearRecap.Portrait portrait = byHeart(userId, profile, from, to);
        return new YearRecap(told, profile.sex(), since, elapsed, months(userId, since, now.zone(), from, to),
                disciplines, distances(sports), longest(userId, now.zone(), from, to),
                gym(userId, sports.get(SportType.STRENGTH), profile, from, to),
                beaten(userId, now.zone(), told), totals,
                portrait == null ? AthletePortraits.ofSports(disciplines, totals, elapsed) : portrait,
                fitness(userId, told, last, now, profile));
    }

    /** Drops what is kept for this athlete: their workouts changed, or they erased them. */
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.YEAR_RECAP, key = "#userId"),
            @CacheEvict(value = CacheConfig.YEAR_RECAP_DUE, key = "#userId")})
    public void forget(UUID userId) {
        // The annotations do the work, as in DashboardService#invalidate.
    }

    private static Instant startOf(int year, ZoneId zone) {
        return LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant();
    }

    /** Who began on the way is not told the months before as empty, nor counted against their days (28/12, Luca). */
    private LocalDate since(UUID userId, int told, ZoneId zone) {
        LocalDate january = LocalDate.of(told, 1, 1);
        return year.firstWorkout(userId, zone).filter(january::isBefore).orElse(january);
    }

    private static LocalDate lastDay(int told, LocalDate today) {
        return today.getYear() == told ? today : LocalDate.of(told, 12, 31);
    }

    private List<YearRecap.Month> months(UUID userId, LocalDate since, ZoneId zone, Instant from, Instant to) {
        List<YearRecap.Month> months = new ArrayList<>();
        for (int month = since.getMonthValue(); month <= 12; month++) {
            months.add(new YearRecap.Month(month, 0, 0));
        }
        for (YearRecapRepository.MonthRow row : year.months(userId, zone, from, to)) {
            months.set(row.month() - since.getMonthValue(), new YearRecap.Month(row.month(), row.days(), row.workouts()));
        }
        return months;
    }

    /** The disciplines by the vocabulary of the application: two stored names of the same sport are one row. */
    private Map<SportType, SportRow> bySport(UUID userId, Instant from, Instant to) {
        Map<SportType, SportRow> sports = new EnumMap<>(SportType.class);
        for (SportRow row : year.bySport(userId, from, to)) {
            sports.merge(SportType.normalize(row.sport()), row, YearRecapService::together);
        }
        return sports;
    }

    private static SportRow together(SportRow one, SportRow other) {
        return new SportRow(one.sport(), one.workouts() + other.workouts(), one.metres() + other.metres(),
                one.seconds() + other.seconds(), one.timed() + other.timed());
    }

    /**
     * The slices of the pie, most trained first: past the fourth they are one. {@code OTHER} has no name of its own to show, so
     * it goes with them. The percents are rounded so that they add up to 100: the largest remainders take what is left.
     */
    static List<YearRecap.Discipline> disciplines(Map<SportType, SportRow> sports) {
        List<Map.Entry<SportType, Integer>> named = new ArrayList<>();
        int others = 0;
        int all = 0;
        for (Map.Entry<SportType, SportRow> sport : sports.entrySet()) {
            int workouts = sport.getValue().workouts();
            all += workouts;
            if (sport.getKey() == SportType.OTHER) {
                others += workouts;
            } else if (workouts > 0) {
                named.add(Map.entry(sport.getKey(), workouts));
            }
        }
        named.sort(Map.Entry.<SportType, Integer>comparingByValue().reversed());
        List<String> names = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (Map.Entry<SportType, Integer> sport : named) {
            if (names.size() < DISCIPLINES_SHOWN) {
                names.add(sport.getKey().name());
                counts.add(sport.getValue());
            } else {
                others += sport.getValue();
            }
        }
        if (others > 0) {
            names.add(null);
            counts.add(others);
        }
        int[] percents = percents(counts, all);
        List<YearRecap.Discipline> slices = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < names.size(); i++) {
            slices.add(new YearRecap.Discipline(names.get(i), counts.get(i), percents[i], start));
            start += percents[i];
        }
        return slices;
    }

    private static int[] percents(List<Integer> counts, int all) {
        int[] percents = new int[counts.size()];
        List<Integer> byRemainder = new ArrayList<>();
        int left = 100;
        for (int i = 0; i < percents.length; i++) {
            percents[i] = counts.get(i) * 100 / all;
            left -= percents[i];
            byRemainder.add(i);
        }
        byRemainder.sort(Comparator.comparingInt((Integer i) -> counts.get(i) * 100 % all).reversed());
        for (int i = 0; i < left && i < percents.length; i++) {
            percents[byRemainder.get(i)]++;
        }
        return percents;
    }

    /** The disciplines with kilometres, most first: past the fourth they are one row, so that the rows still add up. */
    private static List<YearRecap.Distance> distances(Map<SportType, SportRow> sports) {
        List<YearRecap.Distance> rows = new ArrayList<>();
        sports.forEach((sport, row) -> {
            if (sport.isDistanceBased() && row.metres() > 0) {
                rows.add(new YearRecap.Distance(sport.name(), row.metres(), 0));
            }
        });
        rows.sort(Comparator.comparingDouble(YearRecap.Distance::metres).reversed());
        if (rows.size() > DISTANCES_SHOWN) {
            List<YearRecap.Distance> others = rows.subList(DISTANCES_SHOWN, rows.size());
            double metres = others.stream().mapToDouble(YearRecap.Distance::metres).sum();
            others.clear();
            rows.add(new YearRecap.Distance(null, metres, 0));
        }
        double most = rows.stream().mapToDouble(YearRecap.Distance::metres).max().orElse(0);
        return rows.stream()
                .map(row -> new YearRecap.Distance(row.sport(), row.metres(), (int) Math.round(row.metres() * 100 / most)))
                .toList();
    }

    private YearRecap.Longest longest(UUID userId, ZoneId zone, Instant from, Instant to) {
        return year.longest(userId, zone, from, to)
                .map(row -> new YearRecap.Longest(SportType.normalize(row.sport()).name(), row.metres(), row.day()))
                .orElse(null);
    }

    /**
     * Two bases on purpose: the workouts and their minutes are all of them, one from a watch included; the kilos, the sets
     * and the muscles are of the ones logged in the app, and the record carries how many those are.
     */
    private YearRecap.Gym gym(UUID userId, SportRow strength, AthleteProfile profile, Instant from, Instant to) {
        if (strength == null) {
            return null;
        }
        MuscleWork.YearOfLifting lifting = muscles.ofAll(userId, year.gymSessions(userId, from, to), profile.weightKg(),
                profile.sex() == Sex.FEMALE);
        Integer averageMinutes = strength.timed() == 0 ? null
                : (int) Math.round(strength.seconds() / 60.0 / strength.timed());
        return new YearRecap.Gym(strength.workouts(), lifting.sessions(), lifting.kilos(), lifting.sets(), averageMinutes,
                lifting.muscles());
    }

    /**
     * The portrait by the zones, or null without enough heart rate. Each workout's zones are cut from the maximum its own page
     * uses, and a reading under the first zone is in the hours and in no share.
     */
    private YearRecap.Portrait byHeart(UUID userId, AthleteProfile profile, Instant from, Instant to) {
        int profileMaxHr = heartRateZones.profileMaxHeartRate(profile);
        List<HeartSeconds> rows = heartSeconds(userId, profileMaxHr, from, to);
        if (rows.isEmpty() || rows.getFirst().workouts() < ENOUGH_HEART) {
            return null;
        }
        double all = 0;
        double[] inZone = new double[heartRateZones.zoneBounds(profileMaxHr).length];
        for (HeartSeconds row : rows) {
            all += row.seconds();
            int zone = zoneOf(row.hr(), heartRateZones.zoneBounds(row.maxUsed()));
            if (zone > 0) {
                inZone[zone - 1] += row.seconds();
            }
        }
        List<Integer> minutes = Arrays.stream(inZone).mapToObj(seconds -> (int) Math.round(seconds / 60)).toList();
        int told = minutes.stream().mapToInt(Integer::intValue).sum();
        return told == 0 ? null
                : AthletePortraits.ofZones(Arrays.stream(percents(minutes, told)).boxed().toList(), Math.round(all / 3600));
    }

    /** Who waits for its turn holds no connection: there is no transaction around it. */
    private List<HeartSeconds> heartSeconds(UUID userId, int profileMaxHr, Instant from, Instant to) {
        heartReads.acquireUninterruptibly();
        try {
            return telemetry.heartSecondsBetween(userId, profileMaxHr, from, to);
        } finally {
            heartReads.release();
        }
    }

    /** The zone of a heart rate, or 0 below the first: unlike an average, a reading down there is in no zone. */
    private static int zoneOf(int hr, int[] floors) {
        int zone = 0;
        while (zone < floors.length && hr >= floors[zone]) {
            zone++;
        }
        return zone;
    }

    private YearRecap.Totals totals(UUID userId, int told, AthleteNow now, Map<SportType, SportRow> sports, int elapsed,
            Instant from, Instant to) {
        long seconds = sports.values().stream().mapToLong(SportRow::seconds).sum();
        LocalDate first = LocalDate.of(told, 1, 1);
        return new YearRecap.Totals(longestRow(year.weeks(userId, now.zone(), from, to)),
                year.races(userId, now.zone(), first, first.plusYears(1)), sports.size(),
                (int) (seconds / 60 * 7 / Math.max(elapsed, ENOUGH_DAYS)));
    }

    /** The longest row of Mondays seven days apart. */
    static int longestRow(List<LocalDate> mondays) {
        int longest = 0;
        int row = 0;
        LocalDate before = null;
        for (LocalDate monday : mondays) {
            row = before != null && before.plusWeeks(1).equals(monday) ? row + 1 : 1;
            longest = Math.max(longest, row);
            before = monday;
        }
        return longest;
    }

    /** The run which is worth most says it: the others were easier. The age is the one of the last day told. */
    private YearRecap.Fitness fitness(UUID userId, int told, LocalDate last, AthleteNow now, AthleteProfile profile) {
        if (profile.birthDate() == null || profile.sex() == null) {
            return null;
        }
        LocalDate first = LocalDate.of(told, 1, 1);
        RunRow best = null;
        double oxygen = 0;
        for (RunRow run : year.fastestRuns(userId, now.zone(), first, first.plusYears(1), FitnessAge.SHORTEST_METRES,
                FitnessAge.LONGEST_METRES)) {
            double worth = FitnessAge.oxygenOf(run.metres(), run.seconds());
            if (worth > oxygen) {
                oxygen = worth;
                best = run;
            }
        }
        int age = Period.between(profile.birthDate(), last).getYears();
        FitnessAge.Result result = best == null ? null : FitnessAge.of(oxygen, age, profile.sex());
        return result == null ? null : new YearRecap.Fitness(result.years(), age - result.years(), result.betterThan(),
                best.metres(), best.seconds());
    }

    private YearRecap.Records beaten(UUID userId, ZoneId zone, int told) {
        List<BeatenRecord> beaten = records.recordsBeaten(userId, zone, told);
        return new YearRecap.Records(beaten.size(), shown(beaten));
    }

    /**
     * At most four, two runs and two lifts: ordered by the gain alone, a year in the gym would hide every run. When one of
     * the two has fewer, the other fills the places. They keep the order they came in, the largest gain first.
     */
    static List<BeatenRecord> shown(List<BeatenRecord> beaten) {
        int runs = (int) beaten.stream().filter(YearRecapService::isRun).count();
        int lifts = beaten.size() - runs;
        int runsLeft = Math.min(runs, Math.max(RECORDS_SHOWN / 2, RECORDS_SHOWN - lifts));
        int liftsLeft = Math.min(lifts, RECORDS_SHOWN - runsLeft);
        List<BeatenRecord> shown = new ArrayList<>();
        for (BeatenRecord record : beaten) {
            if (isRun(record) && runsLeft > 0) {
                shown.add(record);
                runsLeft--;
            } else if (!isRun(record) && liftsLeft > 0) {
                shown.add(record);
                liftsLeft--;
            }
        }
        return shown;
    }

    private static boolean isRun(BeatenRecord record) {
        return record.row().measure() == RecordMeasure.TIME;
    }
}
