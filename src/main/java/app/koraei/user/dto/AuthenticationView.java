package app.koraei.user.dto;

import app.koraei.common.Role;
import app.koraei.user.model.UserAccount;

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
 * @param enabled      false would block sign-in; reserved for future email verification and bans
 */
public record AuthenticationView(
        UUID id, String email, String displayName, Role role, String passwordHash, boolean enabled) {

    public static AuthenticationView from(UserAccount account) {
        return new AuthenticationView(
                account.getId(),
                account.getEmail(),
                account.getDisplayName(),
                account.getRole(),
                account.getPasswordHash(),
                account.isEnabled());
    }
}
