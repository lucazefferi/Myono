package app.aicoach.common;

/**
 * Application roles (spec §2.1).
 *
 * <p>{@code USER} is the only role with a UI in the MVP. {@code ADMIN} exists in the data model but
 * has no dedicated screens: administrators reach metrics and health through the protected Actuator
 * management port instead.
 */
public enum Role {
    USER,
    ADMIN
}
