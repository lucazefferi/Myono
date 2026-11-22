package app.myono.service;

import java.time.Clock;

import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * Il piano in vigore per le prove che costruiscono {@link AiBudgetGuard} a mano: lo stesso {@link AthletePlans} della
 * produzione, sugli account e gli admin che la prova gli dà, con la prova di 14 giorni e l'orologio di sistema.
 *
 * <p>Fino al 22/11 il guardiano riceveva il repository e {@link AdminAccounts} e decideva da sé; ora chiede il piano in
 * vigore, e una prova che voleva un admin «Senza limiti» passa la stessa coppia di prima da qui.
 */
final class TestPlans {

    private TestPlans() {
    }

    static AthletePlans of(UserAccountRepository accounts, AdminAccounts admins) {
        return new AthletePlans(accounts, admins, 14, Clock.systemUTC());
    }
}
