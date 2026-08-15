package app.koraei.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.WeightTrend;
import app.koraei.model.UserAccount;
import app.koraei.model.WeightEntry;
import app.koraei.repository.UserAccountRepository;
import app.koraei.repository.WeightEntryRepository;

/**
 * Weighing in, and what the readings add up to.
 *
 * <p>"Peso e ricomposizione" was on Davide's list and the half he chose was the tracking. The
 * profile held one number, overwritten each time it changed, which answers "what do you weigh" and
 * throws away the only question worth asking: is it moving, which way, and how fast. A single
 * reading is also the one an athlete argues with — 400 g up after a salty dinner means nothing, and
 * an application that shows it alone invites exactly that reading.
 *
 * <p>So a weigh-in writes two things: the row that builds the history, and the profile column that
 * every existing formula reads. Not a cache — {@code users.weight_kg} keeps its own meaning, "what
 * they weigh now", and stays correct for the calorie targets and the energy estimates without any of
 * them learning about this table.
 *
 * <p>Nothing here calls a model. A weight is a number the athlete typed, and the trend is
 * subtraction.
 */
@Service
public class WeightLogService {

    private static final Logger log = LoggerFactory.getLogger(WeightLogService.class);

    /** How far back the chart looks. Long enough to show a direction, short enough to read. */
    public static final int DAYS_ON_CHART = 120;

    /** The two spans the trend is stated over: a week smooths the noise, a month shows the drift. */
    static final int SHORT_SPAN_DAYS = 7;
    static final int LONG_SPAN_DAYS = 30;

    /**
     * How many readings the chart draws at most.
     *
     * <p>Somebody who weighs in every morning has 120 of them in the window, which on a 390px screen
     * is a column two pixels wide. Past this many the oldest are dropped rather than thinned: the
     * recent weeks are what the athlete is looking at, and a chart that quietly drops every other
     * Tuesday is a chart that lies about when the drop happened.
     */
    private static final int MOST_POINTS = 40;

    private final WeightEntryRepository entries;
    private final UserAccountRepository users;
    private final AthleteClock clock;

    public WeightLogService(WeightEntryRepository entries, UserAccountRepository users,
            AthleteClock clock) {
        this.entries = entries;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Records what the athlete weighs today, replacing today's reading if there is one.
     *
     * @param weightKg what they typed
     * @return null when it was recorded, or a message key explaining why it was not
     */
    @Transactional
    public String record(UUID userId, BigDecimal weightKg) {
        if (weightKg == null) {
            return "weight.error.missing";
        }
        BigDecimal rounded = weightKg.setScale(2, RoundingMode.HALF_UP);
        if (rounded.compareTo(WeightEntry.MIN_KG) < 0 || rounded.compareTo(WeightEntry.MAX_KG) > 0) {
            return "weight.error.range";
        }

        LocalDate today = clock.today(userId);
        // Upsert rather than insert: two weigh-ins before breakfast are one morning, and the second
        // is a correction of the first. See the migration for why the day is the identity here.
        entries.findByKeyUserIdAndKeyWeighedOn(userId, today)
                .ifPresentOrElse(entry -> entry.reweigh(rounded),
                        () -> entries.save(new WeightEntry(userId, today, rounded)));

        // And the profile, so nothing that already reads it has to learn about the log.
        users.findById(userId).ifPresent(account -> account.setWeightKg(rounded));

        log.info("Weight recorded for user {}", userId);
        return null;
    }

    /** Every reading in the chart's window, oldest first, capped so the columns stay readable. */
    @Transactional(readOnly = true)
    public List<WeightTrend.Point> history(UUID userId) {
        List<WeightEntry> found =
                entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                        userId, clock.today(userId).minusDays(DAYS_ON_CHART));
        List<WeightEntry> newestFirst = found.size() > MOST_POINTS
                ? found.subList(0, MOST_POINTS) : found;

        List<WeightEntry> oldestFirst = new ArrayList<>(newestFirst);
        oldestFirst.sort(Comparator.comparing(WeightEntry::getWeighedOn));
        return toPoints(oldestFirst);
    }

    /**
     * The readings turned into columns.
     *
     * <p>The height is the reading's place between the lightest and the heaviest in the window, not
     * its share of an axis starting at zero. A weight chart drawn from zero is four months of
     * near-identical columns — everything an adult weighs is within a few per cent of everything else
     * they weigh — which is a chart that hides the only thing it was drawn to show. The two ends are
     * labelled on the card so the scale is stated rather than implied.
     */
    private static List<WeightTrend.Point> toPoints(List<WeightEntry> oldestFirst) {
        if (oldestFirst.isEmpty()) {
            return List.of();
        }
        BigDecimal lightest = oldestFirst.stream().map(WeightEntry::getWeightKg)
                .min(BigDecimal::compareTo).orElseThrow();
        BigDecimal heaviest = oldestFirst.stream().map(WeightEntry::getWeightKg)
                .max(BigDecimal::compareTo).orElseThrow();
        double span = heaviest.subtract(lightest).doubleValue();

        List<WeightTrend.Point> points = new ArrayList<>();
        for (WeightEntry entry : oldestFirst) {
            // A flat run of identical weights would divide by zero. Half height for all of them,
            // which is the honest drawing of "nothing changed" - a full or empty bar would suggest
            // a direction that is not there.
            double height = span <= 0 ? 50
                    : 15 + 85 * (entry.getWeightKg().subtract(lightest).doubleValue() / span);
            points.add(new WeightTrend.Point(entry.getWeighedOn(), entry.getWeightKg(), height));
        }
        return points;
    }

    /**
     * The latest reading and what it has done lately.
     *
     * <p>Both spans are measured against the <em>oldest reading at least that far back</em> rather
     * than against a reading on the day itself, which nobody has: somebody who weighs in on Sundays
     * has no entry seven days ago four times out of seven, and a trend that disappears unless you
     * weigh in on the right day is a trend nobody sees.
     */
    @Transactional(readOnly = true)
    public WeightTrend trendFor(UUID userId) {
        LocalDate today = clock.today(userId);
        List<WeightEntry> newestFirst =
                entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                        userId, today.minusDays(LONG_SPAN_DAYS * 2L));
        Optional<WeightEntry> latest = newestFirst.isEmpty()
                ? entries.findFirstByKeyUserIdOrderByKeyWeighedOnDesc(userId)
                : Optional.of(newestFirst.get(0));
        if (latest.isEmpty()) {
            return WeightTrend.none();
        }

        BigDecimal now = latest.get().getWeightKg();
        return new WeightTrend(latest.get().getWeighedOn(), now,
                changeSince(newestFirst, now, today.minusDays(SHORT_SPAN_DAYS)),
                changeSince(newestFirst, now, today.minusDays(LONG_SPAN_DAYS)),
                targetOf(userId), newestFirst.size());
    }

    /** How much has been gained or lost since the last reading on or before {@code when}. */
    private static BigDecimal changeSince(List<WeightEntry> newestFirst, BigDecimal now,
            LocalDate when) {
        return newestFirst.stream()
                .filter(entry -> !entry.getWeighedOn().isAfter(when))
                .findFirst()
                .map(entry -> now.subtract(entry.getWeightKg()))
                .orElse(null);
    }

    private BigDecimal targetOf(UUID userId) {
        return users.findById(userId).map(UserAccount::getTargetWeightKg).orElse(null);
    }
}
