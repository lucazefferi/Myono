package app.myono.service;

import app.myono.dto.Cadence;
import app.myono.dto.HealthSeriesUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.ParsedSample;
import app.myono.event.ActivityChangedEvent;
import app.myono.model.Activity;
import app.myono.model.PhoneRead;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.TelemetryQueryRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Il battito secondo per secondo degli allenamenti del telefono (05/12, Luca: <i>«Battito e grafici da Salute strada
 * A»</i>). Fino ad allora dal telefono arrivava solo il riepilogo, e la pagina di un allenamento di Salute o di Health
 * Connect non aveva né il grafico del battito né le zone.
 *
 * <p>Due passi, perché un riepilogo e la sua serie non stanno insieme nei 64 KiB di un invio: il server dice, rispondendo
 * a un lotto di riepiloghi, quali allenamenti aspettano ancora una serie ({@link #wanted}), e il telefono manda il battito
 * di quelli, uno per richiesta ({@link #save}). Così il telefono non rilegge a ogni apertura trenta giorni di campioni che
 * qui si butterebbero: vince la prima serie arrivata ({@link TelemetryIntake}), e un allenamento che l'ha già non la chiede.
 *
 * <p>La serie va sull'allenamento che la pagina mostra: quello a cui l'osservazione del telefono appartiene, che dopo una
 * fusione ({@code DuplicateWorkoutMerge}) è la riga sopravvissuta - spesso la registrazione dal vivo di Myono - e non una
 * riga del telefono che non c'è più.
 */
@Service
public class HealthSeriesService {

    private static final Logger log = LoggerFactory.getLogger(HealthSeriesService.class);

    /**
     * Quanti allenamenti di un lotto chiedono il battito, i più recenti. Ogni serie è una lettura del telefono e una
     * richiesta (sotto il tetto di {@code HealthRequestFilter.WORKOUTS_PER_MINUTE}, che le conta con i lotti): tre
     * per lettura bastano per l'allenamento appena fatto, e gli altri arrivano alle aperture dopo.
     */
    public static final int MOST_ASKED = 3;

    /** A value held this long is a chunk of the phone's store, not a reading ({@link #madeOfChunks}). */
    static final int CHUNK_SECONDS = 60;

    private final ActivitySourceRepository sources;
    private final ActivityRepository activities;
    private final HealthConsentRepository consents;
    private final TelemetryIntake intake;
    private final TelemetryQueryRepository telemetry;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;

    public HealthSeriesService(ActivitySourceRepository sources, ActivityRepository activities,
            HealthConsentRepository consents, TelemetryIntake intake, TelemetryQueryRepository telemetry,
            TrainingLoadCalculator trainingLoad, UserService users, ApplicationEventPublisher events) {
        this.sources = sources;
        this.activities = activities;
        this.consents = consents;
        this.intake = intake;
        this.telemetry = telemetry;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
    }

    /**
     * Gli id degli allenamenti di un lotto appena salvato di cui il server vuole la serie: arrivati su un allenamento senza
     * una serie misurata, i più recenti per primi, al più {@link #MOST_ASKED}. Dove sono arrivati lo dice il salvataggio
     * ({@link HealthWorkoutService.Saved#landedOn}), non le osservazioni: una seconda app dello stesso telefono unita a un
     * allenamento non ne ha una sua, e la corsa di Garmin unita a una corsa di Myono non si chiedeva mai (13/12). Le due app
     * di un allenamento si chiedono tutte e due: la prima serie che arriva resta, e quella che non ha niente lo dice. Una
     * query per il lotto. Il registro dice quante ne chiede.
     */
    @Transactional(readOnly = true)
    public List<String> wanted(UUID userId, HealthWorkoutUpload upload, Map<String, HealthWorkoutService.Landed> landedOn) {
        if (landedOn == null || landedOn.isEmpty()) {
            log.info("Phone series for user {} from {}: none asked, no workout of the upload landed", userId,
                    upload.provider());
            return List.of();
        }
        Set<UUID> wanting = intake.wantingSeries(userId,
                landedOn.values().stream().map(HealthWorkoutService.Landed::activityId).distinct().toList());
        List<String> result = new ArrayList<>();
        upload.workouts().stream()
                .sorted(Comparator.comparing(HealthWorkoutUpload.Workout::endTime).reversed())
                .forEach(workout -> {
                    var landed = landedOn.get(workout.externalId());
                    if (result.size() < MOST_ASKED && landed != null && wanting.contains(landed.activityId())) {
                        result.add(workout.externalId());
                    }
                });
        log.info("Phone series for user {} from {}: {} asked, {} of {} workouts still without a series", userId,
                upload.provider(), result.size(), wanting.size(), landedOn.size());
        return result;
    }

    /**
     * The series of a phone workout (heart rate, speed, cadence, power, height, running dynamics: whatever the device
     * wrote to the phone's store), on the workout that holds it, through the door of every series. A read that found
     * nothing is written to the log and stops there.
     *
     * <p>Lo stesso cancello dei riepiloghi: la lettura spenta in «I tuoi consensi» non scrive niente, e il consenso è
     * quello tenuto dal server, letto qui ({@code readUnderConsent}). L'allenamento lo trova l'id del telefono fra le
     * osservazioni di questo atleta, o dove la lettura l'ha visto arrivare, e deve stare nella finestra del biglietto: un id di un altro atleta, o uno mai
     * arrivato, non trova niente. Gli istanti sono l'inizio del riepilogo più i secondi mandati, e {@link
     * TelemetryIntake#accept} tiene quelli dentro all'allenamento che la pagina mostra.
     */
    @Transactional
    public TelemetryIntake.Outcome save(UUID userId, HealthSeriesUpload upload, HealthWorkoutWindow window) {
        return save(userId, upload, window, null);
    }

    /**
     * As above, with where the server saw this workout land in the same read ({@code landed}, from the session): the only
     * way to find a second app of the phone folded into a workout, which has no observation of its own (13/12). The
     * observation wins where there is one; the workout is still looked up by this athlete's id.
     */
    @Transactional
    public TelemetryIntake.Outcome save(UUID userId, HealthSeriesUpload upload, HealthWorkoutWindow window,
            HealthWorkoutService.Landed landed) {
        if (consents.isOff(userId, PhoneRead.WORKOUTS)) {
            log.info("Phone series for user {} from {}: not written (the reading is off)", userId, upload.provider());
            return TelemetryIntake.Outcome.NOTHING_USABLE;
        }
        if (!consents.readUnderConsent(userId, HealthConsentRepository.WORKOUTS, Instant.now())) {
            throw new NoHealthConsent();
        }
        var seen = sources.findObserved(userId, upload.provider(), List.of(upload.externalId()))
                .get(upload.externalId());
        UUID activityId = seen != null ? seen.activityId() : landed == null ? null : landed.activityId();
        Activity activity = activityId == null ? null : activities.findByIdAndUserId(activityId, userId).orElse(null);
        Instant start = seen != null ? seen.activity().startTime() : landed == null ? null : landed.startTime();
        if (activity == null || start == null || start.isBefore(window.start()) || start.isAfter(window.end())) {
            log.info("Phone series for user {} from {}: no workout of this athlete in the read to put it on",
                    userId, upload.provider());
            return TelemetryIntake.Outcome.NOTHING_USABLE;
        }
        if (upload.failed() != null) {
            log.info("Phone series on activity {} for user {} from {}: the phone could not read it ({})",
                    activity.getId(), userId, upload.provider(), upload.failed());
            return TelemetryIntake.Outcome.NOTHING_USABLE;
        }
        List<String> found = upload.found();
        if (upload.offsets().isEmpty() || found.isEmpty()) {
            log.info("Phone series on activity {} for user {} from {}: the phone found nothing in its store",
                    activity.getId(), userId, upload.provider());
            return TelemetryIntake.Outcome.NOTHING_USABLE;
        }
        HealthSeriesUpload measured = withoutChunks(upload);
        if (measured != upload) {
            log.info("Phone series on activity {} for user {} from {}: dropped as chunks of minutes, not readings ({})",
                    activity.getId(), userId, upload.provider(), String.join(", ", chunked(upload)));
        }
        SportType sport = SportType.normalize(activity.getSportType());
        List<ParsedSample> samples = new ArrayList<>(measured.offsets().size());
        for (int i = 0; i < upload.offsets().size(); i++) {
            samples.add(sampleAt(measured, i, start.plusSeconds(measured.offsets().get(i)), sport));
        }
        TelemetryIntake.Result taken = intake.acceptFromThePhone(userId, activity.getId(), activity.getStartTime(),
                activity.getDurationSeconds(), samples);
        log.info("Phone series on activity {} for user {} from {}: {} ({} readings; found {})", activity.getId(),
                userId, upload.provider(), taken.outcome(), taken.written(), String.join(", ", found));
        if (taken.outcome() != TelemetryIntake.Outcome.NOTHING_USABLE) {
            heartFromTheSeries(userId, activity);
        }
        return taken.outcome();
    }

    /**
     * A phone workout whose summary has no heart rate takes its average, peak and load from its series (21/12). Garmin
     * Connect writes the heart rate to the phone's store as readings, not on the workout: the page showed no average, and
     * the condition and the coach read an interval run by its average pace, recoveries included, as an easy one.
     * The load uses the same maximum as {@code HealthWorkoutService}: the profile's, or the session's peak when higher.
     */
    void heartFromTheSeries(UUID userId, Activity activity) {
        if (activity.getAvgHr() != null) {
            return;
        }
        var heart = telemetry.heartOf(activity.getId(), userId).orElse(null);
        if (heart == null) {
            return;
        }
        activity.setAvgHr((short) heart.average());
        if (activity.getMaxHr() == null) {
            activity.setMaxHr((short) heart.highest());
        }
        if (activity.getTrainingLoad() == null) {
            Integer maxHr = users.getProfile(userId).effectiveMaxHr();
            if (maxHr == null || activity.getMaxHr() > maxHr) {
                maxHr = (int) activity.getMaxHr();
            }
            Double load = trainingLoad.calculate(activity.getRecordedWorkSeconds(), heart.average(), maxHr, null);
            if (load != null) {
                activity.setTrainingLoad(BigDecimal.valueOf(load).setScale(1, RoundingMode.HALF_UP));
            }
        }
        activities.save(activity);
        events.publishEvent(new ActivityChangedEvent(userId, activity.getId()));
        log.info("Phone series on activity {} for user {}: heart rate taken from the series", activity.getId(), userId);
    }

    /**
     * The upload with the series that are chunks spread over the readings turned into one point per chunk (13/12, 17/12):
     * Garmin Connect writes distance and steps to the phone's store in blocks of minutes, and the phone shares each block
     * evenly over its seconds, so speed, cadence and power come out as flat steps. Spread over the seconds they are a number
     * made up (13/12); the block's own value, once in its middle, is what the watch measured, and the chart draws a line
     * through those points (Luca, 17/12: «Niente screen li importava automaticamente fino a ieri l'altro»).
     */
    static HealthSeriesUpload withoutChunks(HealthSeriesUpload upload) {
        List<String> chunked = chunked(upload);
        if (chunked.isEmpty()) {
            return upload;
        }
        return new HealthSeriesUpload(upload.ticket(), upload.consent(), upload.provider(), upload.externalId(),
                upload.offsets(), upload.heartRate(),
                chunked.contains("speed") ? blockMiddles(upload.offsets(), upload.speed()) : upload.speed(),
                chunked.contains("cadence") ? blockMiddles(upload.offsets(), upload.cadence()) : upload.cadence(),
                chunked.contains("power") ? blockMiddles(upload.offsets(), upload.power()) : upload.power(),
                upload.altitude(), upload.distance(), upload.groundContact(), upload.verticalOscillation(),
                upload.strideLength(), upload.failed());
    }

    /**
     * A series of chunks as one value per chunk, at the reading in the middle of its stretch; every other place empty. A run
     * of the same value is a chunk (the tolerance of {@link #madeOfChunks}).
     */
    static <T extends Number> List<T> blockMiddles(List<Integer> offsets, List<T> values) {
        List<T> out = new ArrayList<>(java.util.Collections.nCopies(values.size(), (T) null));
        List<Integer> read = new ArrayList<>();
        for (int i = 0; i < values.size() && i < offsets.size(); i++) {
            if (values.get(i) != null) {
                read.add(i);
            }
        }
        int from = 0;
        while (from < read.size()) {
            double value = values.get(read.get(from)).doubleValue();
            int to = from;
            while (to + 1 < read.size() && same(value, values.get(read.get(to + 1)).doubleValue())) {
                to++;
            }
            int middle = read.get((from + to) / 2);
            out.set(middle, values.get(middle));
            from = to + 1;
        }
        return out;
    }

    /** Which of speed, cadence and power came as chunks ({@link #madeOfChunks}), by their JSON names. */
    static List<String> chunked(HealthSeriesUpload upload) {
        List<String> chunked = new ArrayList<>(3);
        if (madeOfChunks(upload.offsets(), upload.speed())) {
            chunked.add("speed");
        }
        if (madeOfChunks(upload.offsets(), upload.cadence())) {
            chunked.add("cadence");
        }
        if (madeOfChunks(upload.offsets(), upload.power())) {
            chunked.add("power");
        }
        return chunked;
    }

    /**
     * Whether more than half of a series' time sits in stretches of at least {@link #CHUNK_SECONDS} with the same value.
     * A sensor read second by second never holds a speed or a cadence that still for a minute; standing still (zero) does,
     * and is not counted. A series shorter than two chunks is not judged.
     */
    static boolean madeOfChunks(List<Integer> offsets, List<? extends Number> values) {
        if (offsets == null || values == null) {
            return false;
        }
        List<Integer> read = new ArrayList<>();
        for (int i = 0; i < values.size() && i < offsets.size(); i++) {
            if (values.get(i) != null) {
                read.add(i);
            }
        }
        if (read.size() < 2) {
            return false;
        }
        int total = offsets.get(read.get(read.size() - 1)) - offsets.get(read.get(0));
        if (total < 2 * CHUNK_SECONDS) {
            return false;
        }
        int inChunks = 0;
        int from = 0;
        while (from < read.size()) {
            double value = values.get(read.get(from)).doubleValue();
            int to = from;
            while (to + 1 < read.size() && same(value, values.get(read.get(to + 1)).doubleValue())) {
                to++;
            }
            int endsAt = to + 1 < read.size() ? read.get(to + 1) : read.get(to);
            int lasted = offsets.get(endsAt) - offsets.get(read.get(from));
            if (lasted >= CHUNK_SECONDS && value > 0) {
                inChunks += lasted;
            }
            from = to + 1;
        }
        return inChunks * 2 > total;
    }

    private static boolean same(double a, double b) {
        return Math.abs(a - b) <= Math.max(Math.abs(a) * 0.005, 1e-6);
    }

    /**
     * One reading of the phone as a sample. The pace comes from the speed as in a {@code .FIT} (none standing still);
     * the cadence is stored as the sport stores it ({@link Cadence#asStored}, per leg for running); the vertical ratio
     * is the oscillation over the stride, as a watch computes it.
     */
    static ParsedSample sampleAt(HealthSeriesUpload upload, int i, Instant time, SportType sport) {
        Float speed = asFloat(at(upload.speed(), i));
        Float pace = speed == null || speed <= 0.1f ? null : 1000f / speed;
        Double cadenceRead = at(upload.cadence(), i) == null ? null : at(upload.cadence(), i).doubleValue();
        Double cadenceStored = Cadence.asStored(sport, cadenceRead);
        Integer cadence = cadenceStored == null ? null : (int) Math.round(cadenceStored);
        Float oscillation = asFloat(at(upload.verticalOscillation(), i));
        Double stride = at(upload.strideLength(), i);
        Float ratio = oscillation == null || stride == null || stride < 0.2
                ? null : (float) (oscillation / (stride * 1000) * 100);
        return new ParsedSample(time, at(upload.heartRate(), i), speed, pace, at(upload.power(), i), cadence,
                asFloat(at(upload.altitude(), i)), asFloat(at(upload.distance(), i)), oscillation, ratio,
                at(upload.groundContact(), i));
    }

    private static <T> T at(List<T> list, int i) {
        return list == null ? null : list.get(i);
    }

    private static Float asFloat(Double value) {
        return value == null ? null : value.floatValue();
    }
}
