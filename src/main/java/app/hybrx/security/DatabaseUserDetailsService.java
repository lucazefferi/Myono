package app.hybrx.security;

import app.hybrx.dto.TextLimits;



import app.hybrx.dto.AuthenticationView;
import app.hybrx.service.UserService;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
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
public class DatabaseUserDetailsService implements UserDetailsService, UserDetailsPasswordService {

    private final UserService users;

    public DatabaseUserDetailsService(UserService users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        // Piu' lungo di quanto la pagina di accesso lascia scrivere non e' un indirizzo che esista:
        // users.email e' VARCHAR(320), lo stesso TextLimits.EMAIL. Rifiutato come ogni indirizzo
        // sconosciuto, senza andare fino al database.
        if (email == null || email.length() > TextLimits.EMAIL) {
            throw new UsernameNotFoundException("No account for the given email");
        }
        AuthenticationView account = users.findForAuthentication(email)
                .orElseThrow(() -> new UsernameNotFoundException("No account for the given email"));

        CurrentUser currentUser = new CurrentUser(
                account.id(), account.email(), account.displayName(), account.role());
        return new CurrentUserPrincipal(currentUser, account.passwordHash(), account.enabled());
    }

    /**
     * Stores a hash Spring recomputed after a successful login.
     *
     * <p>This is the half that makes the {@code DelegatingPasswordEncoder} promise true. The
     * comment on the encoder said users are "re-hashed on their next successful login", and
     * {@code DaoAuthenticationProvider} only does that when a {@code UserDetailsPasswordService}
     * bean exists - there was none, so raising the BCrypt cost would have migrated nobody while
     * everyone believed a migration was under way. Security audit of September 2026, B-9. Inert
     * today (one encoder, one cost); it runs the day the cost changes.
     */
    @Override
    public UserDetails updatePassword(UserDetails user, String newPassword) {
        users.storeRehashedPassword(user.getUsername(), newPassword);
        return loadUserByUsername(user.getUsername());
    }
}
