package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AthletePlan;
import app.myono.model.UserAccount;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Which plan is in force, and what that is allowed to change.
 *
 * <p>First asked for in one line: <i>"per ora separa solo utente con abbonamento / utente senza abbonamento, poi
 * decidiamo i piani"</i>. Since 22/11 the plans are three and a trial (DECISIONI 2026-11-21 (6) and (8)), and until
 * the ceilings per plan arrive (lotto 4) they fall into the same two groups: Pro, Premium and the trial take the
 * {@code paid} ceilings, the Gratuito the {@code free} ones. What is pinned here is that split and the properties that
 * keep it honest — not the numbers, which are deliberately equal in the shipped configuration.
 */
class AthletePlanCapsTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final UUID athlete = UUID.randomUUID();
    /** Le chiamate come le leggono i secchi (04/11). */
    private final TestLedger ledger = TestLedger.on(calls);
    /** Il piano in vigore, che il guardiano chiede: si dimentica a ogni cambio, come farà la pagina «Utenti». */
    private final AthletePlans plans = TestPlans.of(accounts, AdminAccounts.none());

    /** @param free the free plan's three ceilings; the paid ones are fixed at ten */
    private AiBudgetGuard guardWhereFreeGets(long free) {
        return new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), plans,
                100, 10, 10, 10, free, free, free, 1000, 20, 0, 30, 0);
    }

    private UserAccount onPlan(AthletePlan plan) {
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(plan);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        plans.forget(athlete);
        return account;
    }

    private void alreadySpent(int spent) {
        ledger.called(athlete, "chat", spent);
    }

    @Test
    @DisplayName("the same athlete is refused on the free plan and served on Pro and on Premium")
    void theplanDecidesTheCeiling() {
        // Tre al giorno sono due di fila, dieci sono quattro (04/11, i secchi): tre domande di fila stanno solo nel secondo.
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        onPlan(AthletePlan.FREE);
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        for (AthletePlan paying : new AthletePlan[] {AthletePlan.PRO, AthletePlan.PREMIUM}) {
            onPlan(paying);
            assertThat(guard.checkAllowance(athlete))
                    .as("%s: three in a row are inside the paid bucket of four", paying)
                    .isNull();
        }
    }

    /**
     * La prova vale come il Premium (DECISIONI 2026-11-21 (6)): un Gratuito con la prova in corso ha i tetti dei piani
     * pagati, e finita la prova torna ai suoi.
     */
    @Test
    @DisplayName("a Gratuito on the trial has the paid ceilings, and the free ones when it is over")
    void theTrialTakesThePaidCeilings() {
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        UserAccount onTrial = onPlan(AthletePlan.FREE);
        when(onTrial.getTrialEndsAt()).thenReturn(Instant.now().plus(java.time.Duration.ofDays(3)));
        assertThat(guard.checkAllowance(athlete)).as("in prova").isNull();

        UserAccount trialOver = onPlan(AthletePlan.FREE);
        when(trialOver.getTrialEndsAt()).thenReturn(Instant.now().minus(java.time.Duration.ofDays(1)));
        assertThat(guard.checkAllowance(athlete)).as("prova finita")
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    /**
     * Anything that is not plainly a subscription gets the smaller allowance.
     *
     * <p>The closed direction, and the same rule as {@code AccountStatus}: a row edited by hand into
     * something this application does not recognise, or an account that is not there at all, must
     * not be handed the larger budget. Getting this backwards would make an unknown value the way
     * to spend without paying.
     */
    @Test
    @DisplayName("an unknown plan, or no account at all, is treated as not paying")
    void theUnknownIsNeverPaying() {
        // Tre al giorno sono due di fila, dieci sono quattro (04/11, i secchi): tre domande di fila stanno solo nel secondo.
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(3);

        when(accounts.findById(athlete)).thenReturn(Optional.empty());
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        UserAccount unreadable = mock(UserAccount.class);
        when(unreadable.getPlan()).thenReturn(null);
        when(accounts.findById(athlete)).thenReturn(Optional.of(unreadable));
        plans.forget(athlete);
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }


    /**
     * Le foto hanno una corsia loro, e non toccano quella delle domande.
     *
     * <p>Chiesto cosi': <i>"togli le foto, metti limite a 5 al giorno"</i>. Il motivo e' che
     * un'immagine finisce nel prompt come token e costa parecchie volte una frase, mentre le
     * venticinque le contavano uguali: chi mandava solo foto costava molte volte chi scriveva
     * soltanto, e nessuno dei due sembrava fare niente di strano.
     */
    @Test
    @DisplayName("le foto finite non tolgono le domande, e viceversa")
    void thephotoLaneIsSeparate() {
        AiBudgetGuard guard = guardWhereFreeGets(5);
        onPlan(AthletePlan.FREE);

        // Cinque foto spese, nessuna domanda.
        ledger.called(athlete, "photo:chat", 5);

        assertThat(guard.photoAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.PHOTO_CAP_REACHED);
        assertThat(guard.checkAllowance(athlete))
                .as("le domande scritte restano intatte")
                .isNull();
    }

    /**
     * E il conteggio delle domande non vede le foto: sono escluse dalla query, non sottratte. Le
     * domande sono le righe senza corsia, e una foto ne ha una - un prefisso che finisce con i due
     * punti; la query gira su PostgreSQL in {@code TheAthletesQuestionsAreTheRowsWithoutALaneIT}.
     */
    @Test
    @DisplayName("una foto non consuma una delle domande")
    void aPhotoIsNotAQuestion() {
        assertThat(AiBudgetGuard.PHOTO_PREFIX)
                .as("il prefisso delle foto e' una corsia, e le corsie non sono domande")
                .endsWith(":");
    }

    /**
     * And while the two groups have the same numbers, the account is read once, not at every call.
     *
     * <p>The shipped configuration has them equal, so the split costs nothing until the ceilings per plan arrive. It
     * also keeps the spirit of a promise that predates it — the guard used to make no lookup at all without
     * configuration. Since 22/11 the plan in force decides who is without limits, so it is read; but once for ten
     * minutes ({@link AthletePlans}), not once per call to the model.
     */
    @Test
    @DisplayName("identical plans read the account once, not at every call")
    void noSeparationOneLookup() {
        AiBudgetGuard guard = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(),
                TestClocks.utc(), plans,
                100, 10, 10, 10, 10, 10, 10, 1000, 20, 0, 30, 0);
        alreadySpent(0);

        guard.checkAllowance(athlete);
        guard.checkAllowance(athlete);
        guard.photoAllowance(athlete);

        verify(accounts, atMost(1)).findById(any(UUID.class));
    }
}
