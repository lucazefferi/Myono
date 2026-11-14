package app.myono.service.fit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.garmin.fit.DateTime;
import com.garmin.fit.Fit;
import com.garmin.fit.FileEncoder;
import com.garmin.fit.FileIdMesg;
import com.garmin.fit.LapMesg;
import com.garmin.fit.Manufacturer;
import com.garmin.fit.SessionMesg;
import com.garmin.fit.Sport;

import app.myono.dto.ActivityLap;

/**
 * Un {@code .FIT} porta i suoi lap, e il lettore li tiene.
 *
 * <p>Luca, 25/09, con la tabella dei lap di Garmin accanto: <i>«Myono non mostra i lap nei dettagli
 * attività, aggiungere»</i>. Il file qui è scritto con l'SDK FIT, come lo scrive un orologio: due lap
 * da un chilometro con i decimi, e l'ultimo pezzetto di 7,5 metri.
 */
class AFitFileKeepsItsLapsTest {

    @Test
    @DisplayName("i lap del file, in ordine, con il tempo coi decimi e la distanza")
    void theLapsAreRead(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("corsa.fit");
        FileEncoder encoder = new FileEncoder(file.toFile(), Fit.ProtocolVersion.V2_0);
        FileIdMesg id = new FileIdMesg();
        id.setType(com.garmin.fit.File.ACTIVITY);
        id.setManufacturer(Manufacturer.GARMIN);
        id.setTimeCreated(new DateTime(1_100_000_000L));
        encoder.write(id);
        encoder.write(lap(317.7f, 1000f));
        encoder.write(lap(309.8f, 1000f));
        encoder.write(lap(1.5f, 7.5f));
        SessionMesg session = new SessionMesg();
        session.setStartTime(new DateTime(1_100_000_000L));
        session.setSport(Sport.RUNNING);
        session.setTotalElapsedTime(629f);
        session.setTotalTimerTime(629f);
        encoder.write(session);
        encoder.close();

        var laps = new GarminFitParser(500_000).parse(file).laps();

        assertThat(laps).extracting(ActivityLap::index).containsExactly(1, 2, 3);
        assertThat(laps.get(0).elapsedSeconds()).isCloseTo(317.7, org.assertj.core.data.Offset.offset(0.01));
        assertThat(laps.get(0).distanceMeters()).isEqualTo(1000.0);
        assertThat(laps.get(2).distanceMeters()).isCloseTo(7.5, org.assertj.core.data.Offset.offset(0.01));
    }

    private static LapMesg lap(float seconds, float meters) {
        LapMesg lap = new LapMesg();
        lap.setStartTime(new DateTime(1_100_000_000L));
        lap.setTotalElapsedTime(seconds);
        lap.setTotalTimerTime(seconds);
        lap.setTotalDistance(meters);
        return lap;
    }
}
