package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The heart rate in twelve columns of two hours and the night in steps (15/12, Luca: «12 colonne, una ogni due ore», «Sonno a
 * gradini»): what the phone sends is held to its shape, stored in the text V292 checks, and drawn back the way the approved mock
 * draws it.
 */
class TheHeartAndTheNightAreDrawnTest {

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

    private static List<HealthHeartUpload.Band> twelve(HealthHeartUpload.Band... first) {
        List<HealthHeartUpload.Band> slots = new ArrayList<>(Collections.nCopies(HealthHeartUpload.SLOTS, null));
        for (int i = 0; i < first.length; i++) {
            slots.set(i, first[i]);
        }
        return slots;
    }

    @Test
    @DisplayName("a day of twelve bands is valid, and a band upside down, out of bounds or a day of eleven are not")
    void theBandsHoldTheirShape() {
        LocalDate day = LocalDate.of(2026, 12, 15);
        assertThat(VALIDATOR.validate(new HealthHeartUpload.Day(day, null, null,
                twelve(new HealthHeartUpload.Band(47, 62))))).isEmpty();
        assertThat(VALIDATOR.validate(new HealthHeartUpload.Day(day, null, null,
                twelve(new HealthHeartUpload.Band(70, 62))))).isNotEmpty();
        assertThat(VALIDATOR.validate(new HealthHeartUpload.Day(day, null, null,
                twelve(new HealthHeartUpload.Band(20, 62))))).isNotEmpty();
        assertThat(VALIDATOR.validate(new HealthHeartUpload.Day(day, null, null,
                twelve(new HealthHeartUpload.Band(47, 62)).subList(0, 11)))).isNotEmpty();
        assertThat(VALIDATOR.validate(new HealthHeartUpload.Day(day, null, null, twelve()))).as("a day with nothing")
                .isNotEmpty();
    }

    @Test
    @DisplayName("a stretch of the night goes forward inside the window, in a stage the server knows")
    void theStagesHoldTheirShape() {
        assertThat(VALIDATOR.validate(new HealthSleepUpload.Stage("DEEP", 300, 340))).isEmpty();
        assertThat(VALIDATOR.validate(new HealthSleepUpload.Stage("LIGHT", 300, 340))).isNotEmpty();
        assertThat(VALIDATOR.validate(new HealthSleepUpload.Stage("REM", 340, 340))).isNotEmpty();
        assertThat(VALIDATOR.validate(new HealthSleepUpload.Stage("REM", 300, 1081))).isNotEmpty();
        assertThat(PhoneShapesText.inOrder(List.of(new HealthSleepUpload.Stage("CORE", 300, 340),
                new HealthSleepUpload.Stage("DEEP", 340, 380)))).isTrue();
        assertThat(PhoneShapesText.inOrder(List.of(new HealthSleepUpload.Stage("CORE", 300, 340),
                new HealthSleepUpload.Stage("DEEP", 330, 380)))).isFalse();
    }

    @Test
    @DisplayName("the text V292 stores reads back as it was written")
    void theTextReadsBack() {
        String bands = PhoneShapesText.bands(twelve(null, new HealthHeartUpload.Band(47, 62)));
        assertThat(bands).isEqualTo(",47-62,,,,,,,,,,").matches("^(([0-9]{2,3}-[0-9]{2,3})?,){11}([0-9]{2,3}-[0-9]{2,3})?$");
        assertThat(PhoneShapesText.bands(bands)).hasSize(12).element(1).isEqualTo(new PhoneShapesText.Band(47, 62));
        assertThat(PhoneShapesText.bands(twelve())).as("no slot read, nothing stored").isNull();
        String stages = PhoneShapesText.stages(List.of(new HealthSleepUpload.Stage("CORE", 315, 340),
                new HealthSleepUpload.Stage("AWAKE", 340, 345), new HealthSleepUpload.Stage("REM", 345, 380)));
        assertThat(stages).isEqualTo("C315-340,A340-345,R345-380")
                .matches("^[ARCD][0-9]{1,4}-[0-9]{1,4}(,[ARCD][0-9]{1,4}-[0-9]{1,4})*$");
        assertThat(PhoneShapesText.stages(stages)).containsExactly(new PhoneShapesText.Stage("CORE", 315, 340),
                new PhoneShapesText.Stage("AWAKE", 340, 345), new PhoneShapesText.Stage("REM", 345, 380));
    }

    @Test
    @DisplayName("the last twenty-four hours are yesterday's tail and today up to the slot of now, which is the white one")
    void theColumnsEndNow() {
        List<PhoneShapesText.Band> yesterday = new ArrayList<>(Collections.nCopies(12, new PhoneShapesText.Band(50, 60)));
        yesterday.set(11, new PhoneShapesText.Band(48, 70));
        List<PhoneShapesText.Band> today = new ArrayList<>(Collections.nCopies(12, null));
        today.set(0, new PhoneShapesText.Band(47, 55));
        today.set(10, new PhoneShapesText.Band(60, 108));
        PhoneShapes.Heart heart = PhoneShapes.Heart.of(yesterday, today, LocalTime.of(20, 31), 51, "HEALTHKIT");
        assertThat(heart.columns()).hasSize(12);
        assertThat(heart.columns().get(0).hour()).as("22-24 of yesterday").isEqualTo(22);
        assertThat(heart.columns().get(0).max()).isEqualTo(70);
        assertThat(heart.columns().get(11)).satisfies(now -> {
            assertThat(now.now()).isTrue();
            assertThat(now.hour()).isEqualTo(20);
            assertThat(now.max()).isEqualTo(108);
        });
        assertThat(heart.range()).isEqualTo("47–108");
        assertThat(heart.columns().get(11).top()).as("the highest touches the top less five").isLessThan(3);
        assertThat(PhoneShapes.Heart.of(List.of(), List.of(), LocalTime.NOON, null, "HEALTHKIT")).isNull();
    }

    @Test
    @DisplayName("the night is a flat line per stretch on its stage's lane, a riser where it changes, and asleep without awake")
    void theNightIsSteps() {
        PhoneShapes.Sleep night = PhoneShapes.Sleep.of(LocalDate.of(2026, 12, 15), List.of(
                new PhoneShapesText.Stage("CORE", 315, 340), new PhoneShapesText.Stage("DEEP", 340, 385),
                new PhoneShapesText.Stage("AWAKE", 385, 390), new PhoneShapesText.Stage("REM", 390, 415)));
        assertThat(night.flats()).extracting(PhoneShapes.Flat::stage).containsExactly("core", "deep", "awake", "rem");
        assertThat(night.flats().get(0).x1()).isZero();
        assertThat(night.flats().get(3).x2()).isEqualTo(100);
        assertThat(night.flats().get(2).y()).as("awake on top").isLessThan(night.flats().get(1).y());
        assertThat(night.risers()).hasSize(3);
        assertThat(night.asleep()).isEqualTo(95);
        assertThat(night.from()).isEqualTo(LocalTime.of(23, 15));
        assertThat(night.to()).isEqualTo(LocalTime.of(0, 55));
        assertThat(PhoneShapes.Sleep.of(LocalDate.of(2026, 12, 15), List.of())).isNull();
    }
}
