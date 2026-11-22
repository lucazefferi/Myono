package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;

import app.myono.model.PlanInForce;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * Il piano in vigore per le prove che costruiscono {@link AiBudgetGuard} a mano: lo stesso {@link AthletePlans} della
 * produzione, sugli account e gli admin che la prova gli dà, con la prova di 14 giorni e l'orologio di sistema.
 *
 * <p>Fino al 22/11 il guardiano riceveva il repository e {@link AdminAccounts} e decideva da sé; ora chiede il piano in
 * vigore, e una prova che voleva un admin «Senza limiti» passa la stessa coppia di prima da qui.
 *
 * <p>E dal 22/11 (lotto 6) le funzioni di un piano: {@link #on} dà un {@link PlanFeatures} vero su un piano scelto. Le
 * prove che costruiscono un servizio a mano senza parlare di piani non lo usano: il servizio parte con
 * {@link PlanFeatures#everything()}, come prima dei piani.
 */
public final class TestPlans {

    /** I piani in vigore che hanno ogni funzione da Pro in su: le prove li passano tutti, uno per uno. */
    public static final List<PlanInForce> FROM_PRO = List.of(PlanInForce.PRO, PlanInForce.PREMIUM, PlanInForce.TRIAL,
            PlanInForce.UNLIMITED);

    /** I piani in vigore che hanno i piani gara: il Premium, la prova che vale come lui, e «Senza limiti». */
    public static final List<PlanInForce> PREMIUM_AND_UP = List.of(PlanInForce.PREMIUM, PlanInForce.TRIAL,
            PlanInForce.UNLIMITED);

    private TestPlans() {
    }

    static AthletePlans of(UserAccountRepository accounts, AdminAccounts admins) {
        return new AthletePlans(accounts, admins, 14, Clock.systemUTC());
    }

    /** Ogni atleta vive questo piano. */
    public static PlanFeatures on(PlanInForce plan) {
        AthletePlans plans = mock(AthletePlans.class);
        when(plans.of(any())).thenReturn(plan);
        return new PlanFeatures(plans);
    }
}
