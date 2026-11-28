package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import app.myono.dto.GoalsForm;
import app.myono.model.AthleteGoal;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * La ricomposizione corporea vale come obiettivo di peso (Davide, 28/11: «Ricomposizione deve valere come obiettivo»): con lei
 * spuntata e un peso target scritto, l'ingresso diceva «Hai scritto un peso obiettivo ma non hai detto cosa vuoi farne» e non
 * andava avanti. Ora il numero si salva e resta.
 */
class RecompositionIsAWeightGoalTest {

    @Test
    @DisplayName("ricomposizione e un peso target: si salva, e il peso target resta")
    void recompositionKeepsTheTarget() {
        UserAccountRepository users = mock(UserAccountRepository.class);
        UUID athlete = UUID.randomUUID();
        UserAccount account = new UserAccount(athlete, "a@b.c", "x", "Atleta", java.time.Instant.now());
        account.setHeightCm(new BigDecimal("180"));
        account.setWeightKg(new BigDecimal("82"));
        when(users.findById(athlete)).thenReturn(Optional.of(account));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(java.time.LocalDate.of(2026, 11, 28));
        UserService service = new UserService(users, mock(UserDisciplineRepository.class), mock(UserGoalRepository.class),
                new WeightGuardrail(), mock(PasswordEncoder.class), mock(IdGenerator.class),
                mock(PersistentTokenRepository.class), mock(DashboardService.class), mock(WeightLogService.class), clock,
                mock(org.springframework.transaction.PlatformTransactionManager.class));

        GoalsForm form = GoalsForm.of(List.of(new UserGoalRepository.SelectedGoal(AthleteGoal.BODY_RECOMPOSITION, null, null,
                null)), new BigDecimal("80"));

        assertThat(service.updateGoals(athlete, form, app.myono.dto.AthleteDiscipline.Asked.NOTHING)).isNull();
        assertThat(account.getTargetWeightKg()).isEqualByComparingTo("80");

        // Con il mantenimento il numero va via anche se c'è la ricomposizione: il peso a cui punta è quello di adesso, e
        // passare da «dimagrire 70» a «mantenere» resta una spunta sola (revisione del 28/11).
        GoalsForm keep = GoalsForm.of(List.of(
                new UserGoalRepository.SelectedGoal(AthleteGoal.WEIGHT_MAINTENANCE, null, null, null),
                new UserGoalRepository.SelectedGoal(AthleteGoal.BODY_RECOMPOSITION, null, null, null)), new BigDecimal("70"));
        assertThat(service.updateGoals(athlete, keep, app.myono.dto.AthleteDiscipline.Asked.NOTHING)).isNull();
        assertThat(account.getTargetWeightKg()).as("il mantenimento azzera il numero").isNull();
    }
}
