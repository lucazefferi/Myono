package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.UserAccount;
import app.koraei.repository.UserAccountRepository;
import app.koraei.repository.WeightEntryRepository;

class WeightLogProfileSyncTest {

    @Test
    @DisplayName("saving today's weight also replaces the current weight in the profile")
    void weighInUpdatesProfileWeightInTheSameOperation() {
        UUID athlete = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 8, 26);
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        UserAccount account = new UserAccount(
                athlete, "athlete@example.com", "hash", "Athlete", Instant.now());

        when(clock.today(athlete)).thenReturn(today);
        when(entries.findByKeyUserIdAndKeyWeighedOn(athlete, today))
                .thenReturn(Optional.empty());
        when(users.findById(athlete)).thenReturn(Optional.of(account));

        WeightLogService service = new WeightLogService(entries, users, clock);
        String error = service.record(athlete, new BigDecimal("78.126"));

        assertThat(error).isNull();
        assertThat(account.getWeightKg()).isEqualByComparingTo("78.13");
        verify(users).save(account);
    }
}
