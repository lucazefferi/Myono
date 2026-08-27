package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.UserAccount;
import app.koraei.model.WeightEntry;
import app.koraei.model.WeightReminderSchedule;
import app.koraei.repository.UserAccountRepository;
import app.koraei.repository.WeightEntryRepository;

class WeightReminderFlowTest {

    @Test
    @DisplayName("a selected weekday is due until today's weight was updated in the athlete's zone")
    void selectedDayUsesTheDailyWeightsLastUpdate() {
        UUID athlete = UUID.randomUUID();
        LocalDate monday = LocalDate.of(2026, 8, 31);
        ZoneId zone = ZoneId.of("Europe/Rome");
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        UserAccount account = account(athlete);
        account.setWeightReminderDaysMask(
                WeightReminderSchedule.maskOf(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)));
        WeightEntry reading = mock(WeightEntry.class);

        when(users.findById(athlete)).thenReturn(Optional.of(account));
        when(clock.today(athlete)).thenReturn(monday);
        when(clock.zoneOf(athlete)).thenReturn(zone);
        when(entries.findByKeyUserIdAndKeyWeighedOn(athlete, monday))
                .thenReturn(Optional.of(reading));
        when(reading.getUpdatedAt()).thenReturn(
                monday.atTime(7, 0).atZone(zone).toInstant());

        WeightLogService service = new WeightLogService(entries, users, clock);

        assertThat(service.reminderDue(athlete)).isFalse();
    }

    @Test
    @DisplayName("saving reminder days stores one tenant-scoped stable mask")
    void savesAStableWeekdayMask() {
        UUID athlete = UUID.randomUUID();
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        UserAccount account = account(athlete);
        when(users.findById(athlete)).thenReturn(Optional.of(account));

        WeightLogService service = new WeightLogService(entries, users, mock(AthleteClock.class));
        service.saveReminderDays(
                athlete, EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));

        assertThat(WeightReminderSchedule.daysOf(account.getWeightReminderDaysMask()))
                .containsExactly(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
        verify(users).save(account);
    }

    private static UserAccount account(UUID athlete) {
        return new UserAccount(
                athlete, "athlete@example.com", "hash", "Athlete", Instant.now());
    }
}
