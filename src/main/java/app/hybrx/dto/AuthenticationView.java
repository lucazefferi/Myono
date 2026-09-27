package app.hybrx.dto;



import app.hybrx.model.AccountStatus;
import app.hybrx.model.Role;
import app.hybrx.model.UserAccount;

import java.util.UUID;


/**
 * The minimum an account lookup must return for authentication to happen.
 *
 * <p>Exists so the {@code auth} module never touches the {@code user} module's repository or entity
 * (spec §4.4). It is the one place a password hash crosses a module boundary, which is deliberate:
 * authentication cannot work without it, and keeping it in a named type makes that exchange
 * visible rather than incidental.
 *
 * @param passwordHash BCrypt hash with its {@code {bcrypt}} prefix
 * @param status       whether the account may sign in, and if not why: waiting to be activated, or
 *                     suspended. The state and not a boolean (taglio 10, D3, 27/09): a boolean said «not
 *                     yet» to a suspended athlete, who read that the account was waiting to be activated.
 */
public record AuthenticationView(
        UUID id, String email, String displayName, Role role, String passwordHash, AccountStatus status) {

    /** Whether this account may sign in: only an active one. */
    public boolean enabled() {
        return status.canSignIn();
    }

    public static AuthenticationView from(UserAccount account) {
        return new AuthenticationView(
                account.getId(),
                account.getEmail(),
                account.getDisplayName(),
                account.getRole(),
                account.getPasswordHash(),
                account.getAccountStatus());
    }
}
