package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.util.SlicedPurge;
import app.myono.dto.DashboardSummary;
import app.myono.model.SupportedLanguage;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserActivitySummaryRepository;

/**
 * The nightly batch (spec §2.3.3, §9.8).
 *
 * <p>Every night the coach reads each active athlete's record and, <b>if that record supports
 * one</b>, writes down a habit — "tends to miss about a third of the runs booked". Those
 * observations become memories, which is what makes the coach able to say something useful before
 * being asked.
 *
 * <p><b>Four halves of a record, not one.</b> It read training and only training, which is why the
 * complaint arrived as <i>"i coach non stanno più imparando dall'utente, il sistema non crea più note
 * ai automatiche"</i>: an athlete weighing in, filling in the check-up and logging meals every day
 * gave the batch nothing it was able to look at, and the coach's silence was mistaken — reasonably —
 * for the coach being broken. Now the weigh-ins ({@link WeightEvidence}), the daily check-up
 * ({@link CheckInEvidence}) and the food diary ({@link NutritionEvidence}) each count their own
 * facts, with their own thresholds, and are added to the training ones. The rule is unchanged and is
 * the whole point: every line is counted in Java from rows the athlete typed, and the model may only
 * put one of them into a sentence.
 *
 * <p>The conditional is the whole design and it was learned the hard way: this job used to ask for an
 * observation every night about every active athlete, from a list of weekly kilometres, and got one
 * every night whether or not there was anything to see. See {@link HabitEvidence} for what it cost.
 * Now the facts are counted first and most athletes, most weeks, produce nothing at all.
 *
 * <p>Doing it on a schedule rather than when a dashboard is opened costs at most one model call per
 * athlete per night, and only for those whose counted facts support an observation, at a
 * predictable hour with no users waiting. On demand would multiply that by however many times
 * someone refreshes a page.
 *
 * <p>Runs on a single instance. With more than one, two instances would generate duplicate
 * insights; that is the point at which a scheduler lock (ShedLock) becomes necessary — noted here
 * so it is not discovered in production.
 */
@Service
public class NightlyJobs {

    private static final Logger log = LoggerFactory.getLogger(NightlyJobs.class);

    /** Athletes who trained within this window are looked at. */
    private static final Duration ACTIVE_WINDOW = Duration.ofDays(7);

    /**
     * Whole past weeks the athlete's record is read over.
     *
     * <p>Four, because that is long enough for a habit to be one and short enough to still be about
     * the athlete of today. Not the volume chart's span: the running volume in the training half
     * comes from the dashboard summary, which carries the chart's eight weeks
     * ({@code DashboardService.VOLUME_WEEKS}); these four are the adherence, the check-ups and the
     * food diary. The weigh-ins keep a window of their own.
     */
    private static final int EVIDENCE_WEEKS = HabitEvidence.WEEKS;

    /**
     * The same span in days, for the halves of the record that are kept by the day.
     *
     * <p>Twenty-eight rather than "four weeks" because a check-up and a meal belong to an
     * athlete-local day, not to a week that starts on a Monday. Same month either way.
     */
    private static final int EVIDENCE_DAYS = 7 * EVIDENCE_WEEKS;

    /**
     * Rows read for the after-effects over {@link TrainingAfterEffects#WINDOW_DAYS}: six months at
     * four workouts a day. A guard against a runaway import, not the window (the window is the date).
     */
    private static final int MOST_WORKOUTS_FOR_AFTER_EFFECTS = 800;

    /**
     * Pause between model calls, to stay well inside the provider's rate limits. Nobody is
     * waiting, so there is no reason to rush.
     */
    private static final Duration PAUSE_BETWEEN_CALLS = Duration.ofSeconds(2);

    /** How much of the AI ledger is kept. Every cap is daily; this window is for billing questions. */
    static final Duration KEEP_AI_CALLS_FOR = Duration.ofDays(90);

    /**
     * Quanto si tiene il controllo del mattino (V183): un mese, perché il coach possa dire «la settimana scorsa ti avevo
     * proposto…» (docs/lavoro/SETTIMANA-ADATTIVA.md §5.2). Dopo non lo legge niente.
     */
    static final int KEEP_MORNING_CHECKS_FOR_DAYS = 30;

