package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.session.SessionRegistryImpl;

import app.myono.model.Role;

/**
 * Cambiare la password chiude le altre sessioni dell'atleta, e tiene quella da cui la si cambia.
 *
 * <p><b>Scan S-023 e S-024.</b> Il registro delle sessioni le tiene per principal, e ogni accesso ne
 * costruiva uno uguale solo a se stesso: tre sessioni per account non limitavano niente, e cambiare
 * la password non trovava le sessioni da chiudere. Quella di chi l'atleta voleva chiudere fuori
 * restava valida. Qui con il registro vero di Spring e due accessi dello stesso atleta.
 */
class APasswordChangeClosesTheOtherSessionsTest {

    private final UUID athlete = UUID.randomUUID();

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private CurrentUserPrincipal aSignIn() {
        return new CurrentUserPrincipal(new CurrentUser(athlete, "a@b.c", "A", Role.USER), "hash", app.myono.model.AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("due accessi dello stesso atleta sono lo stesso principal per il registro")
    void twoSignInsAreOneAthlete() {
        SessionRegistryImpl registry = new SessionRegistryImpl();
        registry.registerNewSession("telefono", aSignIn());
        registry.registerNewSession("portatile", aSignIn());

        assertThat(registry.getAllSessions(aSignIn(), false)).hasSize(2);
    }

    @Test
    @DisplayName("dopo il cambio, l'altra sessione è scaduta e questa no")
    void theOtherSessionExpires() {
        SessionRegistryImpl registry = new SessionRegistryImpl();
        registry.registerNewSession("intruso", aSignIn());
        MockHttpSession mine = new MockHttpSession(null, "mia");
        registry.registerNewSession(mine.getId(), aSignIn());
        CurrentUserPrincipal me = aSignIn();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(me, null, me.getAuthorities()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(mine);

        new SessionTerminator(registry, org.mockito.Mockito.mock(app.myono.repository.UserAccountRepository.class))
                .endOtherSessions(request);

        assertThat(registry.getSessionInformation("intruso").isExpired()).isTrue();
        assertThat(registry.getSessionInformation("mia").isExpired()).isFalse();
    }

    @Test
    @DisplayName("e i telefoni delle notifiche se ne vanno: chi è stato chiuso fuori non legge più i messaggi del coach")
    void thePhonesGoToo() {
        SessionRegistryImpl registry = new SessionRegistryImpl();
        MockHttpSession mine = new MockHttpSession(null, "mia");
        registry.registerNewSession(mine.getId(), aSignIn());
        CurrentUserPrincipal me = aSignIn();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(me, null, me.getAuthorities()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(mine);
        app.myono.service.push.PushDevices phones = org.mockito.Mockito.mock(app.myono.service.push.PushDevices.class);
        SessionTerminator terminator = new SessionTerminator(registry,
                org.mockito.Mockito.mock(app.myono.repository.UserAccountRepository.class));
        terminator.setPushDevices(phones);

        terminator.endOtherSessions(request);

        org.mockito.Mockito.verify(phones).forgetAll(athlete);
    }
}
