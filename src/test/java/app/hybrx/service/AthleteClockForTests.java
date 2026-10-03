package app.hybrx.service;

import static org.mockito.Mockito.mock;

import app.hybrx.repository.UserAccountRepository;

/** The service's clock for a test that builds a service by hand: the zone of production, no database. */
public final class AthleteClockForTests {

    private AthleteClockForTests() {
    }

    /** {@code app.time-zone} as production has it. */
    public static AthleteClock rome() {
        return new AthleteClock(mock(UserAccountRepository.class), "Europe/Rome");
    }
}
