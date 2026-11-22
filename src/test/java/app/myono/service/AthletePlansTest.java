package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AccountStatus;
import app.myono.model.AthletePlan;
import app.myono.model.PlanInForce;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;

/**
 * Il piano in vigore, ramo per ramo (DECISIONI 2026-11-21 (6) «I piani» e (8), regola 9; 2026-11-22 (10), punto 3): l'admin
 * «Senza limiti», l'admin che vive un piano, la prova che parte una volta sola e solo per un account attivo che la
 * aspetta, la prova che finisce, l'iscritto di prima della V245 che non la riceve.
 *
 * <p>Il repository è finto: che l'UPDATE della prova sia davvero atomico, e che la V245 dia {@code trial_owed} falso
 * agli iscritti di oggi, lo prova {@code TheTrialStartsOnceIT} su PostgreSQL. Qui si prova chi lo chiede, e quando.
 */
class AthletePlansTest {

    private static final String ADMIN = "admin@example.com";
    private static final Instant MONDAY = Instant.parse("2026-11-23T08:00:00Z");

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final UUID athlete = UUID.randomUUID();
    private final Turning clock = new Turning(MONDAY);

    private AthletePlans plans(AdminAccounts admins) {
        return new AthletePlans(accounts, admins, 14, clock);
    }

    /** Un account con il piano salvato, lo stato e la prova come li vuole la prova. */
    private UserAccount account(AthletePlan plan, AccountStatus status, boolean trialOwed, Instant trialEndsAt) {
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(plan);
        when(account.getAccountStatus()).thenReturn(status);
        when(account.isEnabled()).thenReturn(status == AccountStatus.ACTIVE);
        when(account.isTrialOwed()).thenReturn(trialOwed);
        when(account.getTrialEndsAt()).thenReturn(trialEndsAt);
        when(account.getEmail()).thenReturn(ADMIN);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
        return account;
    }

