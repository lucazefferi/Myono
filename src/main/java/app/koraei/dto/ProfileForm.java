package app.koraei.dto;



import app.koraei.model.SupportedLanguage;
import app.koraei.service.UserService;

import app.koraei.model.SportType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.Valid;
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

    @NotBlank(message = "{validation.displayName.required}")
    @Size(max = 80, message = "{validation.displayName.tooLong}")
    private String displayName;

    @Past(message = "{validation.birthDate.past}")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    @DecimalMin(value = "20.0", message = "{validation.weight.range}")
    @DecimalMax(value = "300.0", message = "{validation.weight.range}")
    private BigDecimal weightKg;

    @DecimalMin(value = "80.0", message = "{validation.height.range}")
    @DecimalMax(value = "260.0", message = "{validation.height.range}")
    private BigDecimal heightCm;

    @Min(value = 100, message = "{validation.maxHr.range}")
    @Max(value = 230, message = "{validation.maxHr.range}")
    private Short maxHr;

    @Size(max = 2000, message = "{validation.goals.tooLong}")
    private String goals;

    /**
     * UI language tag ("en" or "it"). Kept as a String because it is bound straight from a select
     * element; {@code UserService} maps it through {@code SupportedLanguage}, so an unexpected value
     * can only fall back to the default rather than reach the database.
     */
    private String preferredLanguage;

    /**
     * Colour theme ("dark" or "light"). A String for the same reason as the language: it is bound
     * from a radio group, and {@code UserService} maps it through {@code Theme} so an unrecognised
     * value falls back to the default instead of reaching the database.
     */
    private String preferredTheme;

    /**
     * Sex and lifestyle: required, because every estimate in the application reads them.
     *
     * <p>Plain strings rather than the enums, so an unrecognised value from a hand-made request
     * becomes "unset" instead of a binding error the athlete cannot act on. The service validates
     * them on the way in.
     */
    private String sex;

    private String lifestyle;

    /** The three circumferences the Navy body-fat estimate needs. All optional. */
    private BigDecimal waistCm;

    private BigDecimal neckCm;

    private BigDecimal hipCm;

    /**
     * One row per selectable sport, ticked or not.
     *
     * <p>Every sport is present even when the athlete trains none of them, because a checkbox that
     * is off still has to render — and because indexed binding needs the same list on the way out
     * and the way back in. Filtering to the selected ones happens on save, not here.
     */
    @Valid
    private List<DisciplineChoice> disciplines = new ArrayList<>();

    /** Builds a pre-filled form from the stored profile, for the GET request. */
    public static ProfileForm from(AthleteProfile profile) {
        return from(profile, List.of());
    }

    /** The same, with the athlete's disciplines ticked and their targets filled in. */
    public static ProfileForm from(AthleteProfile profile, List<AthleteDiscipline> chosen) {
        ProfileForm form = fromProfileOnly(profile);
        Map<SportType, AthleteDiscipline> bySport = chosen.stream()
                .collect(Collectors.toMap(AthleteDiscipline::sport, Function.identity()));
        for (SportType sport : SportType.selectable()) {
            DisciplineChoice row = new DisciplineChoice(sport);
            AthleteDiscipline stored = bySport.get(sport);
            if (stored != null) {
                row.setSelected(true);
                row.setWeeklyKm(stored.weeklyKm());
                row.setWeeklySessions(stored.weeklySessions());
            }
            form.disciplines.add(row);
        }
        return form;
    }

    /** The disciplines the athlete ticked, ready to store. */
    public List<AthleteDiscipline> selectedDisciplines() {
        return disciplines.stream()
                .map(DisciplineChoice::toDiscipline)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private static ProfileForm fromProfileOnly(AthleteProfile profile) {
        ProfileForm form = new ProfileForm();
        form.displayName = profile.displayName();
        form.birthDate = profile.birthDate();
        form.weightKg = profile.weightKg();
        form.heightCm = profile.heightCm();
        form.maxHr = profile.declaredMaxHr();
        form.goals = profile.goals();
        form.preferredLanguage = profile.preferredLanguage().tag();
        form.preferredTheme = profile.preferredTheme().id();
        form.sex = profile.sex() == null ? null : profile.sex().id();
        form.lifestyle = profile.lifestyle() == null ? null : profile.lifestyle().id();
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

    public String getGoals() {
        return goals;
    }

    public void setGoals(String goals) {
        this.goals = goals;
    }

    public String getPreferredLanguage() {
        return preferredLanguage;
    }

    public void setPreferredLanguage(String preferredLanguage) {
        this.preferredLanguage = preferredLanguage;
    }

    public String getPreferredTheme() {
        return preferredTheme;
    }

    public void setPreferredTheme(String preferredTheme) {
        this.preferredTheme = preferredTheme;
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

    public List<DisciplineChoice> getDisciplines() {
        return disciplines;
    }

    public void setDisciplines(List<DisciplineChoice> disciplines) {
        this.disciplines = disciplines;
    }
}
