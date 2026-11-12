package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Il test di forza ricalibra solo i carichi, alla prossima esecuzione</b> (Luca, 03/11: *«Per palestra ricalibra solo i
 * carichi nelle schede alla successiva esecuzione sempre chiedendo conferma o meno, non tocca esercizi né rep né test»*).
 * Dalla serie migliore il massimale stimato (Brzycki); per le ripetute della scheda il carico che lascia due ripetizioni in
 * riserva, al mezzo disco (2,5 kg); proposto solo se cambia di almeno un disco.
 */
class AStrengthTestSetsTheLoadsTest {

    @Test
    @DisplayName("il massimale dalla serie migliore: 75 kg per 5 sono circa 84 kg")
    void theMaxFromTheBestSet() {
        assertThat(StrengthTestLoads.oneRepMax(new BigDecimal("75"), (short) 5).doubleValue()).isBetween(84.0, 84.5);
    }

    @Test
    @DisplayName("il carico per le ripetute della scheda, con due in riserva, al mezzo disco")
    void theLoadForTheReps() {
        BigDecimal max = StrengthTestLoads.oneRepMax(new BigDecimal("75"), (short) 5);
        assertThat(StrengthTestLoads.loadFor(max, 6)).isEqualByComparingTo("67.5");
        assertThat(StrengthTestLoads.loadFor(max, 10)).isEqualByComparingTo("57.5");
    }

    @Test
    @DisplayName("quale alzata è un esercizio: lo squat, la panca piana, lo stacco da terra; non i loro parenti")
    void whichLift() {
        assertThat(StrengthTestLoads.liftOf("Squat con bilanciere")).isEqualTo(StrengthTestLoads.Lift.SQUAT);
        assertThat(StrengthTestLoads.liftOf("Panca piana")).isEqualTo(StrengthTestLoads.Lift.BENCH);
        assertThat(StrengthTestLoads.liftOf("Stacco da terra")).isEqualTo(StrengthTestLoads.Lift.DEADLIFT);
        assertThat(StrengthTestLoads.liftOf("Stacco rumeno")).isNull();
        assertThat(StrengthTestLoads.liftOf("Split squat bulgaro")).isNull();
        assertThat(StrengthTestLoads.liftOf("Panca inclinata")).isNull();
        assertThat(StrengthTestLoads.liftOf("Military press")).isNull();
    }

    @Test
    @DisplayName("le ripetute della scheda: «6», «8-10» vale 8, «AMRAP» niente")
    void theReps() {
        assertThat(StrengthTestLoads.repsOf("6")).isEqualTo(6);
        assertThat(StrengthTestLoads.repsOf("8-10")).isEqualTo(8);
        assertThat(StrengthTestLoads.repsOf("AMRAP")).isNull();
    }
}
