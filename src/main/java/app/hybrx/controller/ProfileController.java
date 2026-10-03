package app.hybrx.controller;



import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.ChangePasswordForm;
import app.hybrx.dto.ProfileForm;
import app.hybrx.dto.ProfileNumbers;
import app.hybrx.model.OnboardingStep;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.security.PasswordAttempts;
import app.hybrx.security.SessionTerminator;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.security.PasswordPolicy;
import app.hybrx.service.BodyComposition;
import app.hybrx.service.GdprService;
import app.hybrx.service.ProfilePhotoService;
import app.hybrx.service.OnboardingService;
import app.hybrx.service.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


/**
 * Athlete profile screen: personal data, the photo, the password and «Ricomincia da zero» (RF-03). Since
 * taglio 9 (27/09) it is the mock's 27: rows, and a sheet for each thing that is changed.
 *
 * <p>Note that no method takes a user id parameter. The id always comes from {@link
 * CurrentUserProvider} — that is the rule that makes it impossible to edit someone else's profile
 * by tampering with a request (spec §7.6).
 */
@Controller
public class ProfileController {

    private final UserService userService;
    private final CurrentUserProvider currentUserProvider;
    private final PasswordPolicy passwordPolicy;
    private final LocaleResolver localeResolver;
    private final CurrentAthlete athlete;
    private final BodyComposition body;
    private final ProfilePhotoService photos;
    private final GdprService gdpr;
    private final OnboardingService onboarding;
    /** A limit on typing the password again: see {@link PasswordAttempts}. */
    private final PasswordAttempts passwordAttempts;
    /** Closes the athlete's other sessions after a password change. */
    private final SessionTerminator sessionTerminator;
    /** The scales of {@link ProfileForm}, asked of the numbers after their shape was read (D2). */
    private final Validator validator;

