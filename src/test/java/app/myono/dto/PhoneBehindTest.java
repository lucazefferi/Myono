package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cosa manca ancora dal telefono, oggi (26/10, Luca: il sonno restava fermo alla notte prima finché non apriva Garmin
 * Connect).
 */
class PhoneBehindTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 27);
    private static final DailyEnergy ARRIVED = new DailyEnergy(310, true, 1450, DailyEnergy.Scope.DAY, false);
    private static final DailyEnergy WAITING = new DailyEnergy(0, false, 0, DailyEnergy.Scope.TRAINING, true);

    private static HealthStepsView steps(int count) {
        return new HealthStepsView("HEALTHKIT", TODAY, "Europe/Rome", count);
    }

    private static HealthSleepView night(LocalDate woke) {
        return new HealthSleepView("HEALTHKIT", woke, "Europe/Rome", 310);
    }

    @Test
    @DisplayName("tutto di oggi: non manca niente, e la riga non c'è")
    void nothingIsBehind() {
        PhoneBehind behind = PhoneBehind.of(steps(4200), night(TODAY), ARRIVED, "", TODAY);
        assertThat(behind.any()).isFalse();
        assertThat(behind.key()).isEmpty();
    }

    @Test
    @DisplayName("la notte arrivata è quella di ieri: manca il sonno di stanotte")
    void lastNightIsYesterdays() {
        PhoneBehind behind = PhoneBehind.of(steps(4200), night(TODAY.minusDays(1)), ARRIVED, "", TODAY);
        assertThat(behind).isEqualTo(new PhoneBehind(false, true, false));
        assertThat(behind.key()).isEqualTo("sleep");
    }

    @Test
    @DisplayName("lo zero dei passi e le calorie in arrivo mancano, ognuno con il suo nome")
    void allThreeAreBehind() {
        PhoneBehind behind = PhoneBehind.of(steps(0), night(TODAY.minusDays(2)), WAITING, null, TODAY);
        assertThat(behind.any()).isTrue();
        assertThat(behind.key()).isEqualTo("steps-sleep-energy");
    }

    @Test
    @DisplayName("una lettura spenta non manca: nessuno la legge più")
    void aSwitchedOffReadIsNotBehind() {
        PhoneBehind behind = PhoneBehind.of(steps(0), night(TODAY.minusDays(1)), WAITING, "steps sleep energy", TODAY);
        assertThat(behind).isEqualTo(PhoneBehind.NONE);
    }

    @Test
    @DisplayName("senza casella (nessun passo, nessuna notte mai arrivati) non manca niente: lo dice la casella vuota")
    void nothingEverArrived() {
        assertThat(PhoneBehind.of(null, null, ARRIVED, "", TODAY)).isEqualTo(PhoneBehind.NONE);
    }
}
