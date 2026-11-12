package app.myono.service.fit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.garmin.fit.DateTime;
import com.garmin.fit.Fit;
import com.garmin.fit.FileEncoder;
import com.garmin.fit.FileIdMesg;
import com.garmin.fit.Manufacturer;
import com.garmin.fit.SessionMesg;
import com.garmin.fit.Sport;
import com.garmin.fit.SubSport;

/**
 * Una seduta di pesi registrata dall'orologio è palestra.
 *
 * <p><b>Scan S-071.</b> Garmin scrive la palestra come {@code sport=TRAINING},
 * {@code sub_sport=STRENGTH_TRAINING}, e il parser leggeva solo lo sport: ogni seduta di pesi da
 * orologio diventava «allenamento» generico, non contava come palestra nella settimana, non chiudeva
 * la seduta in programma e non si fondeva con quella fatta nell'app. Il file qui è scritto con l'SDK
 * FIT, come lo scrive un orologio.
 *
 * <p><b>E il trail e l'HIIT</b> (10/10): il trail è una corsa con il sottotipo {@code TRAIL}, e l'HIIT uno sport suo che
 * il nostro vocabolario non nominava; erano una corsa e un «altro».
 */
class AGymWatchFileIsGymTest {

    @Test
    @DisplayName("TRAINING con sottosport STRENGTH_TRAINING si legge come palestra")
    void strengthTrainingIsStrength(@TempDir Path dir) throws IOException {
        ParsedSport read = readSport(dir, Sport.TRAINING, SubSport.STRENGTH_TRAINING);

        assertThat(read.sport()).isEqualTo("STRENGTH");
    }

    @Test
    @DisplayName("TRAINING con un altro sottosport resta allenamento generico")
    void otherTrainingStaysTraining(@TempDir Path dir) throws IOException {
        ParsedSport read = readSport(dir, Sport.TRAINING, SubSport.CARDIO_TRAINING);

        assertThat(read.sport()).isEqualTo("TRAINING");
    }

    @Test
    @DisplayName("RUNNING con sottosport TRAIL è un trail; una corsa su strada resta una corsa")
    void aTrailIsATrail(@TempDir Path dir) throws IOException {
        assertThat(readSport(dir, Sport.RUNNING, SubSport.TRAIL).sport()).isEqualTo("TRAIL");
        assertThat(readSport(dir, Sport.RUNNING, SubSport.STREET).sport()).isEqualTo("RUNNING");
    }

    @Test
    @DisplayName("HIIT, anche AMRAP o EMOM, è un allenamento, non «altro»")
    void hiitIsTraining(@TempDir Path dir) throws IOException {
        assertThat(readSport(dir, Sport.HIIT, SubSport.AMRAP).sport()).isEqualTo("TRAINING");
    }

    private record ParsedSport(String sport) {
    }

    private static ParsedSport readSport(Path dir, Sport sport, SubSport subSport) throws IOException {
        Path file = dir.resolve("palestra.fit");
        FileEncoder encoder = new FileEncoder(file.toFile(), Fit.ProtocolVersion.V2_0);
        FileIdMesg id = new FileIdMesg();
        id.setType(com.garmin.fit.File.ACTIVITY);
        id.setManufacturer(Manufacturer.GARMIN);
        id.setTimeCreated(new DateTime(1_100_000_000L));
        encoder.write(id);
        SessionMesg session = new SessionMesg();
        session.setStartTime(new DateTime(1_100_000_000L));
        session.setSport(sport);
        session.setSubSport(subSport);
        session.setTotalElapsedTime(3000f);
        session.setTotalTimerTime(2800f);
        encoder.write(session);
        encoder.close();
        assertThat(Files.size(file)).isPositive();
        return new ParsedSport(new GarminFitParser(500_000).parse(file).sportType());
    }
}
