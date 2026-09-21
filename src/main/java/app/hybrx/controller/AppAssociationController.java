package app.hybrx.controller;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The two files that let a phone prove an https link belongs to our app.
 *
 * <p>The container returns from Strava's authorization through a link back to this origin. Written
 * as a custom scheme — {@code hybrx://} — that link is first come, first served: any application
 * that registers the same scheme receives the authorization code. Redeeming it still needs the
 * client secret and the session that started the flow, so the damage is bounded, but "bounded" is
 * not a property worth relying on when the alternative is verified by the operating system.
 *
 * <p>Android fetches {@code /.well-known/assetlinks.json} and iOS {@code /apple-app-site-association}
 * over TLS, compare what they find with the installed app, and only then hand it the link. Both are
 * public by definition — they carry a package name, a team id and a certificate fingerprint, all of
 * which are printed on any copy of the app — and both are served as JSON with no redirect, which is
 * what the verifiers require.
 *
 * <p>Nothing is configured until there is a signed build to point at, so by default both answer 404:
 * a published association naming a fingerprint nobody has is an invitation to guess at it.
 */
@RestController
public class AppAssociationController {

    private final String androidPackage;
    private final List<String> androidFingerprints;
    private final String appleAppId;

    public AppAssociationController(
            @Value("${app.mobile.android-package:}") String androidPackage,
            @Value("${app.mobile.android-fingerprints:}") String androidFingerprints,
            @Value("${app.mobile.apple-app-id:}") String appleAppId) {
        this.androidPackage = androidPackage == null ? "" : androidPackage.strip();
        this.androidFingerprints = androidFingerprints == null ? List.of()
                : java.util.Arrays.stream(androidFingerprints.split(","))
                        .map(String::strip).filter(value -> !value.isEmpty()).toList();
        this.appleAppId = appleAppId == null ? "" : appleAppId.strip();
    }

    /** Android's App Links statement: this package, signed with this key, owns our https links. */
    @GetMapping(value = "/.well-known/assetlinks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> assetLinks() {
        if (androidPackage.isEmpty() || androidFingerprints.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(1)).cachePublic())
                .body(List.of(Map.of(
                        "relation", List.of("delegate_permission/common.handle_all_urls"),
                        "target", Map.of(
                                "namespace", "android_app",
                                "package_name", androidPackage,
                                "sha256_cert_fingerprints", androidFingerprints))));
    }

    /**
     * Apple's equivalent, narrowed to the one path the app has any business intercepting.
     *
     * <p>Android's format has no path filter — the manifest's intent filter carries that — but
     * Apple's does, and a wildcard here would send every page of this site into the app for
     * somebody who happens to have it installed, including the ones they opened from a search
     * result. The OAuth return is the only link the container needs to catch.
     */
    @GetMapping(value = "/apple-app-site-association", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> appleAppSiteAssociation() {
        if (appleAppId.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofHours(1)).cachePublic())
                .body(Map.of("applinks", Map.of("details", List.of(Map.of(
                        "appIDs", List.of(appleAppId),
                        "components", List.of(Map.of("/", "/connections/strava/callback")))))));
    }
}