    private final UserActivitySummaryRepository activeUsers;
    private final DashboardService dashboard;
    private final PlannedSessionService planned;
    private final WeightLogService weight;
    private final DailyCheckInService checkIns;
    private final NutritionService nutrition;
    private final HealthSleepService sleep;
    private final HealthStepsService steps;
    private final MemoryService memory;
    private final CoachClient coach;
    private final ChatCompactionService compaction;
    private final AthleteLanguage language;
    private final HabitSentences sentences;
    private final TrainingHistoryService history;
    private final AthleteClock clock;
    private final AiCallRepository aiCalls;
    private final app.myono.repository.RememberedDeviceRepository rememberedDevices;
    /** Il controllo del mattino (V183): si tiene {@link #KEEP_MORNING_CHECKS_FOR_DAYS} giorni, poi se ne va. */
    private final app.myono.repository.MorningCheckRepository morningChecks;
    private final int rememberMeDays;

     /** Senza il collaboratore del 27/11, per le prove che costruiscono la classe a mano. */
    public NightlyJobs(
            UserActivitySummaryRepository activeUsers,
            DashboardService dashboard,
            PlannedSessionService planned,
            WeightLogService weight,
            DailyCheckInService checkIns,
            NutritionService nutrition,
            HealthSleepService sleep,
            HealthStepsService steps,
            MemoryService memory,
            CoachClient coach,
            ChatCompactionService compaction,
            AthleteLanguage language,
            HabitSentences sentences,
            TrainingHistoryService history,
            AthleteClock clock,
            AiCallRepository aiCalls,
            app.myono.repository.RememberedDeviceRepository rememberedDevices,
            app.myono.repository.MorningCheckRepository morningChecks,
            int rememberMeDays) {
        this(activeUsers, dashboard, planned, weight, checkIns, nutrition, sleep, steps, memory, coach, compaction, language, sentences, history, clock, aiCalls, rememberedDevices, morningChecks, rememberMeDays, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public NightlyJobs(
            UserActivitySummaryRepository activeUsers,
            DashboardService dashboard,
            PlannedSessionService planned,
            WeightLogService weight,
            DailyCheckInService checkIns,
            NutritionService nutrition,
            HealthSleepService sleep,
            HealthStepsService steps,
            MemoryService memory,
            CoachClient coach,
            ChatCompactionService compaction,
            AthleteLanguage language,
            HabitSentences sentences,
            TrainingHistoryService history,
            AthleteClock clock,
            AiCallRepository aiCalls,
            app.myono.repository.RememberedDeviceRepository rememberedDevices,
            app.myono.repository.MorningCheckRepository morningChecks,
            @org.springframework.beans.factory.annotation.Value("${app.security.remember-me-days:30}")
            int rememberMeDays, app.myono.repository.PainReportRepository passedPains) {        this.activeUsers = activeUsers;
        this.dashboard = dashboard;
        this.planned = planned;
        this.weight = weight;
        this.checkIns = checkIns;
        this.nutrition = nutrition;
        this.sleep = sleep;
        this.steps = steps;
        this.memory = memory;
        this.coach = coach;
        this.compaction = compaction;
        this.language = language;
        this.sentences = sentences;
        this.history = history;
        this.clock = clock;
        this.aiCalls = aiCalls;
        this.rememberedDevices = rememberedDevices;
        this.morningChecks = morningChecks;
        this.rememberMeDays = rememberMeDays;
        this.passedPains = passedPains;
    }

    /**
     * Forgets remembered devices nobody has used within the remember-me window.
     *
     * <p>The cookie stops being sent after thirty days; the row it pointed at did not stop existing,
     * and it carries the athlete's email and the last time each of their devices was seen. The same
     * number as the cookie's validity, read from the same property, so the table and the cookie
     * agree on what "thirty days" means. Security audit of September 2026, M-2.
     */
    @Scheduled(cron = "${app.security.remembered-devices-purge-cron:0 55 3 * * *}", zone = "Europe/Rome")
    public void purgeStaleRememberedDevices() {
        Instant cutoff = Instant.now().minus(Duration.ofDays(rememberMeDays));
        int gone = SlicedPurge.run(limit -> rememberedDevices.deleteUnusedBefore(cutoff, limit)).removed();
        if (gone > 0) {
            log.info("Purged {} remembered devices unused for {} days", gone, rememberMeDays);
        }
    }

    /**
     * Trims the AI ledger to the last {@link #KEEP_AI_CALLS_FOR}.
     *
     * <p>Why it has to exist: every billed call writes a row, and before every billed call the guard
     * counts the rows the whole platform wrote in the last 24 hours. Without pruning, that count
     * reads a table that only ever grows — the admission check gets slower for the life of the
     * deployment, and fastest-growing exactly when the user base grows. V65 adds the index that
     * makes the count cheap; this keeps the table from being the thing that undoes it.
     *
     * <p>Ninety days, and nothing reads a row nearly that old: every cap in the application is
     * daily. The window exists to answer a billing question after the fact, not to serve a feature.
     *
     * <p>Deleted in slices ({@link SlicedPurge}), each its own short statement, for as long as the
     * slices come back full and the night's budget lasts. One statement over a months-old backlog would be
     * a long transaction and a pile of WAL at the same hour as the other nightly work; slices of a
     * few thousand are invisible. When the budget runs out with rows still to go, the log says so -
     * that is the line that means the retention is no longer being kept.
     */
    @Scheduled(cron = "${app.ai.ledger-purge-cron:0 50 3 * * *}", zone = "Europe/Rome")
    public void purgeOldAiCalls() {
        Instant before = Instant.now().minus(KEEP_AI_CALLS_FOR);
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> aiCalls.deleteOlderThan(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} AI ledger rows older than {} days",
                    outcome.removed(), KEEP_AI_CALLS_FOR.toDays());
        }
        if (outcome.backlogLeft()) {
            log.warn("AI ledger purge stopped with rows older than {} days still there; it resumes "
                    + "tomorrow", KEEP_AI_CALLS_FOR.toDays());
        }
    }

