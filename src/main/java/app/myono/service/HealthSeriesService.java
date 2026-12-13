package app.myono.service;

import app.myono.dto.Cadence;
import app.myono.dto.HealthSeriesUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.ParsedSample;
import app.myono.model.Activity;
import app.myono.model.PhoneRead;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.HealthConsentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private final ActivitySourceRepository sources;
    private final ActivityRepository activities;
    private final HealthConsentRepository consents;
    private final TelemetryIntake intake;

    public HealthSeriesService(ActivitySourceRepository sources, ActivityRepository activities,
            HealthConsentRepository consents, TelemetryIntake intake) {
        this.sources = sources;
        this.activities = activities;
        this.consents = consents;
        this.intake = intake;
    }

    /**
     * Gli id degli allenamenti di un lotto appena salvato di cui il server vuole il battito: arrivati, senza una serie
     * misurata, i più recenti per primi, al più {@link #MOST_ASKED}. Due allenamenti dello stesso telefono uniti in uno
     * contano una volta. Due query per il lotto, nessuna per allenamento. Il registro dice quante ne chiede (13/12: senza,
     * non si sapeva se la serie mancava perché il server non la chiedeva o perché il telefono non la leggeva).
     */
    @Transactional(readOnly = true)
    public List<String> wanted(UUID userId, HealthWorkoutUpload upload) {
        List<String> ids = upload.workouts().stream().map(HealthWorkoutUpload.Workout::externalId).toList();
        var observed = sources.findObserved(userId, upload.provider(), ids);
        if (observed.isEmpty()) {
            log.info("Phone series for user {} from {}: none asked, no workout of the upload is known", userId,
                    upload.provider());
            return List.of();
        }
        Set<UUID> wanting = intake.wantingSeries(userId,
                observed.values().stream().map(ActivitySourceRepository.Observed::activityId).toList());
        Set<UUID> asked = new HashSet<>();
        List<String> result = new ArrayList<>();
        upload.workouts().stream()
                .sorted(Comparator.comparing(HealthWorkoutUpload.Workout::endTime).reversed())
                .forEach(workout -> {
                    var seen = observed.get(workout.externalId());
                    if (result.size() < MOST_ASKED && seen != null && wanting.contains(seen.activityId())
                            && asked.add(seen.activityId())) {
                        result.add(workout.externalId());
                    }
                });
        log.info("Phone series for user {} from {}: {} asked, {} of {} workouts still without a series", userId,
                upload.provider(), result.size(), wanting.size(), observed.size());
        return result;
    }

    /**
     * The series of a phone workout (heart rate, speed, cadence, power, height, running dynamics: whatever the device
     * wrote to the phone's store), on the workout that holds it, through the door of every series. A read that found
     * nothing is written to the log and stops there.
     *
     * <p>Lo stesso cancello dei riepiloghi: la lettura spenta in «I tuoi consensi» non scrive niente, e il consenso è
     * quello tenuto dal server, letto qui ({@code readUnderConsent}). L'allenamento lo trova l'id del telefono fra le
     * osservazioni di questo atleta, e deve stare nella finestra del biglietto: un id di un altro atleta, o uno mai
     * arrivato, non trova niente. Gli istanti sono l'inizio del riepilogo più i secondi mandati, e {@link
     * TelemetryIntake#accept} tiene quelli dentro all'allenamento che la pagina mostra.
     */
    @Transactional
    public TelemetryIntake.Outcome save(UUID userId, HealthSeriesUpload upload, HealthWorkoutWindow window) {
        if (consents.isOff(userId, PhoneRead.WORKOUTS)) {
            log.info("Phone series for user {} from {}: not written (the reading is off)", userId, upload.provider());
            return TelemetryIntake.Outcome.NOTHING_USABLE;
        }
        if (!consents.readUnderConsent(userId, HealthConsentRepository.WORKOUTS, Instant.now())) {
            throw new NoHealthConsent();
        }
        var seen = sources.findObserved(userId, upload.provider(), List.of(upload.externalId()))
                .get(upload.externalId());
        Activity activity = seen == null ? null
                : activities.findByIdAndUserId(seen.activityId(), userId).orElse(null);
        Instant start = seen == null ? null : seen.activity().startTime();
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
        SportType sport = SportType.normalize(activity.getSportType());
        List<ParsedSample> samples = new ArrayList<>(upload.offsets().size());
        for (int i = 0; i < upload.offsets().size(); i++) {
            samples.add(sampleAt(upload, i, start.plusSeconds(upload.offsets().get(i)), sport));
        }
        TelemetryIntake.Result taken = intake.accept(userId, activity.getId(), activity.getStartTime(),
                activity.getDurationSeconds(), samples);
        log.info("Phone series on activity {} for user {} from {}: {} ({} readings; found {})", activity.getId(),
                userId, upload.provider(), taken.outcome(), taken.written(), String.join(", ", found));
        return taken.outcome();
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
