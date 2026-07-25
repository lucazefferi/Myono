package app.aicoach.auth;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.aicoach.common.CurrentUser;
import app.aicoach.common.CurrentUserPrincipal;
import app.aicoach.user.UserAccount;
import app.aicoach.user.UserAccountRepository;

/**
 * Loads accounts for Spring Security's form login.
 *
 * <p>Throwing {@link UsernameNotFoundException} for an unknown email is fine here: Spring Security
 * turns every authentication failure into the same generic "bad credentials" message for the user
 * (spec §7.2), so the distinction never reaches the browser and cannot be used to enumerate
 * accounts.
 */
@Service
public class DatabaseUserDetailsService implements UserDetailsService {

    private final UserAccountRepository users;

    public DatabaseUserDetailsService(UserAccountRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        UserAccount account = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("No account for the given email"));

        CurrentUser currentUser = new CurrentUser(
                account.getId(), account.getEmail(), account.getDisplayName(), account.getRole());
        return new CurrentUserPrincipal(currentUser, account.getPasswordHash(), account.isEnabled());
    }
}
