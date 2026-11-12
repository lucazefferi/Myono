package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlanBlockView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * <b>Una scheda a blocchi arriva al coach in una riga, con i conti gia' fatti</b> (V149, DA-FARE §37 L5): la seduta di
 * corsa legata a una scheda diceva al modello solo il nome, e il modello si inventava cosa c'era dentro.
 */
class PlanBlocksInWordsTest {

    @Test
    @DisplayName("i blocchi in fila, con le ripetizioni, il bersaglio, il recupero e il totale calcolato da Java")
    void theBlocksAreOneLine() {
        TrainingPlanView plan = new TrainingPlanView(UUID.randomUUID(), "Ripetute", null, List.of(), 0,
                SportType.RUNNING, List.of(
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WARMUP, 1, 2000, null, "6:00/km", null, null),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 6, 1000, null, "4:38/km", 90, null),
                        app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.COOLDOWN, 1, null, 600, null, null, null)));

        assertThat(PlanBlocksInWords.of(plan)).isEqualTo("warm-up 2 km at 6:00/km; work 6 x 1000 m at 4:38/km,"
                + " 90 s recovery; cool-down 10:00. Total 8 km, about 57 min.");
    }

    @Test
    @DisplayName("una stazione di Hyrox si nomina, e senza tempo i minuti non si dicono")
    void aStationIsNamed() {
        TrainingPlanView hyrox = new TrainingPlanView(UUID.randomUUID(), "Stazioni", null, List.of(), 0,
                SportType.HYROX, List.of(app.myono.dto.UniformBlocks.view(UUID.randomUUID(), Kind.WORK, 2, 50, null, null, 60,
                        HyroxStation.SLED_PUSH)));
        assertThat(PlanBlocksInWords.of(hyrox)).isEqualTo("work 2 x 50 m sled push, 60 s recovery. Total 0.1 km.");
    }
}
