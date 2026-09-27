package app.hybrx.service;

import static org.mockito.Mockito.mock;

import app.hybrx.repository.UserAccountRepository;

/** A real {@link UserService} on a repository and a clock of the test's, every other collaborator a mock. */
public final class UserServiceForTests {

    private UserServiceForTests() {
    }

    public static UserService with(UserAccountRepository users, AthleteClock clock) {
        return new UserService(users, mock(app.hybrx.repository.UserDisciplineRepository.class),
                mock(app.hybrx.repository.UserGoalRepository.class), mock(WeightGuardrail.class),
                mock(org.springframework.security.crypto.password.PasswordEncoder.class),
                mock(app.hybrx.util.IdGenerator.class),
                mock(org.springframework.security.web.authentication.rememberme.PersistentTokenRepository.class),
                mock(DashboardService.class), mock(WeightLogService.class), clock);
    }
}
