package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ParsedSample;
import app.myono.repository.TelemetryBatchWriter;
import app.myono.repository.TelemetryQueryRepository;

/**
 * La porta da cui entrano le serie secondo per secondo di un allenamento, qualunque cosa le porti:
 * un file {@code .FIT}, gli screenshot dei grafici, e dal 05/12 il battito che il telefono legge da Salute o Health Connect
 * ({@code HealthSeriesService}; Luca: <i>«Battito e grafici da Salute strada A»</i>).
 *
 * <p>Chiesto il 25/09: i grafici, <i>«quanti più dati possibili»</i>, e <i>«predisponi il
 * codice in modo che in futuro [...] importeremo quanti più dati possibili anche tramite Apple e
 * Google»</i>. Una porta sola perché le regole sono le stesse per tutte le fonti, e una seconda copia
 * è quella che se ne dimentica una ({@code EverySeriesComesThroughTheIntakeTest}):
 * <ul>
 *   <li><b>dentro all'allenamento</b>: una lettura datata fuori dalla sua sessione, più un minuto, non
 *       è sua - un orologio rotto, o qualcuno che riempie il disco;</li>
 *   <li><b>al più {@link #MOST_SAMPLES_KEPT}</b>, diradate in modo uniforme tenendo la prima e
 *       l'ultima: mezzo milione di letture da un file valido riempivano il volume del database
 *       (scan S-088);</li>
 *   <li><b>un valore impossibile si toglie</b>, lui e non la lettura: 255 battiti è il segnaposto di
 *       una fascia che ha perso il contatto, non un battito;</li>
 *   <li><b>le serie di un allenamento si scrivono una volta</b>: vince la prima fonte arrivata. Un
 *       {@code .FIT} che arriva dopo un'altra fonte, o un'altra fonte dopo un {@code .FIT}, troverebbe i suoi secondi
 *       già scritti, e ogni secondo conterebbe due volte nei grafici e nel tempo per zona - è
 *       successo il 24/09, con lo stesso file riletto. <b>Tranne una stima</b> (14/10): le serie che il
 *       server ricostruisce dai grafici di uno screenshot ({@link #acceptEstimate}) lasciano il posto alla
 *       prima serie di un dispositivo, e a quelle di uno screenshot dopo.</li>
 * </ul>
 *
 * <p><b>Solo la dinamica dell'allenamento</b>: battito, velocità e passo, potenza, cadenza, quota,
 * distanza. <i>«Dati esclusivamente relativi alla dinamica degli allenamenti, prestazioni, frequenze
 * cardiache e quanto ne consegue, non i dati dell'utente»</i> (Luca, 25/09). {@link ParsedSample}
 * non ha la posizione né niente della persona, quindi il percorso GPS non può entrare da qui: non c'è
 * un campo dove metterlo.
 */
@Service
public class TelemetryIntake {

    /**
     * At most this many samples of one workout are stored.
     *
     * <p>Three times the points a chart draws ({@link TelemetryQueryService#MAX_POINTS}), which is
     * also every second of an hour: a longer session keeps a reading every few seconds, and the
     * heart-rate zones count the seconds between readings rather than the readings, so they stay
     * right.
     */
    public static final int MOST_SAMPLES_KEPT = 3_600;

    /** How far outside its own session a reading may sit and still be the session's. */
    private static final Duration SESSION_MARGIN = Duration.ofMinutes(1);

    /** What happened to a series handed in. */
    public enum Outcome {
        /** Written: the workout had no series, and now it has this one. */
        WRITTEN,
        /** The workout already had its series, from this source or another: nothing written. */
        ALREADY_THERE,
        /** Nothing left once the readings outside the workout and the empty ones were dropped. */
        NOTHING_USABLE
    }

    /** The outcome, and how many rows it wrote. */
    public record Result(Outcome outcome, int written) {
    }

    private final TelemetryQueryRepository telemetry;
    private final TelemetryBatchWriter writer;
    private final TelemetryQueryService charts;

    public TelemetryIntake(TelemetryQueryRepository telemetry, TelemetryBatchWriter writer,
            TelemetryQueryService charts) {
        this.telemetry = telemetry;
        this.writer = writer;
        this.charts = charts;
    }

    /**
     * Takes the series of one workout, once.
     *
     * <p>In the caller's transaction when there is one - a {@code .FIT} commits its workout and its
     * samples together - and in one of its own otherwise. The workout is locked before the question
     * "has it a series already?": two sources at the same moment - a {@code .FIT} uploaded while
     * the phone's series is arriving - would otherwise both hear "no" and both write.
     *
     * @param start           when the workout began: readings before it, less a minute, are dropped
     * @param durationSeconds how long it lasted, pauses included; null keeps every reading after the
     *     start
     */
    @Transactional
    public Result accept(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        return take(userId, activityId, start, durationSeconds, samples, false);
    }

    /**
     * Quali di questi allenamenti prenderebbero ancora una serie misurata: senza campioni, o con quelli stimati da uno
     * screenshot. Il telefono legge il battito solo di questi (05/12), invece di rileggere ogni volta trenta giorni di
     * campioni che qui si butterebbero (vince la prima serie arrivata).
     */
    @Transactional(readOnly = true)
    public java.util.Set<UUID> wantingSeries(UUID userId, java.util.Collection<UUID> activityIds) {
        return telemetry.wantingSeries(userId, activityIds);
    }

