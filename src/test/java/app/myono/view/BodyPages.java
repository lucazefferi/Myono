package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.format.support.FormattingConversionService;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.myono.config.LocaleConfig;
import app.myono.controller.CurrentAthlete;
import app.myono.controller.GoalsController;
import app.myono.controller.WeightController;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.dto.GoalsForm;
import app.myono.dto.WeightChart;
import app.myono.dto.WeightTrend;
import app.myono.model.Role;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.BodyComposition;
import app.myono.service.UserService;
import app.myono.service.WeightGuardrail;
import app.myono.service.WeightLogService;

/**
 * Le pagine del corpo rese davvero, per le prove del taglio 6 (26/09): {@code /weight} e
 * {@code /goals}.
 *
 * <p>Come {@link HistoryPages}: <b>il modello lo scrive il controller vero</b>, chiamato per HTTP
 * ({@code MockMvc}), con i servizi finti che una prova può istruire; i parametri arrivano come li
 * manda il browser, e il flash di un redirect entra nel modello come lo mette Spring. Con il
 * convertitore dei decimali dell'applicazione ({@code LocaleConfig.addFormatters}): senza, «62,5» non
 * si legge qui come si legge in produzione, e una prova sulla virgola proverebbe un'altra cosa.
 *
 * <p>I dati sono quelli dell'app di prova: Giulia, 62 kg, un obiettivo di 60.
 */
