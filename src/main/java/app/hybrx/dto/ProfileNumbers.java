package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The five numbers of the profile with a decimal part - weight, height, waist, neck, hip - as they are
 * typed, and what each becomes (taglio 9, D2, 27/09).
 *
 * <p>They arrive as text: the fields are text with {@code inputmode="decimal"} and the server's shape as
 * {@code pattern}, because in a number field Chromium in Italian lost the comma («62,5» was 625). The
 * shape is read <b>before</b> the number - the weight's from {@link BodyWeightField}, the others from
 * {@link BodyMeasureField} - and a text that does not have it is refused with its own sentence
 * ({@code profile.error.unreadable}), not read as something else. The scale stays in the annotations of
 * {@link ProfileForm}: one place for how big a number may be.
 */
public final class ProfileNumbers {

    /** The fields, by the name the form sends and {@link ProfileForm} carries. */
    public static final List<String> FIELDS = List.of("weightKg", "heightCm", "waistCm", "neckCm", "hipCm");

    /** The sentence of a number whose shape the server does not read. */
    public static final String UNREADABLE = "profile.error.unreadable";

    private ProfileNumbers() {
    }

    /** The number typed in this field, or null when it is empty or has not the field's shape. */
    public static BigDecimal parse(String field, String typed) {
        return switch (field) {
            case "weightKg" -> BodyWeightField.parse(typed);
            case "heightCm" -> BodyMeasureField.height(typed);
            case "waistCm", "neckCm", "hipCm" -> BodyMeasureField.circumference(typed);
            default -> throw new IllegalArgumentException("Not a number of the profile: " + field);
        };
    }

    /** Something was typed in this field and it has not the field's shape. Empty is not unreadable. */
    public static boolean unreadable(String field, String typed) {
        return typed != null && !typed.isBlank() && parse(field, typed) == null;
    }

    /** Writes a value read from this field onto the form. */
    public static void apply(ProfileForm form, String field, BigDecimal value) {
        switch (field) {
            case "weightKg" -> form.setWeightKg(value);
            case "heightCm" -> form.setHeightCm(value);
            case "waistCm" -> form.setWaistCm(value);
            case "neckCm" -> form.setNeckCm(value);
            case "hipCm" -> form.setHipCm(value);
            default -> throw new IllegalArgumentException("Not a number of the profile: " + field);
        }
    }

    /**
     * What was typed in these fields, cut to one character past the field (the rule of S-201): for the
     * flash of a refusal, so the numbers come back as they were written.
     */
    public static Map<String, String> forTheFlash(Map<String, String> typed, List<String> fields) {
        Map<String, String> kept = new LinkedHashMap<>();
        for (String field : fields) {
            String value = typed.get(field);
            if (value != null) {
                kept.put(field, BodyMeasureField.forTheFlash(value));
            }
        }
        return kept;
    }

    /** The five numbers of this form as they are read, «62,5» and not «62.50», for the fields' values. */
    public static Map<String, String> forInput(ProfileForm form, Locale locale) {
        Map<String, String> shown = new LinkedHashMap<>();
        shown.put("weightKg", BodyWeightField.forInput(form.getWeightKg(), locale));
        shown.put("heightCm", BodyMeasureField.forInput(form.getHeightCm(), locale));
        shown.put("waistCm", BodyMeasureField.forInput(form.getWaistCm(), locale));
        shown.put("neckCm", BodyMeasureField.forInput(form.getNeckCm(), locale));
        shown.put("hipCm", BodyMeasureField.forInput(form.getHipCm(), locale));
        return shown;
    }
}
