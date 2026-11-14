package app.myono.service;

import static org.mockito.Mockito.mock;

import app.myono.repository.UserAccountRepository;

/** A real {@link UserService} on a repository and a clock of the test's, every other collaborator a mock. */
public final class UserServiceForTests {

    private UserServiceForTests() {
    }

    public static UserService with(UserAccountRepository users, AthleteClock clock) {
        return new UserService(users, mock(app.myono.repository.UserDisciplineRepository.class),
                mock(app.myono.repository.UserGoalRepository.class), mock(WeightGuardrail.class),
                mock(org.springframework.security.crypto.password.PasswordEncoder.class),
                mock(app.myono.util.IdGenerator.class),
                mock(org.springframework.security.web.authentication.rememberme.PersistentTokenRepository.class),
                mock(DashboardService.class), mock(WeightLogService.class), clock,
                mock(org.springframework.transaction.PlatformTransactionManager.class));
    }
}
