package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.DailyCheckInForm;
import app.koraei.model.DailyCheckIn;
import app.koraei.model.SorenessArea;
import app.koraei.repository.DailyCheckInRepository;

class DailyCheckInServiceTest {

    private static final Instant NOW = Instant.parse("2026-08-26T12:00:00Z");

    private DailyCheckInRepository repository;
    private AthleteClock athleteClock;
    private DailyCheckInService service;

    @BeforeEach
    void setUp() {
        repository = mock(DailyCheckInRepository.class);
        athleteClock = mock(AthleteClock.class);
        service = new DailyCheckInService(
                repository,
                athleteClock,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("one atomic upsert uses the authenticated athlete, waking day and feedback")
    void writesOneTenantScopedDay() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        DailyCheckInForm form = completeForm(4, 2, 3, 1, 5);
        form.setSorenessAreas(EnumSet.of(SorenessArea.LEGS, SorenessArea.CALVES));
        form.setFeedback("  Gambe pesanti dopo le scale.  ");
        int mask = SorenessArea.maskOf(form.getSorenessAreas());

        when(athleteClock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(
                athlete, day, 4, 2, 3, 1, 5, mask,
                "Gambe pesanti dopo le scale."))
                .thenReturn(1);

        service.saveToday(athlete, form);

        verify(repository).upsert(
                athlete, day, 4, 2, 3, 1, 5, mask,
                "Gambe pesanti dopo le scale.");
    }

    @Test
    @DisplayName("an impossible level fails before any database or clock access")
    void rejectsTamperedLevels() {
        UUID athlete = UUID.randomUUID();
        DailyCheckInForm form = completeForm(4, 6, 3, 1, 5);

        assertThatThrownBy(() -> service.saveToday(athlete, form))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(repository, athleteClock);
    }

    @Test
    @DisplayName("feedback is bounded in the service even without Bean Validation")
    void rejectsOversizedFeedbackBeforePersistence() {
        DailyCheckInForm form = completeForm(4, 2, 3, 1, 5);
        form.setFeedback("x".repeat(DailyCheckIn.MAX_FEEDBACK_LENGTH + 1));

        assertThatThrownBy(() -> service.saveToday(UUID.randomUUID(), form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("feedback");

        verifyNoInteractions(repository, athleteClock);
    }

    @Test
    @DisplayName("areas are discarded when the athlete reports no DOMS")
    void noDomsCannotKeepStaleAreas() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        DailyCheckInForm form = completeForm(4, 2, 1, 1, 5);
        form.setSorenessAreas(EnumSet.of(SorenessArea.BACK));

        when(athleteClock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(athlete, day, 4, 2, 1, 1, 5, 0, null)).thenReturn(1);

        service.saveToday(athlete, form);

        verify(repository).upsert(athlete, day, 4, 2, 1, 1, 5, 0, null);
    }

    @Test
    @DisplayName("today's read carries both athlete id and server-derived day")
    void readsOnlyTheAthletesCurrentDay() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        int mask = SorenessArea.maskOf(EnumSet.of(SorenessArea.SHOULDERS));
        DailyCheckIn stored = new DailyCheckIn(athlete, day, 3, 4, 2, 5, 2, mask);

        when(athleteClock.wakingDay(athlete)).thenReturn(day);
        when(repository.findByKeyUserIdAndKeyCheckInDate(athlete, day))
                .thenReturn(Optional.of(stored));

        var result = service.today(athlete);

        assertThat(result).isPresent();
        assertThat(result.orElseThrow().day()).isEqualTo(day);
        assertThat(result.orElseThrow().sorenessAreas())
                .containsExactly(SorenessArea.SHOULDERS);
        verify(repository).findByKeyUserIdAndKeyCheckInDate(athlete, day);
    }

    @Test
    @DisplayName("a check-up updated less than 48 hours ago is recent")
    void recentWindowIncludesAnythingStrictlyNewerThanCutoff() {
        UUID athlete = UUID.randomUUID();
        DailyCheckIn stored = storedAt(NOW.minusSeconds(48 * 60 * 60 - 1));

        when(repository.findLatestByUserId(athlete))
                .thenReturn(Optional.of(stored));

        assertThat(service.recent(athlete)).isPresent();
    }

    @Test
    @DisplayName("the exact 48-hour boundary and older records are excluded")
    void recentWindowIsStrict() {
        UUID athlete = UUID.randomUUID();
        DailyCheckIn stored = storedAt(NOW.minusSeconds(48 * 60 * 60));

        when(repository.findLatestByUserId(athlete))
                .thenReturn(Optional.of(stored));

        assertThat(service.recent(athlete)).isEmpty();
    }

    // Build this mock before repository stubbing: nested Mockito stubbing is invalid.
    private static DailyCheckIn storedAt(Instant updatedAt) {
        DailyCheckIn stored = mock(DailyCheckIn.class);
        when(stored.getCheckInDate()).thenReturn(LocalDate.of(2026, 8, 24));
        when(stored.getSleepQuality()).thenReturn(3);
        when(stored.getFatigueLevel()).thenReturn(3);
        when(stored.getSorenessLevel()).thenReturn(3);
        when(stored.getStressLevel()).thenReturn(3);
        when(stored.getMotivationLevel()).thenReturn(3);
        when(stored.getCreatedAt()).thenReturn(updatedAt.minusSeconds(60));
        when(stored.getUpdatedAt()).thenReturn(updatedAt);
        return stored;
    }

    private static DailyCheckInForm completeForm(
            int sleep, int fatigue, int soreness, int stress, int motivation) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.setSleepQuality(sleep);
        form.setFatigueLevel(fatigue);
        form.setSorenessLevel(soreness);
        form.setStressLevel(stress);
        form.setMotivationLevel(motivation);
        return form;
    }
}
