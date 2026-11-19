package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteTouches;

/**
 * Davide, 18/11: «Voglio capire perché il commento in home non si è aggiornato immediatamente dopo aver finito la
 * sessione». «Termina allenamento» e «Quanto hai spinto?» erano tocchi, e il consiglio aspettava altri cinque minuti.
 */
class TheEndOfAWorkoutSettlesTheAdviceTest {

    private final UUID athlete = UUID.randomUUID();

    private AthleteTouches run(String path) throws Exception {
        AthleteTouches touches = mock(AthleteTouches.class);
        CurrentUserProvider user = mock(CurrentUserProvider.class);
        CurrentUser current = mock(CurrentUser.class);
        when(current.id()).thenReturn(athlete);
        when(user.find()).thenReturn(Optional.of(current));
        new TouchInterceptor(touches, user).preHandle(new MockHttpServletRequest("POST", path),
                new MockHttpServletResponse(), new Object());
        return touches;
    }

    @Test
    @DisplayName("terminare l'allenamento e dire quanto si è spinto chiudono il tocco: il consiglio non aspetta")
    void theseGesturesSettle() throws Exception {
        // E un referto salvato, corretto o tolto (20/11): il consiglio non aspetta, e la home lo riscrive subito.
        for (String path : new String[] {"/sessions/" + UUID.randomUUID() + "/finish", "/sforzo", "/sforzo/dopo", "/referti",
                "/referti/" + UUID.randomUUID() + "/modifica", "/referti/" + UUID.randomUUID() + "/elimina"}) {
            AthleteTouches touches = run(path);
            verify(touches).settled(athlete);
            verify(touches, never()).touched(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        }
    }

    @Test
    @DisplayName("un altro gesto sulla seduta, una spunta, resta un tocco")
    void aTickStaysATouch() throws Exception {
        AthleteTouches touches = run("/sessions/" + UUID.randomUUID() + "/exercises/" + UUID.randomUUID() + "/save");

        verify(touches, never()).settled(athlete);
        assertThat(touches).isNotNull();
        verify(touches).touched(org.mockito.ArgumentMatchers.eq(athlete), org.mockito.ArgumentMatchers.any());
    }
}
