package app.myono.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.ProfilePhoto;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ProfilePhotoService;

/**
 * Uploading, serving and removing the profile picture.
 *
 * <p>The picture is served from a route that takes no id. It always belongs to whoever is signed in,
 * which means there is nothing to guess and no ownership check that can be forgotten — the usual way
 * an avatar endpoint becomes a way to enumerate other people's faces. Another athlete sees it only through
 * «Follower», by the opaque code of the profile link and where the profile opens ({@code PeopleController#photo}).
 *
 * <p>Cached privately and revalidated by ETag. It is drawn on every page, so re-sending fifteen
 * kilobytes each time would be waste; but a URL cached without a validator would keep showing the
 * old face after a change, and after a sign-out the next athlete on the same browser would see the face
 * of the one before: so the browser asks every time ({@link #KEPT_BUT_ASKED}). {@code private} on the
 * cache header matters as much: this is one person's photograph and no shared proxy has any business
 * keeping a copy.
 */
@Controller
public class ProfilePhotoController {

    /** The browser may keep the photo, but asks before showing it; also on the 304, which renews the copy it has. */
    private static final CacheControl KEPT_BUT_ASKED = CacheControl.noCache().cachePrivate();

    private final ProfilePhotoService photos;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final CurrentUserProvider currentUser;

    public ProfilePhotoController(ProfilePhotoService photos, CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit, PhotoIntake intake) {
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.photos = photos;
        this.currentUser = currentUser;
    }

    /**
     * The signed-in athlete's own picture.
     *
     * <p>404 when there is none, which is what lets the layout fall back to the initial without
     * asking a second question.
     */
    @GetMapping("/profile/photo")
    public ResponseEntity<byte[]> photo(
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {

        UUID userId = currentUser.get().id();
        ProfilePhoto photo = photos.find(userId).orElse(null);
        if (photo == null) {
            return ResponseEntity.notFound().build();
        }

        String etag = photo.etag();
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(304).eTag(etag).cacheControl(KEPT_BUT_ASKED).build();
        }

        return ResponseEntity.ok()
                .eTag(etag)
                .cacheControl(KEPT_BUT_ASKED)
                .contentType(MediaType.parseMediaType(photo.contentType()))
                // The bytes were produced by this application's own encoder, but the header costs
                // nothing and removes any question about a browser sniffing them as something else.
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.bytes());
    }

    /**
     * Where a refused picture goes back to: the sheet «La tua foto», opened by the server (taglio 9,
     * 27/09). The profile is rows and sheets now, and the anchor {@code #identity} it pointed at is gone.
     */
    private static final String BACK_TO_THE_SHEET = "redirect:/profile?foto=true#foto";

    @PostMapping("/profile/photo")
    public String upload(MultipartFile photo, RedirectAttributes redirect, HttpServletRequest request,
            HttpServletResponse response) {
        // Con lo script il modulo parte con HTMX, perché l'invio si veda (DA-FARE §35): a lui HX-Redirect.
        return HtmxRedirect.answer(saved(photo, redirect), redirect, request, response);
    }

    private String saved(MultipartFile photo, RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();

        if (photo == null || photo.isEmpty()) {
            redirect.addFlashAttribute("photoError", "photo.error.missing");
            return BACK_TO_THE_SHEET;
        }

        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(userId, java.util.List.of(photo))) {
            redirect.addFlashAttribute("photoError", "photo.error.tooMany");
            return BACK_TO_THE_SHEET;
        }

        // Dimensione e tipo giudicati prima di copiare: vedi PhotoIntake.
        PhotoIntake.Taken taken = intake.from(java.util.List.of(photo), PhotoIntake.PROFILE);
        if (taken.refused()) {
            redirect.addFlashAttribute("photoError", taken.errorKey());
            return BACK_TO_THE_SHEET;
        }
        if (taken.images().isEmpty()) {
            redirect.addFlashAttribute("photoError", "photo.error.missing");
            return BACK_TO_THE_SHEET;
        }

        app.myono.dto.UploadedImage picture = taken.images().get(0);
        String errorKey = photos.replace(userId, picture.contentType(), picture.content());

        if (errorKey != null) {
            redirect.addFlashAttribute("photoError", errorKey);
            return BACK_TO_THE_SHEET;
        }
        redirect.addFlashAttribute("successKey", "photo.saved");
        return "redirect:/profile";
    }

    @PostMapping("/profile/photo/delete")
    public String remove(RedirectAttributes redirect) {
        photos.remove(currentUser.get().id());
        redirect.addFlashAttribute("successKey", "photo.removed");
        return "redirect:/profile";
    }
}
