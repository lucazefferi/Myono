package app.koraei.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * The only supported way for a service to learn who is making the request.
 *
 * <p>Spec §7.6: no endpoint or service may accept a user id from a form, query string, path or
 * payload. Keeping identity resolution in one place means "whose data is this?" always has the same
 * answer, and an attacker cannot express a request for someone else's data in the first place.
 */
@Component
public class CurrentUserProvider {

    /**
     * @return the authenticated user
     * @throws IllegalStateException if called outside an authenticated request; this signals a
     *     programming error (an endpoint that should have required authentication did not), so it
     *     is deliberately not a recoverable condition
     */
    public CurrentUser get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CurrentUserPrincipal principal)) {
            throw new IllegalStateException("No authenticated user in the current security context");
        }
        return principal.currentUser();
    }
}
