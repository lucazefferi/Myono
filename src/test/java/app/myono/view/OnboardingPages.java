package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.format.support.FormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.CurrentAthlete;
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
import app.myono.service.GoalTextReader;
import app.myono.service.GymPlanWriter;
import app.myono.service.OnboardingService;
import app.myono.service.UserService;
import app.myono.service.UserServiceForTests;

/**
 * Le schermate della configurazione guidata rese davvero (taglio 10, 27/09).
 *
 * <p><b>Il modello lo scrive il controller vero</b>, chiamato per HTTP con il binder vero: i campi arrivano
 * come li manda il browser, il convertitore dei decimali è quello di {@code LocaleConfig} (legge la virgola),
 * la validazione è quella delle annotazioni. Una chiamata diretta al metodo non esegue {@code @Valid}, non
 * produce mai un errore di conversione e non passa dal convertitore: sarebbe verde anche su un controller che
 * non guarda la forma dei numeri (critica del server al piano, E12). I servizi sono finti, e il passo avanti
 * lo dice {@link OnboardingService#nextAfter}: le prove guardano cosa si scrive e cosa torna sulla pagina.
 */
public final class OnboardingPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    public final OnboardingService onboarding = mock(OnboardingService.class);
    public final UserService users = mock(UserService.class);
    public final app.myono.service.SelfReportNotes selfReports = mock(app.myono.service.SelfReportNotes.class);
    public final GoalTextReader reader = mock(GoalTextReader.class);
    public final GymPlanWriter gym = mock(GymPlanWriter.class);
    public final app.myono.service.TrainingPlanService plans = mock(app.myono.service.TrainingPlanService.class);
    public final app.myono.service.WeekAvailabilityService weeks = mock(app.myono.service.WeekAvailabilityService.class);
    public final app.myono.service.PlanBookService book = mock(app.myono.service.PlanBookService.class);
    private final MockMvc mvc;

    /** Lo stato di ogni passo, come lo dice il servizio: di partenza, tutti senza risposta. */
    public final Map<OnboardingStep, Boolean> satisfied = new HashMap<>();

    /** I passi fatti a metà: gli essenziali ci sono, il resto no (il corpo senza stile di vita). */
    public final java.util.Set<OnboardingStep> essentialsOnly = new java.util.HashSet<>();
    /** Se l'atleta ha spuntato la palestra: la sezione del piano mostra allora le schede (31/10). */
    public boolean inTheGym = true;

    public OnboardingPages() {
        this(giulia());
    }

    public OnboardingPages(AthleteProfile profile) {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, profile.email(), profile.displayName(), Role.USER));
        when(users.getProfile(ATHLETE)).thenReturn(profile);
        when(users.getPreferredLanguage(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(users.getGoalsForm(ATHLETE)).thenAnswer(ask -> GoalsForm.of(List.of(), null, List.of()));
        // La regola vera dei sedici anni, sull'oggi del servizio: è la cosa che queste prove guardano.
        UserService rule = UserServiceForTests.with(
                mock(app.myono.repository.UserAccountRepository.class), AthleteClockForTests.rome());
        when(users.ageRefusal(any())).thenAnswer(ask -> rule.ageRefusal(ask.getArgument(0)));
        when(users.updateProfile(any(), any(), any())).thenReturn(null);
        when(onboarding.progress(any(), any())).thenAnswer(ask -> progress(ask.getArgument(1)));
        when(onboarding.nextAfter(any(), any())).thenAnswer(ask -> next(ask.getArgument(1)));
        when(onboarding.previousBefore(any(), any())).thenReturn(Optional.empty());
        when(onboarding.trainsInAGym(any())).thenAnswer(ask -> inTheGym);
        when(onboarding.isSatisfied(any(), any())).thenAnswer(ask ->
                satisfied.getOrDefault((OnboardingStep) ask.getArgument(1), false));
        when(reader.isAvailable()).thenReturn(true);
        when(weeks.week(any(), any())).thenAnswer(ask -> app.myono.dto.AvailableWeek.neverSet(ask.getArgument(1)));

        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.profile()).thenReturn(Optional.of(profile));
        OnboardingController controller = new OnboardingController(onboarding, users, current,
                mock(org.springframework.web.servlet.LocaleResolver.class), reader, plans, gym, selfReports,
                weeks, AthleteClockForTests.rome(), book, validator(), new app.myono.service.WeightGuardrail());

        FormattingConversionService conversions = new org.springframework.format.support.DefaultFormattingConversionService();
        // Il convertitore di LocaleConfig, lo stesso di ogni modulo dell'applicazione.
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
                Theme.DARK, Accent.TIFFANY, Sex.FEMALE, null, null, null, null, null, "Europe/Rome", false, app.myono.model.LookStyle.BENTO);
    }

    /** Un'atleta appena iscritta: il nome e la data della registrazione, e nient'altro. */
    public static AthleteProfile newcomer() {
        return new AthleteProfile("Giulia Rossi", "giulia@example.com", LocalDate.of(1993, 4, 12),
                null, null, null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.TIFFANY, null,
                Lifestyle.ACTIVE, null, null, null, null, "Europe/Rome", false, app.myono.model.LookStyle.BENTO);
    }

    private List<OnboardingService.StepState> progress(OnboardingStep current) {
        List<OnboardingService.StepState> all = new ArrayList<>();
        for (OnboardingStep step : OnboardingStep.values()) {
            if (step.asksSomething()) {
                boolean done = satisfied.getOrDefault(step, false);
                // La regola di «saltato» è quella del servizio, chiesta e non ricopiata (verifica delle prove, O6).
                all.add(OnboardingService.StepState.on(step, current, done, done || essentialsOnly.contains(step)));
            }
        }
        return all;
    }

    private static OnboardingStep next(OnboardingStep from) {
        OnboardingStep[] all = OnboardingStep.values();
        return from.ordinal() + 1 < all.length ? all[from.ordinal() + 1] : OnboardingStep.DONE;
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
        AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get(
                step == OnboardingStep.WELCOME ? "/welcome" : "/welcome/" + step.id()).locale(java.util.Locale.ITALIAN);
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
