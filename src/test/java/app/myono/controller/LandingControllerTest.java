package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.LandingTryout;

/**
 * Who "/" is for.
 *
 * <p>The whole point of the public page is that a visitor meets the product before the password
 * box. The whole point of the redirect is that an athlete who already has an account never does:
 * being shown the sales pitch every time you open the app is the fault this replaces, in reverse.
 *
 * <p>Two branches, so two tests. There is nothing else in the method, and that is deliberate — the
 * decision is worth a class of its own precisely because it is the one thing standing between a
 * signed-in athlete and their week.
 */
class LandingControllerTest {

    private final CurrentUserProvider users = mock(CurrentUserProvider.class);
    private final LandingController controller = new LandingController(users);

    @Test
    @DisplayName("a visitor with no account gets the public page")
    void anonymousSeesTheLanding() {
        when(users.find()).thenReturn(Optional.empty());

        ExtendedModelMap page = new ExtendedModelMap();
        assertThat(controller.landing(page)).isEqualTo("landing");
        assertThat(page.getAttribute("card")).as("the card one can try").isSameAs(LandingTryout.card());
    }

    /** Including a remembered device, which is authenticated without anybody typing a password. */
    @Test
    @DisplayName("an athlete who is already signed in goes straight to the dashboard")
    void signedInGoesToTheDashboard() {
        when(users.find()).thenReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), "athlete@myono.app", "Athlete", Role.USER)));

        assertThat(controller.landing(new ExtendedModelMap())).isEqualTo("redirect:/dashboard");
    }
}
