package app.myono.dto;


import app.myono.model.SignupPhone;
import app.myono.model.SignupSport;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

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

    /** Written twice (31/12): no confirmation email is sent, and a typing mistake would lock the athlete out. */
    @Size(max = TextLimits.EMAIL)
    private String confirmEmail;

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
     * The yes to sending data to OpenAI, which makes the coach work: a tick of its own, that names who receives the data. Apple
     * asks for it before personal data reaches a third party's AI (guideline 5.1.2(i)); until 02/01 only the notice named it.
     */
    @AssertTrue(message = "{validation.aiConsent.required}")
    private boolean aiConsent;

    /** The tiles ticked; a word that is none of them is left out, never a refusal. */
    private List<String> sports = new ArrayList<>();

    /** The name beside «Altro». */
    @Size(max = TextLimits.OTHER_SPORT_NAME)
    private String otherSport;

    /** {@link SignupPhone} as written by the page; in the app the server says it. */
    private String phone;

    /** «Voglio ricevere novità e domande sulla beta»: optional, and never ticked for the athlete. */
    private boolean newsConsent;

    /** The same address twice, whatever the capitals. */
    public boolean isEmailConfirmed() {
        return email != null && confirmEmail != null && email.strip().equalsIgnoreCase(confirmEmail.strip());
    }

    /** What the account keeps of the rest. */
    public SignUpAnswers answers() {
        Set<SignupSport> ticked = EnumSet.noneOf(SignupSport.class);
        for (SignupSport one : SignupSport.values()) {
            if (sports.contains(one.name())) {
                ticked.add(one);
            }
        }
        return new SignUpAnswers(ticked, otherSport, SignupPhone.fromForm(phone), newsConsent);
    }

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

    public boolean isAiConsent() {
        return aiConsent;
    }

    public void setAiConsent(boolean aiConsent) {
        this.aiConsent = aiConsent;
    }

    public String getConfirmEmail() {
        return confirmEmail;
    }

    public void setConfirmEmail(String confirmEmail) {
        this.confirmEmail = confirmEmail;
    }

    public List<String> getSports() {
        return new ArrayList<>(sports);
    }

    public void setSports(List<String> sports) {
        // A copy here and in the getter (SpotBugs EI_EXPOSE_REP).
        this.sports = sports == null ? new ArrayList<>() : new ArrayList<>(sports);
    }

    public String getOtherSport() {
        return otherSport;
    }

    public void setOtherSport(String otherSport) {
        this.otherSport = otherSport;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public boolean isNewsConsent() {
        return newsConsent;
    }

    public void setNewsConsent(boolean newsConsent) {
        this.newsConsent = newsConsent;
    }
}
