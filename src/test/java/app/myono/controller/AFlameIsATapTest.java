package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.dto.Person;
import app.myono.dto.WorkoutFires;
import app.myono.exception.NotFoundException;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.ProfilePhotoService;
import app.myono.service.ProfileRecapService;
import app.myono.service.WorkoutFireService;
import app.myono.service.WorkoutFireService.Tap;
import app.myono.service.WorkoutFireService.Tapped;

/**
 * A tap on a flame (14/12): with the script the answer is the flame alone, without it the page the form came from; a
 * workout the athlete may not touch is «Non trovato», and the way back is only the profile or a page of its workouts.
 */
class AFlameIsATapTest {

    private final PeopleService people = mock(PeopleService.class);
    private final WorkoutFireService fires = mock(WorkoutFireService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PeopleController controller = new PeopleController(people, mock(ProfilePhotoService.class),
            mock(ProfileRecapService.class), fires, currentUser);
    private final UUID viewer = UUID.randomUUID();
    private final UUID run = UUID.randomUUID();
    private final Person marco = new Person(UUID.randomUUID(), "0123456789ab", "Marco", true, false, false, null, null, 0);

    private void tapped(Tap tap) {
        when(currentUser.get()).thenReturn(new CurrentUser(viewer, "io@example.com", "Io", Role.USER));
        when(people.person(viewer, marco.code())).thenReturn(Optional.of(marco));
        when(fires.tap(viewer, marco, run)).thenReturn(tap);
    }

    @Test
    @DisplayName("con lo script torna la fiammella sola, con il conto nuovo")
    void withTheScript() {
        WorkoutFires now = new WorkoutFires(2, true, List.of("Anna"));
        tapped(new Tap(Tapped.DONE, now));
        ExtendedModelMap model = new ExtendedModelMap();

        assertThat(controller.fire("0123456789ab", run, "/persone/p/0123456789ab/allenamenti?pagina=2", "true", model,
                new RedirectAttributesModelMap())).isEqualTo("fragments/follow-workouts :: fire");
        assertThat(model.getAttribute("fire")).isEqualTo(now);
        assertThat(model.getAttribute("fireBack")).isEqualTo("/persone/p/0123456789ab/allenamenti?pagina=2");
    }

    @Test
    @DisplayName("senza script si torna da dove si era partiti, mai altrove")
    void withoutTheScript() {
        tapped(new Tap(Tapped.DONE, WorkoutFires.NONE));

        assertThat(controller.fire("0123456789ab", run, "https://altrove.example", null, new ExtendedModelMap(),
                new RedirectAttributesModelMap())).isEqualTo("redirect:/persone/p/0123456789ab");
        assertThat(PeopleController.fireBackOf("/persone/p/0123456789ab/allenamenti?pagina=3", "0123456789ab"))
                .isEqualTo("/persone/p/0123456789ab/allenamenti?pagina=3");
        assertThat(PeopleController.fireBackOf("/persone/p/zzzzzzzzzzzz/allenamenti?pagina=3", "0123456789ab"))
                .isEqualTo("/persone/p/0123456789ab");
    }

    @Test
    @DisplayName("un allenamento che non si può toccare è «Non trovato»")
    void notThere() {
        tapped(new Tap(Tapped.NOT_THERE, WorkoutFires.NONE));

        assertThatThrownBy(() -> controller.fire("0123456789ab", run, null, "true", new ExtendedModelMap(),
                new RedirectAttributesModelMap())).isInstanceOf(NotFoundException.class);
    }
}
