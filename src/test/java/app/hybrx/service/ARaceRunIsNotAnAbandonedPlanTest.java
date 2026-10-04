package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.model.CycleStatus;
import app.hybrx.model.MacroCycle;
import app.hybrx.model.RaceGoal;
import app.hybrx.repository.MacroCycleRepository;

/**
 * Una gara corsa non è un piano abbandonato.
 *
 * <p>{@code CycleStatus} ha tre stati e non un booleano proprio per questo: una preparazione
 * portata fino alla gara è uno storico da cui si impara, una lasciata a metà è un piano che non ha
 * avuto seguito. Ma aprire un piano nuovo chiudeva il precedente sempre come {@code ABANDONED},
 * anche dopo la gara: {@code FINISHED} non lo scriveva nessuno (scan S-142).
 */
class ARaceRunIsNotAnAbandonedPlanTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 24);

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    /** Il blocco aperto, con la gara nel giorno dato, e poi un piano nuovo verso un'altra gara. */
    private MacroCycle previousWithRaceOn(LocalDate raceOn) {
        MacroCycle previous = new MacroCycle(ATHLETE, RaceGoal.HALF_MARATHON,
                raceOn.minusWeeks(10), raceOn);
        when(clock.now(ATHLETE))
                .thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        when(cycles.findByUserIdAndStatusAndGoalIsNotNull(ATHLETE, CycleStatus.ACTIVE))
                .thenReturn(Optional.of(previous));
        when(cycles.save(any())).thenAnswer(call -> call.getArgument(0));

        new MacroCycleService(cycles, clock, true).open(ATHLETE, RaceGoal.MARATHON,
                TODAY.plusWeeks(12), (short) 4, null, null, null, false);
        return previous;
    }

    @Test
    @DisplayName("la gara è passata: il blocco che la preparava è finito, non abbandonato")
    void aRaceBehindUsIsFinished() {
        assertThat(previousWithRaceOn(TODAY.minusDays(3)).getStatus())
                .isEqualTo(CycleStatus.FINISHED);
    }

    @Test
    @DisplayName("il giorno stesso della gara conta come corsa")
    void raceDayCountsAsRun() {
        assertThat(previousWithRaceOn(TODAY).getStatus()).isEqualTo(CycleStatus.FINISHED);
    }

    @Test
    @DisplayName("la gara è ancora davanti: il blocco lasciato è abbandonato")
    void aRaceStillAheadIsAbandoned() {
        assertThat(previousWithRaceOn(TODAY.plusWeeks(2)).getStatus())
                .isEqualTo(CycleStatus.ABANDONED);
    }
}
