package app.myono.service;

import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivityDetail;
import app.myono.dto.RunningForm;
import app.myono.dto.ActivityLaps;
import app.myono.dto.ActivityFilter;
import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteProfile;
import app.myono.model.Activity;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.security.CurrentUser;

/**
 * Reads activities for the detail screen and for the coach's tools (RF-08).
 *
 * <p>Every method takes the athlete from {@link CurrentUser}, never an id from the request, and
 * asking for a workout that belongs to someone else produces the same "not found" as asking for
 * one that never existed (spec §7.6).
 */
@Service
public class ActivityQueryService {

    /** How many activities a coach's tool reads at most, from the newest or from the oldest. */
    public static final int MOST_ROWS = 20;

    private final ActivityQueryRepository activityQueries;
    private final TelemetryQueryRepository telemetryQueries;
    private final ActivityService activities;
    private final UserService users;
    private final HeartRateZoneCalculator heartRateZones;

    private final ActivityLapRepository laps;

    public ActivityQueryService(
            ActivityQueryRepository activityQueries,
            TelemetryQueryRepository telemetryQueries,
            ActivityService activities,
            UserService users,
            HeartRateZoneCalculator heartRateZones,
            ActivityLapRepository laps) {
        this.laps = laps;
        this.activityQueries = activityQueries;
        this.telemetryQueries = telemetryQueries;
        this.activities = activities;
        this.users = users;
        this.heartRateZones = heartRateZones;
    }

    /**
     * The athlete's newest activities, at most {@link #MOST_ROWS}.
     *
     * <p>Una lista e non piu' una pagina: l'unico elenco che aveva un paginatore, dei filtri e un
     * numero di pagina era la schermata "attivita'", che non c'e' piu' - lo storico legge le due
     * tabelle da se'. Quello che resta sono i due letto&#8203;ri del coach, che chiedono "le ultime" e
     * guardano solo le righe; il numero di pagina, sempre zero, se n'e' andato (scan, giro 3).
     */
    @Transactional(readOnly = true)
    public List<ActivitySummary> newest(UUID userId, ActivityFilter filter) {
        return activityQueries.findNewest(userId, filter, MOST_ROWS);
    }

    /**
     * The athlete's newest activities in the filter, at most {@code limit} and never more than {@link #MOST_ROWS}: the
     * end of a period, for the coach's questions about how it went lately (28/11).
     */
    @Transactional(readOnly = true)
    public List<ActivitySummary> newest(UUID userId, ActivityFilter filter, int limit) {
        return activityQueries.findNewest(userId, filter, Math.max(1, Math.min(limit, MOST_ROWS)));
    }

    /**
     * The athlete's oldest activities in the filter, at most {@code limit} and never more than
     * {@link #MOST_ROWS}: the first ones on record when the filter has no start.
     */
    @Transactional(readOnly = true)
    public List<ActivitySummary> oldest(UUID userId, ActivityFilter filter, int limit) {
        return activityQueries.findOldest(userId, filter, Math.max(1, Math.min(limit, MOST_ROWS)));
    }

    /** The newest activities that recorded a heart rate, a cadence, a power or a climb; see the repository. */
    @Transactional(readOnly = true)
    public List<ActivitySummary> newestMeasured(UUID userId, int limit) {
        return activityQueries.findNewestMeasured(userId, Math.max(1, Math.min(limit, MOST_ROWS)));
    }

    /** Each discipline's month in the figures the charts show, from {@code from}; see the repository. */
    @Transactional(readOnly = true)
    public List<ActivityQueryRepository.MonthFigures> monthlyFigures(UUID userId, Instant from,
            java.time.ZoneId zone) {
        return activityQueries.monthlyFigures(userId, from, zone);
    }

    /** The first workout on record of each discipline; see the repository. */
    @Transactional(readOnly = true)
    public List<ActivityQueryRepository.FirstOnRecord> firstOnRecord(UUID userId) {
        return activityQueries.firstOnRecord(userId);
    }

    /** Every workout between two instants, one row per discipline; see the repository. */
    @Transactional(readOnly = true)
    public List<ActivityQueryRepository.SportPeriod> periodBySport(UUID userId, Instant from, Instant to) {
        return activityQueries.periodBySport(userId, from, to);
    }

    /**
     * La dinamica di corsa di un allenamento, in media (14/10): oscillazione, rapporto verticale, tempo di contatto.
     * {@link RunningForm#NONE} quando non c'e'. A parte da {@link #detail}, che ha sette chiamanti e ventuno campi.
     */
    @Transactional(readOnly = true)
    public RunningForm runningForm(UUID activityId, UUID userId) {
        Activity activity = activities.requireOwned(activityId, userId);
        return new RunningForm(activity.getAvgVerticalOscillationMm(), activity.getAvgVerticalRatio(),
                activity.getAvgGroundContactMs());
    }

    /**
     * Le tre misure della corsa di alcuni allenamenti, in una query sola: per le righe che legge il coach (15/10).
     */
    @Transactional(readOnly = true)
    public Map<UUID, RunningForm> runningForms(UUID userId, Collection<UUID> activityIds) {
        return activityQueries.runningForms(userId, activityIds);
    }

