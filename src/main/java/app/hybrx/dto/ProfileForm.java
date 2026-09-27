package app.hybrx.dto;





import java.math.BigDecimal;
import app.hybrx.model.AccountAge;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * Editable profile fields (RF-03).
 *
 * <p>Email is intentionally absent: changing it is out of scope for the MVP, and leaving it out of
 * the form means no request can alter the login identity. Ranges on the numeric fields are wide
 * but finite — they exist to catch typos and junk input, not to judge anyone's body.
 */
public class ProfileForm {

    /**
     * Every property the profile writes, by name: what the guided setup writes in one go, and the
     * vocabulary a sheet of the profile page names its own fields in ({@code UserService.updateProfile}).
     */
    public static final java.util.List<String> FIELDS = java.util.List.of(
            "displayName", "birthDate", "weightKg", "heightCm", "maxHr", "sex", "lifestyle",
            "athleteType", "waistCm", "neckCm", "hipCm", "preferredLanguage");

    @NotBlank(message = "{validation.displayName.required}")
    @Size(max = TextLimits.DISPLAY_NAME, message = "{validation.displayName.tooLong}")
    private String displayName;

    @Past(message = "{validation.birthDate.past}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    /**
     * Sixteen, the same rule registration applies — and it was missing here.
     *
     * <p>An account could not be opened by anybody younger, and then the guided setup asked for the
     * date again on its first question and took whatever was typed. Same field, same person, two
     * answers.
     *
     * <p>A method rather than an annotation because the question is about today, and an annotation
     * has no clock. Null passes: whether the date is required at all is a separate question, asked by
     * the screen that needs it — a blank field failing with "you are too young" would be an
     * accusation rather than an error message.
     *
     * @return false only for a date that belongs to somebody under {@link AccountAge#MINIMUM}
     */
    @AssertTrue(message = "{validation.birthDate.tooYoung}")
    public boolean isOldEnough() {
        return birthDate == null || AccountAge.oldEnough(birthDate);
    }

    // Same bounds as WeightEntry: a value accepted here must also fit today's weight log.
    @DecimalMin(value = "25.0", message = "{validation.weight.range}")
    @DecimalMax(value = "400.0", message = "{validation.weight.range}")
    private BigDecimal weightKg;

    @DecimalMin(value = "80.0", message = "{validation.height.range}")
    @DecimalMax(value = "260.0", message = "{validation.height.range}")
    private BigDecimal heightCm;

    @Min(value = 100, message = "{validation.maxHr.range}")
    @Max(value = 230, message = "{validation.maxHr.range}")
    private Short maxHr;


    /**
     * UI language tag ("en" or "it"). Kept as a String because it is bound straight from a select
     * element; {@code UserService} maps it through {@code SupportedLanguage}, so an unexpected value
     * can only fall back to the default rather than reach the database.
     */
    private String preferredLanguage;

    /**
     * Sex and lifestyle: required, because every estimate in the application reads them.
     *
     * <p>Plain strings rather than the enums, so an unrecognised value from a hand-made request
     * becomes "unset" instead of a binding error the athlete cannot act on. The service validates
     * them on the way in.
     */
    private String sex;

    private String lifestyle;

    /**
     * Come si definisce: ibrido, corridore, powerlifter…
     *
     * <p>Facoltativo, a differenza dei due qui sopra: nessuna stima lo legge. Lo legge il coach, e
     * "non l'ha detto" e' una risposta che sa gestire — inventargli un'etichetta no.
     */
    private String athleteType;

    /**
     * The three circumferences the Navy body-fat estimate needs. All optional, and bounded like the
     * columns ({@code chk_users_waist}, V17): the limits were only in the page, and a number past
     * them came back from the database as a 500 (scan, giro 3, S-187).
     */
    @DecimalMin(value = "40.0", message = "{validation.waist.range}")
    @DecimalMax(value = "250.0", message = "{validation.waist.range}")
    private BigDecimal waistCm;

    @DecimalMin(value = "20.0", message = "{validation.neck.range}")
    @DecimalMax(value = "80.0", message = "{validation.neck.range}")
    private BigDecimal neckCm;

    @DecimalMin(value = "50.0", message = "{validation.hip.range}")
    @DecimalMax(value = "250.0", message = "{validation.hip.range}")
    private BigDecimal hipCm;

    /**
     * Builds a pre-filled form from the stored profile, for the GET request.
     *
     * <p>No disciplines and no free-text goals any more. Both were intentions rather than
     * measurements and both now live on the goals page, next to the goals they serve - which is
     * also where the athlete looked for them.
     */
    public static ProfileForm from(AthleteProfile profile) {
        ProfileForm form = new ProfileForm();
        form.displayName = profile.displayName();
        form.birthDate = profile.birthDate();
        form.weightKg = profile.weightKg();
        form.heightCm = profile.heightCm();
        form.maxHr = profile.declaredMaxHr();
        form.preferredLanguage = profile.preferredLanguage().tag();
        form.sex = profile.sex() == null ? null : profile.sex().id();
        form.lifestyle = profile.lifestyle() == null ? null : profile.lifestyle().id();
        form.athleteType = profile.athleteType() == null ? null : profile.athleteType().id();
        form.waistCm = profile.waistCm();
        form.neckCm = profile.neckCm();
        form.hipCm = profile.hipCm();
        return form;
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

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getSex() {
        return sex;
    }

    public void setSex(String sex) {
        this.sex = sex;
    }

    public String getLifestyle() {
        return lifestyle;
    }

    public void setLifestyle(String lifestyle) {
        this.lifestyle = lifestyle;
    }

    public String getAthleteType() {
        return athleteType;
    }

    public void setAthleteType(String athleteType) {
        this.athleteType = athleteType;
    }

    public BigDecimal getWaistCm() {
        return waistCm;
    }

    public void setWaistCm(BigDecimal waistCm) {
        this.waistCm = waistCm;
    }

    public BigDecimal getNeckCm() {
        return neckCm;
    }

    public void setNeckCm(BigDecimal neckCm) {
        this.neckCm = neckCm;
    }

    public BigDecimal getHipCm() {
        return hipCm;
    }

    public void setHipCm(BigDecimal hipCm) {
        this.hipCm = hipCm;
    }

}
