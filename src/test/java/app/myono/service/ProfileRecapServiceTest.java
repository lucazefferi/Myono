package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.dto.Person;
import app.myono.dto.ProfileRecap;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.TelemetryQueryRepository.Sample;
import app.myono.repository.UserDisciplineRepository;

/**
 * Another athlete's training (13/12, widened 14/12): the age, the declared sports and the newest workouts, for whoever follows
 * them and, unless they hide their workouts from strangers, for anybody else; a blocked viewer gets nothing, and nothing of
 * theirs is read.
 */
class ProfileRecapServiceTest {

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
    private final UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
    private final UserService users = mock(UserService.class);
    private final MuscleWork muscles = mock(MuscleWork.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final ProfileRecapService recaps = new ProfileRecapService(activities, disciplines, users, clock,
            new WorkoutPreviews(activities, telemetry, users, muscles));

    private final UUID viewer = UUID.randomUUID();
    private final UUID marco = UUID.randomUUID();

    private Person marco(boolean iFollow, boolean iBlocked) {
        return marco(iFollow, iBlocked, false);
    }

    private Person marco(boolean iFollow, boolean iBlocked, boolean hides) {
        return new Person(marco, "0123456789ab", "Marco", iFollow, false, iBlocked, null, null, 0, hides);
    }

    private static ActivitySummary run(String at) {
        return new ActivitySummary(UUID.randomUUID(), Instant.parse(at), SportType.RUNNING.id(), null, 1800, 6000.0, null,
                null, null, null, null, null, null, "FIT_UPLOAD", null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("chi ha bloccato, o non segue chi nasconde i suoi allenamenti, non vede niente e niente si legge")
    void nothingForWhoMayNotSee() {
        assertThat(recaps.recap(viewer, marco(false, false, true)).visible()).isFalse();
        assertThat(recaps.recap(viewer, marco(true, true)).visible()).isFalse();
        assertThat(recaps.workouts(viewer, marco(false, false, true), 0).workouts()).isEmpty();

        verifyNoInteractions(activities, telemetry, disciplines, users, muscles);
    }

    @Test
    @DisplayName("chi segue vede età, discipline e gli ultimi allenamenti, con la linea del battito dove c'è")
    void theRecapOfAFollowedAthlete() {
        AthleteProfile profile = mock(AthleteProfile.class);
        when(profile.birthDate()).thenReturn(LocalDate.of(1994, 6, 1));
        when(users.getProfile(marco)).thenReturn(profile);
        when(clock.today(viewer)).thenReturn(LocalDate.of(2026, 12, 13));
        when(disciplines.findFor(marco)).thenReturn(List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 3, null),
                new AthleteDiscipline(SportType.HYROX, null, 1, null)));
        List<ActivitySummary> rows = new ArrayList<>();
        for (int i = 0; i < ProfileRecap.SHOWN + 1; i++) {
            rows.add(run("2026-12-1" + (i % 3) + "T07:10:00Z"));
        }
        when(activities.findNewestPage(marco, 0, ProfileRecap.SHOWN + 1)).thenReturn(rows);
        when(telemetry.heartRatesOf(eq(marco), any())).thenReturn(Map.of(
                rows.get(0).id(), List.of(new Sample(0, 140.0), new Sample(60, 150.0), new Sample(120, 160.0)),
                rows.get(1).id(), List.of(new Sample(0, 150.0))));

        ProfileRecap recap = recaps.recap(viewer, marco(true, false));
        assertThat(recaps.recap(viewer, marco(false, false)).visible())
                .as("chi non segue vede gli allenamenti di chi non li nasconde (14/12)").isTrue();

        assertThat(recap.visible()).isTrue();
        assertThat(recap.age()).isEqualTo(32);
        assertThat(recap.sports()).containsExactly("RUNNING", "HYROX");
        assertThat(recap.workouts()).hasSize(ProfileRecap.SHOWN);
        assertThat(recap.more()).as("c'è un allenamento dopo i primi").isTrue();
        assertThat(recap.workouts().get(0).heart()).isNotNull();
        assertThat(recap.workouts().get(1).heart()).as("un punto solo non è una linea").isNull();
        assertThat(recap.workouts().get(2).heart()).isNull();
    }

    @Test
    @DisplayName("l'età senza data di nascita non c'è, e si conta al compleanno")
    void theAge() {
        assertThat(ProfileRecapService.ageOn(null, LocalDate.of(2026, 12, 13))).isNull();
        assertThat(ProfileRecapService.ageOn(LocalDate.of(2009, 12, 14), LocalDate.of(2026, 12, 13))).isEqualTo(16);
        assertThat(ProfileRecapService.ageOn(LocalDate.of(2009, 12, 13), LocalDate.of(2026, 12, 13))).isEqualTo(17);
    }
}
