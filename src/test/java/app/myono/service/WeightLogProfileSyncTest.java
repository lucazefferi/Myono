package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import app.myono.dto.ProfileForm;
import app.myono.model.UserAccount;
import app.myono.model.WeightEntry;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.repository.WeightEntryRepository;
import app.myono.util.IdGenerator;

class WeightLogProfileSyncTest {

    @Test
    @DisplayName("saving today's weight also replaces the current weight in the profile")
    void weighInUpdatesProfileWeightInTheSameOperation() {
        UUID athlete = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 8, 26);
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        UserAccount account = account(athlete);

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

    @Test
    @DisplayName("changing profile weight replaces today's reading in the athlete's local day")
    void profileWeightChangeUpdatesTodaysReading() {
        UUID athlete = UUID.randomUUID();
        LocalDate today = LocalDate.of(2026, 8, 26);
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        UserAccount account = account(athlete);
        account.setWeightKg(new BigDecimal("77.00"));
        WeightEntry todaysReading = mock(WeightEntry.class);

        when(users.findById(athlete)).thenReturn(Optional.of(account));
        when(clock.today(athlete)).thenReturn(today);
        when(entries.findByKeyUserIdAndKeyWeighedOn(athlete, today))
                .thenReturn(Optional.of(todaysReading));

        WeightLogService weights = new WeightLogService(entries, users, clock);
        UserService profiles = profileService(users, weights);
        profiles.updateProfile(athlete, profile(new BigDecimal("78.126")), java.util.List.of("weightKg"));

        assertThat(account.getWeightKg()).isEqualByComparingTo("78.13");
        verify(todaysReading).reweigh(new BigDecimal("78.13"));
        verify(users).save(account);
    }

    @Test
    @DisplayName("saving another profile field does not invent a weigh-in when weight is unchanged")
    void unchangedProfileWeightDoesNotCreateTodaysReading() {
        UUID athlete = UUID.randomUUID();
        WeightEntryRepository entries = mock(WeightEntryRepository.class);
        UserAccountRepository users = mock(UserAccountRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        UserAccount account = account(athlete);
        account.setWeightKg(new BigDecimal("78.13"));
        when(users.findById(athlete)).thenReturn(Optional.of(account));

        WeightLogService weights = new WeightLogService(entries, users, clock);
        UserService profiles = profileService(users, weights);
        profiles.updateProfile(athlete, profile(new BigDecimal("78.130")), java.util.List.of("weightKg"));

        assertThat(account.getWeightKg()).isEqualByComparingTo("78.13");
        verifyNoInteractions(entries, clock);
    }

    private static UserService profileService(UserAccountRepository users, WeightLogService weights) {
        return new UserService(
                users,
                mock(UserDisciplineRepository.class),
                mock(UserGoalRepository.class),
                new WeightGuardrail(),
                mock(PasswordEncoder.class),
                mock(IdGenerator.class),
                mock(PersistentTokenRepository.class),
                mock(DashboardService.class),
                weights,
                mock(AthleteClock.class),
                mock(org.springframework.transaction.PlatformTransactionManager.class));
    }

    private static ProfileForm profile(BigDecimal weightKg) {
        ProfileForm form = new ProfileForm();
        form.setDisplayName("Athlete");
        form.setWeightKg(weightKg);
        return form;
    }

    private static UserAccount account(UUID athlete) {
        return new UserAccount(
                athlete, "athlete@example.com", "hash", "Athlete", Instant.now());
    }
}
