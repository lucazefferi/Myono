package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;

import app.myono.dto.AuthenticationView;
import app.myono.model.Role;
import app.myono.service.UserService;

/**
 * Il re-hash al login, promesso da un commento, adesso esiste.
 *
 * <p>Il commento sull'encoder diceva che con il {@code DelegatingPasswordEncoder} «gli utenti
 * vengono ri-hashati al prossimo accesso riuscito». Spring lo fa solo se esiste un bean
 * {@code UserDetailsPasswordService}, e non ce n'era nessuno: il giorno in cui si fosse alzato il
 * costo di BCrypt, tutti avrebbero creduto a una migrazione in corso che non partiva. Audit di
 * sicurezza di settembre 2026, B-9. Verificato eseguendo: la proprietà è che il servizio
 * <em>è</em> quel bean e che scrive l'hash.
 */
class TheRehashOnLoginExistsTest {

    @Test
    @DisplayName("il servizio degli utenti e' anche il servizio che aggiorna l'hash")
    void theServiceIsAPasswordService() {
        UserService users = mock(UserService.class);
        when(users.findForAuthentication("a@example.com")).thenReturn(Optional.of(
                new AuthenticationView(UUID.randomUUID(), "a@example.com", "A", Role.USER,
                        "{bcrypt}nuovo", app.myono.model.AccountStatus.ACTIVE)));
        DatabaseUserDetailsService service = new DatabaseUserDetailsService(users);

        assertThat(service).isInstanceOf(UserDetailsPasswordService.class);

        var updated = service.updatePassword(
                User.withUsername("a@example.com").password("{bcrypt}vecchio").roles("USER").build(),
                "{bcrypt}nuovo");

        verify(users).storeRehashedPassword("a@example.com", "{bcrypt}nuovo");
        assertThat(updated.getPassword()).isEqualTo("{bcrypt}nuovo");
        // Un cambio di codifica non e' un cambio di credenziale: i dispositivi ricordati restano.
        verify(users, never()).changePassword(any(), any(), any());
    }
}
