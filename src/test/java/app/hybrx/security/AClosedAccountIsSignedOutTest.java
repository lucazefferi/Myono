package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.session.SessionRegistryImpl;

import app.hybrx.model.AccountStatus;
import app.hybrx.model.Role;
import app.hybrx.repository.UserAccountRepository;

/**
 * Un account sospeso a mano, o cancellato da un altro dispositivo, esce entro un minuto.
 *
 * <p><b>Scan S-114.</b> Lo stato si controllava all'accesso e al remember-me, e poi mai più: il
 * principal nella sessione aveva lo stato del momento dell'accesso, e una richiesta ogni mezz'ora
 * teneva viva la sessione di un account sospeso per sempre. Qui con il registro vero di Spring: le
 * sessioni scadute le chiude il filtro della concorrenza alla richiesta dopo, come per il cambio di
 * password.
 */
class AClosedAccountIsSignedOutTest {

    private static CurrentUserPrincipal signIn(UUID athlete) {
        return new CurrentUserPrincipal(new CurrentUser(athlete, athlete + "@b.c", "A", Role.USER), "hash", app.hybrx.model.AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("le sessioni di un account non più attivo scadono, quelle degli altri no")
    void onlyTheClosedAccountsAreSignedOut() {
        UUID suspended = UUID.randomUUID();
        UUID deleted = UUID.randomUUID();
        UUID active = UUID.randomUUID();
        SessionRegistryImpl registry = new SessionRegistryImpl();
        registry.registerNewSession("sospeso-telefono", signIn(suspended));
        registry.registerNewSession("sospeso-portatile", signIn(suspended));
        registry.registerNewSession("cancellato", signIn(deleted));
        registry.registerNewSession("attivo", signIn(active));
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findIdsInState(anyCollection(), eq(AccountStatus.ACTIVE.id()))).thenReturn(Set.of(active));

        new SessionTerminator(registry, accounts).endSessionsOfClosedAccounts();

        assertThat(registry.getSessionInformation("sospeso-telefono").isExpired()).isTrue();
        assertThat(registry.getSessionInformation("sospeso-portatile").isExpired()).isTrue();
        assertThat(registry.getSessionInformation("cancellato").isExpired()).isTrue();
        assertThat(registry.getSessionInformation("attivo").isExpired()).isFalse();
    }

    @Test
    @DisplayName("senza nessuno collegato non chiede niente al database")
    void nobodySignedInAsksNothing() {
        UserAccountRepository accounts = mock(UserAccountRepository.class);

        new SessionTerminator(new SessionRegistryImpl(), accounts).endSessionsOfClosedAccounts();

        org.mockito.Mockito.verifyNoInteractions(accounts);
    }
}
