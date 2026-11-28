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
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every goal can be shown to a person, in both languages.
 *
 * <p>The same guard {@code SportTypeTest} exists for, and for the same reason: an athlete once saw
 * {@code ??SPORT.WEIGHTTRAINING_IT??} where the name of their workout should have been, because a
 * message key was derived from an enum value that no bundle defined. Adding a goal without a label is
 * the identical mistake, and this walks every value so the build catches it instead of the athlete.
 */
class AthleteGoalTest {

    @ParameterizedTest
    @DisplayName("every goal has an English label")
    @EnumSource(AthleteGoal.class)
    void hasEnglishLabel(AthleteGoal goal) {
        assertThat(bundle("/messages.properties"))
                .containsKey("goals.goal." + goal.messageSuffix());
    }

    @ParameterizedTest
    @DisplayName("every goal has an Italian label")
    @EnumSource(AthleteGoal.class)
    void hasItalianLabel(AthleteGoal goal) {
        assertThat(bundle("/messages_it.properties"))
                .containsKey("goals.goal." + goal.messageSuffix());
    }

    @ParameterizedTest
    @DisplayName("every category has a heading in both languages")
    @EnumSource(AthleteGoal.Category.class)
    void hasCategoryHeading(AthleteGoal.Category category) {
        assertThat(bundle("/messages.properties"))
                .containsKey("goals.category." + category.messageSuffix());
        assertThat(bundle("/messages_it.properties"))
                .containsKey("goals.category." + category.messageSuffix());
    }

    @Test
    @DisplayName("every goal belongs to exactly one category, and no category is empty")
    void categoriesPartitionTheGoals() {
        int grouped = 0;
        for (AthleteGoal.Category category : AthleteGoal.Category.values()) {
            assertThat(AthleteGoal.of(category)).isNotEmpty();
            grouped += AthleteGoal.of(category).size();
        }
        // Every value appears once and only once, so the page cannot silently hide one.
        assertThat(grouped).isEqualTo(AthleteGoal.values().length);
    }

    /** Only the weight goals that aim somewhere carry a number; a field beside any other goal would mean nothing. */
    @Test
    @DisplayName("the weight goals that carry a number: losing, gaining, and recomposition")
    void onlyTheWeightTargetNeedsANumber() {
        // Both directions carry the number, and since 28/11 recomposition too (Davide: «Ricomposizione deve valere come
        // obiettivo»). That is what puts them all behind WeightGuardrail: a floor can only refuse a target the application
        // was given.
        assertThat(java.util.Arrays.stream(AthleteGoal.values())
                .filter(AthleteGoal::needsTargetWeight).toList())
                .containsExactly(AthleteGoal.WEIGHT_LOSS, AthleteGoal.WEIGHT_GAIN, AthleteGoal.BODY_RECOMPOSITION);
    }

    /**
     * Each goal asks for exactly one kind of extra, and the two questions the page renders from it
     * agree with that. Three independent booleans is how a goal ends up drawing a WOD field and a
     * weight field at once.
     */
    @Test
    @org.junit.jupiter.api.DisplayName("every goal asks for one kind of detail, consistently")
    void detailsAreConsistent() {
        for (AthleteGoal goal : AthleteGoal.values()) {
            assertThat(goal.detail()).as("%s has no detail declared", goal).isNotNull();
            assertThat(goal.needsTargetWeight())
                    .isEqualTo(goal.detail() == AthleteGoal.Detail.TARGET_WEIGHT);
            assertThat(goal.needsObstacleCourse())
                    .isEqualTo(goal.detail() == AthleteGoal.Detail.OBSTACLE_COURSE);
            // An obstacle course also takes the line of text; nothing takes text and a weight.
            assertThat(goal.needsText() && goal.needsTargetWeight())
                    .as("%s asks for both text and a weight", goal).isFalse();
        }
    }

