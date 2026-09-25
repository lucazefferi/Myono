package app.hybrx.service.strava;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

import app.hybrx.dto.ActivityLap;
import app.hybrx.dto.ParsedSample;

/**
 * Strava's streams, turned into the readings of a workout - the same readings a {@code .FIT} gives -
 * and its laps, turned into the rows of the lap table ({@link #lapsOf}).
 *
 * <p>Asked for on 25/09: <i>«se strava manda dati telemetrici prendili assolutamente»</i>, <i>«quanti
 * più dati possibili»</i>. Strava serves them with one call per activity, one list per quantity, all
 * of the same length and aligned on the {@code time} list, seconds from the start.
 *
 * <p><b>What is asked, and what is not.</b> Every stream that says how the workout went and has a
 * place to go ({@code telemetry_samples}): time, distance, altitude, speed (and the pace from it),
 * heart rate, cadence, power. Not {@code latlng}: the position is the most sensitive thing the
 * application could hold, and it holds none ({@code docs/lavoro/DA-FARE.md} §13.2). Not {@code temp}
 * and {@code grade_smooth} yet: they need two columns on the telemetry table, and that migration
 * waits for the CI to run it against TimescaleDB first. The ground-contact time asked for with them is
 * not a Strava stream at all: Garmin's running dynamics travel only in the {@code .FIT}.
 */
final class StravaStreams {

    /** The streams asked for, in Strava's names. */
    static final String KEYS = "time,distance,altitude,velocity_smooth,heartrate,cadence,watts";

    /** Below this a speed is standing still, and a pace from it would be minutes per metre. */
    private static final float STANDING = 0.1f;

    private StravaStreams() {
    }

    /**
     * One reading per entry of the {@code time} stream; a quantity Strava has not recorded - no power
     * meter, no strap - stays empty. Without a time stream there is nothing to put on a chart.
     *
     * @param streams Strava's answer asked with {@code key_by_type=true}: an object with one member
     *     per stream, each carrying its values in {@code data}
     */
    static List<ParsedSample> toSamples(Instant start, JsonNode streams) {
        JsonNode time = data(streams, "time");
        if (start == null || !time.isArray() || time.isEmpty()) {
            return List.of();
        }
        JsonNode distance = data(streams, "distance");
        JsonNode altitude = data(streams, "altitude");
        JsonNode speed = data(streams, "velocity_smooth");
        JsonNode heartRate = data(streams, "heartrate");
        JsonNode cadence = data(streams, "cadence");
        JsonNode power = data(streams, "watts");

        List<ParsedSample> samples = new ArrayList<>(time.size());
        for (int i = 0; i < time.size(); i++) {
            JsonNode second = time.get(i);
            if (!second.isNumber()) {
                continue;
            }
            Float metresPerSecond = decimal(speed, i);
            samples.add(new ParsedSample(
                    start.plusSeconds(second.asLong()),
                    whole(heartRate, i),
                    metresPerSecond,
                    metresPerSecond == null || metresPerSecond <= STANDING ? null : 1000f / metresPerSecond,
                    whole(power, i),
                    whole(cadence, i),
                    decimal(altitude, i),
                    decimal(distance, i)));
        }
        return samples;
    }

    private static JsonNode data(JsonNode streams, String type) {
        return streams == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance()
                : streams.path(type).path("data");
    }

    private static Integer whole(JsonNode values, int index) {
        JsonNode value = values.path(index);
        return value.isNumber() ? (int) Math.round(value.asDouble()) : null;
    }

    /**
     * The laps of an activity, from its detail ({@code GET /activities/{id}}): the watch's own table,
     * «Hybrx non mostra i lap» (25/09). Strava gives each lap's elapsed time in whole seconds and its
     * distance in metres; a lap without a time is not one. Empty when the activity has none - one
     * typed in on Strava's site.
     */
    static List<ActivityLap> lapsOf(JsonNode activity) {
        List<ActivityLap> laps = new ArrayList<>();
        for (JsonNode lap : activity.path("laps")) {
            JsonNode elapsed = lap.path("elapsed_time");
            if (!elapsed.isNumber()) {
                continue;
            }
            JsonNode distance = lap.path("distance");
            laps.add(new ActivityLap(laps.size() + 1, elapsed.asDouble(),
                    distance.isNumber() ? distance.asDouble() : null));
        }
        return laps;
    }

    private static Float decimal(JsonNode values, int index) {
        JsonNode value = values.path(index);
        return value.isNumber() ? (float) value.asDouble() : null;
    }
}