    /** Quanti giorni si tiene un dolore detto passato (V256, 27/11): un mese, poi non corregge più niente in un prompt. */
    static final int KEEP_PASSED_PAINS_FOR_DAYS = 30;

    /**
     * I dolori detti passati (V256); null nelle prove che costruiscono la classe a mano, e allora non si pulisce. Dal
     * costruttore: con un setter SpotBugs lo segnalava (EI_EXPOSE_REP2), e l'eccezione approvata copre solo i costruttori.
     */
    private final app.myono.repository.PainReportRepository passedPains;

    /**
     * Toglie i dolori detti passati più vecchi di {@link #KEEP_PASSED_PAINS_FOR_DAYS} giorni (V256, 27/11), a fette come il
     * registro delle chiamate.
     */
    @Scheduled(cron = "${app.passed-pains.purge-cron:0 47 3 * * *}", zone = "Europe/Rome")
    public void purgePassedPains() {
        if (passedPains == null) {
            return;
        }
        Instant before = Instant.now().minus(java.time.Duration.ofDays(KEEP_PASSED_PAINS_FOR_DAYS));
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> passedPains.deletePassedBefore(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} passed pains older than {} days", outcome.removed(), KEEP_PASSED_PAINS_FOR_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("Passed pain purge stopped with rows older than {} days still there; it resumes tomorrow",
                    KEEP_PASSED_PAINS_FOR_DAYS);
        }
    }

    /** I telefoni delle notifiche fermi da più di tanti giorni se ne vanno (V258, 27/11): l'app non si apre da due mesi. */
    static final int KEEP_SILENT_PHONES_FOR_DAYS = 60;

    /** I telefoni delle notifiche (27/11); nullo nelle prove che costruiscono il lavoro a mano. */
    private app.myono.repository.PushDeviceRepository pushDevices;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPushDevices(app.myono.repository.PushDeviceRepository pushDevices) {
        this.pushDevices = pushDevices;
    }

    /**
     * Toglie i telefoni delle notifiche che non hanno aperto l'app da {@link #KEEP_SILENT_PHONES_FOR_DAYS} giorni (V258), a
     * fette: un telefono cambiato o un'app tolta non manda più niente, e il suo codice non resta per sempre.
     */
    @Scheduled(cron = "${app.push.purge-cron:0 49 3 * * *}", zone = "Europe/Rome")
    public void purgeSilentPhones() {
        if (pushDevices == null) {
            return;
        }
        Instant before = Instant.now().minus(java.time.Duration.ofDays(KEEP_SILENT_PHONES_FOR_DAYS));
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> pushDevices.forgetSilentSince(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} notification phones silent for {} days", outcome.removed(), KEEP_SILENT_PHONES_FOR_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("Notification phone purge stopped with rows still there; it resumes tomorrow");
        }
    }

    /**
     * Toglie i controlli del mattino più vecchi di {@link #KEEP_MORNING_CHECKS_FOR_DAYS} giorni (V183), a fette come il
     * registro delle chiamate: una riga per atleta al giorno, e niente li legge dopo un mese.
     */
    @Scheduled(cron = "${app.morning-check.purge-cron:0 45 3 * * *}", zone = "Europe/Rome")
    public void purgeOldMorningChecks() {
        java.time.LocalDate before = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome"))
                .minusDays(KEEP_MORNING_CHECKS_FOR_DAYS);
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> morningChecks.deleteOlderThan(before, limit));
        if (outcome.removed() > 0) {
            log.info("Purged {} morning checks older than {} days", outcome.removed(), KEEP_MORNING_CHECKS_FOR_DAYS);
        }
        if (outcome.backlogLeft()) {
            log.warn("Morning check purge stopped with rows older than {} days still there; it resumes tomorrow",
                    KEEP_MORNING_CHECKS_FOR_DAYS);
        }
    }

    /**
     * Replaces each athlete's oldest conversation with one note.
     *
     * <p>A separate job, half an hour after the insights, rather than more work inside that loop.
     * They touch different athletes — insights go to whoever trained this week, compaction to
     * whoever has talked a lot, and those are not the same people — and a failure in one has no
     * business stopping the other.
     *
     * <p>Bounded by construction: at most two model calls per athlete per night - the summary, and since 22/10 the merge
     * of the note it writes with an older one on the same subject ({@code NoteMerger}, the service lane) - and only for
     * those past the threshold, so on a quiet week this costs nothing at all. It said «at most one» until the review of
     * 22/10.
     */
    @Scheduled(cron = "${app.ai.compaction-cron:0 30 3 * * *}", zone = "Europe/Rome")
    public void compactOldConversations() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("Skipping chat compaction: no AI provider configured");
            return;
        }

        List<UUID> athletes = compaction.athletesNeedingCompaction();
        if (athletes.isEmpty()) {
            return;
        }
        log.info("Compacting chat history for {} athlete(s)", athletes.size());

        int compacted = 0;
        for (UUID athlete : athletes) {
            try {
                compacted += compaction.compact(client, athlete);
            } catch (RuntimeException e) {
                // One athlete's failure must not stop the batch; tomorrow tries again.
                log.warn("Chat compaction failed for user {}: {}", athlete, e.toString());
            }
            pause();
        }
        log.info("Chat compaction complete: {} message(s) replaced by notes", compacted);
    }

    /**
     * Writes one observation about each active athlete whose record supports one.
     *
     * <p><b>Every night at 03:00 Europe/Rome</b>, and it was weekly until now. Worth writing down
     * carefully, because going back to nightly is undoing a decision that was made for a real
     * failure: two near-identical <em>invented</em> notes turned up a day apart, because a habit was
     * being asked for every twenty-four hours from data that barely moves in twenty-four hours, and
     * moving to Monday made them stop.
     *
     * <p>What has changed is that neither half of that failure can happen the same way now. The
     * inventing was cured at the source rather than by asking less often — nothing is written
     * unless the facts have already been counted from the database ({@link HabitEvidence}) — and
     * since 03/10 the model is out of the job altogether: Java writes every habit the record
     * supports ({@link HabitSentences}), one row per key, replaces the row when the fact changes
     * and drops it when the record stops supporting it ({@code MemoryService.replaceHabits}).
     * Decided by Luca: <i>«le note devono diventare delle abitudini che il coach ha capito da te,
     * una derivata calcolata dai dati strutturati, e devono sempre entrare nel contesto dei prompt
     * [...] ogni tot devono essere messe in discussione se magari non sono più vere»</i>. The
     * night is how they are put in question: a habit the data no longer holds disappears.
     *
     * <p>Zero calls to the provider, so the night costs nothing whoever opens the app: counting is
     * a handful of bounded reads per athlete, and a sentence from {@code messages*.properties} is
     * free. Nightly rather than weekly because three of the four halves of the record move by the
     * day: a weigh-in, a check-up and a meal are daily acts, and an athlete who reports the same
     * calf for three weeks should not wait until Monday for the coach to have noticed.
     */
    @Scheduled(cron = "${app.ai.insight-cron}", zone = "Europe/Rome")
    public void generateHabitInsights() {
        Instant since = Instant.now().minus(ACTIVE_WINDOW);
        List<UUID> athletes = activeUsers.findEngagedSince(
                since, LocalDate.ofInstant(since, ZoneId.of("Europe/Rome")));
        log.info("Rewriting the habits of {} active athlete(s)", athletes.size());

        int written = 0;
        int dropped = 0;
        int withHabits = 0;
        for (UUID athlete : athletes) {
            // One athlete's night does not take down the others': until 03/10 the catch was per
            // athlete, in the method the rewrite replaced, and the rewrite had lost it (analisi di
            // sicurezza del 03/10) - one database hiccup, and everybody after kept yesterday's habits.
            try {
                HabitEvidence evidence = evidenceFor(athlete);
                SupportedLanguage tongue = language.of(athlete);
                // One row per key, in the order the halves counted them. Beyond the ceiling the rest
                // is not written, and the log says so: twenty habits is a report, not a person.
                java.util.Map<String, MemoryService.HabitText> habits = new java.util.LinkedHashMap<>();
                for (HabitFact fact : evidence.facts()) {
                    if (habits.size() >= MemoryService.MOST_HABITS_PER_ATHLETE) {
                        log.info("Athlete {} has more than {} habits tonight: the rest are not written",
                                athlete, MemoryService.MOST_HABITS_PER_ATHLETE);
                        break;
                    }
                    habits.putIfAbsent(fact.key(), new MemoryService.HabitText(
                            sentences.of(fact, tongue), sentences.detailOf(fact, tongue)));
                }
                // Always, even with nothing to say: an empty set is how yesterday's habits that the
                // record no longer supports are taken down.
                MemoryService.HabitsWritten result = memory.replaceHabits(athlete, habits);
                written += result.written();
                dropped += result.dropped();
                withHabits += habits.isEmpty() ? 0 : 1;
            } catch (RuntimeException e) {
                log.warn("Could not rewrite the habits of athlete {}: {}", athlete, e.toString());
            }
        }
        log.info("Habits complete: {} athlete(s) with habits, {} written or changed, {} dropped",
                withHabits, written, dropped);
    }

    /**
     * What this athlete's record actually supports, read from the database and nothing else.
     *
     * <p>Free — a handful of bounded reads and some counting. That it costs nothing is what lets it
     * be the gate in front of the model rather than a check on the model's answer.
     *
     * <p>Each half is read on its own and a failure in one loses only that half. An athlete whose
     * training summary will not load still has weigh-ins worth reading, and the alternative — one
     * try block around all four — means a broken chart silences the coach about somebody's sleep.
     */
    private HabitEvidence evidenceFor(UUID athlete) {
        // Safety first: what follows a way of training is the fact that changes what the coach
        // prescribes, and the one that must survive the ceiling on habits per athlete.
        return new HabitEvidence(safely(athlete, "after-effects", () -> afterEffectsFor(athlete)))
                .and(trainingEvidenceFor(athlete).facts())
                .and(safely(athlete, "weigh-ins", () -> weight.evidence(athlete)))
                .and(safely(athlete, "check-ups", () -> checkIns.evidence(athlete, EVIDENCE_DAYS)))
                .and(safely(athlete, "food diary", () -> nutrition.evidence(athlete, EVIDENCE_DAYS)))
                .and(safely(athlete, "phone", () -> phoneEvidenceFor(athlete)))
                .and(safely(athlete, "records", () -> recordEvidenceFor(athlete)));
    }

    /** The records and the results of tests and races, for the observations on them; null in the tests built by hand. */
    private HistoryAndRecordsService records;
    private app.myono.repository.AthleteResultRepository results;
    private app.myono.repository.AthleteEventRepository events;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setRecords(HistoryAndRecordsService records, app.myono.repository.AthleteResultRepository results,
            app.myono.repository.AthleteEventRepository events) {
        this.records = records;
        this.results = results;
        this.events = events;
    }

    /**
     * The tests and the races of the last six weeks against the record of their distance ({@link RecordEvidence}, 26/12):
     * the records read once, then each result with a time and a distance.
     */
    private List<HabitFact> recordEvidenceFor(UUID athlete) {
        if (records == null || results == null || events == null) {
            return List.of();
        }
        ZoneId zone = clock.zoneOf(athlete);
        LocalDate today = clock.today(athlete);
        java.util.Map<app.myono.model.RunDistance, HistoryAndRecordsService.Best> best = records.runRecords(athlete, zone);
        if (best.isEmpty()) {
            return List.of();
        }
        List<RecordEvidence.Timed> timed = new java.util.ArrayList<>();
        for (app.myono.model.AthleteResult one : results.timedRunsSince(athlete,
                today.minusDays(RecordEvidence.WINDOW_DAYS - 1L))) {
            app.myono.model.EventKind kind = one.getEventId() == null ? null : events.findByIdAndUserId(one.getEventId(), athlete)
                    .map(app.myono.model.AthleteEvent::getKind).orElse(null);
            if (kind != app.myono.model.EventKind.TEST && kind != app.myono.model.EventKind.RACE) {
                continue;
            }
            HistoryAndRecordsService.againstTheRecord(best, one.getDistanceMetres().doubleValue(), one.getDurationSeconds())
                    .ifPresent(against -> timed.add(new RecordEvidence.Timed(kind == app.myono.model.EventKind.RACE, against)));
        }
        return RecordEvidence.of(timed);
    }

    /**
     * Il sonno e i passi del telefono, in media sulle quattro settimane finite ieri (Luca, 22/10: <i>«media del sonno,
     * media passi»</i>). Solo con il consenso per il coach, nella query: l'abitudine finisce nelle note che il coach legge.
     */
    private List<HabitFact> phoneEvidenceFor(UUID athlete) {
        LocalDate today = clock.today(athlete);
        return PhoneEvidence.of(sleep.forTheHabits(athlete, today).orElse(null),
                steps.forTheHabits(athlete, today).orElse(null));
    }

    /**
     * What follows a way of training: two running days in a row, then a sore knee in the check-up
     * ({@link TrainingAfterEffects}). Workouts and check-ups over the same twelve weeks, read with the
     * athlete's own zone and today; the row ceiling is a guard against a runaway import, not the
     * window.
     */
    private List<HabitFact> afterEffectsFor(UUID athlete) {
        ZoneId zone = clock.zoneOf(athlete);
        LocalDate today = clock.today(athlete);
        return TrainingAfterEffects.of(
                history.since(athlete, today.minusDays(TrainingAfterEffects.WINDOW_DAYS - 1L), zone,
                        MOST_WORKOUTS_FOR_AFTER_EFFECTS),
                checkIns.lastDays(athlete, TrainingAfterEffects.WINDOW_DAYS),
                zone);
    }

    /** Planned-session adherence and running volume: the half this job started with. */
    private HabitEvidence trainingEvidenceFor(UUID athlete) {
        try {
            DashboardSummary summary = dashboard.summaryFor(athlete);
            if (!summary.hasData()) {
                return new HabitEvidence(List.of());
            }
            return HabitEvidence.of(
                    planned.adherence(athlete, EVIDENCE_WEEKS),
                    summary.weeklyVolumes().stream()
                            .map(DashboardSummary.WeeklyVolumePoint::distanceKm)
                            .toList());
        } catch (RuntimeException e) {
            log.warn("Could not read the record for athlete {}: {}", athlete, e.toString());
            return new HabitEvidence(List.of());
        }
    }

    /** One half of the record, or nothing at all if reading it threw. */
    private List<HabitFact> safely(UUID athlete, String half, Supplier<List<HabitFact>> read) {
        try {
            return read.get();
        } catch (RuntimeException e) {
            log.warn("Could not read the {} of athlete {}: {}", half, athlete, e.toString());
            return List.of();
        }
    }

    private void pause() {
        try {
            Thread.sleep(PAUSE_BETWEEN_CALLS);
        } catch (InterruptedException e) {
            // Shutdown while pausing: stop politely rather than swallowing the signal.
            Thread.currentThread().interrupt();
        }
    }
}