    public ProfileController(
            UserService userService,
            CurrentUserProvider currentUserProvider,
            PasswordPolicy passwordPolicy,
            LocaleResolver localeResolver,
            CurrentAthlete athlete,
            BodyComposition body,
            ProfilePhotoService photos,
            GdprService gdpr,
            OnboardingService onboarding,
            PasswordAttempts passwordAttempts,
            SessionTerminator sessionTerminator,
            Validator validator) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
        this.passwordPolicy = passwordPolicy;
        this.localeResolver = localeResolver;
        this.athlete = athlete;
        this.body = body;
        this.photos = photos;
        this.gdpr = gdpr;
        this.onboarding = onboarding;
        this.passwordAttempts = passwordAttempts;
        this.sessionTerminator = sessionTerminator;
        this.validator = validator;
    }

    /**
     * The vocabularies the biometric block renders, and what the athlete's own numbers work out to.
     *
     * <p>Derived here rather than in the template because the template's job is to lay them out, and
     * because {@code BodyComposition} is where the formulas and their limits are documented.
     */
    private void addBiometrics(Model model, AthleteProfile profile) {
        model.addAttribute("sexes", Sex.values());
        model.addAttribute("lifestyles", Lifestyle.values());
        model.addAttribute("athleteTypes", app.hybrx.model.AthleteType.values());
        model.addAttribute("bmi", body.bmi(profile));
        model.addAttribute("bodyFat", body.bodyFatPercent(profile));
        model.addAttribute("bodyFatMargin", BodyComposition.BODY_FAT_ERROR_POINTS);
        model.addAttribute("missingForBodyFat", body.missingForBodyFat(profile));
    }

    /**
     * The athlete's own row, from the snapshot the layout already loaded.
     *
     * <p>The page is drawn by the GET alone since every POST here redirects (taglio 9, D3): one read of
     * the row, shared with the layout, and nothing rendered after a write that the snapshot could be
     * older than.
     */
    private AthleteProfile profileOf(CurrentUser user) {
        return athlete.profile().orElseGet(() -> userService.getProfile(user.id()));
    }

    /**
     * Whether there is a picture to draw, rather than the picture itself.
     *
     * <p>An EXISTS, not a fetch: the page needs to choose between an image and an initial, and
     * pulling fifteen kilobytes of JPEG through the model to answer a yes-or-no question would be
     * the wrong way round. The bytes are served by their own route when the browser asks for them.
     *
     * <p>Only on this page. The picture could sit in the top bar of every page too, and it would
     * cost one more query on every render to know whether to draw it - which is exactly the kind of
     * per-page read that made this application feel slow. It belongs here first.
     */
    private void addPhoto(Model model, CurrentUser user) {
        model.addAttribute("hasPhoto", photos.hasPhoto(user.id()));
    }

    /** The sheets that are not a part of the profile form: their own routes, their own parameter. */
    static final List<String> OTHER_SHEETS = List.of("foto", "password", "ricomincia");

    /**
     * The page: the mock's 27, rows grouped in four sections, and a sheet for each thing that is
     * changed (taglio 9, 27/09).
     *
     * <p><b>The sheets the server opens.</b> Each row is a link to {@code /profile?<sheet>=true#<sheet>}, so
     * without a script the server sends that sheet open; a refusal comes back to the sheet that made it,
     * with what was typed (the flash) and its sentence - the passwords excepted, which never travel in
     * the flash (critica al piano, E9). One sheet at a time: a refusal's first, then the parameter.
     */
    @GetMapping("/profile")
    public String profilePage(@RequestParam Map<String, String> asked, Model model, Locale locale) {
        CurrentUser user = currentUserProvider.get();
        AthleteProfile profile = profileOf(user);

        model.addAttribute("profile", profile);
        // The rows say what is saved, the fields what was typed: after «620» refused, the row still
        // reads 62 kg and the sheet comes back with 620 in its field.
        Map<String, String> saved = asTyped(ProfileForm.from(profile), locale);
        model.addAttribute("profileSaved", saved);
        Map<String, String> typed = new java.util.HashMap<>(saved);
        Object refused = model.getAttribute("profileTyped");
        if (refused instanceof Map<?, ?> flashed) {
            flashed.forEach((field, text) -> typed.put(String.valueOf(field), (String) text));
        }
        model.addAttribute("profileTyped", typed);
        model.addAttribute("profileAge", profile.birthDate() == null ? null
                : java.time.Period.between(profile.birthDate(), athlete.now().today()).getYears());
        model.addAttribute("passwordMinLength", passwordPolicy.minLength());
        model.addAttribute("openSheet", sheetToOpen(model, asked));
        addBiometrics(model, profile);
        addPhoto(model, user);
        return "user/profile";
    }

    /** The sheet the server sends open: the one a refusal came back to, or the one asked for. */
    private static String sheetToOpen(Model model, Map<String, String> asked) {
        if (model.getAttribute("profileSheet") instanceof String refused) {
            return refused;
        }
        if (model.getAttribute("passwordErrorKey") != null) {
            return "password";
        }
        if (model.getAttribute("resetErrorKey") != null) {
            return "ricomincia";
        }
        if (model.getAttribute("photoError") != null) {
            return "foto";
        }
        for (ProfileSheet sheet : ProfileSheet.values()) {
            if (asked.containsKey(sheet.id())) {
                return sheet.id();
            }
        }
        return OTHER_SHEETS.stream().filter(asked::containsKey).findFirst().orElse(null);
    }

    /** Every field of the form as the page writes it in its field: the numbers as they are read («62,5»). */
    static Map<String, String> asTyped(ProfileForm form, Locale locale) {
        Map<String, String> typed = new java.util.LinkedHashMap<>(ProfileNumbers.forInput(form, locale));
        typed.put("displayName", form.getDisplayName());
        typed.put("birthDate", form.getBirthDate() == null ? null : form.getBirthDate().toString());
        typed.put("maxHr", form.getMaxHr() == null ? null : form.getMaxHr().toString());
        typed.put("sex", form.getSex());
        typed.put("lifestyle", form.getLifestyle());
        typed.put("athleteTypes", form.getAthleteTypes());
        typed.put("preferredLanguage", form.getPreferredLanguage());
        return typed;
    }

    /**
     * Saves one sheet of the profile, and only its fields (taglio 9, J2 and D4, 27/09).
     *
     * <p>The fields arrive as text and are read here, the numbers shape first ({@link ProfileNumbers}:
     * in a number field Chromium in Italian lost the comma, D2), then each constraint of
     * {@link ProfileForm} on the properties the sheet answers to - the scale stays in one place, the
     * annotations. A refusal writes nothing and goes back to the sheet, opened by the server, with what
     * was typed and the sentence under its field ({@code data-arrive-here}). A success writes the
     * sheet's columns only ({@code UserService.updateProfile}) and lands on the page with «Profilo
     * salvato»; the language applies at once.
     *
     * <p><b>During the guided setup</b> (T9-D3): the next step of the setup only when this sheet has just
     * completed the last required answer. Davide asked for it - «dopo aver salvato il profilo deve
     * automaticamente portare alla sezione obiettivi» - of the one form there was; with sheets, saving the
     * language would otherwise throw the athlete into the setup too.
     *
     * <p>{@code POST /profile}, the long form, is gone: a tab opened before the release that sent it
     * would write every column again, which is D4 through the back door (critica al piano). It is a 405.
     */
    @PostMapping("/profile/{part}")
    public String saveSheet(
            @PathVariable String part,
            @RequestParam Map<String, String> typed,
            HttpServletRequest request,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes) {

        ProfileSheet sheet = ProfileSheet.of(part)
                .orElseThrow(() -> new app.hybrx.exception.NotFoundException("No profile sheet " + part));
        CurrentUser user = currentUserProvider.get();

        typed = withEveryTick(typed, request);
        ProfileForm form = new ProfileForm();
        Map<String, String> errors = read(sheet, typed, form);
        if (!errors.isEmpty()) {
            redirectAttributes.addFlashAttribute("profileSheet", sheet.id());
            redirectAttributes.addFlashAttribute("profileErrors", errors);
            redirectAttributes.addFlashAttribute("profileTyped", forTheFlash(sheet, typed));
            return "redirect:/profile?" + sheet.id() + "=true#" + sheet.id();
        }

        // Only a sheet with required data can complete the setup: the others do not ask its state at all.
        boolean setupWasMissingSomething = sheet.required() && onboarding.isOpen(user.id())
                && onboarding.firstMissingRequired(user.id()).isPresent();
        String refused = userService.updateProfile(user.id(), form, sheet.fields());
        if (refused != null) {
            // The rule the service keeps for every road that writes a birth date: read above too, so this is
            // the request that raced a day, not the ordinary refusal.
            redirectAttributes.addFlashAttribute("profileSheet", sheet.id());
            redirectAttributes.addFlashAttribute("profileErrors", Map.of("birthDate", refused));
            redirectAttributes.addFlashAttribute("profileTyped", forTheFlash(sheet, typed));
            return "redirect:/profile?" + sheet.id() + "=true#" + sheet.id();
        }

        if (sheet == ProfileSheet.LINGUA) {
            // Apply the language right away rather than only at the next login, otherwise saving it
            // would appear to have done nothing.
            localeResolver.setLocale(request, response, userService.getPreferredLanguage(user.id()).toLocale());
        }
        if (setupWasMissingSomething && onboarding.firstMissingRequired(user.id()).isEmpty()) {
            return "redirect:/welcome/" + onboarding.nextAfter(user.id(), OnboardingStep.SPORTS).id();
        }
        redirectAttributes.addFlashAttribute("successKey", "profile.saved");
        return "redirect:/profile";
    }

    /**
     * What was typed, with every tick of «Che atleta sei» and not only the first: a {@code Map<String, String>} of the
     * request keeps the first value of a name, and the boxes send one value per tick (Luca, 03/10: more than one). The
     * ticks travel joined by a comma, the way {@link #asTyped} writes them; the hidden empty field the page always
     * sends with the boxes is what tells «nothing ticked» (an empty text) from «not asked» (no key at all).
     */
    static Map<String, String> withEveryTick(Map<String, String> typed, HttpServletRequest request) {
        String[] ticks = request.getParameterValues("athleteTypes");
        if (ticks == null) {
            return typed;
        }
        Map<String, String> all = new java.util.HashMap<>(typed);
        all.put("athleteTypes", String.join(",", ticks));
        return all;
    }

    /**
     * The sheet's fields, read from what was typed onto the form; the refusals, by field, as message keys.
     * Nothing is written here. The sixteen years are the service's rule ({@code UserService.ageRefusal}), on
     * the service's day: an annotation on the form had the machine's clock (taglio 10, D5 and D14).
     */
    private Map<String, String> read(ProfileSheet sheet, Map<String, String> typed, ProfileForm form) {
        Map<String, String> errors = readFields(sheet.fields(), sheet.validated(), typed, form, validator);
        if (sheet.fields().contains("birthDate") && !errors.containsKey("birthDate")) {
            String tooYoung = userService.ageRefusal(form.getBirthDate());
            if (tooYoung != null) {
                errors.put("birthDate", tooYoung);
            }
        }
        return errors;
    }

    /**
     * These fields of the profile, read from what was typed onto the form, and the refusals by field as message
     * keys - the numbers by their shape first ({@link ProfileNumbers}), then each constraint of
     * {@link ProfileForm} named in {@code validated}. The one reading of the profile's fields as text: the
     * sheets of this page and the body and measures steps of the guided setup ({@code OnboardingController},
     * taglio 10, D6) go through it. A field not in {@code fields} is not read, so it is not written either.
     */
    static Map<String, String> readFields(java.util.Collection<String> fields, java.util.Collection<String> validated,
            Map<String, String> typed, ProfileForm form, Validator validator) {
        Map<String, String> errors = new java.util.LinkedHashMap<>();
        for (String field : fields) {
            String text = typed.get(field);
            switch (field) {
                case "weightKg", "heightCm", "waistCm", "neckCm", "hipCm" -> {
                    if (ProfileNumbers.unreadable(field, text)) {
                        errors.put(field, ProfileNumbers.unreadableSentence(field));
                    } else {
                        ProfileNumbers.apply(form, field, ProfileNumbers.parse(field, text));
                    }
                }
                case "displayName" -> form.setDisplayName(text == null ? "" : text);
                case "birthDate" -> {
                    if (text == null || text.isBlank()) {
                        form.setBirthDate(null);
                    } else {
                        try {
                            form.setBirthDate(readDate(text.strip()));
                        } catch (java.time.format.DateTimeParseException unreadable) {
                            errors.put(field, "profile.error.date");
                        }
                    }
                }
                case "maxHr" -> {
                    if (text == null || text.isBlank()) {
                        form.setMaxHr(null);
                    } else if (text.strip().matches(MAX_HR_PATTERN)) {
                        form.setMaxHr(Short.valueOf(text.strip()));
                    } else {
                        errors.put(field, "profile.error.wholeNumber");
                    }
                }
                case "sex" -> form.setSex(text);
                case "lifestyle" -> form.setLifestyle(text);
                case "athleteTypes" -> form.setAthleteTypes(text);
                case "preferredLanguage" -> form.setPreferredLanguage(text);
                default -> throw new IllegalStateException("A sheet names a field nobody reads: " + field);
            }
        }
        for (String property : validated) {
            for (var violation : validator.validateProperty(form, property)) {
                errors.putIfAbsent(property, violation.getMessageTemplate().replaceAll("^\\{|\\}$", ""));
            }
        }
        return errors;
    }

    /**
     * A date as it arrives: from a date field, {@code 1994-05-14}; from the guided setup's text field, as people write
     * it - day, month, year, with {@code /}, {@code .} or {@code -}. The setup's birth date is text because it sits in
     * a fold: a date field written by half is invalid for the browser, and inside a closed fold «Avanti» stopped
     * without a word, with the script and without (verifiche del taglio 10, regole 2.6, seen in Chromium, 03/10).
     * Strict: 31/02 is not a date.
     */
    public static java.time.LocalDate readDate(String text) {
        if (text.length() > app.hybrx.dto.TextLimits.TYPED_DATE) {
            throw new java.time.format.DateTimeParseException("longer than a date", text, app.hybrx.dto.TextLimits.TYPED_DATE);
        }
        if (text.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return java.time.LocalDate.parse(text);
        }
        return java.time.LocalDate.parse(text.replaceAll("[.\\-]", "/"), DAY_FIRST);
    }

    private static final java.time.format.DateTimeFormatter DAY_FIRST = java.time.format.DateTimeFormatter
            .ofPattern("d/M/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT);

    /**
     * The maximum heart rate as it is typed: two or three digits, a whole number. The field is text with
     * {@code inputmode="numeric"} and this {@code pattern}: in a number field «187,5» became 1875.
     */
    public static final String MAX_HR_PATTERN = "[0-9]{2," + app.hybrx.dto.TextLimits.HEART_RATE + "}";

    /**
     * What was typed in this sheet, for the flash of a refusal: each field cut one character past its
     * limit (the rule of S-201), so a refusal stays a refusal and the session does not carry what a
     * request written by hand put in it. The limit of each field is the one the page gives it - the name,
     * the weight, the other numbers, the heart rate from {@code TextLimits} - and it cut every number at 21
     * until the verifications of taglio 9 (27/09, M09): a weight field is six.
     */
    private static Map<String, String> forTheFlash(ProfileSheet sheet, Map<String, String> typed) {
        Map<String, String> kept = new java.util.LinkedHashMap<>();
        for (String field : sheet.fields()) {
            String text = typed.get(field);
            if (text != null) {
                kept.put(field, switch (field) {
                    case "weightKg" -> app.hybrx.dto.BodyWeightField.forTheFlash(text);
                    case "heightCm", "waistCm", "neckCm", "hipCm" -> app.hybrx.dto.BodyMeasureField.forTheFlash(text);
                    case "displayName" -> cut(text, app.hybrx.dto.TextLimits.DISPLAY_NAME);
                    case "maxHr" -> cut(text, app.hybrx.dto.TextLimits.HEART_RATE);
                    // Le spunte rilette: solo id dell'elenco, una volta ciascuno, quindi corte per costruzione.
                    case "athleteTypes" -> app.hybrx.model.AthleteType.joined(
                            app.hybrx.model.AthleteType.fromJoined(text));
                    default -> cut(text, A_DATE_OR_A_CHOICE);
                });
            }
        }
        return kept;
    }

    /**
     * The fields of a sheet that are neither a name nor a number: a date ({@code 1993-04-12}, ten characters)
     * and the ids of a closed choice (the longest, {@code bodybuilder}, eleven). Twenty keeps any of them
     * whole, and nothing a request written by hand can make big.
     */
    private static final int A_DATE_OR_A_CHOICE = 20;

    /** At most one character past {@code most}. */
    private static String cut(String text, int most) {
        return text.length() > most + 1 ? text.substring(0, most + 1) : text;
    }

    /**
     * Changes the password. A refusal redirects to its sheet with the sentence in view (taglio 9, D3):
     * it rendered the page from the POST, the sentence 2.540 points from the top, and a reload read «Non
     * trovato». The passwords are never in the flash: only the sentence's key (critica al piano, E9).
     */
    @PostMapping("/profile/password")
    public String changePassword(
            @Valid @ModelAttribute("passwordForm") ChangePasswordForm passwordForm,
            BindingResult bindingResult,
            HttpServletRequest request,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        String errorKey = validatePasswordChange(passwordForm, bindingResult);
        if (errorKey == null && !passwordAttempts.allow(user.id())) {
            errorKey = "password.tooManyAttempts";
        }
        if (errorKey == null && !userService.changePassword(
                user.id(), passwordForm.getCurrentPassword(), passwordForm.getNewPassword())) {
            errorKey = "password.current.invalid";
        }
        if (errorKey != null) {
            redirectAttributes.addFlashAttribute("passwordErrorKey", errorKey);
            return "redirect:/profile?password=true#password";
        }

        // Whoever the athlete was shutting out keeps no session either (S-024).
        sessionTerminator.endOtherSessions(request);
        redirectAttributes.addFlashAttribute("successKey", "password.changed");
        return "redirect:/profile";
    }

    /**
     * Erases everything the athlete has recorded, and keeps the account.
     *
     * <p>The password is re-entered here rather than trusted from the session, exactly as for
     * deleting the account: this is irreversible and there is no copy.
     *
     * <p>A redirect either way (taglio 9, D3, 27/09). A refusal rendered the page from the POST with its
     * sentence inside a closed fold at the bottom of a page that stood at the top: the refusal of an
     * irreversible action could not be seen at all, and whoever tried again spent the five attempts of
     * the minute. Now it goes back to its sheet, opened by the server, with the sentence in view. And success
     * lands at the top, without the anchor that took it to the bottom of the page while «I tuoi dati
     * sono stati azzerati» stood at the top: half of what the page draws has just gone, and the honest
     * way to show it is the page again, from the sentence that says so.
     */
    @PostMapping("/profile/reset")
    public String resetData(
            @RequestParam String password,
            RedirectAttributes redirectAttributes) {

        CurrentUser user = currentUserProvider.get();

        boolean allowed = passwordAttempts.allow(user.id());
        if (!allowed || !gdpr.resetRecordedData(user.id(), password)) {
            redirectAttributes.addFlashAttribute("resetErrorKey",
                    allowed ? "reset.wrongPassword" : "password.tooManyAttempts");
            return "redirect:/profile?ricomincia=true#ricomincia";
        }

        redirectAttributes.addFlashAttribute("successKey", "reset.done");
        return "redirect:/profile";
    }

    /** @return the message key of the first problem found, or {@code null} when the form is fine */
    private String validatePasswordChange(ChangePasswordForm form, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return "password.form.invalid";
        }
        if (!form.isNewPasswordConfirmed()) {
            return "registration.failed.password-mismatch";
        }
        PasswordPolicy.ValidationResult check = passwordPolicy.validate(form.getNewPassword());
        return check.valid() ? null : check.messageKey();
    }
}
