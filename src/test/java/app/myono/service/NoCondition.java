package app.myono.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.springframework.beans.factory.ObjectProvider;

/**
 * La condizione completa per chi costruisce il riepilogo della home a mano e guarda solo il carico: una {@link Condition}
 * vera sulle fonti finte, che non trova niente e non toglie niente.
 */
final class NoCondition {

    private NoCondition() {
    }

    @SuppressWarnings("unchecked")
    static ObjectProvider<Condition> provider() {
        Condition nothing = new Condition(mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(app.myono.repository.PainReportRepository.class),
                mock(app.myono.repository.AthleteInjuryRepository.class), mock(AthleteClock.class), mock(EnergyNow.class));
        ObjectProvider<Condition> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(nothing);
        return provider;
    }
}
