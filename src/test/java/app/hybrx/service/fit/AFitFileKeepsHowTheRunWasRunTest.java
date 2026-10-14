package app.hybrx.service.fit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.garmin.fit.DateTime;
import com.garmin.fit.FileEncoder;
import com.garmin.fit.FileIdMesg;
import com.garmin.fit.Fit;
import com.garmin.fit.Manufacturer;
import com.garmin.fit.RecordMesg;
import com.garmin.fit.SessionMesg;
import com.garmin.fit.Sport;

import app.hybrx.dto.ParsedActivity;
import app.hybrx.dto.ParsedSample;

/**
 * Un {@code .FIT} porta la dinamica di corsa, e il lettore la tiene (14/10).
 *
 * <p>Luca: <i>«deve anche registrare oscillazione e rapporto verticale e tempo di contatto»</i>. Il file e' scritto
 * con l'SDK, come lo scrive un orologio con la dinamica di corsa: la media nella sessione, e lettura per lettura.
 */
class AFitFileKeepsHowTheRunWasRunTest {

    @Test
    @DisplayName("oscillazione, rapporto verticale e tempo di contatto: la media della sessione e ogni lettura")
    void theRunningDynamicsAreRead(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("corsa.fit");
        FileEncoder encoder = new FileEncoder(file.toFile(), Fit.ProtocolVersion.V2_0);
        FileIdMesg id = new FileIdMesg();
        id.setType(com.garmin.fit.File.ACTIVITY);
        id.setManufacturer(Manufacturer.GARMIN);
        id.setTimeCreated(new DateTime(1_100_000_000L));
        encoder.write(id);
        for (int second = 0; second < 3; second++) {
            RecordMesg record = new RecordMesg();
            record.setTimestamp(new DateTime(1_100_000_000L + second));
            record.setHeartRate((short) 150);
            record.setVerticalOscillation(84.5f);
            record.setVerticalRatio(7.8f);
            record.setStanceTime(245f);
            encoder.write(record);
        }
        SessionMesg session = new SessionMesg();
        session.setStartTime(new DateTime(1_100_000_000L));
        session.setSport(Sport.RUNNING);
        session.setTotalElapsedTime(3f);
        session.setTotalTimerTime(3f);
        session.setAvgVerticalOscillation(84.5f);
        session.setAvgVerticalRatio(7.8f);
        session.setAvgStanceTime(245.3f);
        encoder.write(session);
        encoder.close();

        ParsedActivity activity = new GarminFitParser(500_000).parse(file);

        assertThat(activity.runningForm().verticalOscillationMm()).isEqualByComparingTo("84.5");
        assertThat(activity.runningForm().verticalRatioPercent()).isEqualByComparingTo("7.80");
        assertThat(activity.runningForm().groundContactMs()).isEqualTo(245);
        ParsedSample first = activity.samples().get(0);
        assertThat(first.verticalOscillationMm()).isEqualTo(84.5f);
        assertThat(first.verticalRatio()).isEqualTo(7.8f);
        assertThat(first.groundContactMs()).isEqualTo(245);
    }
}
