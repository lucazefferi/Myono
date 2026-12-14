package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

import app.myono.dto.ProfilePhoto;
import app.myono.model.Role;
import app.myono.dto.Person;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.PeopleService;
import app.myono.service.ProfilePhotoService;

/**
 * Another athlete's profile picture (13/12): served only for a profile the viewer can open, privately cached, and a 404
 * for a code that is nobody's or of somebody who blocked the viewer, without reading any picture.
 */
class PeoplePhotoTest {

    private final PeopleService people = mock(PeopleService.class);
    private final ProfilePhotoService photos = mock(ProfilePhotoService.class);
    private final CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    private final PeopleController controller = new PeopleController(people, photos,
            mock(app.myono.service.ProfileRecapService.class), mock(app.myono.service.WorkoutFireService.class), currentUser);
    private final UUID viewer = UUID.randomUUID();
    private final UUID marco = UUID.randomUUID();

    @Test
    @DisplayName("la foto di chi si può aprire arriva, privata e con l'ETag")
    void aVisibleFace() {
        when(currentUser.get()).thenReturn(new CurrentUser(viewer, "io@example.com", "Io", Role.USER));
        when(people.person(viewer, "0123456789ab")).thenReturn(Optional.of(
                new Person(marco, "0123456789ab", "Marco", false, false, false, null, 1L, 0)));
        when(photos.find(marco)).thenReturn(Optional.of(
                new ProfilePhoto("image/jpeg", new byte[] {1, 2}, Instant.parse("2026-12-13T10:00:00Z"))));

        var answer = controller.photo("0123456789ab", null);

        assertThat(answer.getStatusCode().value()).isEqualTo(200);
        assertThat(answer.getHeaders().getCacheControl()).contains("private");
        assertThat(answer.getHeaders().getETag()).isNotBlank();
    }

    @Test
    @DisplayName("un codice di nessuno, o di chi ha bloccato, è un 404 e nessuna foto si legge")
    void anUnreachableFace() {
        when(currentUser.get()).thenReturn(new CurrentUser(viewer, "io@example.com", "Io", Role.USER));
        when(people.person(viewer, "0123456789ab")).thenReturn(Optional.empty());

        assertThat(controller.photo("0123456789ab", null).getStatusCode().value()).isEqualTo(404);
        verify(photos, never()).find(ArgumentMatchers.any());
    }
}
