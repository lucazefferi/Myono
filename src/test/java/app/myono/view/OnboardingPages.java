package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.format.support.FormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.OnboardingController;
import app.myono.dto.AthleteProfile;
import app.myono.dto.GoalsForm;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.OnboardingStep;
import app.myono.model.Role;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClockForTests;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;
import app.myono.service.UserServiceForTests;

/**
 * The screens of the guided setup, really rendered (taglio 10, 27/09; four since 28/12).
 *
 * <p><b>The model is written by the real controller</b>, called over HTTP with the real binder: the fields arrive as the
 * browser sends them, the decimals' converter is {@code LocaleConfig}'s (it reads the comma), the validation is the
 * annotations'. A direct call to the method runs no {@code @Valid}, never makes a conversion error and does not go through the
 * converter: it would be green on a controller that does not look at the shape of the numbers (critica del server al piano,
 * E12). The services are fake: the tests look at what is written and at what comes back on the page.
 */
public final class OnboardingPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    public final OnboardingService onboarding = mock(OnboardingService.class);
    public final UserService users = mock(UserService.class);
    public final app.myono.service.SelfReportNotes selfReports = mock(app.myono.service.SelfReportNotes.class);
    private final MockMvc mvc;

    /** The screens with an answer, as the service says it: none to begin with. */
    public final java.util.Set<OnboardingStep> answered = new java.util.HashSet<>();

    public OnboardingPages() {
        this(giulia());
    }

    public OnboardingPages(AthleteProfile profile) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, profile.email(), profile.displayName(), Role.USER));
        when(users.getProfile(ATHLETE)).thenReturn(profile);
        when(users.getPreferredLanguage(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(users.getGoalsForm(ATHLETE)).thenAnswer(ask -> GoalsForm.of(List.of(), null, List.of()));
        // The real rule of the sixteen years, on the service's today: it is what these tests look at.
        UserService rule = UserServiceForTests.with(
                mock(app.myono.repository.UserAccountRepository.class), AthleteClockForTests.rome());
        when(users.ageRefusal(any())).thenAnswer(ask -> rule.ageRefusal(ask.getArgument(0)));
        when(users.updateProfile(any(), any(), any())).thenReturn(null);
        // The bars' rule is the service's, asked and not copied (verifica delle prove, O6).
        when(onboarding.progress(any(), any())).thenAnswer(ask -> java.util.Arrays.stream(OnboardingStep.values())
                .map(step -> OnboardingService.StepState.on(step, ask.getArgument(1), answered.contains(step))).toList());
        when(onboarding.isOpen(any())).thenReturn(true);
        when(onboarding.isAnswered(any(), any())).thenAnswer(ask -> answered.contains((OnboardingStep) ask.getArgument(1)));
        when(onboarding.close(any())).thenReturn(true);

        OnboardingController controller = new OnboardingController(onboarding, users, current,
                mock(org.springframework.web.servlet.LocaleResolver.class), selfReports, validator(),
                new app.myono.service.WeightGuardrail());

        FormattingConversionService conversions = new org.springframework.format.support.DefaultFormattingConversionService();
        // LocaleConfig's converter, the same of every form of the application.
        conversions.addConverter(String.class, BigDecimal.class,
                typed -> typed == null || typed.isBlank() ? null : app.myono.dto.Decimals.parse(typed));
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setConversionService(conversions)
                .setValidator(validator())
                .build();
    }

    private static LocalValidatorFactoryBean validator() {
        return TestValidators.withTheMessages();
    }

    /** Giulia a metà strada: i quattro essenziali, senza stile di vita né frequenza. */
    public static AthleteProfile giulia() {
        return new AthleteProfile("Giulia Rossi", "giulia@example.com", LocalDate.of(1993, 4, 12),
                new BigDecimal("62.00"), new BigDecimal("168.00"), null, SupportedLanguage.ITALIAN,
                Theme.DARK, Accent.TIFFANY, Sex.FEMALE, null, null, null, null, null, "Europe/Rome", app.myono.model.LookStyle.BENTO, false);
    }

    /** Un'atleta appena iscritta: il nome e la data della registrazione, e nient'altro. */
    public static AthleteProfile newcomer() {
        return new AthleteProfile("Giulia Rossi", "giulia@example.com", LocalDate.of(1993, 4, 12),
                null, null, null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.TIFFANY, null,
                Lifestyle.ACTIVE, null, null, null, null, "Europe/Rome", app.myono.model.LookStyle.BENTO, false);
    }

    /** An account without its birth date, as the ones opened before the sign-up asked it. */
    public static AthleteProfile withoutABirthDate() {
        return new AthleteProfile("Giulia Rossi", "giulia@example.com", null, null, null, null, SupportedLanguage.ITALIAN,
                Theme.DARK, Accent.TIFFANY, null, null, null, null, null, null, "Europe/Rome",
                app.myono.model.LookStyle.BENTO, false);
    }

    /** Un invio, con i campi a coppie come li manda il browser. */
    public MvcResult post(String path, String... fields) {
        AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path).locale(java.util.Locale.ITALIAN);
        for (int i = 0; i + 1 < fields.length; i += 2) {
            post = post.param(fields[i], fields[i + 1]);
        }
        try {
            return mvc.perform(post).andReturn();
        } catch (Exception broken) {
            throw new IllegalStateException(path + " non risponde", broken);
        }
    }

    /** An address opened, for a test that looks at where it leads. */
    public MvcResult get(String path) {
        return perform(MockMvcRequestBuilders.get(path).locale(java.util.Locale.ITALIAN));
    }

    /** Un invio costruito dalla prova - un file, un'intestazione - sullo stesso controller. */
    public MvcResult perform(org.springframework.test.web.servlet.RequestBuilder request) {
        try {
            return mvc.perform(request).andReturn();
        } catch (Exception broken) {
            throw new IllegalStateException("l'invio non risponde", broken);
        }
    }

    /** La schermata di un passo aperta con un GET, con questo flash, resa intera. */
    public String page(OnboardingStep step, Map<String, ?> flash) {
        AbstractMockHttpServletRequestBuilder<?> get =
                MockMvcRequestBuilders.get("/welcome/" + step.id()).locale(java.util.Locale.ITALIAN);
        if (!flash.isEmpty()) {
            get = get.flashAttrs(new HashMap<>(flash));
        }
        try {
            return render(mvc.perform(get).andReturn());
        } catch (Exception broken) {
            throw new IllegalStateException(step.id() + " non risponde", broken);
        }
    }

    public String page(OnboardingStep step) {
        return page(step, Map.of());
    }

    /** La pagina che un invio ha reso (un rifiuto che rende il passo), intera con il layout. */
    public static String render(MvcResult result) {
        ModelAndView view = result.getModelAndView();
        if (view == null || view.getViewName() == null || view.getViewName().startsWith("redirect:")) {
            throw new IllegalStateException("nessuna pagina resa: " + (view == null ? null : view.getViewName()));
        }
        Map<String, Object> model = new HashMap<>(view.getModel());
        model.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        model.putIfAbsent("today", LocalDate.of(2026, 9, 27));
        return LayoutPages.render(view.getViewName(), model, true);
    }

    /** Il campo con questo id, dal tag d'apertura. */
    public static String field(String page, String id) {
        int at = page.indexOf("id=\"" + id + "\"");
        if (at < 0) {
            throw new AssertionError("il campo " + id + " non c'è");
        }
        return page.substring(page.lastIndexOf('<', at), page.indexOf('>', at) + 1);
    }
}
