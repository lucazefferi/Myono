package app.myono.service.fit;


import app.myono.dto.ParsedActivity;
import app.myono.dto.ParsedSample;
import app.myono.dto.RunningForm;
import app.myono.exception.FitParsingException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.garmin.fit.DateTime;
import com.garmin.fit.Decode;
import com.garmin.fit.FitRuntimeException;
import com.garmin.fit.MesgBroadcaster;
import com.garmin.fit.RecordMesg;
import com.garmin.fit.SessionMesg;
import app.myono.model.SportType;
import com.garmin.fit.Sport;
import com.garmin.fit.SubSport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link FitParser} backed by the official Garmin FIT SDK, reading the file as a stream.
 *
 * <p>Note that ".FIT" is an open format used well beyond Garmin hardware — Wahoo, Suunto, Coros,
 * Zwift and others all export it — so this covers most devices an athlete is likely to own. The SDK
 * is simply the reference decoder, maintained by the format's author.
 *
 * <p><b>Streaming, and the cap is checked on every record.</b> The previous version called
 * {@code FitDecoder.decode(in)}, which builds a {@code List<RecordMesg>} of the whole file, and only
 * then compared its size with the cap. The security audit of September 2026 (C-2) measured what
 * that meant with the real SDK: about 1,345 bytes of heap per record, so with {@code -Xmx512m} the
 * heap holds roughly 399,000 records and the cap of 500,000 needed 641 MB <em>to be reached</em>.
 * The limit could not fire. A {@code .fit} of about 7 MB — a long file, not a crafted one — killed
 * the JVM ({@code ExitOnOutOfMemoryError}), the watchdog put the job back, and it killed it again,
 * up to three times. Every athlete signed out at each restart.
 *
 * <p>Now the decoder hands each message to a listener as it reads it. A record becomes a
 * {@link ParsedSample} — a few dozen bytes, not the SDK's fourteen hundred — and is counted; the
 * count past the cap aborts the read at that record, with the rest of the file unread. Nothing of
 * the file is ever held whole.
 *
 * <p><b>And the cap is a number the heap can reach.</b> {@code app.import.max-samples} stays the
 * configured ceiling, but the one applied is the smaller of that and what {@link #capFor} derives
 * from {@code Runtime.maxMemory()}, so the next change of {@code -Xmx} cannot quietly make the limit
 * unreachable again.
 *
 * <p>Any decoder failure becomes a {@link FitParsingException} that fails one import job rather
 * than taking down the worker.
 */
@Component
public class GarminFitParser implements FitParser {

    private static final Logger log = LoggerFactory.getLogger(GarminFitParser.class);

    /** Sport code used when the file declares something we have no mapping for. */
    private static final String UNKNOWN_SPORT = "OTHER";

    /**
     * What one sample costs once parsed: a {@link ParsedSample} with eight boxed fields plus its
     * slot in the list. <b>Measured</b>, the way the audit measured the SDK's records: 200,000
     * samples with realistic values, three forced GCs before and after, 172.8 bytes each on Java 21
     * with G1. Rounded up to 192 so the cap errs low. The SDK's own {@code RecordMesg} was 1,345.
     */
    static final long BYTES_PER_SAMPLE = 192;

    /**
     * How much of the heap one import may fill with samples. A quarter: the rest of the
     * application keeps running while a file is parsed, and two imports may overlap.
     */
    static final double HEAP_SHARE_FOR_SAMPLES = 0.25;

    private final int maxSamples;

    public GarminFitParser(@Value("${app.import.max-samples:500000}") int maxSamples) {
        this.maxSamples = Math.min(maxSamples, capFor(Runtime.getRuntime().maxMemory()));
        if (this.maxSamples < maxSamples) {
            log.info("FIT sample cap lowered from {} to {}: that is what a {} MB heap can hold",
                    maxSamples, this.maxSamples, Runtime.getRuntime().maxMemory() / (1024 * 1024));
        }
    }

    /**
     * The largest sample count a heap of this size can hold while the application keeps working.
     *
     * <p>Reachable by construction: the number is derived from the heap, so the cap fires before
     * the memory runs out instead of after. With 512 MB and the figures above this is about
     * 838,000 samples of ours — well above any real workout, and, unlike the old 500,000 of the
     * SDK's records, actually inside the heap.
     */
    static int capFor(long maxHeapBytes) {
        long affordable = (long) (maxHeapBytes * HEAP_SHARE_FOR_SAMPLES) / BYTES_PER_SAMPLE;
        return (int) Math.max(1, Math.min(Integer.MAX_VALUE, affordable));
    }

    /** The cap actually applied, for the tests (the log line reads the field). */
    int effectiveMaxSamples() {
        return maxSamples;
    }

    @Override
    public ParsedActivity parse(Path file) {
        Collector collected = decode(file);

        SessionMesg session = collected.firstSession(file);
        return new ParsedActivity(
                toInstant(session.getStartTime()),
                mapSport(session.getSport(), session.getSubSport()),
                seconds(session.getTotalElapsedTime()),
                seconds(session.getTotalTimerTime()),
                toDouble(session.getTotalDistance()),
                toInt(session.getAvgHeartRate()),
                toInt(session.getMaxHeartRate()),
                session.getAvgPower(),
                session.getMaxPower(),
                toInt(session.getAvgCadence()),
                toDouble(session.getTotalAscent()),
                session.getTotalCalories(),
                collected.samples,
                collected.laps,
                // La dinamica di corsa della sessione (14/10): c'e' con un orologio o una fascia che la misura.
                RunningForm.of(session.getAvgVerticalOscillation(), session.getAvgVerticalRatio(),
                        session.getAvgStanceTime()));
    }

    /**
     * Reads the file once, message by message, keeping only what the activity needs.
     *
     * <p>The sentinel thrown past the cap is our own subclass of the SDK's runtime exception, so it
     * travels through the decoder's loop like any decoding error would and is told apart here by
     * type. Whatever the SDK does with a listener's exception - propagate it or wrap it - the cause
     * chain still names it, which is what {@link #reachedTheCap} looks for.
     */
    private Collector decode(Path file) {
        Collector collector = new Collector(maxSamples);
        try (InputStream in = Files.newInputStream(file)) {
            Decode decode = new Decode();
            MesgBroadcaster broadcaster = new MesgBroadcaster(decode);
            broadcaster.addListener((com.garmin.fit.SessionMesgListener) collector::onSession);
            broadcaster.addListener((com.garmin.fit.RecordMesgListener) collector::onRecord);
            broadcaster.addListener((com.garmin.fit.LapMesgListener) collector::onLap);
            broadcaster.run(in);
            return collector;
        } catch (FitRuntimeException e) {
            if (reachedTheCap(e)) {
                // A guard against absurd or hostile files: a normal two-hour session is under
                // 10,000 samples, so anything at the cap is not a workout - and it is refused
                // at the record that crosses it, with the rest of the file unread.
                throw new FitParsingException("File %s holds more than %d samples, above the limit"
                        .formatted(file.getFileName(), maxSamples), e);
            }
            // Corrupt file, truncated download, wrong CRC, or simply not a FIT file.
            throw new FitParsingException("FIT decoding failed for " + file.getFileName(), e);
        } catch (IOException e) {
            throw new FitParsingException("Cannot read stored file " + file.getFileName(), e);
        }
    }

    private static boolean reachedTheCap(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof TooManySamples) {
                return true;
            }
        }
        return false;
    }

    /** Thrown from inside the decoder's loop at the record that crosses the cap. */
    private static final class TooManySamples extends FitRuntimeException {
        TooManySamples(int cap) {
            super("more than " + cap + " samples");
        }
    }

    /** What the listeners keep: the first session, and the samples as they arrive. */
    private final class Collector {

        private final int cap;
        private final List<ParsedSample> samples = new ArrayList<>();
        private final List<app.myono.dto.ActivityLap> laps = new ArrayList<>();
        private SessionMesg session;
        private int sessionsSeen;

        Collector(int cap) {
            this.cap = cap;
        }

        /**
         * A valid activity file contains exactly one session message. Files with several (a
         * multisport triathlon export, for instance) are imported as their first leg for now; the
         * alternative — rejecting them — would lose data the athlete already owns.
         */
        void onSession(SessionMesg mesg) {
            sessionsSeen++;
            if (session == null) {
                session = mesg;
            }
        }

        void onRecord(RecordMesg record) {
            Instant time = toInstant(record.getTimestamp());
            if (time == null) {
                return; // a reading with no timestamp cannot be placed on a chart
            }
            if (samples.size() >= cap) {
                throw new TooManySamples(cap);
            }
            Float speed = firstNonNull(record.getEnhancedSpeed(), record.getSpeed());
            samples.add(new ParsedSample(
                    time,
                    toInt(record.getHeartRate()),
                    speed,
                    paceFromSpeed(speed),
                    record.getPower(),
                    toInt(record.getCadence()),
                    firstNonNull(record.getEnhancedAltitude(), record.getAltitude()),
                    record.getDistance(),
                    record.getVerticalOscillation(),
                    record.getVerticalRatio(),
                    record.getStanceTime() == null ? null : Math.round(record.getStanceTime())));
        }

        /**
         * A lap, as the watch marked it: its time with the tenths and its distance. Kept in the
         * order they arrive, which is the order they were run; a lap without a time is not one.
         * Past {@link app.myono.dto.ActivityLap#MOST_LAPS} the rest are ignored, not refused: the
         * workout is still a workout.
         */
        void onLap(com.garmin.fit.LapMesg lap) {
            Float elapsed = lap.getTotalElapsedTime();
            if (elapsed == null || laps.size() >= app.myono.dto.ActivityLap.MOST_LAPS) {
                return;
            }
            laps.add(new app.myono.dto.ActivityLap(laps.size() + 1, elapsed, toDouble(lap.getTotalDistance())));
        }

        SessionMesg firstSession(Path file) {
            if (session == null) {
                throw new FitParsingException("No session message in " + file.getFileName());
            }
            if (sessionsSeen > 1) {
                log.info("File {} holds {} sessions; importing the first", file.getFileName(),
                        sessionsSeen);
            }
            return session;
        }
    }

    /**
     * Converts speed to pace, the unit runners actually think in.
     *
     * @return seconds per kilometre, or {@code null} when standing still — dividing by a speed of
     *     zero would otherwise produce infinity and poison every average downstream
     */
    private Float paceFromSpeed(Float speedMs) {
        if (speedMs == null || speedMs <= 0.1f) {
            return null;
        }
        return 1000f / speedMs;
    }

    /**
     * Maps the SDK's sport enum onto our own vocabulary.
     *
     * <p>It used to return the SDK's own name, which is why a rowing or tennis session would have
     * rendered as {@code ??sport.rowing_it??}: the format defines about ninety sports and the
     * message bundle translates a handful. {@link SportType#normalize} folds them onto the values
     * we can actually name, and anything unrecognised becomes {@code OTHER} rather than throwing —
     * a new sport in someone's watch firmware must never fail an import.
     *
     * <p>The sub-sport decides one case: Garmin writes a weights session as {@code TRAINING} with
     * sub-sport {@code STRENGTH_TRAINING}. Read by the sport alone, every gym session from a watch
     * was a generic workout - it did not count as gym in the week, did not close the planned
     * session and did not merge with the one logged in the app (scan S-071).
     *
     * <p><b>E il trail</b> (10/10): Garmin lo scrive come {@code RUNNING} con il sottotipo {@code TRAIL}, e letto dal solo
     * sport era una corsa - non contava come trail nella settimana e non trovava la scheda di trail. Solo sotto la corsa:
     * il sottotipo vale anche per altro.
     */
    private String mapSport(Sport sport, SubSport subSport) {
        if (subSport != null && subSport != SubSport.INVALID
                && SportType.normalize(subSport.name()) == SportType.STRENGTH) {
            return SportType.STRENGTH.id();
        }
        if (sport == Sport.RUNNING && subSport == SubSport.TRAIL) {
            return SportType.TRAIL.id();
        }
        if (sport == null || sport == Sport.INVALID) {
            return UNKNOWN_SPORT;
        }
        return SportType.normalize(sport.name()).id();
    }

    private Instant toInstant(DateTime dateTime) {
        return dateTime == null ? null : dateTime.getDate().toInstant();
    }

    private Integer seconds(Float value) {
        return value == null ? null : Math.round(value);
    }

    private Integer toInt(Number value) {
        return value == null ? null : value.intValue();
    }

    private Double toDouble(Number value) {
        return value == null ? null : value.doubleValue();
    }

    private Float firstNonNull(Float preferred, Float fallback) {
        return preferred != null ? preferred : fallback;
    }
}
