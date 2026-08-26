package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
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

    private DailyCheckInRepository repository;
    private AthleteClock clock;
    private DailyCheckInService service;

    @BeforeEach
    void setUp() {
        repository = mock(DailyCheckInRepository.class);
        clock = mock(AthleteClock.class);
        service = new DailyCheckInService(repository, clock);
    }

    @Test
    @DisplayName("one atomic upsert uses the authenticated athlete and their waking day")
    void writesOneTenantScopedDay() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        DailyCheckInForm form = completeForm(4, 2, 3, 1, 5);
        form.setSorenessAreas(EnumSet.of(SorenessArea.LEGS, SorenessArea.CALVES));

        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(
                athlete, day, 4, 2, 3, 1, 5,
                SorenessArea.maskOf(form.getSorenessAreas()))).thenReturn(1);

        service.saveToday(athlete, form);

        verify(repository).upsert(
                athlete, day, 4, 2, 3, 1, 5,
                SorenessArea.maskOf(EnumSet.of(SorenessArea.LEGS, SorenessArea.CALVES)));
    }

    @Test
    @DisplayName("an impossible level fails before any database or clock access")
    void rejectsTamperedLevels() {
        UUID athlete = UUID.randomUUID();
        DailyCheckInForm form = completeForm(4, 6, 3, 1, 5);

        assertThatThrownBy(() -> service.saveToday(athlete, form))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(repository, clock);
    }

    @Test
    @DisplayName("areas are discarded when the athlete reports no DOMS")
    void noDomsCannotKeepStaleAreas() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        DailyCheckInForm form = completeForm(4, 2, 1, 1, 5);
        form.setSorenessAreas(EnumSet.of(SorenessArea.BACK));

        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.upsert(athlete, day, 4, 2, 1, 1, 5, 0)).thenReturn(1);

        service.saveToday(athlete, form);

        verify(repository).upsert(athlete, day, 4, 2, 1, 1, 5, 0);
    }

    @Test
    @DisplayName("today's read carries both athlete id and server-derived day")
    void readsOnlyTheAthletesCurrentDay() {
        UUID athlete = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 8, 26);
        int mask = SorenessArea.maskOf(EnumSet.of(SorenessArea.SHOULDERS));
        DailyCheckIn stored = new DailyCheckIn(athlete, day, 3, 4, 2, 5, 2, mask);

        when(clock.wakingDay(athlete)).thenReturn(day);
        when(repository.findByKeyUserIdAndKeyCheckInDate(athlete, day))
                .thenReturn(Optional.of(stored));

        var result = service.today(athlete);

        assertThat(result).isPresent();
        assertThat(result.orElseThrow().day()).isEqualTo(day);
        assertThat(result.orElseThrow().sorenessAreas())
                .containsExactly(SorenessArea.SHOULDERS);
        verify(repository).findByKeyUserIdAndKeyCheckInDate(athlete, day);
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
