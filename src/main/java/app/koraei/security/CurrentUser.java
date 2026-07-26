package app.koraei.security;


import app.koraei.model.Role;

import java.util.UUID;

/**
 * The authenticated user as seen by service layers.
 *
 * <p>Deliberately does not carry the password hash — that stays in {@link CurrentUserPrincipal},
 * which only Spring Security touches. Instances must always come from {@link CurrentUserProvider}
 * (i.e. from the security context) and never be rebuilt from request input: the whole multi-tenant
 * isolation strategy (spec §7.6) rests on the user id being server-side only.
 *
 * @param id          internal user id, used as the tenant key on every query
 * @param email       normalized (trimmed, lower-cased) email address
 * @param displayName name shown in the UI
 * @param role        application role
 */
public record CurrentUser(UUID id, String email, String displayName, Role role) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
