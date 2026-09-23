package app.hybrx.security;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * Spring Security adapter around {@link CurrentUser}.
 *
 * <p>This is the only place where the password hash is exposed, because the framework needs it to
 * authenticate. Application code should depend on {@link CurrentUser} instead, which carries no
 * credentials.
 */
public class CurrentUserPrincipal implements UserDetails {

    private final CurrentUser currentUser;
    private final String passwordHash;
    private final boolean enabled;

    public CurrentUserPrincipal(CurrentUser currentUser, String passwordHash, boolean enabled) {
        this.currentUser = currentUser;
        this.passwordHash = passwordHash;
        this.enabled = enabled;
    }

    public CurrentUser currentUser() {
        return currentUser;
    }

    public UUID userId() {
        return currentUser.id();
    }

    @Override
    public String getUsername() {
        return currentUser.email();
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + currentUser.role().name()));
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /**
     * The same athlete is the same principal, whichever sign-in built it.
     *
     * <p>The session registry keys an athlete's sessions by principal. Without this every sign-in
     * built a principal equal only to itself: {@code maximumSessions(3)} counted five sign-ins of
     * one account as five people, and nothing could find an athlete's sessions to close them
     * (scan S-023, S-024).
     */
    @Override
    public boolean equals(Object other) {
        return other instanceof CurrentUserPrincipal that && userId().equals(that.userId());
    }

    @Override
    public int hashCode() {
        return userId().hashCode();
    }
}
