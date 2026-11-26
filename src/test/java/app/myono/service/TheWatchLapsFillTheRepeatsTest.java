package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivityLap;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.dto.WorkoutBlockRepView;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * I giri dell'orologio riempiono le ripetute (09/10, DA-FARE §37 L5; Luca: «Giri dell'orologio», «Per distanza»).
 *
 * <p>Un giro e' la ripetuta quando la sua distanza e' quella del blocco, con il cinque per cento di tolleranza, o su un
 * blocco a tempo quando la sua durata e' quella del blocco; il giro dopo una ripetuta e' il recupero. Dove la scheda
 * scrive un passo, il giro deve anche esserci vicino: e' quello che tiene i chilometri automatici del riscaldamento lontani
 * dalle ripetute da mille.
 */
class TheWatchLapsFillTheRepeatsTest {

    private static List<WorkoutBlockRepView> reps(int n) {
        List<WorkoutBlockRepView> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            out.add(new WorkoutBlockRepView(UUID.randomUUID(), i, null, null, null, false, false));
        }
        return out;
    }

    private static WorkoutBlockLogView block(int number, Kind kind, Integer distance, Integer duration, String target,
            Integer recovery, int repeats) {
        return new WorkoutBlockLogView(UUID.randomUUID(), number, kind, distance, duration, target, recovery, null, null,
                false, SportType.RUNNING, reps(repeats));
    }

    private static ActivityLap lap(int index, double seconds, Double metres) {
        return new ActivityLap(index, seconds, metres);
    }

    /** Riscaldamento 2 km, 6 × 1000 a 4:30 con 1:30 di recupero, defaticamento 10:00. */
    private static List<WorkoutBlockLogView> intervals() {
        return List.of(block(1, Kind.WARMUP, 2000, null, "6:00/km", null, 1),
                block(2, Kind.WORK, 1000, null, "4:30/km", 90, 6),
                block(3, Kind.COOLDOWN, null, 600, null, null, 1));
    }

    @Test
    @DisplayName("il tasto giro premuto a ogni cambio: riscaldamento, sei ripetute con il recupero dopo, defaticamento")
    void lapByLap() {
        List<ActivityLap> laps = new ArrayList<>();
        laps.add(lap(1, 721.4, 2003.0));
        int[] times = {267, 271, 269, 279, 268, 266};
        int index = 2;
        for (int i = 0; i < times.length; i++) {
            laps.add(lap(index++, times[i] + 0.4, 1004.0));
            if (i < times.length - 1) {
                laps.add(lap(index++, 92, 310.0));
            }
        }
        laps.add(lap(index, 600.2, 1650.0));

        List<WatchLaps.Fill> fills = WatchLaps.match(intervals(), laps);

        assertThat(fills).hasSize(8);
        assertThat(fills.get(0)).isEqualTo(new WatchLaps.Fill(0, 0, 1, 721, null, null));
        assertThat(fills.get(1)).as("la prima ripetuta e' il giro 2, il recupero il giro 3")
                .isEqualTo(new WatchLaps.Fill(1, 0, 2, 267, null, 92));
        assertThat(fills.get(4)).isEqualTo(new WatchLaps.Fill(1, 3, 8, 279, null, 92));
        assertThat(fills.get(6)).as("dopo l'ultima ripetuta non c'e' recupero").isEqualTo(
                new WatchLaps.Fill(1, 5, 12, 266, null, null));
        assertThat(fills.get(7)).as("un blocco a tempo prende anche la distanza fatta")
                .isEqualTo(new WatchLaps.Fill(2, 0, 13, 600, 1650, null));
    }

    @Test
    @DisplayName("i chilometri automatici del riscaldamento non diventano ripetute: il passo non e' quello della scheda")
    void autoLapsAreNotRepeats() {
        List<ActivityLap> laps = List.of(lap(1, 362, 1000.0), lap(2, 358, 1000.0), lap(3, 268, 1000.0),
                lap(4, 90, 300.0), lap(5, 272, 1000.0));

        List<WatchLaps.Fill> fills = WatchLaps.match(intervals(), laps);

        assertThat(fills).as("il riscaldamento da 2 km non ha un giro suo; le ripetute partono dal giro 3")
                .extracting(WatchLaps.Fill::lap).containsExactly(3, 5);
        assertThat(fills.get(0).recoveryS()).isEqualTo(90);
    }

    @Test
    @DisplayName("il fartlek: tratti e recuperi da due minuti tutti e due, uno si' e uno no")
    void theFartlekAlternates() {
        List<WorkoutBlockLogView> fartlek = List.of(block(1, Kind.WORK, null, 120, "4:55/km", 120, 3));
        List<ActivityLap> laps = List.of(lap(1, 120.3, 430.0), lap(2, 119.8, 300.0), lap(3, 120.1, 425.0),
                lap(4, 120.6, 290.0), lap(5, 119.9, 440.0));

        assertThat(WatchLaps.match(fartlek, laps)).containsExactly(
                new WatchLaps.Fill(0, 0, 1, 120, 430, 120),
                new WatchLaps.Fill(0, 1, 3, 120, 425, 121),
                new WatchLaps.Fill(0, 2, 5, 120, 440, null));
    }

    @Test
    @DisplayName("le serie diverse (V157): ogni ripetuta cerca il giro della sua serie, il duemila quello da due km")
    void eachSetFindsItsLap() {
        List<WorkoutBlockRepView> reps = List.of(
                new WorkoutBlockRepView(UUID.randomUUID(), 1, null, null, null, false, false, null,
                        new app.myono.model.TrainingPlanBlock.SetPlan(1000, null, "4:30", 90)),
                new WorkoutBlockRepView(UUID.randomUUID(), 2, null, null, null, false, false, null,
                        new app.myono.model.TrainingPlanBlock.SetPlan(1000, null, "4:25", 120)),
                new WorkoutBlockRepView(UUID.randomUUID(), 3, null, null, null, false, false, null,
                        new app.myono.model.TrainingPlanBlock.SetPlan(2000, null, "4:40", null)));
        WorkoutBlockLogView mixed = new WorkoutBlockLogView(UUID.randomUUID(), 1, Kind.WORK, 1000, null, "4:30", 90,
                null, null, false, SportType.RUNNING, reps);
        List<ActivityLap> laps = List.of(lap(1, 268.2, 1004.0), lap(2, 91, 300.0), lap(3, 265, 1001.0),
                lap(4, 121, 400.0), lap(5, 562, 2005.0));

        assertThat(WatchLaps.match(List.of(mixed), laps)).containsExactly(
                new WatchLaps.Fill(0, 0, 1, 268, null, 91),
                new WatchLaps.Fill(0, 1, 3, 265, null, 121),
                new WatchLaps.Fill(0, 2, 5, 562, null, null));
    }

    /**
     * Un Hyrox unito all'orologio (10/10): corsa, SkiErg da 1000, corsa. Sullo SkiErg l'orologio misura quaranta metri,
     * e la stazione cercava il giro da un chilometro dopo - quello della seconda corsa.
     */
    @Test
    @DisplayName("una stazione Hyrox non prende il giro della corsa dopo di lei")
    void aStationDoesNotTakeTheRunsLap() {
        List<WorkoutBlockLogView> hyrox = List.of(block(1, Kind.WORK, 1000, null, null, null, 1),
                new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, null, null,
                        app.myono.model.HyroxStation.SKI_ERG, null, false, SportType.HYROX, reps(1)),
                block(3, Kind.WORK, 1000, null, null, null, 1));
        List<ActivityLap> laps = List.of(lap(1, 301.2, 1002.0), lap(2, 262, 40.0), lap(3, 296.4, 998.0));

        assertThat(WatchLaps.match(hyrox, laps)).containsExactly(
                new WatchLaps.Fill(0, 0, 1, 301, null, null),
                new WatchLaps.Fill(2, 0, 3, 296, null, null));
    }

    /**
     * E così un blocco che nomina un esercizio del catalogo (V251): i mille metri al vogatore di un WOD non sono un giro
     * dell'orologio, per la stessa ragione dello SkiErg di Hyrox. Senza la regola prendevano il giro della corsa dopo.
     */
    @Test
    @DisplayName("un blocco che nomina un esercizio non prende il giro della corsa dopo")
    void aNamedExerciseDoesNotTakeTheRunsLap() {
        List<WorkoutBlockLogView> wod = List.of(block(1, Kind.WORK, 1000, null, null, null, 1),
                new WorkoutBlockLogView(UUID.randomUUID(), 2, Kind.WORK, 1000, null, null, null, null, null, false,
                        SportType.CROSSFIT, reps(1), null, null, "Rowing_Stationary"),
                block(3, Kind.WORK, 1000, null, null, null, 1));
        List<ActivityLap> laps = List.of(lap(1, 301.2, 1002.0), lap(2, 262, 40.0), lap(3, 296.4, 998.0));

        assertThat(WatchLaps.match(wod, laps)).containsExactly(
                new WatchLaps.Fill(0, 0, 1, 301, null, null),
                new WatchLaps.Fill(2, 0, 3, 296, null, null));
    }

    @Test
    @DisplayName("senza giri, o con giri che non sono i blocchi, non si riempie niente")
    void nothingFits() {
        assertThat(WatchLaps.match(intervals(), List.of())).isEmpty();
        assertThat(WatchLaps.match(intervals(), List.of(lap(1, 3000, 10000.0)))).isEmpty();
    }

    @Test
    @DisplayName("quello scritto resta: il giro riempie solo il vuoto, e spunta la ripetuta")
    void whatIsWrittenStays() {
        app.myono.model.WorkoutSession session = new app.myono.model.WorkoutSession(UUID.randomUUID(),
                UUID.randomUUID(), null, "Ripetute", SportType.RUNNING);
        app.myono.model.WorkoutBlockLog log = session.addBlock(UUID.randomUUID(), Kind.WORK, 1000, null, "4:30/km", 90,
                null, true);
        app.myono.model.WorkoutBlockRep written = log.addRep(UUID.randomUUID(), true);
        written.update(270, null, null);
        app.myono.model.WorkoutBlockRep empty = log.addRep(UUID.randomUUID(), true);

        assertThat(written.fillFromLap(2, 268, null, 92)).as("il recupero vuoto si riempie").isTrue();
        assertThat(written.getTimeS()).as("il tempo scritto resta").isEqualTo(270);
        assertThat(written.getRecoveryS()).isEqualTo(92);
        assertThat(written.getFromLap()).as("il tempo non viene dal giro").isNull();
        assertThat(written.isCompleted()).isTrue();

        assertThat(empty.fillFromLap(4, 271, null, null)).isTrue();
        assertThat(empty.getTimeS()).isEqualTo(271);
        assertThat(empty.getFromLap()).isEqualTo((short) 4);
        assertThat(empty.fillFromLap(4, 271, null, null)).as("la seconda volta non cambia niente").isFalse();
    }
}
