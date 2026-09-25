package app.hybrx.dto;

import java.util.UUID;

/**
 * An open workout the sweep found idle for two hours, by id and owner: the service reloads it by
 * both before touching it, like any other read of a session.
 */
public record ForgottenWorkout(UUID id, UUID userId) {
}
