package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.repository.AdminUsersRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;

/**
 * Chi può cambiare cosa dalla pagina «Utenti» (DECISIONI 2026-11-21 (8), regola 9; 2026-11-22 (10), punto 7), deciso nel
 * server: mai l'altro admin, «Senza limiti» solo per sé, un valore che non è un piano è un 400 e non un Gratuito. Sulla
 * catena vera lo prova {@code TheAdminPagesIT}.
 */
class AdminUsersTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:00:00Z");

    private final AdminUsersRepository rows = mock(AdminUsersRepository.class);
    private final AdminAccounts admins = new AdminAccounts(mock(UserAccountRepository.class),
            "luca@example.test, davide@example.test");
    private final AthletePlans plans = spy(new AthletePlans(mock(UserAccountRepository.class), admins, 14,
            Clock.fixed(NOW, AppOpens.ZONE)));
    /** I tetti al mese dei piani come la configurazione (DECISIONI 2026-11-21 (8)), dal posto che li fa rispettare. */
    private final PlanCaps caps = new PlanCaps(month("0.20"), month("1.00"), month("3.00"), month("1.50"),
            TestCaps.daily(10, 10, 10, 0));
    private final AdminUsers users = new AdminUsers(rows, admins, plans, caps, mock(AiSpendMeter.class),
            new IdGenerator(), Clock.fixed(NOW, AppOpens.ZONE));
    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID athlete = UUID.randomUUID();

    private static PlanCaps.Caps month(String euros) {
        return TestCaps.withMonth(TestCaps.daily(10, 10, 10, 0), euros);
    }

    private void exists(UUID id, String email, String plan) {
        when(rows.lockForChange(id)).thenReturn(new AdminUsersRepository.Account(id, email, "ACTIVE", plan, false, null));
    }

    @Test
    @DisplayName("il piano dell'altro admin si rifiuta, e non si scrive niente")
    void theOtherAdminIsReadOnly() {
        exists(other, "davide@example.test", "FREE");
        assertThatThrownBy(() -> users.changePlan(me, other, "FREE"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        assertThatThrownBy(() -> users.activate(me, other)).isInstanceOf(AdminUsers.Refused.class);
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any());
        verify(rows, never()).liveWithoutLimits(any());
        verify(rows, never()).activate(any());
        verify(rows, never()).recordChange(any(), any(), any(), anyString(), any(), anyString());
    }

    @Test
    @DisplayName("un valore che non è un piano è un 400, e «Senza limiti» per un altro anche")
    void readStrictly() {
        exists(athlete, "atleta@example.test", "FREE");
        for (String wrong : new String[] {"PAID", "free", "TRIAL", "", null}) {
            assertThatThrownBy(() -> users.changePlan(me, athlete, wrong))
                    .as(String.valueOf(wrong)).isInstanceOfSatisfying(AdminUsers.Refused.class,
                            refused -> assertThat(refused.forbidden()).isFalse());
        }
        assertThatThrownBy(() -> users.changePlan(me, athlete, "UNLIMITED"))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isFalse());
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any());
    }

    @Test
    @DisplayName("il piano di un atleta: scritto da adesso, una riga nel registro, e il piano in vigore dimenticato")
    void aPlanIsWrittenRecordedAndForgotten() {
        exists(athlete, "atleta@example.test", "FREE");
        users.changePlan(me, athlete, "PREMIUM");
        verify(rows).setPlan(athlete, "PREMIUM", false, NOW);
        verify(rows).recordChange(any(), org.mockito.ArgumentMatchers.eq(me), org.mockito.ArgumentMatchers.eq(athlete),
                org.mockito.ArgumentMatchers.eq("PLAN"), org.mockito.ArgumentMatchers.eq("FREE"),
                org.mockito.ArgumentMatchers.eq("PREMIUM"));
        verify(plans).forget(athlete);
    }

    @Test
    @DisplayName("per sé l'admin torna «Senza limiti» senza toccare il piano salvato")
    void unlimitedIsMine() {
        exists(me, "luca@example.test", "PRO");
        users.changePlan(me, me, "UNLIMITED");
        verify(rows).liveWithoutLimits(me);
        verify(rows, never()).setPlan(any(), anyString(), anyBoolean(), any());
        verify(rows).recordChange(any(), org.mockito.ArgumentMatchers.eq(me), org.mockito.ArgumentMatchers.eq(me),
                org.mockito.ArgumentMatchers.eq("PLAN"), org.mockito.ArgumentMatchers.eq(PlanInForce.UNLIMITED.name()),
                org.mockito.ArgumentMatchers.eq("UNLIMITED"));
    }

    /**
     * Il mese di ogni riga è quello del piano di quell'atleta, dal suo rinnovo, come lo conta il guardiano, e il tetto è
     * quello di {@link PlanCaps}: fino al lotto 4 era il mese di calendario per tutti e una tabella di tetti in
     * {@code AdminUsers}. Le query restano per pagina, con gli inizi di ogni riga come array.
     */
    @Test
    @DisplayName("«Utenti»: la spesa e le aperture di ogni riga dal mese del suo piano, «su» il tetto del piano")
    void eachRowHasTheMonthOfItsPlan() {
        UUID pro = UUID.randomUUID();
        UUID free = UUID.randomUUID();
        // Il Pro dal 10/11 alle 9 di Roma: il suo mese parte lì, non il primo e non a mezzanotte.
        Instant proSince = Instant.parse("2026-11-10T08:00:00Z");
        // Il Gratuito iscritto il 25/09 senza prova: il suo mese va dal 25/10 al 25/11, dalla mezzanotte di Roma.
        Instant freeJoined = Instant.parse("2026-09-25T12:00:00Z");
        when(rows.page(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(
                        row(me, "luca@example.test", "PRO", false, null, null, freeJoined),
                        row(pro, "pro@example.test", "PRO", false, null, proSince, freeJoined),
                        row(free, "free@example.test", "FREE", false, null, null, freeJoined)));

        app.myono.dto.AdminUsersPage page = users.page(me, 0);

        Instant romeMidnight = Instant.parse("2026-11-21T23:00:00Z");
        verify(rows).spendFrom(java.util.List.of(me, pro, free), java.util.List.of(
                Instant.parse("2026-10-31T23:00:00Z"), proSince, Instant.parse("2026-10-24T22:00:00Z")), romeMidnight);
        verify(rows).monthOpens(java.util.List.of(me, pro, free), java.util.List.of(
                java.time.LocalDate.of(2026, 11, 1), java.time.LocalDate.of(2026, 11, 10),
                java.time.LocalDate.of(2026, 10, 25)));
        assertThat(page.members()).extracting(app.myono.dto.AdminUsersPage.Line::capEuros)
                .as("«Senza limiti» senza tetto, poi Pro e Gratuito dai tetti del piano")
                .containsExactly(null, new java.math.BigDecimal("1.00"), new java.math.BigDecimal("0.20"));
    }

    /**
     * Un admin vive il piano che sceglie per sé, un atleta no (revisione del 22/11): {@code admin_lives_plan} scritto vero
     * per ogni atleta faceva vivere il piano, invece di «Senza limiti», a chi un giorno entra in {@code ADMIN_ACCOUNTS}.
     */
    @Test
    @DisplayName("il proprio piano lo si vive com'è, quello di un atleta non tocca admin_lives_plan")
    void onlyMyOwnPlanIsLived() {
        exists(me, "luca@example.test", "FREE");
        users.changePlan(me, me, "PRO");
        verify(rows).setPlan(me, "PRO", true, NOW);
        exists(athlete, "atleta@example.test", "FREE");
        users.changePlan(me, athlete, "PRO");
        verify(rows).setPlan(athlete, "PRO", false, NOW);
    }

    /**
     * «Attiva» rifiuta un account in attesa con l'email di un admin (Luca, 22/11): la registrazione non verifica l'email, e
     * uno sconosciuto registrato con quella di un admin non ancora iscritto, attivato dalla pagina, sarebbe admin. Il
     * confronto è quello di {@code AdminAccounts}, in minuscole.
     */
    @Test
    @DisplayName("un account in attesa con l'email di un admin non si attiva dalla pagina: 403, e niente scritto")
    void anAdminEmailIsNotActivatedHere() {
        UUID stranger = UUID.randomUUID();
        when(rows.lockForChange(stranger)).thenReturn(
                new AdminUsersRepository.Account(stranger, "Davide@Example.test", "PENDING", "FREE", false, null));
        assertThatThrownBy(() -> users.activate(me, stranger))
                .isInstanceOfSatisfying(AdminUsers.Refused.class, refused -> assertThat(refused.forbidden()).isTrue());
        verify(rows, never()).activate(any());
        verify(rows, never()).recordChange(any(), any(), any(), anyString(), any(), anyString());

        when(rows.page(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(java.util.List.of(new AdminUsersRepository.Row(stranger, "Sconosciuto", "davide@example.test",
                        "PENDING", "FREE", false, null, null, NOW, 0, null, 2, 3),
                        new AdminUsersRepository.Row(athlete, "Paolo", "paolo@example.test", "PENDING", "FREE", false,
                                null, null, NOW, 0, null, 2, 3)));
        assertThat(users.page(me, 0).waiting()).extracting(app.myono.dto.AdminUsersPage.Line::adminEmail)
                .as("la riga lo dice, quella di un altro no").containsExactly(true, false);
    }

    /**
     * Il numero di pagina viene dall'indirizzo: {@code ?p=2147483647} per dieci righe traboccava in un {@code OFFSET}
     * negativo, che PostgreSQL rifiuta, e la pagina era un 500 (revisione del 22/11).
     */
    @Test
    @DisplayName("una pagina enorme nell'indirizzo non trabocca: l'offset resta positivo, e si torna alla prima")
    void aHugePageDoesNotOverflow() {
        users.page(me, Integer.MAX_VALUE);
        verify(rows).page(any(), any(), any(), org.mockito.ArgumentMatchers.eq(AdminUsers.A_PAGE + 1),
                org.mockito.ArgumentMatchers.eq((long) Integer.MAX_VALUE * AdminUsers.A_PAGE));
        verify(rows).page(any(), any(), any(), org.mockito.ArgumentMatchers.eq(AdminUsers.A_PAGE + 1),
                org.mockito.ArgumentMatchers.eq(0L));
    }

    private static AdminUsersRepository.Row row(UUID id, String email, String plan, boolean livesPlan, Instant trialEnds,
            Instant planSince, Instant createdAt) {
        return new AdminUsersRepository.Row(id, "Nome", email, "ACTIVE", plan, livesPlan, trialEnds, planSince, createdAt,
                0, null, 0, 3);
    }
}