    /** A goal that asks for a line of text needs a label and a placeholder in both languages. */
    @Test
    @org.junit.jupiter.api.DisplayName("every detail field is labelled in both languages")
    void detailFieldsAreTranslated() throws java.io.IOException {
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            java.util.Properties messages = new java.util.Properties();
            try (var in = java.nio.file.Files.newBufferedReader(
                    java.nio.file.Path.of("src/main/resources/" + bundle),
                    java.nio.charset.StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            for (AthleteGoal goal : AthleteGoal.values()) {
                if (!goal.needsText()) {
                    continue;
                }
                for (String prefix : new String[] {"goals.detail.text.", "goals.detail.placeholder."}) {
                    assertThat(messages.getProperty(prefix + goal.messageSuffix()))
                            .as("%s%s missing from %s", prefix, goal.messageSuffix(), bundle)
                            .isNotBlank();
                }
            }
        }
    }

    /**
     * An unknown id is a stale page or a hand-edited form. Ignoring that checkbox is right; failing
     * the whole save because of it is not.
     */
    @Test
    @DisplayName("an unknown id is ignored rather than throwing")
    void unknownIdIsIgnored() {
        assertThat(AthleteGoal.fromId("MARATHON")).isEqualTo(AthleteGoal.MARATHON);
        assertThat(AthleteGoal.fromId("marathon")).isEqualTo(AthleteGoal.MARATHON);
        assertThat(AthleteGoal.fromId(" marathon ")).isEqualTo(AthleteGoal.MARATHON);
        assertThat(AthleteGoal.fromId("TRIATHLON")).isNull();
        assertThat(AthleteGoal.fromId("")).isNull();
        assertThat(AthleteGoal.fromId(null)).isNull();
    }

    private static Properties bundle(String resource) {
        Properties properties = new Properties();
        try (InputStream stream = AthleteGoalTest.class.getResourceAsStream(resource)) {
            assertThat(stream).as("bundle %s must exist", resource).isNotNull();
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("Cannot read " + resource, e);
        }
        return properties;
    }

    /**
     * <b>Ogni icona che un obiettivo chiede esiste nel file delle icone.</b> Un nome senza il suo
     * {@code th:case} rende un vuoto al posto della sagoma, e niente va rosso: il frammento delle icone
     * finisce in {@code th:case="*"}. E CrossFit ha la sua (Luca, 28/09: la persona alla sbarra delle
     * trazioni), non piu' il kettlebell di Hyrox.
     */
    @ParameterizedTest
    @EnumSource(AthleteGoal.class)
    @DisplayName("ogni icona di un obiettivo e' disegnata nel file delle icone")
    void everyGoalIconIsDrawn(AthleteGoal goal) throws IOException {
        String icons = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/templates/fragments/icons.html"));
        if (goal.iconName() != null) {
            assertThat(icons).contains("th:case=\"'" + goal.iconName() + "'\"");
        }
    }

    @Test
    @DisplayName("OCR, CrossFit, calisthenics, aerobico, ibrido e Hyrox hanno la loro icona")
    void crossFitHasItsOwnIcon() {
        assertThat(AthleteGoal.CROSSFIT.iconName()).isEqualTo("sport-crossfit");
        assertThat(AthleteGoal.HYROX.iconName()).isEqualTo("sport-hyrox");
        assertThat(AthleteGoal.CALISTHENICS.iconName()).as("e calisthenics le parallele").isEqualTo("goal-calisthenics");
        assertThat(AthleteGoal.AEROBIC.iconName()).as("e l'aerobico il salto sulla pedana").isEqualTo("goal-aerobic");
        assertThat(AthleteGoal.OCR.iconName()).as("e l'OCR l'ostacolo").isEqualTo("sport-ocr");
        assertThat(AthleteGoal.HYBRID.iconName()).as("e l'ibrido nuoto, bici e corsa").isEqualTo("goal-hybrid");
    }
}
