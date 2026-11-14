package app.myono.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una pulizia notturna cancella a fette: tante quante servono, finché tornano piene e c'è tempo.
 *
 * <p>Il ciclo stava solo nel registro delle chiamate al modello; le altre quattro pulizie - i limiti
 * della salute, le ricevute di una fonte esterna due volte, i dispositivi ricordati - erano un {@code DELETE}
 * solo, contro la regola del database che le citava come modello (scan, giro 3, S-182). Con
 * {@code statement_timeout} a trenta secondi un arretrato grande falliva ogni notte, e cresceva.
 */
class SlicedPurgeTest {

    @Test
    @DisplayName("una fetta non piena è l'ultima")
    void aShortSliceIsTheLast() {
        List<Integer> asked = new ArrayList<>();
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> {
            asked.add(limit);
            return asked.size() < 3 ? limit : 7;
        });

        assertThat(asked).hasSize(3).allMatch(limit -> limit == SlicedPurge.SLICE);
        assertThat(outcome.removed()).isEqualTo(2 * SlicedPurge.SLICE + 7);
        assertThat(outcome.backlogLeft()).isFalse();
    }

    @Test
    @DisplayName("un arretrato senza fine si ferma al tetto, e lo dice")
    void anEndlessBacklogStopsAndSaysSo() {
        List<Integer> asked = new ArrayList<>();
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> {
            asked.add(limit);
            return limit;
        }, 10, Duration.ofMinutes(2), 5);

        assertThat(asked).hasSize(5);
        assertThat(outcome.backlogLeft()).isTrue();
    }

    @Test
    @DisplayName("il tempo finito ferma il ciclo anche sotto il tetto")
    void theBudgetStopsIt() {
        List<Integer> asked = new ArrayList<>();
        SlicedPurge.Outcome outcome = SlicedPurge.run(limit -> {
            asked.add(limit);
            return limit;
        }, 10, Duration.ZERO, 400);

        assertThat(asked).hasSize(1);
        assertThat(outcome.backlogLeft()).isTrue();
    }
}
