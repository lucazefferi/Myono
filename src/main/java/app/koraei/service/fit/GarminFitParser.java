package app.koraei.service.fit;


import app.koraei.dto.ParsedActivity;
import app.koraei.dto.ParsedSample;
import app.koraei.exception.FitParsingException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.garmin.fit.DateTime;
import com.garmin.fit.FitDecoder;
import com.garmin.fit.FitMessages;
import com.garmin.fit.FitRuntimeException;
import com.garmin.fit.RecordMesg;
import com.garmin.fit.SessionMesg;
import app.koraei.model.SportType;
import com.garmin.fit.Sport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link FitParser} backed by the official Garmin FIT SDK.
 *
 * <p>Note that ".FIT" is an open format used well beyond Garmin hardware — Wahoo, Suunto, Coros,
 * Zwift and others all export it — so this covers most devices an athlete is likely to own. The SDK
 * is simply the reference decoder, maintained by the format's author.
 *
 * <p>Parsing runs on untrusted input, so it is deliberately defensive: the sample count is capped,
 * and any decoder failure becomes a {@link FitParsingException} that fails one import job rather
 * than taking down the worker.
 */
@Component
public class GarminFitParser implements FitParser {

    private static final Logger log = LoggerFactory.getLogger(GarminFitParser.class);

    /** Sport code used when the file declares something we have no mapping for. */
    private static final String UNKNOWN_SPORT = "OTHER";

    private final int maxSamples;

    public GarminFitParser(@Value("${app.import.max-samples:500000}") int maxSamples) {
        this.maxSamples = maxSamples;
    }

    @Override
    public ParsedActivity parse(Path file) {
        FitMessages messages = decode(file);

        SessionMesg session = firstSession(messages, file);
        List<ParsedSample> samples = readSamples(messages, file);

        return new ParsedActivity(
                toInstant(session.getStartTime()),
                mapSport(session.getSport()),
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
                samples);
    }

    private FitMessages decode(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return new FitDecoder().decode(in);
        } catch (FitRuntimeException e) {
            // Corrupt file, truncated download, wrong CRC, or simply not a FIT file.
            throw new FitParsingException("FIT decoding failed for " + file.getFileName(), e);
        } catch (IOException e) {
            throw new FitParsingException("Cannot read stored file " + file.getFileName(), e);
        }
    }

    /**
     * A valid activity file contains exactly one session message. Files with several (a multisport
     * triathlon export, for instance) are imported as their first leg for now; the alternative —
     * rejecting them — would lose data the athlete already owns.
     */
    private SessionMesg firstSession(FitMessages messages, Path file) {
        List<SessionMesg> sessions = messages.getSessionMesgs();
        if (sessions.isEmpty()) {
            throw new FitParsingException("No session message in " + file.getFileName());
        }
        if (sessions.size() > 1) {
            log.info("File {} holds {} sessions; importing the first", file.getFileName(), sessions.size());
        }
        return sessions.get(0);
    }

    private List<ParsedSample> readSamples(FitMessages messages, Path file) {
        List<RecordMesg> records = messages.getRecordMesgs();
        if (records.size() > maxSamples) {
            // A guard against absurd or hostile files: a normal two-hour session is under 10,000
            // samples, so anything near the cap is not a workout.
            throw new FitParsingException(
                    "File %s holds %d samples, above the %d limit".formatted(file.getFileName(), records.size(), maxSamples));
        }

        List<ParsedSample> samples = new ArrayList<>(records.size());
        for (RecordMesg record : records) {
            Instant time = toInstant(record.getTimestamp());
            if (time == null) {
                continue; // a reading with no timestamp cannot be placed on a chart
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
                    record.getDistance()));
        }
        return samples;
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
     */
    private String mapSport(Sport sport) {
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
