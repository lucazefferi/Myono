package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.RaceDistance;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The answers of «Che gara è?» and «Quando e dove?», and what they make of a race (29/12). */
class ARaceSaysWhatItIsTest {

    private static RaceAnswer race(SportType sport, RaceDistance distance, String km) {
        return RaceAnswer.NONE.is(sport, null, distance, km == null ? null : new BigDecimal(km), null, null);
    }

    @Test
    @DisplayName("la mezza, la maratona e Hyrox hanno il loro blocco, anche scritte in chilometri; un trail di 21 km no")
    void theRacesWithABlock() {
        assertThat(race(SportType.RUNNING, RaceDistance.HALF, null).goal()).isEqualTo(RaceGoal.HALF_MARATHON);
        assertThat(race(SportType.RUNNING, RaceDistance.OTHER, "21").goal()).isEqualTo(RaceGoal.HALF_MARATHON);
        assertThat(race(SportType.RUNNING, RaceDistance.OTHER, "42.2").goal()).isEqualTo(RaceGoal.MARATHON);
        assertThat(race(SportType.RUNNING, RaceDistance.OTHER, "15").goal()).isNull();
        assertThat(race(SportType.HYROX, null, null).goal()).isEqualTo(RaceGoal.HYROX);
        assertThat(race(SportType.TRAIL, null, "21").goal()).isNull();
    }

    @Test
    @DisplayName("sulla strada la distanza serve; altrove la dice chi la sa, e uno sport scritto a mano ha il suo nome")
    void whatEachSportHasToSay() {
        assertThat(race(SportType.RUNNING, null, null).knowsWhat()).isFalse();
        assertThat(race(SportType.RUNNING, RaceDistance.OTHER, null).knowsWhat()).isFalse();
        assertThat(race(SportType.RUNNING, RaceDistance.KM10, null).knowsWhat()).isTrue();
        assertThat(race(SportType.TRAIL, null, null).knowsWhat()).isTrue();
        assertThat(race(SportType.OTHER, null, null).knowsWhat()).isFalse();
        assertThat(RaceAnswer.NONE.is(SportType.OTHER, "Duathlon", null, null, null, null).knowsWhat()).isTrue();
        assertThat(RaceAnswer.NONE.knowsWhat()).isFalse();
    }

    @Test
    @DisplayName("i numeri scritti si leggono con la virgola o col punto; uno che non si legge si dice, non si perde")
    void theNumbersTyped() {
        assertThat(RaceCourse.typed("21,1", "900", "  Sirolo   (AN) ")).isEqualTo(new RaceCourse(new BigDecimal("21.1"), 900, "Sirolo (AN)"));
        assertThat(RaceCourse.typed(" ", null, "")).isEqualTo(RaceCourse.NONE);
        assertThat(RaceCourse.typed("ventuno", null, null)).isNull();
        assertThat(RaceCourse.typed("21", "900 m", null)).isNull();
        assertThat(RaceCourse.typed("21", "30001", null)).isNull();
        assertThat(new RaceCourse(new BigDecimal("21.1"), null, null).kmAsWritten(Locale.ITALIAN)).isEqualTo("21,1");
        assertThat(new RaceCourse(new BigDecimal("10"), null, null).kmAsWritten(Locale.ITALIAN)).as("non «1E+1»").isEqualTo("10");
        assertThat(new RaceCourse(new BigDecimal("15"), null, null).over(new RaceCourse(BigDecimal.TEN, 300, "Prato")))
                .as("quello che non si dice resta com'era").isEqualTo(new RaceCourse(new BigDecimal("15"), 300, "Prato"));
    }

    @Test
    @DisplayName("al coach c'è qualcosa da leggere solo con il dislivello o le parole dell'atleta")
    void whatTheCoachHasToWeigh() {
        assertThat(RaceBrief.of(race(SportType.RUNNING, RaceDistance.HALF, null)).saysMore()).isFalse();
        assertThat(RaceBrief.of(RaceAnswer.NONE.is(SportType.TRAIL, null, null, null, 900, " ")).saysMore()).isTrue();
        assertThat(RaceBrief.of(RaceAnswer.NONE.is(SportType.RUNNING, null, RaceDistance.HALF, null, null, "Tanti ponti")).saysMore()).isTrue();
        RaceBrief theirs = RaceBrief.of(RaceAnswer.NONE.is(SportType.OTHER, "Duathlon", null, null, null, null));
        assertThat(theirs.sport()).isEqualTo(SportType.OTHER);
        assertThat(theirs.sportName()).as("lo sport scritto a mano arriva con il suo nome").isEqualTo("Duathlon");
    }
}
