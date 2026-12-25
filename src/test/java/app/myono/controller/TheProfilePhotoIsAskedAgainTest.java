package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ProfilePhoto;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ProfilePhotoService;

/**
 * The address of the photo is the same for everybody, so the browser must ask before showing the copy it keeps: for an
 * hour after signing out, the next athlete on the same browser saw the face of the one before (security audit, 25/12).
 */
class TheProfilePhotoIsAskedAgainTest {

    @Test
    @DisplayName("the browser keeps the photo but asks the server every time, with the photo and with «not changed»")
    void askedEveryTime() {
        UUID athlete = UUID.randomUUID();
        ProfilePhoto photo = new ProfilePhoto("image/jpeg", new byte[] {1}, Instant.parse("2026-12-25T10:00:00Z"));
        ProfilePhotoService photos = mock(ProfilePhotoService.class);
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(athlete, "a@example.test", "A", Role.USER));
        when(photos.find(athlete)).thenReturn(Optional.of(photo));
        var controller = new ProfilePhotoController(photos, current, mock(PhotoUploadLimit.class), mock(PhotoIntake.class));

        var first = controller.photo(null);
        var again = controller.photo(photo.etag());

        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(again.getStatusCode().value()).isEqualTo(304);
        assertThat(first.getHeaders().getCacheControl()).isEqualTo("no-cache, private");
        assertThat(again.getHeaders().getCacheControl()).isEqualTo("no-cache, private");
        assertThat(first.getHeaders().getETag()).isEqualTo(photo.etag());
    }
}
