package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * What a page sends for a run card written by Myono (12/12): the session, the kilometres OR the minutes - Luca, «box per
 * inserire km con tendina, anche il tempo, e selezionando uno l'altro diventa grigio» - and the athlete's words.
 */
class RunBriefTest {

    @Test
    @DisplayName("i km o il tempo, uno dei due, e fra quelli proposti")
    void kilometresOrTime() {
        RunBrief byKm = RunBrief.read(SportType.RUNNING, "ZONE2", "", "10", null).brief();
        assertThat(byKm.km()).isEqualTo(10);
        assertThat(byKm.minutes()).isNull();
        assertThat(byKm.byDistance()).isTrue();

        RunBrief byTime = RunBrief.read(SportType.TRAIL, "HILLS", "60", null, "").brief();
        assertThat(byTime.minutes()).isEqualTo(60);
        assertThat(byTime.km()).isNull();

        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", "60", "10", null).errorKey())
                .as("tutti e due: senza script le tendine partono insieme").isEqualTo("run.write.error.length");
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", null, " ", null).errorKey())
                .as("nessuno dei due").isEqualTo("run.write.error.length");
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", "61", null, null).errorKey())
                .as("un tempo che la tendina non ha").isEqualTo("run.write.error.brief");
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", null, "1e3", null).errorKey()).isEqualTo("run.write.error.brief");
    }

    @Test
    @DisplayName("la seduta è dello sport; senza, la sceglie Myono; uno sport senza schede scritte è rifiutato")
    void theKindBelongsToTheSport() {
        assertThat(RunBrief.read(SportType.RUNNING, null, "45", null, null).brief().kind()).isEqualTo(RunBrief.Kind.ANY);
        assertThat(RunBrief.read(SportType.TRAIL, "INTERVALS", "45", null, null).errorKey())
                .as("le ripetute non sono fra quelle del trail").isEqualTo("run.write.error.brief");
        assertThat(RunBrief.read(SportType.STRENGTH, "ZONE2", "45", null, null).errorKey())
                .isEqualTo("run.write.error.brief");
    }

    @Test
    @DisplayName("le parole dell'atleta: vuote senza, tagliate al limite della casella")
    void theWishes() {
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", "45", null, null).brief().wishes())
                .as("una casella vuota mandava un 500 (12/12)").isEmpty();
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", "45", null, "").brief().wishes()).isEmpty();
        assertThat(RunBrief.read(SportType.RUNNING, "ZONE2", "45", null, "x".repeat(900)).brief().wishes())
                .hasSizeLessThanOrEqualTo(TextLimits.RUN_WISHES);
    }
}