public final class BodyPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    private BodyPages() {
    }

    /** Il convertitore dei decimali che l'applicazione registra per ogni modulo. */
    static FormattingConversionService conversions() {
        FormattingConversionService conversions = new FormattingConversionService();
        new LocaleConfig(null, null, null, null, null).addFormatters(conversions);
        return conversions;
    }

    static CurrentUserProvider signedIn() {
        CurrentUserProvider current = mock(CurrentUserProvider.class);
        when(current.get()).thenReturn(new CurrentUser(ATHLETE, "giulia@example.com", "Giulia", Role.USER));
        return current;
    }

    /** Sabato 26 settembre 2026, le 8:30 a Roma: il giorno dell'app di prova. */
    public static final app.myono.dto.AthleteNow NOW = new app.myono.dto.AthleteNow(ZoneId.of("Europe/Rome"),
            LocalDate.of(2026, 9, 26), java.time.LocalTime.of(8, 30));

    static CurrentAthlete athlete() {
        CurrentAthlete athlete = mock(CurrentAthlete.class);
        when(athlete.now()).thenReturn(NOW);
        when(athlete.profile()).thenReturn(Optional.empty());
        return athlete;
    }

    /** Il risultato di una richiesta: la vista, il modello, il redirect e il suo flash. */
    public record Answer(String view, Map<String, Object> model, String redirect,
            Map<String, Object> flash, int status, String hxRedirect) {
    }

    static Answer perform(MockMvc mvc, AbstractMockHttpServletRequestBuilder<?> request) {
        try {
            MvcResult result = mvc.perform(request).andReturn();
            ModelAndView view = result.getModelAndView();
            return new Answer(view == null ? null : view.getViewName(),
                    view == null ? Map.of() : new HashMap<>(view.getModel()),
                    result.getResponse().getRedirectedUrl(),
                    new HashMap<>(result.getFlashMap()), result.getResponse().getStatus(),
                    result.getResponse().getHeader("HX-Redirect"));
        } catch (Exception broken) {
            throw new IllegalStateException("la richiesta non risponde", broken);
        }
    }

    /** {@code /weight}: il controller vero, il servizio del peso finto. */
    public static final class Weight {
        public final WeightLogService weights;
        public final UserService users = mock(UserService.class);
        public final MockMvc mvc;

        public Weight() {
            this(mock(WeightLogService.class));
            giulia();
        }

        /** Con un servizio del peso dato: quello vero, per vedere che un rifiuto non scrive. */
        public Weight(WeightLogService weights) {
            this.weights = weights;
            when(users.getGoalsForm(ATHLETE)).thenReturn(GoalsForm.of(List.of(), new BigDecimal("60.00")));
            mvc = MockMvcBuilders.standaloneSetup(new WeightController(weights, users, signedIn(), athlete()))
                    .setConversionService(conversions()).build();
        }

        /** Dieci pesate, l'ultima ieri a 62,00, l'obiettivo a 60. */
        private void giulia() {
            LocalDate yesterday = LocalDate.of(2026, 9, 25);
            when(weights.trendFor(ATHLETE)).thenReturn(new WeightTrend(yesterday, new BigDecimal("62.00"),
                    new BigDecimal("-0.22"), new BigDecimal("-1.10"), new BigDecimal("60.00"), 10));
            List<LocalDate> days = java.util.stream.IntStream.range(0, 10)
                    .mapToObj(week -> yesterday.minusWeeks(9 - week)).toList();
            List<BigDecimal> kilos = java.util.stream.IntStream.range(0, 10)
                    .mapToObj(week -> new BigDecimal("64.00").subtract(new BigDecimal("0.22").multiply(BigDecimal.valueOf(week))))
                    .toList();
            List<WeightChart.Reading> readings = java.util.stream.IntStream.range(0, 10)
                    .mapToObj(i -> new WeightChart.Reading(days.get(i), kilos.get(i))).toList();
            // Ogni periodo, lo stesso disegno: le pagine guardano la pagina, il disegno lo prova WeightChartTest.
            when(weights.history(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.any()))
                    .thenAnswer(call -> WeightChart.of(call.getArgument(1), readings, new BigDecimal("60.00"), yesterday));
            when(weights.reminderDays(ATHLETE)).thenReturn(Set.of());
        }

        public Answer get(Map<String, Object> flash, String... params) {
            AbstractMockHttpServletRequestBuilder<?> get = org.springframework.test.web.servlet.request
                    .MockMvcRequestBuilders.get("/weight");
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            return perform(mvc, get);
        }

        /** Il modulo della pesata, con quello che è stato scritto. */
        public Answer post(String weightKg) {
            return perform(mvc, org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                    .post("/weight").param("weightKg", weightKg));
        }
    }

    /** {@code /goals}: il controller vero, il servizio degli account finto. */
    public static final class Goals {
        public final UserService users = mock(UserService.class);
        public final MockMvc mvc;

        public Goals() {
            AthleteProfile profile = mock(AthleteProfile.class);
            when(profile.heightCm()).thenReturn(new BigDecimal("165"));
            when(profile.weightKg()).thenReturn(new BigDecimal("62.00"));
            when(profile.birthDate()).thenReturn(LocalDate.of(1994, 5, 3));
            CurrentAthlete athlete = mock(CurrentAthlete.class);
            when(athlete.profile()).thenReturn(Optional.of(profile));
            when(users.getGoalsForm(ATHLETE)).thenReturn(GoalsForm.of(List.of(), new BigDecimal("60.00"),
                    List.of(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("12.50"), 3))));
            when(users.getGoals(ATHLETE)).thenReturn(List.of());
            when(users.getDisciplines(ATHLETE)).thenReturn(List.of(
                    new AthleteDiscipline(SportType.RUNNING, new BigDecimal("12.50"), 3)));
            when(users.updateGoals(any(), any(), any())).thenReturn(null);
            GoalsController controller = new GoalsController(users, new WeightGuardrail(),
                    mock(BodyComposition.class), signedIn(), athlete);
            mvc = MockMvcBuilders.standaloneSetup(controller).setConversionService(conversions()).build();
        }

        public Answer get() {
            return perform(mvc, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/goals"));
        }

        /** La pagina chiesta con un parametro senza valore, come la apre l'avviso della home ({@code ?obiettivi}). */
        public Answer getAsking(String parameter) {
            return perform(mvc, org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/goals")
                    .param(parameter, ""));
        }

        /**
         * Il modulo com'è sulla pagina di Giulia (la corsa spuntata con i suoi km e le sue sedute), con
         * i valori dati a coppie che sostituiscono o aggiungono.
         */
        public Answer post(String... values) {
            Map<String, String> form = new java.util.LinkedHashMap<>();
            List<SportType> sports = SportType.declarable();
            for (int i = 0; i < sports.size(); i++) {
                form.put("disciplines[" + i + "].sport", sports.get(i).id());
                if (sports.get(i) == SportType.RUNNING) {
                    form.put("disciplines[" + i + "].selected", "true");
                    form.put("disciplines[" + i + "].weeklySessions", "3");
                    form.put("disciplines[" + i + "].weeklyKm", "12,5");
                }
            }
            form.put("targetWeightKg", "60");
            for (int i = 0; i + 1 < values.length; i += 2) {
                form.put(values[i], values[i + 1]);
            }
            AbstractMockHttpServletRequestBuilder<?> post = org.springframework.test.web.servlet.request
                    .MockMvcRequestBuilders.post("/goals");
            for (Map.Entry<String, String> field : form.entrySet()) {
                post = post.param(field.getKey(), field.getValue());
            }
            return perform(mvc, post);
        }

        /** L'indice della corsa nel modulo: quello che il campo dei km porta nel nome. */
        public static int running() {
            return SportType.declarable().indexOf(SportType.RUNNING);
        }
    }

    /**
     * La carta del cibo: {@code NutritionController} vero, con il riempitore vero
     * ({@code NutritionCardModel}) e i servizi finti. La giornata di Giulia: due pasti, 1.060 kcal su
     * 2.200, il modello configurato.
     */
    public static final class Food {
        /** Lo storico dei pasti, per «Pasti e nutrizione» e il foglio «Il tuo storico». */
        public final app.myono.service.NutritionTrendService trends = mock(app.myono.service.NutritionTrendService.class);

        public static final UUID YOGURT = UUID.randomUUID();
        public static final UUID RISO = UUID.randomUUID();
        public final app.myono.service.NutritionService nutrition = mock(app.myono.service.NutritionService.class);
        public final UserService users = mock(UserService.class);
        public final app.myono.service.DashboardCommentService comments =
                mock(app.myono.service.DashboardCommentService.class);
        public final app.myono.service.DietPlanStore dietPlans = mock(app.myono.service.DietPlanStore.class);
        public final app.myono.controller.NutritionController controller;
        public final app.myono.controller.NutritionCardModel filler;
        public final app.myono.controller.PhotoIntake photos = mock(app.myono.controller.PhotoIntake.class);
        public final app.myono.service.DailyEnergyService energy = mock(app.myono.service.DailyEnergyService.class);
        public final MockMvc mvc;

        public Food() {
            app.myono.dto.NutritionDay.Targets targets =
                    new app.myono.dto.NutritionDay.Targets(2200, 280, 120, 65, false, false);
            when(nutrition.today(ATHLETE)).thenReturn(new app.myono.dto.NutritionDay(LocalDate.of(2026, 9, 26),
                    List.of(meal(RISO, "Riso, pollo e zucchine", 640, "2026-09-26T11:10:00Z"),
                            meal(YOGURT, "Yogurt greco, avena e mirtilli", 420, "2026-09-26T06:01:00Z")),
                    targets));
            when(nutrition.card(ATHLETE)).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(ATHLETE), targets));
            // La home passa gli obiettivi che ha già letto (15/11): la stessa carta.
            when(nutrition.card(org.mockito.ArgumentMatchers.eq(ATHLETE), org.mockito.ArgumentMatchers.anyList())).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(ATHLETE), targets));
            when(nutrition.isEstimateAvailable()).thenReturn(true);
            // Il giorno del pasto: oggi, se una prova non dice altro (14/11, «Registra un pasto passato»).
            when(nutrition.dayOfMeal(eq(ATHLETE), any(), any())).thenReturn(LocalDate.of(2026, 9, 26));
            when(nutrition.recentDays(ATHLETE)).thenReturn(List.of());
            when(users.getMacroTargets(ATHLETE)).thenReturn(new app.myono.dto.MacroTargetForm(null, null, null, null));
            when(energy.today(any(), any()))
                    .thenReturn(new app.myono.dto.DailyEnergy(0, false));
            CurrentAthlete athlete = athlete();
            when(photos.from(any(), any())).thenReturn(new app.myono.controller.PhotoIntake.Taken(List.of(), null));
            // Lo storico dei pasti (22/11): una settimana con un giorno, per le pagine che lo disegnano.
            LocalDate yesterday = LocalDate.of(2026, 9, 25);
            when(trends.of(any(), any(), any(), any())).thenReturn(new app.myono.dto.NutritionTrendView(
                    app.myono.dto.NutritionTrendView.Figure.MACRO, app.myono.dto.PhoneHistoryView.Range.WEEK,
                    app.myono.dto.PhoneHistoryView.Unit.DAY, yesterday.minusDays(6), yesterday,
                    List.of(new app.myono.dto.NutritionTrendView.Point(yesterday, 1, new java.math.BigDecimal("2400"),
                            new java.math.BigDecimal("280"), new java.math.BigDecimal("150"), new java.math.BigDecimal("70")))));
            filler = new app.myono.controller.NutritionCardModel(nutrition, users, energy, athlete, comments, dietPlans,
                    trends);
            controller = new app.myono.controller.NutritionController(nutrition, users, filler, signedIn(),
                    mock(app.myono.controller.PhotoUploadLimit.class), photos, org.mockito.Mockito.mock(app.myono.service.DashboardService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class));
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        static app.myono.dto.NutritionDay.Entry meal(UUID id, String what, int kcal, String at) {
            return new app.myono.dto.NutritionDay.Entry(id, what, kcal, new BigDecimal("50"),
                    new BigDecimal("30"), new BigDecimal("10"), app.myono.model.NutritionSource.TEXT, false,
                    java.time.Instant.parse(at));
        }

        /** La carta come la manda il server a una richiesta HTMX: il nome di vista, risolto. */
        public static String card(String view, Map<String, Object> model) {
            Map<String, Object> all = new HashMap<>(model);
            all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
            return TemplatePages.view(view, all);
        }
    }

    /**
     * {@code /diet}: il controller vero, la scheda e la lettura delle foto finte. Senza scheda,
     * con la lettura disponibile, se non si dice altro.
     */
    public static final class Diet {
        public final app.myono.service.DietVisionService scanner = mock(app.myono.service.DietVisionService.class);
        public final app.myono.service.DietPlanStore store = mock(app.myono.service.DietPlanStore.class);
        /** Il Cestino (20/11): il piano eliminato ci finisce, con questa riga. */
        public final app.myono.service.TrashService trash = mock(app.myono.service.TrashService.class);
        public final MockMvc mvc;

        /** La carta del cibo che la pagina porta, con i suoi servizi finti. */
        public final Food food = new Food();

        public Diet() {
            when(scanner.isAvailable()).thenReturn(true);
            app.myono.controller.DietPlanController controller = new app.myono.controller.DietPlanController(
                    scanner, store, signedIn(), athlete(), food.filler, food.comments,
                    mock(app.myono.controller.PhotoUploadLimit.class),
                    mock(app.myono.controller.PhotoIntake.class), trash);
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        /** «Piano alimentare», la pagina sua dal 22/11. */
        public Answer plan(Map<String, Object> flash, String... params) {
            return at("/diet/piano", flash, params);
        }

        public Answer get(Map<String, Object> flash, String... params) {
            return at("/diet", flash, params);
        }

        private Answer at(String path, Map<String, Object> flash, String... params) {
            AbstractMockHttpServletRequestBuilder<?> get = org.springframework.test.web.servlet.request
                    .MockMvcRequestBuilders.get(path);
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            return perform(mvc, get);
        }

        /** Una scheda settimanale di due giorni, scritta dal nutrizionista il 20/09 alle 10:15:30,123456. */
        public static app.myono.dto.WrittenDiet plan() {
            List<app.myono.dto.WrittenDiet.Meal> meals = List.of(
                    new app.myono.dto.WrittenDiet.Meal(java.time.DayOfWeek.MONDAY, "Colazione", "07:30",
                            List.of(new app.myono.dto.WrittenDiet.Dish("Fiocchi d'avena", "80 g")), 420, null),
                    new app.myono.dto.WrittenDiet.Meal(java.time.DayOfWeek.MONDAY, "Pranzo", "13:00",
                            List.of(new app.myono.dto.WrittenDiet.Dish("Riso", "100 g"),
                                    new app.myono.dto.WrittenDiet.Dish("Tonno", "120 g")), 640, "Farro 100 g"),
                    new app.myono.dto.WrittenDiet.Meal(java.time.DayOfWeek.SATURDAY, "Pranzo", "13:00",
                            List.of(new app.myono.dto.WrittenDiet.Dish("Pasta", "90 g")), 600, null));
            return new app.myono.dto.WrittenDiet(WRITTEN, 2100, (short) 120, (short) 260, (short) 60, meals,
                    null, app.myono.model.DietPlanSource.SCANNED);
        }

        public static final java.time.Instant WRITTEN = java.time.Instant.parse("2026-09-20T08:15:30.123456Z");
    }

    /** Il {@code <main>} di una pagina, risolto come lo risolve il server (con {@code th:field}). */
    public static String render(String view, Map<String, Object> model) {
        Map<String, Object> all = new HashMap<>(model);
        all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        try {
            return TheHomeRendersWholeTest.renderMain(view, all);
        } catch (Exception broken) {
            throw new IllegalStateException(view + " non si rende", broken);
        }
    }
}
