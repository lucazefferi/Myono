package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.Person;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.ProfilePhotoService;
import app.myono.service.ProfileRecapService;

/** «Tutti gli allenamenti» of another athlete (13/12): only for a follower; anybody else goes back to the profile. */
class PeopleWorkoutsGateTest {

    private final PeopleService people = mock(PeopleService.class);
    private final ProfileRecapService recaps = mock(ProfileRecapService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PeopleController controller =
            new PeopleController(people, mock(ProfilePhotoService.class), recaps,
                    mock(app.myono.service.WorkoutFireService.class), currentUser);
    private final UUID viewer = UUID.randomUUID();

    private void sees(Person person) {
        when(currentUser.get()).thenReturn(new CurrentUser(viewer, "io@example.com", "Io", Role.USER));
        when(people.person(viewer, person.code())).thenReturn(Optional.of(person));
    }

    @Test
    @DisplayName("chi non segue chi li nasconde torna al profilo, e nessun allenamento si legge")
    void notAFollower() {
        Person marco = new Person(UUID.randomUUID(), "0123456789ab", "Marco", false, true, false, null, null, 0, true);
        sees(marco);

        assertThat(controller.workouts("0123456789ab", null, new ExtendedModelMap()))
                .isEqualTo("redirect:/persone/p/0123456789ab");
        verify(recaps, never()).workouts(any(), any(), anyInt());
    }

    @Test
    @DisplayName("chi segue vede la pagina")
    void aFollower() {
        Person marco = new Person(UUID.randomUUID(), "0123456789ab", "Marco", true, false, false, null, null, 0);
        sees(marco);
        when(recaps.workouts(viewer, marco, 2)).thenReturn(new ProfileRecapService.WorkoutsPage(java.util.List.of(), 2, false));

        assertThat(controller.workouts("0123456789ab", "2", new ExtendedModelMap())).isEqualTo("people/workouts");
        verify(recaps).workouts(viewer, marco, 2);
    }
}
