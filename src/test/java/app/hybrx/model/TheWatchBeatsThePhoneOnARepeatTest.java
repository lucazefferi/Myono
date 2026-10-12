package app.hybrx.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una ripetuta misurata dal telefono con le ripetute dal vivo (V160, lotto 2): i giri dell'orologio la sostituiscono, perche'
 * misurano meglio; una scritta a mano resta, come sempre («i tempi scritti restano»).
 */
class TheWatchBeatsThePhoneOnARepeatTest {

    private static WorkoutBlockRep rep() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), UUID.randomUUID(), null, "Ripetute",
                SportType.RUNNING);
        WorkoutBlockLog block = session.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK, 1000, null, null, 90,
                null, true);
        return block.addRep(UUID.randomUUID(), new TrainingPlanBlock.SetPlan(1000, null, null, 90));
    }

    @Test
    @DisplayName("il giro dell'orologio prende il posto del tempo del telefono, e il segno se ne va")
    void theLapReplacesThePhone() {
        WorkoutBlockRep rep = rep();
        rep.measuredByPhone(276, 1012, 92);
        assertThat(rep.isFromPhone()).isTrue();
        assertThat(rep.isCompleted()).isTrue();

        assertThat(rep.fillFromLap(4, 271, null, 90)).isTrue();

        assertThat(rep.getTimeS()).isEqualTo(271);
        assertThat(rep.getDistanceM()).as("i metri del telefono non restano accanto al tempo dell'orologio").isNull();
        assertThat(rep.getRecoveryS()).isEqualTo(90);
        assertThat(rep.getFromLap()).isEqualTo((short) 4);
        assertThat(rep.isFromPhone()).isFalse();
        assertThat(rep.fillFromLap(4, 271, null, 90)).as("rifatto con gli stessi giri, niente").isFalse();
    }

    @Test
    @DisplayName("un tempo scritto a mano resta, e una serie non corsa dal telefono resta vuota e senza spunta")
    void writtenStays() {
        WorkoutBlockRep written = rep();
        written.update(280, null, null);
        written.fillFromLap(2, 271, null, 90);
        assertThat(written.getTimeS()).isEqualTo(280);

        WorkoutBlockRep notRun = rep();
        notRun.measuredByPhone(null, null, null);
        assertThat(notRun.isCompleted()).isFalse();
        assertThat(notRun.isFromPhone()).isFalse();
    }
}
