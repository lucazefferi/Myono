package app.myono.controller;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The site's half of the link between the iPhone app and this site, for the passwords only (§92, 22/11).
 *
 * <p>Asked on 13/11: <i>«la memorizzazione della password anche per l'app nativa»</i>. The sign-in field already says
 * {@code autocomplete="current-password"}, and iOS still offers to save and fill a password inside an app only when
 * the app names the site (the {@code webcredentials:} entitlement, written by {@code mobile/scripts/prepare.mjs} and
 * by the TestFlight job) and the site names the app, here. Apple's servers fetch this file without credentials, by
 * specification, and it says only the app's identifier, which is printed on any copy of the app.
 *
 * <p>Only {@code webcredentials}: {@code applinks} would send this site's links into the app for whoever has it
 * installed, and until 19/10 they were there for the one link that needed it, which left with its provider. Without
 * an app to name the file answers 404.
 */
@RestController
public class AppAssociationController {

    private final String appleAppId;

    public AppAssociationController(@Value("${app.mobile.apple-app-id:}") String appleAppId) {
        this.appleAppId = appleAppId == null ? "" : appleAppId.strip();
    }

    /** What iOS reads to let the app fill this site's passwords: the app, as team id and bundle id. */
    @GetMapping(value = "/.well-known/apple-app-site-association", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> appleAppSiteAssociation() {
        if (appleAppId.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(Map.of("webcredentials", Map.of("apps", List.of(appleAppId))));
    }
}
