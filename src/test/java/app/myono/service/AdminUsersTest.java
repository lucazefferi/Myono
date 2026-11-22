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
 * Chi può cambiare cosa dalla pagina «Utenti» (DECISIONI 2026-11-21 (8), regola 9; 2026-11-22 (6), punto 7), deciso nel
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
    private final AdminUsers users = new AdminUsers(rows, admins, plans, mock(AiSpendMeter.class), new IdGenerator(),
            Clock.fixed(NOW, AppOpens.ZONE));
    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID athlete = UUID.randomUUID();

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
        verify(rows).setPlan(athlete, "PREMIUM", true, NOW);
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
}
