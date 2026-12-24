package app.myono.controller;

import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The appearance choice in the top bar: which palette, and which style (Bento or Vetro, since 12/11; one panel since 10/12).
 *
 * <p>Validated against a closed enum before anything is stored, and written into an attribute on the
 * {@code <html>} element. That is the reason for the enum rather than a free string: an unrecognised
 * value falls back to the default and can never reach the page.
 *
 * <p>No JavaScript. Every choice is a submit button in one form, each carrying its own value —
 * so the selector works with scripts blocked, and there is no inline handler to punch a hole in the
 * Content-Security-Policy. The cost is a round trip per change, which is the right trade for a
 * setting somebody touches once.
 *
 * <p>Saved on the account rather than in a cookie, so the choice follows the athlete to their other
 * devices — the same decision as the interface language.
 */
@Controller
public class AppearanceController {

    private final UserService users;
    private final CurrentUserProvider currentUser;

    public AppearanceController(UserService users, CurrentUserProvider currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    /**
     * Stores the choice and returns the athlete to the page they were on.
     *
     * @param accent one of the {@link Accent} ids, or absent to leave the accent alone; a {@code theme} that an old page
     *               still posts is not read (the ground belongs to the palette since 29/09)
     * @param style  one of the {@link LookStyle} ids, or absent to leave the style alone: each selector posts its own
     * @param from   the path to go back to, so changing colour does not also change page
     */
    @PostMapping("/appearance")
    public String choose(
            @RequestParam(required = false) String accent,
            @RequestParam(required = false) String style,
            @RequestParam(required = false) String from) {

        users.updateAppearance(currentUser.get().id(), accent == null ? null : Accent.fromIdOrDefault(accent),
                style == null ? null : LookStyle.fromIdOrDefault(style));

        return "redirect:" + safeReturnPath(from);
    }

    /**
     * Stores the drawing the silhouette of the home was left on (24/12, Luca: «uno switch 2D/HD che memorizza come lo ha
     * lasciato utente»). Asked by the script of the switch, which has already changed the drawing: nothing to send back.
     *
     * @param anatomical true for the anatomical drawing (HD), false for the flat one (2D)
     */
    @PostMapping("/appearance/figure")
    public ResponseEntity<Void> rememberFigure(@RequestParam boolean anatomical) {
        users.rememberFigure(currentUser.get().id(), anatomical);
        return ResponseEntity.noContent().build();
    }

    /**
     * Where it is safe to send the athlete back to.
     *
     * <p>{@code from} arrives in the request, and a redirect target taken from a request is an
     * open-redirect waiting to happen: {@code //evil.example} is a protocol-relative URL that most
     * browsers follow off-site, and {@code https://evil.example} obviously does. So this accepts only
     * a path on this application — one leading slash, no scheme, no host, no braces, nothing but printable
     * ASCII, no longer than a real address — and
     * sends anything else to the dashboard.
     *
     * <p>The alternative, reading the {@code Referer} header, has the same problem with the same fix
     * and is missing more often; a hidden field the page filled in is easier to reason about.
     */
    private String safeReturnPath(String from) {
        if (from == null || from.isBlank()) {
            return "/dashboard";
        }
        String path = from.strip();
        // Un indirizzo vero, non ventimila caratteri: oltre, l'header Location non ci sta e Tomcat
        // risponde 500 (scan, giro 4).
        boolean local = path.length() <= 2048
                && path.startsWith("/")
                && !path.startsWith("//")
                && !path.contains("\\")
                && !path.contains(":")
                // Graffe: RedirectView le legge come variabili del modello e lancia su quella che
                // non trova, cioe' un 500 (scan S-017). Nessun percorso di questa applicazione le ha.
                && !path.contains("{") && !path.contains("}")
                // Solo ASCII stampabile, niente spazi: un header non porta altro, e Tomcat toglieva
                // il Location di «/€» - un 302 verso il nulla (scan, giro 5). La pagina lo manda gia'
                // codificato.
                && path.chars().allMatch(c -> c > 0x20 && c < 0x7F);
        return local ? path : "/dashboard";
    }
}
