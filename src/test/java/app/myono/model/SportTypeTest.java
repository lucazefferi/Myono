package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The sport vocabulary, and the guarantee that every value in it can be shown to a person.
 *
 * <p>An athlete saw {@code ??SPORT.WEIGHTTRAINING_IT??} where the name of their workout should
 * have been: an importer stored the provider's own word, and the template built a message key from it
 * that nothing defined. That provider exposed it, but the same would have happened to a rowing session
 * from a Garmin watch — the format names about ninety sports and the bundle translated seven.
 */
class SportTypeTest {

    @ParameterizedTest
    @DisplayName("a provider's CamelCase vocabulary lands on ours")
    @CsvSource({
        "Run,RUNNING", "TrailRun,TRAIL", "VirtualRun,RUNNING",
        "Ride,CYCLING", "VirtualRide,CYCLING", "GravelRide,CYCLING",
        "MountainBikeRide,CYCLING", "EBikeRide,CYCLING",
        "Swim,SWIMMING", "Walk,WALKING", "Hike,HIKING",
        "WeightTraining,STRENGTH", "Crossfit,CROSSFIT",
        "Workout,TRAINING", "Elliptical,OTHER", "AlpineSki,OTHER"
    })
    void mapsCamelCaseSportTypes(String raw, SportType expected) {
        assertThat(SportType.normalize(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @DisplayName("the Garmin SDK's vocabulary lands on ours")
    @CsvSource({
        "RUNNING,RUNNING", "CYCLING,CYCLING", "SWIMMING,SWIMMING",
        "WALKING,WALKING", "HIKING,HIKING", "TRAINING,TRAINING",
        "E_BIKING,CYCLING", "FITNESS_EQUIPMENT,TRAINING",
        "ROWING,OTHER", "TENNIS,OTHER", "GENERIC,OTHER", "HIIT,TRAINING"
    })
    void mapsGarminSports(String raw, SportType expected) {
        assertThat(SportType.normalize(raw)).isEqualTo(expected);
    }

    /**
     * WeightTraining contains "TRAINING". If the strength rules are ever moved below the generic
     * one, every gym session silently becomes "Training" — wrong, and invisible in a diff.
     */
    @Test
    @DisplayName("weight training is strength, not generic training")
    void strengthIsTestedBeforeTraining() {
        assertThat(SportType.normalize("WeightTraining")).isEqualTo(SportType.STRENGTH);
        assertThat(SportType.normalize("WEIGHT_TRAINING")).isEqualTo(SportType.STRENGTH);
    }

    @ParameterizedTest
    @DisplayName("nothing unknown throws; it becomes OTHER")
    @ValueSource(strings = {"", "   ", "Kitesurf", "???", "42"})
    void unknownBecomesOther(String raw) {
        assertThat(SportType.normalize(raw)).isEqualTo(SportType.OTHER);
    }

    @Test
    @DisplayName("null becomes OTHER rather than failing an import")
    void aMotorbikeIsNotABike() {
        // «MOTORCYCLING» contiene «CYCL» e «MotorBike» contiene «BIKE»: una moto letta come una bici portava i suoi
        // chilometri nel volume della settimana e nei record della bici (revisione, 15/11). Uno sport a motore l'app non
        // lo riconosce: «Altro», come uno sci. La bici elettrica resta una bici.
        for (String motor : java.util.List.of("MOTORCYCLING", "Motorcycling", "MotorBike", "motor_biking", "Motocross",
                "MOTORSPORTS", "SnowMobile")) {
            assertThat(SportType.normalize(motor)).as(motor).isEqualTo(SportType.OTHER);
        }
        assertThat(SportType.normalize("EBikeRide")).isEqualTo(SportType.CYCLING);
        assertThat(SportType.normalize("E_BIKING")).isEqualTo(SportType.CYCLING);
        assertThat(SportType.normalize("MountainBikeRide")).isEqualTo(SportType.CYCLING);
    }

    @Test
    void nullBecomesOther() {
        assertThat(SportType.normalize(null)).isEqualTo(SportType.OTHER);
    }

    /**
     * Normalising an already-normalised value must not move it. Re-imports depend on this, and so
     * does V7's claim to be safe to run twice.
     */
    @ParameterizedTest
    @EnumSource(SportType.class)
    @DisplayName("normalising is idempotent")
    void normalisingIsIdempotent(SportType type) {
        assertThat(SportType.normalize(type.id())).isEqualTo(type);
    }

    /**
     * Con quali nomi un dispositivo registra una disciplina (10/10). Lo stesso HIIT arriva come palestra dal
     * telefono, come allenamento da un orologio e come «altro» dal {@code .FIT}: tutti e tre sono una scheda di palestra,
     * Hyrox, OCR o CrossFit. La corsa e' un Hyrox e un OCR, non un CrossFit e non la palestra; il trail solo un OCR.
     */
    @ParameterizedTest
    @DisplayName("con quali nomi un dispositivo registra una disciplina")
    @CsvSource({
            "STRENGTH, STRENGTH, true", "STRENGTH, TRAINING, true", "STRENGTH, OTHER, true",
            "STRENGTH, CROSSFIT, true", "STRENGTH, RUNNING, false",
            "CROSSFIT, STRENGTH, true", "CROSSFIT, TRAINING, true", "CROSSFIT, RUNNING, false",
            "HYROX, STRENGTH, true", "HYROX, OTHER, true", "HYROX, RUNNING, true", "HYROX, TRAIL, false",
            "OCR, STRENGTH, true", "OCR, RUNNING, true", "OCR, TRAIL, true", "OCR, CYCLING, false",
            "RUNNING, TRAIL, false", "RUNNING, STRENGTH, false", "TRAINING, STRENGTH, false",
            "SWIMMING, SWIMMING, true"
    })
    void howADeviceNamesADiscipline(SportType discipline, SportType device, boolean same) {
        assertThat(discipline.recordedAs(device)).isEqualTo(same);
    }

    /** I metri di un dispositivo sono quelli della seduta: lo stesso sport, e l'OCR all'aperto con corsa o trail. */
    @ParameterizedTest
    @DisplayName("di quali dispositivi una scheda prende i metri")
    @CsvSource({"OCR, TRAIL, true", "OCR, RUNNING, true", "OCR, STRENGTH, false", "HYROX, RUNNING, false",
            "RUNNING, RUNNING, true", "STRENGTH, TRAINING, false"})
    void whoseMetresASessionTakes(SportType discipline, SportType device, boolean takes) {
        assertThat(discipline.takesTheDistanceOf(device)).isEqualTo(takes);
    }

    /**
     * The guarantee that stops this bug recurring: adding a value to the enum without translating
     * it fails the build, rather than reaching an athlete's screen as a raw key.
     *
     * <p>The bundles are read as files rather than through {@code ResourceBundle}, which would fall
     * back to the English base for a key missing from the Italian one — and hide exactly the gap
     * being looked for.
     */
    @ParameterizedTest
    @EnumSource(SportType.class)
    @DisplayName("every sport has a label in both languages")
    void everySportIsTranslated(SportType type) throws IOException {
        String key = "sport." + type.id().toLowerCase(java.util.Locale.ROOT);
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(load(bundle).getProperty(key))
                    .as("%s must define %s", bundle, key)
                    .isNotBlank();
        }
    }

    private Properties load(String name) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as("%s must be on the classpath", name).isNotNull();
            properties.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
