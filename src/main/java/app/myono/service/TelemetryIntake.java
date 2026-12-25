package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import app.myono.util.AfterCommit;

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
 *       prima serie di un dispositivo, e a quelle di uno screenshot dopo. <b>E il passo della corsa registrata in
 *       Myono</b> (13/12, {@link #acceptFromTheRun}) si unisce secondo per secondo alla serie di un dispositivo
 *       ({@link #joined}): Garmin in Salute scrive il battito e non il passo, la corsa di Myono il passo e non il battito. <b>E il battito
 *       del telefono</b> (17/12, {@link #acceptFromThePhone}), da solo, è solo battito: un {@code .FIT} lo sostituisce e
 *       uno screenshot ci aggiunge le sue linee ({@link #merged}) - prendeva il posto intero, e i grafici dell'orologio
 *       caricati dopo rispondevano «c'è già» (Luca, 16/12: <i>«Perché di nuovo non mostra i grafici importati?»</i>).</li>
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

    /**
     * Who measured a series: a device (a {@code .FIT}), the phone's heart rate (Apple Health, Health Connect), a screenshot, or
     * Myono's own live recording. The phone's is a device for a live recording, and only a heart rate for everything else
     * (17/12).
     */
    enum Kind {
        DEVICE, PHONE, ESTIMATE, RUN
    }

    /** How far from a phone reading a screenshot's point may sit and still lend it its pace, altitude and the rest. */
    static final int MERGE_SECONDS = 60;

    /** How far from a point of the live recording a device's reading may be and still take its pace. */
    static final int JOIN_SECONDS = 30;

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
        return take(userId, activityId, start, durationSeconds, samples, Kind.DEVICE);
    }

    /**
     * Takes the series the phone read from Apple Health or Health Connect (05/12). Alone it is a heart rate: a {@code .FIT}
     * replaces it, a screenshot's charts join it ({@link #merged}), and a live recording joins it like a device's (17/12, Luca:
     * «Perché di nuovo non mostra i grafici importati?»).
     */
    @Transactional
    public Result acceptFromThePhone(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        return take(userId, activityId, start, durationSeconds, samples, Kind.PHONE);
    }

    /**
     * Takes the pace and the distance of Myono's own live recording (13/12): the only series it has, never the position.
     * It takes the place of an estimate; a device's series already there is joined to it, and a device's that arrives
     * later joins it ({@link #joined}).
     */
    @Transactional
    public Result acceptFromTheRun(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        return take(userId, activityId, start, durationSeconds, samples, Kind.RUN);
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

    /**
     * Whether the activity already has a series a screenshot's charts would not fill: measured, or estimated. The phone's heart
     * rate alone is not one (17/12): the screenshot's lines join it ({@link #merged}).
     */
    @Transactional(readOnly = true)
    public boolean hasSeries(UUID userId, UUID activityId) {
        return telemetry.hasSamples(activityId, userId) && !phoneHeartAlone(activityId, userId);
    }

    /** Whether the series of the activity is the phone's heart rate and nothing else. */
    private boolean phoneHeartAlone(UUID activityId, UUID userId) {
        return telemetry.isPhoneAlone(activityId, userId);
    }

    /**
     * Takes the series rebuilt from a screenshot's charts (14/10): the shapes and the values as the model read them
     * off the image, approximate. Written only where no device has written one; and the first device series to arrive
     * takes its place, where a device's series is never replaced. A second screenshot replaces the first one's.
     */
    @Transactional
    public Result acceptEstimate(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples) {
        return take(userId, activityId, start, durationSeconds, samples, Kind.ESTIMATE);
    }

    /**
     * Takes the imported readings out of the workouts Myono, the athlete or a screenshot also saw (25/12), before their observations are erased:
     * until then «Elimina i dati importati» left the heart rate there, and the feed and the coach went on reading it.
     */
    @Transactional
    public void forgetTheImports(UUID userId) {
        writer.forgetTheImports(userId);
        // After the commit: a chart asked for in between would be drawn again from the rows about to go.
        AfterCommit.run(() -> charts.forget(userId));
    }

    private Result take(UUID userId, UUID activityId, Instant start, Integer durationSeconds,
            List<ParsedSample> samples, Kind kind) {
        writer.lock(activityId);
        List<ParsedSample> kept = samplesToKeep(start, durationSeconds, samples);
        if (!telemetry.hasSamples(activityId, userId)) {
            return kept.isEmpty() ? new Result(Outcome.NOTHING_USABLE, 0) : write(userId, activityId, kept, kind, false);
        }
        boolean phone = telemetry.isPhoneHeart(activityId, userId);
        if (telemetry.isEstimate(activityId, userId)) {
            if (kept.isEmpty() || kind == Kind.PHONE && phone) {
                return new Result(kept.isEmpty() ? Outcome.NOTHING_USABLE : Outcome.ALREADY_THERE, 0);
            }
            // The phone's heart rate goes into the estimate; a new screenshot keeps the phone's; a device takes its place.
            List<ParsedSample> there = telemetry.samplesOf(activityId, userId);
            List<ParsedSample> better = kind == Kind.PHONE ? merged(kept, there)
                    : kind == Kind.ESTIMATE && phone ? merged(heartOf(there), kept) : kept;
            writer.forget(activityId, userId);
            return write(userId, activityId, better, kind == Kind.PHONE ? Kind.ESTIMATE : kind,
                    kind == Kind.PHONE || kind == Kind.ESTIMATE && phone);
        }
        boolean live = telemetry.isLive(activityId, userId);
        if (phone && !live && kind != Kind.RUN) {
            // The phone's heart rate alone: a .FIT takes its place, a screenshot joins it (17/12), and the phone read again
            // with the rule of the blocks takes its own place once (V296).
            if (kept.isEmpty() || kind == Kind.PHONE && telemetry.isPhoneInBlocks(activityId, userId)) {
                return new Result(kept.isEmpty() ? Outcome.NOTHING_USABLE : Outcome.ALREADY_THERE, 0);
            }
            List<ParsedSample> better = kind == Kind.ESTIMATE
                    ? merged(heartOf(telemetry.samplesOf(activityId, userId)), kept) : kept;
            writer.forget(activityId, userId);
            return write(userId, activityId, better, kind, kind == Kind.ESTIMATE);
        }
        // The run's pace and a device's series meet once, whichever arrives first; any other pair keeps the first.
        boolean device = kind == Kind.DEVICE || kind == Kind.PHONE;
        if (kind == Kind.ESTIMATE || live == !device) {
            return new Result(Outcome.ALREADY_THERE, 0);
        }
        if (kept.isEmpty()) {
            return new Result(Outcome.NOTHING_USABLE, 0);
        }
        List<ParsedSample> there = telemetry.samplesOf(activityId, userId);
        List<ParsedSample> both = samplesToKeep(start, durationSeconds,
                kind == Kind.RUN ? joined(kept, there) : joined(there, kept));
        writer.forget(activityId, userId);
        return write(userId, activityId, both, Kind.DEVICE, false);
    }

    private Result write(UUID userId, UUID activityId, List<ParsedSample> kept, Kind kind, boolean phoneInAnEstimate) {
        int written = writer.write(activityId, userId, kept);
        writer.markEstimate(activityId, userId, kind == Kind.ESTIMATE);
        writer.markLive(activityId, userId, kind == Kind.RUN);
        writer.markPhoneHeart(activityId, userId, kind == Kind.PHONE || phoneInAnEstimate);
        // A chart asked for before the series existed would otherwise stay empty in the cache.
        charts.forget(userId, activityId);
        return new Result(Outcome.WRITTEN, written);
    }

    /** The heart rate of a series, and nothing else of it. */
    private static List<ParsedSample> heartOf(List<ParsedSample> series) {
        return series.stream().filter(sample -> sample.heartRate() != null)
                .map(sample -> new ParsedSample(sample.time(), sample.heartRate(), null, null, null, null, null, null))
                .toList();
    }

    /**
     * The phone's heart rate with a screenshot's lines (17/12): one row per phone reading, with the pace, altitude and the
     * rest of the screenshot's nearest point within {@link #MERGE_SECONDS}, and the screenshot's points far from any reading
     * on their own, without a heart rate. One row per moment, because a chart reads a row without its value as a gap.
     */
    static List<ParsedSample> merged(List<ParsedSample> heart, List<ParsedSample> estimate) {
        if (heart.isEmpty()) {
            return estimate;
        }
        List<ParsedSample> rows = new ArrayList<>();
        for (ParsedSample reading : heart) {
            ParsedSample near = nearest(estimate, reading.time());
            rows.add(near == null
                    ? new ParsedSample(reading.time(), reading.heartRate(), null, null, null, null, null, null)
                    : new ParsedSample(reading.time(), reading.heartRate(), near.speedMs(), near.paceSecKm(),
                            near.powerWatts(), near.cadence(), near.altitudeM(), near.distanceM(),
                            near.verticalOscillationMm(), near.verticalRatio(), near.groundContactMs()));
        }
        for (ParsedSample point : estimate) {
            if (nearest(heart, point.time()) == null) {
                rows.add(new ParsedSample(point.time(), null, point.speedMs(), point.paceSecKm(), point.powerWatts(),
                        point.cadence(), point.altitudeM(), point.distanceM(), point.verticalOscillationMm(),
                        point.verticalRatio(), point.groundContactMs()));
            }
        }
        rows.sort(Comparator.comparing(ParsedSample::time));
        return rows;
    }

    /** The point of {@code sorted} nearest to {@code time} within {@link #MERGE_SECONDS}, or null. */
    private static ParsedSample nearest(List<ParsedSample> sorted, Instant time) {
        if (sorted.isEmpty()) {
            return null;
        }
        int low = 0;
        int high = sorted.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (sorted.get(middle).time().isBefore(time)) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        ParsedSample best = null;
        long bestGap = Long.MAX_VALUE;
        for (int i = Math.max(0, low - 1); i <= low; i++) {
            long gap = Math.abs(java.time.Duration.between(sorted.get(i).time(), time).toMillis());
            if (gap < bestGap) {
                bestGap = gap;
                best = sorted.get(i);
            }
        }
        return bestGap <= MERGE_SECONDS * 1000L ? best : null;
    }

    /**
     * The live recording's pace and a device's readings, as one series (13/12). A device that measured its own speed on
     * most readings - a {@code .FIT} - is kept alone: its pace is the watch's, second by second. Otherwise every device
     * reading takes the distance, speed and pace of the recording at its second, read between the two points around it
     * when they are at most {@link #JOIN_SECONDS} apart; the recording's points stay as they are, between them.
     */
    static List<ParsedSample> joined(List<ParsedSample> run, List<ParsedSample> device) {
        long measured = device.stream().filter(sample -> sample.speedMs() != null).count();
        if (measured * 2 >= device.size()) {
            return device;
        }
        List<ParsedSample> paced = run.stream().filter(sample -> sample.distanceM() != null)
                .sorted(Comparator.comparing(ParsedSample::time)).toList();
        java.util.Set<Instant> taken = new java.util.HashSet<>();
        List<ParsedSample> both = new ArrayList<>(run.size() + device.size());
        for (ParsedSample reading : device) {
            ParsedSample at = at(paced, reading.time());
            taken.add(reading.time());
            both.add(new ParsedSample(reading.time(), reading.heartRate(),
                    at == null ? null : at.speedMs(), at == null ? null : at.paceSecKm(), reading.powerWatts(),
                    reading.cadence(), reading.altitudeM(), at == null ? null : at.distanceM(),
                    reading.verticalOscillationMm(), reading.verticalRatio(), reading.groundContactMs()));
        }
        paced.stream().filter(point -> !taken.contains(point.time())).forEach(both::add);
        both.sort(Comparator.comparing(ParsedSample::time));
        return both;
    }

    /** The recording at one instant, between the two points around it, or null where it has none close enough. */
    static ParsedSample at(List<ParsedSample> paced, Instant time) {
        int after = 0;
        while (after < paced.size() && paced.get(after).time().isBefore(time)) {
            after++;
        }
        if (after < paced.size() && paced.get(after).time().equals(time)) {
            return paced.get(after);
        }
        if (after == 0 || after == paced.size()) {
            return null;
        }
        ParsedSample before = paced.get(after - 1);
        ParsedSample next = paced.get(after);
        double span = Duration.between(before.time(), next.time()).toMillis() / 1000.0;
        if (span > JOIN_SECONDS) {
            return null;
        }
        double share = Duration.between(before.time(), time).toMillis() / 1000.0 / span;
        float distance = (float) (before.distanceM() + (next.distanceM() - before.distanceM()) * share);
        return new ParsedSample(time, null, next.speedMs(), next.paceSecKm(), null, null, null, distance, null, null, null);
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
