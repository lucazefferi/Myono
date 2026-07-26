package app.koraei.model;


import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;


/**
 * A registered athlete — the platform's own account, independent from any wearable or third-party
 * service (spec §1.2, "identity separation"). Devices come and go; this row and everything hanging
 * off it stay.
 *
 * <p>Named {@code UserAccount} rather than {@code User} to avoid constant confusion with Spring
 * Security's own {@code User} class.
 *
 * <p>The entity never leaves the {@code user} module: callers receive DTOs instead (spec §4.4),
 * which is also what keeps JPA lazy-loading out of the Thymeleaf templates.
 */
@Entity
@Table(name = "users")
public class UserAccount {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Stored normalized (trimmed + lower-cased); a functional unique index enforces uniqueness. */
    @Column(name = "email", nullable = false, length = 320)
    private String email;

    /** BCrypt hash with the {bcrypt} prefix added by DelegatingPasswordEncoder (spec §7.2). */
    @Column(name = "password_hash", nullable = false, length = 72)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role = Role.USER;

    @Column(name = "display_name", nullable = false, length = 80)
    private String displayName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(name = "weight_kg", precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "height_cm", precision = 5, scale = 2)
    private BigDecimal heightCm;

    /** Declared max heart rate; when null the analytics module estimates it as 220 − age. */
    @Column(name = "max_hr")
    private Short maxHr;

    /** Free-text goals, used by the AI coach as prompt context (spec §9.3). */
    @Column(name = "goals")
    private String goals;

    /**
     * When the athlete explicitly consented to processing health data (GDPR art. 9). Required at
     * registration: no consent, no account.
     */
    @Column(name = "health_consent_at", nullable = false)
    private Instant healthConsentAt;

    /**
     * Preferred UI language, stored as a tag ({@code "en"}, {@code "it"}) so the column stays
     * readable in the database and matches the CHECK constraint in the migration.
     */
    @Column(name = "preferred_language", nullable = false, length = 5)
    private String preferredLanguage = SupportedLanguage.DEFAULT.tag();

    /**
     * Preferred colour theme, stored as {@code "dark"} or {@code "light"} to match the CHECK
     * constraint in the migration and stay readable in the database.
     */
    @Column(name = "preferred_theme", nullable = false, length = 8)
    private String preferredTheme = Theme.DEFAULT.id();

    /** Reserved for future email verification / bans; always true in the MVP. */
    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /** Required by JPA. */
    protected UserAccount() {
    }

    public UserAccount(UUID id, String email, String passwordHash, String displayName, Instant healthConsentAt) {
        this.id = id;
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
        this.healthConsentAt = healthConsentAt;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(BigDecimal weightKg) {
        this.weightKg = weightKg;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }

    public Short getMaxHr() {
        return maxHr;
    }

    public void setMaxHr(Short maxHr) {
        this.maxHr = maxHr;
    }

    public String getGoals() {
        return goals;
    }

    public void setGoals(String goals) {
        this.goals = goals;
    }

    public Instant getHealthConsentAt() {
        return healthConsentAt;
    }

    public SupportedLanguage getPreferredLanguage() {
        // Parsed defensively: if the column ever held an unexpected value, the UI falls back to the
        // default language instead of failing to render.
        return SupportedLanguage.fromTagOrDefault(preferredLanguage);
    }

    public void setPreferredLanguage(SupportedLanguage language) {
        this.preferredLanguage = language.tag();
    }

    public Theme getPreferredTheme() {
        // Parsed defensively, like the language: an unexpected value in the column falls back to
        // the default theme rather than reaching the page.
        return Theme.fromIdOrDefault(preferredTheme);
    }

    public void setPreferredTheme(Theme theme) {
        this.preferredTheme = theme.id();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
