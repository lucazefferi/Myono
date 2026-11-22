package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.WeightChart;
import app.myono.dto.WeightTrend;
import app.myono.model.UserAccount;
import app.myono.model.WeightEntry;
import app.myono.model.WeightReminderSchedule;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.WeightEntryRepository;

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

    /**
     * How far back the coach's weight readings look. Long enough to show a direction, short enough to read. Fino al 22/11
     * era anche la finestra del grafico, che da allora ha i suoi periodi ({@link WeightChart.Range}): il nome è rimasto,
     * la finestra ora è solo del coach, e una scelta di periodo nella pagina non cambia quello che legge.
     */
    public static final int DAYS_ON_CHART = 120;

    /** The two spans the trend is stated over: a week smooths the noise, a month shows the drift. */
    static final int SHORT_SPAN_DAYS = 7;
    static final int LONG_SPAN_DAYS = 30;
    /** Sei mesi, per il riassunto lungo del coach ({@link LongMemory}): una riga, «in sei mesi -3,5 kg». */
    static final int SIX_MONTHS_DAYS = LongMemory.DAYS;

    /**
     * How many readings the coach reads at most: the newest, never every other one, because a list that quietly drops
     * every other Tuesday lies about when the drop happened. Era anche il tetto dei punti del grafico fino al 22/11.
     *
     * <p>Not private: the description of the coach's tool states this number and {@link #DAYS_ON_CHART}
     * ({@code AiCoachToolCatalog.getWeightHistory}, 04/10).
     */
    static final int MOST_POINTS = 40;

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
        // Prima di setScale: un numero dalla forma assurda costa secondi di calcolo (S-022).
        if (!app.myono.dto.Decimals.reasonable(weightKg)) {
            return "weight.error.range";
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

        // And the profile, so nothing that already reads it has to learn about the log. Requiring
        // and explicitly saving the account makes this one atomic contract: a weigh-in cannot be
        // accepted while leaving the profile on an older value.
        UserAccount account = users.findById(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Weight recorded for an account that no longer exists"));
        account.setWeightKg(rounded);
        users.save(account);

        log.info("Weight recorded for user {}", userId);
        return null;
    }

    /** The translated UI renders these stable enum values as weekday chips. */
    @Transactional(readOnly = true)
    public Set<DayOfWeek> reminderDays(UUID userId) {
        return WeightReminderSchedule.daysOf(
                requireAccount(userId).getWeightReminderDaysMask());
    }

    /** Replaces the athlete's whole weekly reminder preference; an empty set disables it. */
    @Transactional
    public void saveReminderDays(UUID userId, Set<DayOfWeek> days) {
        UserAccount account = requireAccount(userId);
        account.setWeightReminderDaysMask(WeightReminderSchedule.maskOf(days));
        users.save(account);
        log.info("Weight reminder schedule updated for user {}", userId);
    }

    /**
     * Whether Home should ask for today's weight.
     *
     * <p>The weekday must be selected and today's tenant-scoped row must have been updated during
     * the athlete's current local date. Reading the weight row's timestamp—not the account's—means
     * changing a name or another profile field cannot accidentally dismiss the reminder.
     */
    @Transactional(readOnly = true)
    public boolean reminderDue(UUID userId) {
        UserAccount account = requireAccount(userId);
        int mask = account.getWeightReminderDaysMask();
        if (mask == 0) {
            return false;
        }

        LocalDate today = clock.today(userId);
        if (!WeightReminderSchedule.includes(mask, today.getDayOfWeek())) {
            return false;
        }

        return entries.findByKeyUserIdAndKeyWeighedOn(userId, today)
                .map(entry -> {
                    Instant updatedAt = entry.getUpdatedAt();
                    return updatedAt == null
                            || !today.equals(updatedAt.atZone(clock.zoneOf(userId)).toLocalDate());
                })
                .orElse(true);
    }

    /**
     * Il grafico della pagina per un periodo (22/11: 30, 90, 180 giorni o tutto, con le medie e la fascia, {@link WeightChart}).
     * Legge le pesate da {@link WeightChart.Range#readFrom}: a 30 e 90 giorni anche i sei giorni prima, per la media del
     * primo giorno disegnato; per «Tutto» al più dieci anni. Una pesata al giorno, quindi al più 3.650 righe.
     */
    @Transactional(readOnly = true)
    public WeightChart history(UUID userId, WeightChart.Range range) {
        LocalDate today = clock.today(userId);
        List<WeightChart.Reading> readings = entries
                .findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(userId, range.readFrom(today))
                .stream().map(entry -> new WeightChart.Reading(entry.getWeighedOn(), entry.getWeightKg())).toList();
        return WeightChart.of(range, readings, targetOf(userId), today);
    }

    /**
     * The readings the coach reads: the last {@value #DAYS_ON_CHART} days, at most {@value #MOST_POINTS} of them, oldest
     * first (contesto del coach, passo 3). Il nome viene da quando erano anche quelle del grafico; dal 22/11 il grafico
     * legge le sue con {@link #history}.
     */
    @Transactional(readOnly = true)
    public List<WeightEntry> readingsOnChart(UUID userId) {
        List<WeightEntry> found =
                entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                        userId, clock.today(userId).minusDays(DAYS_ON_CHART));
        List<WeightEntry> newestFirst = found.size() > MOST_POINTS
                ? found.subList(0, MOST_POINTS) : found;

        List<WeightEntry> oldestFirst = new ArrayList<>(newestFirst);
        oldestFirst.sort(Comparator.comparing(WeightEntry::getWeighedOn));
        return oldestFirst;
    }

    /*
     * ---------- la storia del disegno ----------
     *
     * Erano colonne scalate fra la piu' leggera e la piu' pesante della finestra: con tre letture dentro mezzo chilo
     * disegnavano un crollo che non c'era ("non ha senso cosi'"). Poi un asse fisso, poi cinque chili sopra e sotto il
     * peso di oggi con una pesata per punto; dal 22/11 i periodi con le medie e la fascia, su un asse che si adatta ma
     * non scende sotto gli otto chili (WeightChart). Le cifre esatte - il peso, i due scarti, la distanza
     * dall'obiettivo - restano scritte sopra al disegno, e il dito dice quella di ogni punto.
     */

    /**
     * The latest reading and what it has done lately.
     *
     * <p>Both spans are measured against the <em>oldest reading at least that far back</em> rather
     * than against a reading on the day itself, which nobody has: somebody who weighs in on Sundays
     * has no entry seven days ago four times out of seven, and a trend that disappears unless you
     * weigh in on the right day is a trend nobody sees.
     */
    @Transactional(readOnly = true)
    /** The weigh-ins of the last six months, newest first: what {@code SixMonths} averages per month. */
    public List<WeightEntry> readingsOverSixMonths(UUID userId) {
        return entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                userId, clock.today(userId).minusDays(SIX_MONTHS_DAYS));
    }

    public WeightTrend trendFor(UUID userId) {
        LocalDate today = clock.today(userId);
        List<WeightEntry> newestFirst =
                entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                        userId, today.minusDays(SIX_MONTHS_DAYS * 2L));
        Optional<WeightEntry> latest = newestFirst.isEmpty()
                ? entries.findFirstByKeyUserIdOrderByKeyWeighedOnDesc(userId)
                : Optional.of(newestFirst.get(0));
        if (latest.isEmpty()) {
            return WeightTrend.none();
        }

        BigDecimal now = latest.get().getWeightKg();
        return new WeightTrend(latest.get().getWeighedOn(), now,
                changeOver(newestFirst, now, today, SHORT_SPAN_DAYS),
                changeOver(newestFirst, now, today, LONG_SPAN_DAYS),
                changeOver(newestFirst, now, today, SIX_MONTHS_DAYS),
                targetOf(userId), newestFirst.size());
    }

    /**
     * How much has been gained or lost over {@code days}: against the latest reading at least that
     * far back, and <b>not more than twice as far</b>.
     *
     * <p>Without the second bound "over 7 days" was measured against whatever came first before the
     * seventh day, in a sixty-day read: somebody who last weighed in seven weeks ago was told, on
     * the page and in the coach's prompt, what they had done "in the last 7 days" (scan S-077). Past
     * twice the span it is another trend, and saying nothing is the honest answer.
     */
    private static BigDecimal changeOver(List<WeightEntry> newestFirst, BigDecimal now,
            LocalDate today, int days) {
        LocalDate latestAllowed = today.minusDays(days);
        LocalDate oldestAllowed = today.minusDays(2L * days);
        return newestFirst.stream()
                .filter(entry -> !entry.getWeighedOn().isAfter(latestAllowed))
                .findFirst()
                .filter(entry -> !entry.getWeighedOn().isBefore(oldestAllowed))
                .map(entry -> now.subtract(entry.getWeightKg()))
                .orElse(null);
    }

    /**
     * The facts this athlete's weigh-ins support, for the nightly observation.
     *
     * <p>Here rather than in the batch because this service already owns the readings, the target
     * and the athlete's own idea of today. The counting itself is {@link WeightEvidence}, which
     * touches no database and can therefore be tested with a list of readings and a date.
     */
    @Transactional(readOnly = true)
    public List<HabitFact> evidence(UUID userId) {
        LocalDate today = clock.today(userId);
        return WeightEvidence.of(
                entries.findByKeyUserIdAndKeyWeighedOnGreaterThanEqualOrderByKeyWeighedOnDesc(
                        userId, today.minusDays(7L * WeightEvidence.MIN_WEEKS)),
                today,
                targetOf(userId));
    }

    private BigDecimal targetOf(UUID userId) {
        return users.findById(userId).map(UserAccount::getTargetWeightKg).orElse(null);
    }

    private UserAccount requireAccount(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Weight settings requested for an account that no longer exists"));
    }
}