    @Test
    @DisplayName("un account che non c'è, o un id che manca, è Gratuito, e nessuna prova parte")
    void theMissingAreFree() {
        when(accounts.findById(athlete)).thenReturn(Optional.empty());
        AthletePlans plans = plans(AdminAccounts.none());

        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.FREE);
        assertThat(plans.of(null)).isEqualTo(PlanInForce.FREE);
        verify(accounts, never()).startTrial(any(), any());
    }

    @Test
    @DisplayName("ogni piano salvato vale com'è, per chi non ha una prova")
    void theSavedPlanHolds() {
        for (AthletePlan saved : AthletePlan.values()) {
            account(saved, AccountStatus.ACTIVE, false, null);
            AthletePlans plans = plans(AdminAccounts.none());
            assertThat(plans.of(athlete)).as("%s", saved).isEqualTo(PlanInForce.of(saved));
        }
    }

    @Test
    @DisplayName("un admin è «Senza limiti», e la sua prova non parte mentre lo è")
    void anAdminIsUnlimited() {
        account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        AthletePlans plans = plans(new AdminAccounts(accounts, ADMIN));

        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.UNLIMITED);
        verify(accounts, never()).startTrial(any(), any());
    }

    @Test
    @DisplayName("un admin che vive un piano ha quel piano com'è: Gratuito compreso, senza la prova sopra")
    void anAdminLivingAPlanHasIt() {
        UserAccount admin = account(AthletePlan.PRO, AccountStatus.ACTIVE, false, null);
        when(admin.isAdminLivesPlan()).thenReturn(true);
        assertThat(plans(new AdminAccounts(accounts, ADMIN)).of(athlete)).isEqualTo(PlanInForce.PRO);

        UserAccount free = account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        when(free.isAdminLivesPlan()).thenReturn(true);
        when(accounts.startTrial(eq(athlete), any())).thenReturn(1);
        assertThat(plans(new AdminAccounts(accounts, ADMIN)).of(athlete)).isEqualTo(PlanInForce.FREE);
        verify(accounts, never()).startTrial(any(), any());
    }

    @Test
    @DisplayName("un piano assegnato a mano vince sulla prova: Pro a un tester in prova è Pro, e la prova non parte")
    void anAssignedPlanWinsOverTheTrial() {
        account(AthletePlan.PRO, AccountStatus.ACTIVE, false, MONDAY.plus(Duration.ofDays(5)));
        assertThat(plans(AdminAccounts.none()).of(athlete)).isEqualTo(PlanInForce.PRO);

        account(AthletePlan.PREMIUM, AccountStatus.ACTIVE, true, null);
        assertThat(plans(AdminAccounts.none()).of(athlete)).isEqualTo(PlanInForce.PREMIUM);
        verify(accounts, never()).startTrial(any(), any());
    }

    @Test
    @DisplayName("se la prova non si può scrivere, la pagina non si rompe: vale il piano salvato, e riprova dopo")
    void aFailedStartDegrades() {
        account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        when(accounts.startTrial(eq(athlete), any()))
                .thenThrow(new org.springframework.dao.InvalidDataAccessResourceUsageException("read-only"));

        assertThat(plans(AdminAccounts.none()).of(athlete)).isEqualTo(PlanInForce.FREE);
    }

    @Test
    @DisplayName("la prova parte alla prima lettura di un account attivo che la aspetta: quattordici giorni da adesso")
    void theTrialStartsAtActivation() {
        account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        Instant until = MONDAY.plus(Duration.ofDays(14));
        when(accounts.startTrial(athlete, until)).thenReturn(1);

        AthletePlans.InForce inForce = plans(AdminAccounts.none()).inForce(athlete);

        assertThat(inForce.plan()).isEqualTo(PlanInForce.TRIAL);
        assertThat(inForce.trialEndsAt()).isEqualTo(until);
        verify(accounts).startTrial(athlete, until);
    }

    @Test
    @DisplayName("un account in attesa non comincia la prova: la comincia quando lo attivano")
    void aPendingAccountWaits() {
        account(AthletePlan.FREE, AccountStatus.PENDING, true, null);
        AthletePlans plans = plans(AdminAccounts.none());

        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.FREE);
        verify(accounts, never()).startTrial(any(), any());

        account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        when(accounts.startTrial(eq(athlete), any())).thenReturn(1);
        plans.forget(athlete);
        assertThat(plans.of(athlete)).as("attivato").isEqualTo(PlanInForce.TRIAL);
    }

    @Test
    @DisplayName("un iscritto di prima della V245 non ha la prova: trial_owed falso, e niente parte")
    void anEarlierAthleteGetsNoTrial() {
        account(AthletePlan.FREE, AccountStatus.ACTIVE, false, null);

        assertThat(plans(AdminAccounts.none()).of(athlete)).isEqualTo(PlanInForce.FREE);
        verify(accounts, never()).startTrial(any(), any());
    }

    @Test
    @DisplayName("un account nuovo nasce con la prova che gli spetta")
    void aNewAccountIsOwedTheTrial() {
        UserAccount fresh = new UserAccount(UUID.randomUUID(), "nuovo@example.com", "x", "Nuovo", Instant.now());

        assertThat(fresh.isTrialOwed()).isTrue();
        assertThat(fresh.getTrialEndsAt()).isNull();
        assertThat(fresh.isAdminLivesPlan()).isFalse();
    }

    @Test
    @DisplayName("una prova partita non riparte, e finita lascia il piano salvato")
    void theTrialDoesNotStartAgainAndEnds() {
        Instant until = MONDAY.plus(Duration.ofDays(14));
        UserAccount account = account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        when(accounts.startTrial(athlete, until)).thenReturn(1);
        AthletePlans plans = plans(AdminAccounts.none());
        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.TRIAL);

        // Come la riga dopo l'UPDATE: la fine scritta, la prova non più dovuta.
        when(account.isTrialOwed()).thenReturn(false);
        when(account.getTrialEndsAt()).thenReturn(until);

        clock.turn(Duration.ofDays(13));
        plans.forget(athlete);
        assertThat(plans.of(athlete)).as("il tredicesimo giorno").isEqualTo(PlanInForce.TRIAL);

        clock.turn(Duration.ofDays(1));
        assertThat(plans.of(athlete)).as("il quattordicesimo, anche con la risposta in memoria")
                .isEqualTo(PlanInForce.FREE);
        verify(accounts, times(1)).startTrial(any(), any());
    }

    @Test
    @DisplayName("due richieste insieme: chi perde la gara legge la fine scritta dall'altra")
    void theLoserReadsTheWinnersTrial() {
        Instant theirs = MONDAY.plus(Duration.ofDays(14)).minusSeconds(1);
        account(AthletePlan.FREE, AccountStatus.ACTIVE, true, null);
        when(accounts.startTrial(eq(athlete), any())).thenReturn(0);
        when(accounts.findTrialEndsAt(athlete)).thenReturn(Optional.of(theirs));

        AthletePlans.InForce inForce = plans(AdminAccounts.none()).inForce(athlete);

        assertThat(inForce.plan()).isEqualTo(PlanInForce.TRIAL);
        assertThat(inForce.trialEndsAt()).isEqualTo(theirs);
    }

    @Test
    @DisplayName("la risposta si tiene in memoria, e chi cambia il piano la fa dimenticare")
    void theAnswerIsRememberedUntilForgotten() {
        account(AthletePlan.FREE, AccountStatus.ACTIVE, false, null);
        AthletePlans plans = plans(AdminAccounts.none());
        assertThat(plans.of(athlete)).isEqualTo(PlanInForce.FREE);

        account(AthletePlan.PREMIUM, AccountStatus.ACTIVE, false, null);
        assertThat(plans.of(athlete)).as("ancora in memoria").isEqualTo(PlanInForce.FREE);
        verify(accounts, times(1)).findById(athlete);

        plans.forget(athlete);
        assertThat(plans.of(athlete)).as("dimenticata").isEqualTo(PlanInForce.PREMIUM);
    }

    /**
     * Il mese del Gratuito parte dall'istante più tardi fra {@code plan_since}, la fine di una prova passata e l'iscrizione
     * (revisione del 22/11): passare a Gratuito fa ripartire il mese (punto 4 della 2026-11-22 (10)), e un Gratuito di
     * prima dei piani lo comincia dal deploy che gli scrive {@code plan_since} (V245). Prima contava solo la prova o
     * l'iscrizione: il mese restava quello del Pro di prima, o quello dall'iscrizione con la spesa di prima del deploy.
     */
    @Test
    @DisplayName("il mese del Gratuito parte dal più tardi fra il cambio di piano, la fine della prova e l'iscrizione")
    void theFreeMonthStartsAtTheLatest() {
        Instant joined = MONDAY.minus(Duration.ofDays(90));
        Instant trialOver = MONDAY.minus(Duration.ofDays(60));
        Instant backToFree = MONDAY.minus(Duration.ofDays(3));
        AthletePlans plans = plans(AdminAccounts.none());

        assertThat(plans.inForce(new AthletePlans.Saved(AthletePlan.FREE, false, trialOver, backToFree, joined), false)
                .monthFrom()).as("da Pro a Gratuito dopo la prova: dal cambio").isEqualTo(backToFree);
        assertThat(plans.inForce(new AthletePlans.Saved(AthletePlan.FREE, false, null, backToFree, joined), false)
                .monthFrom()).as("un Gratuito di prima dei piani: dal deploy, non dall'iscrizione").isEqualTo(backToFree);
        assertThat(plans.inForce(new AthletePlans.Saved(AthletePlan.FREE, false, trialOver, joined, joined), false)
                .monthFrom()).as("la prova finita dopo il piano scritto").isEqualTo(trialOver);
        assertThat(plans.inForce(new AthletePlans.Saved(AthletePlan.FREE, false, null, null, joined), false)
                .monthFrom()).as("un account nuovo, senza piano scritto né prova").isEqualTo(joined);
    }

    /** Un orologio che la prova fa avanzare. */
    private static final class Turning extends Clock {
        private Instant now;

        Turning(Instant start) {
            this.now = start;
        }

        void turn(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
