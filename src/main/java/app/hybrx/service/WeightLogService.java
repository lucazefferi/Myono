package app.hybrx.service;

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

import app.hybrx.dto.WeightChart;
import app.hybrx.dto.WeightTrend;
import app.hybrx.model.UserAccount;
import app.hybrx.model.WeightEntry;
import app.hybrx.model.WeightReminderSchedule;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.WeightEntryRepository;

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
    /** Sei mesi, per il riassunto lungo del coach ({@link LongMemory}): una riga, «in sei mesi -3,5 kg». */
    static final int SIX_MONTHS_DAYS = LongMemory.DAYS;

    /**
     * How many readings the chart draws at most.
     *
     * <p>Somebody who weighs in every morning has 120 of them in the window, which on a 390px screen
     * is a column two pixels wide. Past this many the oldest are dropped rather than thinned: the
     * recent weeks are what the athlete is looking at, and a chart that quietly drops every other
     * Tuesday is a chart that lies about when the drop happened.
     *
     * <p>Not private: the coach reads these same readings, and the description of its tool states
     * this number and {@link #DAYS_ON_CHART} ({@code AiCoachToolCatalog.getWeightHistory}, 04/10).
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
        if (!app.hybrx.dto.Decimals.reasonable(weightKg)) {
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

    /** Every reading in the chart's window, oldest first, capped so the dots stay readable. */
    @Transactional(readOnly = true)
    public WeightChart history(UUID userId) {
        List<WeightEntry> oldestFirst = readingsOnChart(userId);
        return WeightChart.of(
                oldestFirst.stream().map(WeightEntry::getWeighedOn).toList(),
                oldestFirst.stream().map(WeightEntry::getWeightKg).toList(),
                targetOf(userId));
    }

    /**
     * The readings the chart draws: the last {@value #DAYS_ON_CHART} days, at most
     * {@value #MOST_POINTS} of them, oldest first. The coach reads the same ones (contesto del
     * coach, passo 3), so the page and the answer talk about the same weigh-ins.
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
     * ---------- rimosso: le colonne scalate fra la piu' leggera e la piu' pesante ----------
     *
     * Ogni barra era alta quanto il posto della sua lettura fra la minima e la massima della
     * finestra. E' un grafico difendibile - un asse da zero schiaccerebbe quattro mesi di pesate in
     * quattro mesi di colonne identiche - ma qui era quello sbagliato: con tre letture dentro mezzo
     * chilo disegnava una colonna piena, una un po' piu' alta e un mozzicone, cioe' un crollo che
     * non c'e' stato. Detto guardandolo: "non ha senso cosi'".
     *
     * Adesso l'asse e' fisso da 0 a 100 con una riga ogni 20, e la geometria la calcola
     * WeightChart. Le cifre esatte - il peso, i due scarti, la distanza dall'obiettivo - stanno
     * scritte sopra al disegno: il disegno serve a dire "fermo", "sale" o "scende" senza mentire
     * sulla misura.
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
