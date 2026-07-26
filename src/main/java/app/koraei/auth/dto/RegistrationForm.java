package app.koraei.auth.dto;

import app.koraei.user.model.UserAccount;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Backing object for the registration form (RF-01).
 *
 * <p>A dedicated form class rather than the {@code UserAccount} entity: binding request parameters
 * straight onto an entity is how mass-assignment bugs happen (a crafted request setting {@code
 * role=ADMIN}). Here only the fields declared below can ever be set from user input.
 *
 * <p>A mutable class is used instead of a record because Spring MVC form binding needs setters.
 */
public class RegistrationForm {

    @NotBlank(message = "{validation.email.required}")
    @Email(message = "{validation.email.invalid}")
    @Size(max = 320)
    private String email;

    @NotBlank(message = "{validation.password.required}")
    private String password;

    @NotBlank(message = "{validation.password.confirm.required}")
    private String confirmPassword;

    @NotBlank(message = "{validation.displayName.required}")
    @Size(max = 80, message = "{validation.displayName.tooLong}")
    private String displayName;

    /** Privacy policy acceptance — separate from the health-data consent by design. */
    @AssertTrue(message = "{validation.privacy.required}")
    private boolean privacyAccepted;

    /**
     * Explicit consent to process health data (GDPR art. 9 special category). Must be a separate,
     * non-pre-ticked checkbox: bundling it with the privacy policy would not be valid consent.
     */
    @AssertTrue(message = "{validation.healthConsent.required}")
    private boolean healthConsent;

    public boolean isPasswordConfirmed() {
        return password != null && password.equals(confirmPassword);
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public boolean isPrivacyAccepted() {
        return privacyAccepted;
    }

    public void setPrivacyAccepted(boolean privacyAccepted) {
        this.privacyAccepted = privacyAccepted;
    }

    public boolean isHealthConsent() {
        return healthConsent;
    }

    public void setHealthConsent(boolean healthConsent) {
        this.healthConsent = healthConsent;
    }
}