    /** Whether the activity already has a series of its own, measured or estimated: a screenshot's charts would not fill it. */
    @Transactional(readOnly = true)
    public boolean hasSeries(UUID userId, UUID activityId) {
        return telemetry.hasSamples(activityId, userId);
    }

    /**
     * Takes the series rebuilt from a screenshot's charts (14/10): the shapes and the values as the model read them
     * off the image, approximate. Written only where no device has written one; and the first device series to arrive
     * takes its place, where a device's series is never replaced. A second screenshot replaces the first one's.
     */
    @Transactional
    public Result acceptEstimate(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        return take(userId, activityId, start, durationSeconds, samples, true);
    }

    private Result take(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples, boolean estimate) {
        writer.lock(activityId);
        if (telemetry.hasSamples(activityId, userId)) {
            if (!telemetry.isEstimate(activityId, userId)) {
                return new Result(Outcome.ALREADY_THERE, 0);
            }
            List<ParsedSample> better = samplesToKeep(start, durationSeconds, samples);
            if (better.isEmpty()) {
                return new Result(Outcome.NOTHING_USABLE, 0);
            }
            // The estimate goes, and only once there is something to put in its place.
            writer.forget(activityId, userId);
            return write(userId, activityId, better, estimate);
        }
        List<ParsedSample> kept = samplesToKeep(start, durationSeconds, samples);
        if (kept.isEmpty()) {
            return new Result(Outcome.NOTHING_USABLE, 0);
        }
        return write(userId, activityId, kept, estimate);
    }

    private Result write(UUID userId, UUID activityId, List<ParsedSample> kept, boolean estimate) {
        int written = writer.write(activityId, userId, kept);
        writer.markEstimate(activityId, userId, estimate);
        // A chart asked for before the series existed would otherwise stay empty in the cache.
        charts.forget(userId, activityId);
        return new Result(Outcome.WRITTEN, written);
    }

    /**
     * The readings a workout keeps: plausible, in order, inside its own session, at most
     * {@link #MOST_SAMPLES_KEPT}, thinned evenly with the first and the last always kept.
     */
    static List<ParsedSample> samplesToKeep(Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        Instant from = start == null ? null : start.minus(SESSION_MARGIN);
        Instant to = start == null || durationSeconds == null
                ? null : start.plusSeconds(durationSeconds).plus(SESSION_MARGIN);
        List<ParsedSample> inside = samples.stream()
                .filter(Objects::nonNull)
                .filter(sample -> sample.time() != null)
                .filter(sample -> from == null || !sample.time().isBefore(from))
                .filter(sample -> to == null || !sample.time().isAfter(to))
                .map(TelemetryIntake::plausible)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(ParsedSample::time))
                .toList();
        if (inside.size() <= MOST_SAMPLES_KEPT) {
            return inside;
        }
        // Every step-th reading up to the last, which is kept apart: at most MOST_SAMPLES_KEPT.
        int step = Math.ceilDiv(inside.size() - 1, MOST_SAMPLES_KEPT - 1);
        List<ParsedSample> kept = new ArrayList<>(MOST_SAMPLES_KEPT);
        for (int i = 0; i < inside.size() - 1; i += step) {
            kept.add(inside.get(i));
        }
        kept.add(inside.get(inside.size() - 1));
        return kept;
    }

    /**
     * The reading with every impossible value taken out, or null when nothing is left.
     *
     * <p>Wide on purpose: the limits keep out what no body and no bicycle does - a heartbeat of 255
     * or of zero, a negative power, a runner at a hundred and fifty kilometres an hour - not what a
     * good athlete does on a good day. The pace follows the speed it comes from.
     */
    static ParsedSample plausible(ParsedSample sample) {
        Integer heartRate = within(sample.heartRate(), 25, 250);
        Float speed = within(sample.speedMs(), 0f, 40f);
        Float pace = speed == null && sample.speedMs() != null ? null : within(sample.paceSecKm(), 60f, 3_600f);
        Integer power = within(sample.powerWatts(), 0, 3_000);
        Integer cadence = within(sample.cadence(), 0, 300);
        Float altitude = within(sample.altitudeM(), -500f, 9_000f);
        Float distance = within(sample.distanceM(), 0f, 1_000_000f);
        // La dinamica di corsa (14/10): oltre questi un sensore che ha perso il petto, non un passo.
        Float oscillation = within(sample.verticalOscillationMm(), 20f, 250f);
        Float ratio = within(sample.verticalRatio(), 2f, 25f);
        Integer contact = within(sample.groundContactMs(), 80, 700);
        if (heartRate == null && speed == null && pace == null && power == null && cadence == null
                && altitude == null && distance == null && oscillation == null && ratio == null && contact == null) {
            return null;
        }
        return new ParsedSample(sample.time(), heartRate, speed, pace, power, cadence, altitude, distance,
                oscillation, ratio, contact);
    }

    private static Integer within(Integer value, int low, int high) {
        return value == null || value < low || value > high ? null : value;
    }

    private static Float within(Float value, float low, float high) {
        return value == null || value.isNaN() || value < low || value > high ? null : value;
    }
}
