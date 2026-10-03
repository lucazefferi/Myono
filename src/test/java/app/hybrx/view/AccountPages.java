package app.hybrx.view;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.hybrx.controller.ConnectionsController;
import app.hybrx.controller.CurrentAthlete;
import app.hybrx.model.Role;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.HealthConsentService;
import app.hybrx.service.HealthSleepService;
import app.hybrx.service.PhoneImports;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSubscription;
import app.hybrx.util.RateLimiter;

/**
 * Le pagine dell'account rese davvero, per le prove del taglio 9 (27/09): {@code /connections} (e, nel
 * ridisegno, il profilo e i tuoi dati).
 *
 * <p><b>Il modello lo scrive il controller vero</b>, con i servizi finti, chiamato per HTTP come in
 * {@link HistoryPages}: i parametri arrivano come li manda il browser ({@code ?elimina-dati}), e il flash
 * di un redirect entra nel modello come lo mette Spring.
 */
public final class AccountPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    private AccountPages() {
    }

    /** {@code /connections}, con il pilota della salute acceso o spento. */
    public static final class Connections {
        public final PhoneImports phoneImports = mock(PhoneImports.class);
        public final HealthConsentService consent = mock(HealthConsentService.class);
        public final HealthSleepService sleep = mock(HealthSleepService.class);
        public final app.hybrx.service.HealthStepsService steps = mock(app.hybrx.service.HealthStepsService.class);
        public final RateLimiter limiter = new RateLimiter();
        public final ConnectionsController controller;
        private final MockMvc mvc;

        public Connections(boolean healthEnabled) {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "Giulia", Role.USER));
            when(consent.state(ATHLETE)).thenReturn(HealthConsentRepository.State.NONE);
            when(sleep.yearAverage(ATHLETE)).thenReturn(java.util.Optional.empty());
            controller = new ConnectionsController(
                    new StravaProperties(null, null, null, null, null), mock(StravaSubscription.class),
                    mock(CurrentAthlete.class), consent, current, sleep, steps, phoneImports, limiter);
            ReflectionTestUtils.setField(controller, "healthEnabled", healthEnabled);
            mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new app.hybrx.exception.GlobalMvcExceptionHandler(
                            app.hybrx.controller.LayoutModels.anonymous()))
                    .build();
        }

        /** La pagina, con i parametri dati a coppie ({@code "elimina-dati", "true"}) e questo flash. */
        public Map<String, Object> get(Map<String, Object> flash, String... params) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/connections");
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            try {
                ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
                if (view == null || !"connections/index".equals(view.getViewName())) {
                    throw new IllegalStateException("/connections non si e' aperta: " + view);
                }
                return new HashMap<>(view.getModel());
            } catch (Exception broken) {
                throw new IllegalStateException("/connections non risponde", broken);
            }
        }

        /** Una richiesta GET qualunque, con la risposta intera. */
        public MvcResult fetch(String path) {
            try {
                return mvc.perform(MockMvcRequestBuilders.get(path)).andReturn();
            } catch (Exception broken) {
                throw new IllegalStateException(path + " non risponde", broken);
            }
        }

        /** Un invio, come lo manda il browser. */
        public MvcResult post(String path) {
            try {
                return mvc.perform(MockMvcRequestBuilders.post(path)).andReturn();
            } catch (Exception broken) {
                throw new IllegalStateException(path + " non risponde", broken);
            }
        }
    }

    /** {@code /profile}: il controller vero, i servizi finti, il profilo di Giulia. */
    public static final class Profile {
        public final app.hybrx.service.UserService users = mock(app.hybrx.service.UserService.class);
        public final app.hybrx.service.GdprService gdpr = mock(app.hybrx.service.GdprService.class);
        public final app.hybrx.service.OnboardingService onboarding =
                mock(app.hybrx.service.OnboardingService.class);
        public final app.hybrx.controller.ProfileController controller;
        private final MockMvc mvc;

        public Profile() {
            this(giulia());
        }

        /** Lo stesso, con un altro profilo: le righe dicono quello che c'è salvato. */
        public Profile(app.hybrx.dto.AthleteProfile profile) {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "giulia@example.com", "Giulia", Role.USER));
            when(users.getProfile(ATHLETE)).thenReturn(profile);
            when(users.getPreferredLanguage(ATHLETE)).thenReturn(app.hybrx.model.SupportedLanguage.ITALIAN);
            // I sedici anni sono del servizio dal taglio 10 (D5): la regola vera, sull'oggi del servizio.
            app.hybrx.service.UserService rule = app.hybrx.service.UserServiceForTests.with(
                    mock(app.hybrx.repository.UserAccountRepository.class),
                    app.hybrx.service.AthleteClockForTests.rome());
            when(users.ageRefusal(org.mockito.ArgumentMatchers.any()))
                    .thenAnswer(ask -> rule.ageRefusal(ask.getArgument(0)));
            CurrentAthlete athlete = mock(CurrentAthlete.class);
            when(athlete.profile()).thenReturn(java.util.Optional.of(profile));
            when(athlete.now()).thenReturn(new app.hybrx.dto.AthleteNow(ZoneId.of("Europe/Rome"),
                    LocalDate.of(2026, 9, 27), java.time.LocalTime.of(9, 30)));
            controller = new app.hybrx.controller.ProfileController(users, current,
                    new app.hybrx.security.PasswordPolicy(),
                    mock(org.springframework.web.servlet.LocaleResolver.class), athlete,
                    new app.hybrx.service.BodyComposition(), mock(app.hybrx.service.ProfilePhotoService.class),
                    gdpr, onboarding, new app.hybrx.security.PasswordAttempts(new RateLimiter()),
                    mock(app.hybrx.security.SessionTerminator.class),
                    jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator());
            mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new app.hybrx.exception.GlobalMvcExceptionHandler(
                            app.hybrx.controller.LayoutModels.anonymous()))
                    .build();
        }

        /** Il profilo dell'app di prova: 62 kg, 168 cm, donna, attiva, ibrida. */
        public static app.hybrx.dto.AthleteProfile giulia() {
            return new app.hybrx.dto.AthleteProfile("Giulia Rossi", "giulia@example.com",
                    LocalDate.of(1993, 4, 12), new java.math.BigDecimal("62.00"),
                    new java.math.BigDecimal("168.00"), null, app.hybrx.model.SupportedLanguage.ITALIAN,
                    app.hybrx.model.Theme.DARK, app.hybrx.model.Accent.CHROME, app.hybrx.model.Sex.FEMALE,
                    app.hybrx.model.Lifestyle.ACTIVE, java.util.List.of(app.hybrx.model.AthleteType.HYBRID),
                    null, null, null, "Europe/Rome", false);
        }

        /** Un invio, con i campi a coppie come li manda il browser. */
        public MvcResult post(String path, String... fields) {
            MockHttpServletRequestBuilder post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            try {
                return mvc.perform(post).andReturn();
            } catch (Exception broken) {
                throw new IllegalStateException(path + " non risponde", broken);
            }
        }

        /** La pagina, dopo un redirect con questo flash, resa intera con il layout. */
        public String page(Map<String, ?> flash) {
            return page(flash, new String[0]);
        }

        /** Lo stesso, con i parametri a coppie ({@code "corpo", "true"}). */
        public String page(Map<String, ?> flash, String... params) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/profile");
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            try {
                ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
                Map<String, Object> model = new HashMap<>(view.getModel());
                model.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
                model.putIfAbsent("today", LocalDate.of(2026, 9, 27));
                return LayoutPages.render(view.getViewName(), model, true);
            } catch (Exception broken) {
                throw new IllegalStateException("/profile non risponde", broken);
            }
        }

        /** Il campo con questo id, dal tag d'apertura. */
        public static String field(String page, String id) {
            int at = page.indexOf("id=\"" + id + "\"");
            return at < 0 ? "" : page.substring(page.lastIndexOf('<', at), page.indexOf('>', at) + 1);
        }
    }

    /** {@code /privacy}: il controller vero, la cancellazione finta. */
    public static final class Privacy {
        public final app.hybrx.service.GdprService gdpr = mock(app.hybrx.service.GdprService.class);
        public final app.hybrx.service.UserService users = mock(app.hybrx.service.UserService.class);
        private final MockMvc mvc;

        public Privacy() {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "giulia@example.com", "Giulia", Role.USER));
            when(users.planOf(ATHLETE)).thenReturn(app.hybrx.model.AthletePlan.FREE);
            mvc = MockMvcBuilders.standaloneSetup(new app.hybrx.controller.PrivacyController(gdpr, users, current,
                    mock(app.hybrx.security.SessionTerminator.class),
                    new app.hybrx.security.PasswordAttempts(new RateLimiter()))).build();
        }

        /** Un invio, con i campi a coppie. */
        public MvcResult post(String path, String... fields) {
            MockHttpServletRequestBuilder post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            try {
                return mvc.perform(post).andReturn();
            } catch (Exception broken) {
                throw new IllegalStateException(path + " non risponde", broken);
            }
        }

        /** La pagina resa intera con il layout, con questo flash e questi parametri a coppie. */
        public String page(Map<String, ?> flash, String... params) {
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/privacy");
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            try {
                ModelAndView view = mvc.perform(get).andReturn().getModelAndView();
                Map<String, Object> model = new HashMap<>(view.getModel());
                model.putIfAbsent("privacyEmail", "privacy@example.com");
                model.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
                model.putIfAbsent("today", LocalDate.of(2026, 9, 27));
                return LayoutPages.render(view.getViewName(), model, true);
            } catch (Exception broken) {
                throw new IllegalStateException("/privacy non risponde", broken);
            }
        }
    }

    /**
     * Il {@code <main>} di {@code /connections}, con quello che nella pagina vera mettono gli advice: l'ora
     * di Roma, il giorno, e un browser (non l'app).
     */
    public static String connections(Map<String, Object> model) {
        Map<String, Object> all = new HashMap<>(model);
        all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        all.putIfAbsent("today", LocalDate.of(2026, 9, 27));
        all.putIfAbsent("nativeApp", false);
        all.putIfAbsent("timeZone", "Europe/Rome");
        return TemplatePages.main("connections/index", all);
    }
}
