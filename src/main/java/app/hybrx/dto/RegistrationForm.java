package app.hybrx.dto;



import app.hybrx.model.UserAccount;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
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
    @Size(max = TextLimits.EMAIL)
    private String email;

    @NotBlank(message = "{validation.password.required}")
    private String password;

    @NotBlank(message = "{validation.password.confirm.required}")
    private String confirmPassword;

    @NotBlank(message = "{validation.displayName.required}")
    @Size(max = TextLimits.DISPLAY_NAME, message = "{validation.displayName.tooLong}")
    private String displayName;

    /**
     * Date of birth, asked at sign-up rather than later.
     *
     * <p>Two reasons, and only one of them is the age limit. Every heart-rate zone, every calorie
     * target and the readiness score itself need an age: asked here, the first screen after signing
     * in already works, instead of showing figures computed from a default nobody chose.
     *
     * <p>The limit is checked in {@code RegistrationService}, not here: "sixteen years ago" is a
     * question about today, and a form annotation has no clock.
     */
    @NotNull(message = "{validation.birthDate.required}")
    @Past(message = "{validation.birthDate.past}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    /** Privacy policy acceptance — separate from the health-data consent by design. */
    @AssertTrue(message = "{validation.privacy.required}")
    private boolean privacyAccepted;

    /**
     * Explicit consent to process health data (GDPR art. 9 special category). Must be a separate,
     * non-pre-ticked checkbox: bundling it with the privacy policy would not be valid consent.
     */
    @AssertTrue(message = "{validation.healthConsent.required}")
    private boolean healthConsent;

    /**
     * The accent the athlete picked while signing up, as an {@link app.hybrx.model.Accent} id.
     *
     * <p>So the first screen after signing in is already the colour they chose, instead of everybody
     * arriving in the same pink and having to go and find the selector. It is the one preference
     * worth asking for at this point: it costs a tap, it is visible immediately, and unlike a weight
     * or a goal it cannot be wrong.
     *
     * <p>A plain String with no validation annotation on purpose. The value is read through
     * {@code Accent.fromIdOrDefault}, so anything unrecognised becomes the default rather than
     * failing the form — this is a colour, and refusing an account over one would be absurd. That is
     * also what keeps a hand-made value from ever reaching the page: it is matched against the enum
     * before it is stored.
     */
    private String preferredAccent;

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

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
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

    public String getPreferredAccent() {
        return preferredAccent;
    }

    public void setPreferredAccent(String preferredAccent) {
        this.preferredAccent = preferredAccent;
    }
}
