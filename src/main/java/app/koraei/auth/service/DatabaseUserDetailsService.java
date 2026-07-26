package app.koraei.auth.service;

import app.koraei.common.CurrentUser;
import app.koraei.common.CurrentUserPrincipal;
import app.koraei.user.dto.AuthenticationView;
import app.koraei.user.service.UserService;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;


/**
 * Loads accounts for Spring Security's form login.
 *
 * <p>Throwing {@link UsernameNotFoundException} for an unknown email is safe here: Spring Security
 * turns every authentication failure into the same generic "bad credentials" response (spec §7.2),
 * so the distinction never reaches the browser and cannot be used to enumerate accounts.
 *
 * <p>Goes through {@link UserService} rather than the repository, keeping the {@code user} module
 * the only one that touches its own tables (spec §4.4).
 */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserService users;

    public DatabaseUserDetailsService(UserService users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        AuthenticationView account = users.findForAuthentication(email)
                .orElseThrow(() -> new UsernameNotFoundException("No account for the given email"));

        CurrentUser currentUser = new CurrentUser(
                account.id(), account.email(), account.displayName(), account.role());
        return new CurrentUserPrincipal(currentUser, account.passwordHash(), account.enabled());
    }
}
