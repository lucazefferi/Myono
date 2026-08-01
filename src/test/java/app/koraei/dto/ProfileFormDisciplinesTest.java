package app.koraei.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.koraei.model.SportType;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Accent;
import app.koraei.model.Theme;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The round trip between the stored disciplines and the rows the profile form shows.
 *
 * <p>The awkward part is that the form has to render a row for every sport, ticked or not — a
 * checkbox that is off still needs to exist — while only the ticked ones may be stored. Getting
 * that backwards would either lose the athlete's selection on save or store every sport as trained.
 */
class ProfileFormDisciplinesTest {

    private static AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", null, null, null, null, null,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("every selectable sport gets a row, ticked or not")
    void everySportIsOffered() {
        ProfileForm form = ProfileForm.from(profile(), List.of());

        assertThat(form.getDisciplines()).hasSize(SportType.selectable().size());
        assertThat(form.getDisciplines()).allSatisfy(row -> assertThat(row.isSelected()).isFalse());
    }

    /** OTHER is where unrecognised imports land; nobody sets out to train it. */
    @Test
    @DisplayName("OTHER is not offered as a choice")
    void otherIsNotSelectable() {
        assertThat(ProfileForm.from(profile(), List.of()).getDisciplines())
                .noneMatch(row -> "OTHER".equals(row.getSport()));
    }

    @Test
    @DisplayName("stored disciplines come back ticked, with their targets")
    void storedDisciplinesArePreselected() {
        ProfileForm form = ProfileForm.from(profile(), List.of(
                new AthleteDiscipline(SportType.SWIMMING, new BigDecimal("2.00"), null),
                new AthleteDiscipline(SportType.STRENGTH, null, 3)));

        DisciplineChoice swimming = row(form, SportType.SWIMMING);
        assertThat(swimming.isSelected()).isTrue();
        assertThat(swimming.getWeeklyKm()).isEqualByComparingTo("2.00");

        DisciplineChoice strength = row(form, SportType.STRENGTH);
        assertThat(strength.isSelected()).isTrue();
        assertThat(strength.getWeeklySessions()).isEqualTo(3);

        assertThat(row(form, SportType.CYCLING).isSelected()).isFalse();
    }

    @Test
    @DisplayName("only ticked rows are stored")
    void unselectedRowsAreDropped() {
        ProfileForm form = ProfileForm.from(profile(), List.of());
        row(form, SportType.RUNNING).setSelected(true);
        row(form, SportType.RUNNING).setWeeklyKm(new BigDecimal("40"));

        assertThat(form.selectedDisciplines())
                .singleElement()
                .satisfies(discipline -> {
                    assertThat(discipline.sport()).isEqualTo(SportType.RUNNING);
                    assertThat(discipline.weeklyKm()).isEqualByComparingTo("40");
                });
    }

    /**
     * A number typed into the wrong unit's box — by ticking, typing, unticking and ticking a
     * different sport — must not reach the column it does not belong to. The database has a CHECK
     * for the ranges but nothing that could catch kilometres arriving as a session count.
     */
    @Test
    @DisplayName("a target is stored only in the unit its sport uses")
    void targetsCannotLandInTheWrongColumn() {
        ProfileForm form = ProfileForm.from(profile(), List.of());

        DisciplineChoice strength = row(form, SportType.STRENGTH);
        strength.setSelected(true);
        strength.setWeeklySessions(4);
        strength.setWeeklyKm(new BigDecimal("999")); // left over from another row

        DisciplineChoice running = row(form, SportType.RUNNING);
        running.setSelected(true);
        running.setWeeklyKm(new BigDecimal("50"));
        running.setWeeklySessions(9); // left over

        assertThat(form.selectedDisciplines()).satisfiesExactlyInAnyOrder(
                d -> {
                    assertThat(d.sport()).isEqualTo(SportType.STRENGTH);
                    assertThat(d.weeklySessions()).isEqualTo(4);
                    assertThat(d.weeklyKm()).isNull();
                },
                d -> {
                    assertThat(d.sport()).isEqualTo(SportType.RUNNING);
                    assertThat(d.weeklyKm()).isEqualByComparingTo("50");
                    assertThat(d.weeklySessions()).isNull();
                });
    }

    @Test
    @DisplayName("a sport can be trained without a target")
    void targetIsOptional() {
        ProfileForm form = ProfileForm.from(profile(), List.of());
        row(form, SportType.HIKING).setSelected(true);

        assertThat(form.selectedDisciplines()).singleElement()
                .satisfies(d -> assertThat(d.hasTarget()).isFalse());
    }

    @Test
    @DisplayName("the target reaching the coach carries its unit")
    void targetDescribesItsUnit() {
        assertThat(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40.0"), null)
                .describeTarget()).isEqualTo("40 km/week");
        assertThat(new AthleteDiscipline(SportType.STRENGTH, null, 3)
                .describeTarget()).isEqualTo("3 sessions/week");
        assertThat(new AthleteDiscipline(SportType.HIKING, null, null)
                .describeTarget()).isNull();
    }

    private static DisciplineChoice row(ProfileForm form, SportType sport) {
        return form.getDisciplines().stream()
                .filter(choice -> sport.id().equals(choice.getSport()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no row for " + sport));
    }
}