    /**
     * L'interno di un allenamento per il coach (15/10, {@link WorkoutStretches}): le zone, le tre misure della corsa
     * e le serie secondo per secondo che servono ai tratti, intere e non sfoltite come per il grafico. Una query per
     * serie: lo strumento lo chiede per gli allenamenti di un giorno, non per un elenco.
     *
     * @throws app.myono.exception.NotFoundException when the activity is not the athlete's
     */
    @Transactional(readOnly = true)
    public WorkoutStretches.Inside inside(UUID activityId, UUID userId) {
        Activity activity = activities.requireOwned(activityId, userId);
        Map<app.myono.model.TelemetryMetric, List<TelemetryQueryRepository.Sample>> series = new LinkedHashMap<>();
        for (app.myono.model.TelemetryMetric metric : WorkoutStretches.READ) {
            List<TelemetryQueryRepository.Sample> samples = telemetryQueries.readSeries(activityId, userId, metric);
            if (samples.stream().anyMatch(sample -> sample.value() != null)) {
                series.put(metric, samples);
            }
        }
        return new WorkoutStretches.Inside(activity.getSportType(), activity.getWorkSeconds(),
                zonesFor(activity, userId),
                new RunningForm(activity.getAvgVerticalOscillationMm(), activity.getAvgVerticalRatio(),
                        activity.getAvgGroundContactMs()),
                telemetryQueries.isEstimate(activityId, userId), series);
    }

    /**
     * Full detail of one workout, including its heart-rate zone distribution and, when it is one, the
     * athlete's record it holds.
     *
     * @throws app.myono.exception.NotFoundException when the activity does not exist or belongs
     *     to another athlete
     */
    @Transactional(readOnly = true)
    public ActivityDetail detail(UUID activityId, UUID userId) {
        Activity activity = activities.requireOwned(activityId, userId);
        return new ActivityDetail(
                activity.getId(),
                activity.getStartTime(),
                activity.getSportType(),
                // Il nome, dalla riga che il controllo di proprieta' ha gia' caricato: nessuna query.
                activity.getTitle(),
                // Il tempo di lavoro, non il trascorso con le pause (ActivityTime).
                activity.getWorkSeconds(),
                toDouble(activity.getDistanceMeters()),
                toDouble(activity.getAvgPaceSecondsPerKm()),
                toInt(activity.getAvgHr()),
                toInt(activity.getAvgPowerWatts()),
                toInt(activity.getMaxPowerWatts()),
                toInt(activity.getAvgCadence()),
                zonesFor(activity, userId),
                activity.getRecordedWorkSeconds(),
                activity.getEffectiveTimeSeconds() != null,
                // Il record, deciso sull'account intero dalla stessa query dello storico e della
                // cartolina (al massimo quattro righe): una query in piu' per pagina, non per riga. Il
                // record e' un fatto del posto di questa corsa fra tutte le altre, non della sua riga.
                activityQueries.personalBests(userId).get(activity.getId()),
                toInt(activity.getMaxHr()),
                activity.getCalories(),
                // Una stima quando l'ha calcolata l'applicazione: scritto a mano, o finito qui (S-068, la stessa regola
                // del monitor dell'energia) - e nessun dispositivo si è unito: un orologio unito a una riga fatta qui la
                // lascia IN_APP, con le sue calorie (revisione del 15/11).
                activities.caloriesMeasured(userId, activity),
                toDouble(activity.getElevationGainMeters()));
    }

    /**
     * Computes the zone distribution for one activity.
     *
     * <p>The athlete's declared maximum wins over the age estimate; if the session itself peaked
     * higher than either, that peak is used, because a measurement beats a formula.
     */
    private List<app.myono.dto.HeartRateZone> zonesFor(Activity activity, UUID userId) {
        AthleteProfile profile = users.getProfile(userId);
        Integer maxHr = profile.effectiveMaxHr();
        if (maxHr == null) {
            maxHr = heartRateZones.estimateMaxHeartRate(profile.birthDate());
        }
        if (activity.getMaxHr() != null && activity.getMaxHr() > maxHr) {
            maxHr = (int) activity.getMaxHr();
        }

        int[] seconds = telemetryQueries.secondsPerHeartRateZone(
                activity.getId(), userId, heartRateZones.zoneBounds(maxHr));
        return heartRateZones.toZones(seconds, maxHr);
    }

    private Double toDouble(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    private Integer toInt(Short value) {
        return value == null ? null : value.intValue();
    }

    /**
     * The laps of one of this athlete's workouts, as the page reads them: empty for one with none,
     * and for one that is not theirs - the athlete is in the query ({@link ActivityLapRepository}).
     */
    @Transactional(readOnly = true)
    public ActivityLaps laps(UUID activityId, UUID userId) {
        return new ActivityLaps(laps.find(activityId, userId));
    }

    /**
     * I lap di più allenamenti dell'atleta, per il coach ({@link LapsForTheCoach}): una query sola, e
     * l'atleta è nella query. Un allenamento senza lap non c'è nella mappa.
     */
    @Transactional(readOnly = true)
    public Map<UUID, ActivityLaps> lapsOf(UUID userId, Collection<UUID> activityIds) {
        Map<UUID, ActivityLaps> result = new LinkedHashMap<>();
        laps.findAll(userId, activityIds).forEach((id, rows) -> result.put(id, new ActivityLaps(rows)));
        return result;
    }
}
