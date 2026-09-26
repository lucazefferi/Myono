package app.hybrx.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.DashboardService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.PlannedSessionService.AgendaDay;
import app.hybrx.service.TrainingPlanService;

/**
 * L'agenda e «Programma una settimana» rese davvero, con il motore di Spring e i messaggi veri, per
 * le prove del taglio 3 (26/09).
 *
 * <p>Una prova sul markup rende e non legge il sorgente: un'espressione sbagliata tronca la pagina
 * con stato 200 (vedi {@link TheWholePageRendersTest}), e una frase nel sorgente non è la pagina.
 * Qui c'è il modello che il controller scrive, con valori di partenza che si cambiano uno per prova.
 *
 * <p>La settimana è quella di lunedì 5 ottobre 2026, e oggi è mercoledì 7: lunedì e martedì sono
 * passati, i cinque giorni da mercoledì a domenica si programmano ancora.
 */
public final class AgendaPages {

    public static final UUID ATHLETE = UUID.randomUUID();
    public static final LocalDate LUNEDI = LocalDate.of(2026, 10, 5);
    public static final LocalDate OGGI = LUNEDI.plusDays(2);

    private AgendaPages() {
    }

    /** Una seduta di corsa da 8 km e 45 minuti, ancora da fare. */
    public static PlannedSessionView corsa(LocalDate day) {
        return seduta(day, SportType.RUNNING, new BigDecimal("8.0"), (short) 45, null,
                PlannedStatus.PLANNED);
    }

    public static PlannedSessionView seduta(LocalDate day, SportType sport, BigDecimal km, Short minutes,
            String note, PlannedStatus status) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, km, minutes, null, null,
                note, status, null, null);
    }

    public static PlannedSessionView alle(PlannedSessionView s, LocalTime at) {
        return new PlannedSessionView(s.id(), s.sport(), s.plannedOn(), at, s.distanceKm(),
                s.durationMin(), s.planId(), s.planName(), s.note(), s.status(), s.actualKm(),
                s.actualMin());
    }

    /** La settimana in pagina, con le sedute dove le si mette. */
    public static List<AgendaDay> settimana(PlannedSessionView... sedute) {
        return IntStream.range(0, 7)
                .mapToObj(LUNEDI::plusDays)
                .map(day -> new AgendaDay(day, java.util.Arrays.stream(sedute)
                        .filter(s -> s.plannedOn().equals(day))
                        .toList()))
                .toList();
    }

    /** Il modello che il controller scrive per /planned, con una settimana vuota. */
    public static Map<String, Object> agenda() {
        Map<String, Object> model = new HashMap<>();
        model.put("agendaWeek", settimana());
        model.put("agendaWeekOffset", 0);
        model.put("agendaWeekFirst", -1);
        model.put("agendaWeekLast", 12);
        model.put("agendaWeekRange", "5 – 11 ottobre");
        model.put("agendaHasRecorded", false);
        model.put("today", OGGI);
        model.put("openSession", null);
        model.put("openSheet", null);
        model.put("monthOffset", 0);
        model.put("month", mese());
        model.put("sports", SportType.plannable());
        model.put("plans", List.of());
        model.put("planned", List.of());
        model.put("plansInAgenda", 0L);
        model.put("chosenDay", null);
        model.put("proposal", null);
        model.put("canPropose", false);
        model.put("habitsApart", "unknown");
        model.put("habitsStated", "");
        model.put("habitsNever", List.of());
        model.put("habitsNeverLabel", "");
        model.put("habitsOftenLabel", "");
        model.put("habitDays", app.hybrx.dto.WeekdayChoice.week(Locale.ITALIAN));
        return model;
    }

    public static String planned(Consumer<Map<String, Object>> tweak) {
        Map<String, Object> model = agenda();
        tweak.accept(model);
        return render("training/planned", model);
    }

    public static String weekly(Consumer<Map<String, Object>> tweak) {
        Map<String, Object> model = agenda();
        model.put("load", null);
        tweak.accept(model);
        return render("training/weekly", model);
    }

    /** L'elemento intero che contiene il primo {@code marker}, dal suo tag d'apertura. */
    public static String element(String page, String marker) {
        int at = page.indexOf(marker);
        return at < 0 ? "" : whole(page, page.lastIndexOf('<', at));
    }

    /**
     * Un elemento intero dal suo tag d'apertura, contando le aperture e le chiusure dello stesso
     * nome: un {@code <div>} con dentro altri {@code <div>} finisce al suo {@code </div>}, non al
     * primo che si incontra.
     */
    public static String whole(String page, int start) {
        if (start < 0) {
            return "";
        }
        java.util.regex.Matcher name = java.util.regex.Pattern.compile("<([a-zA-Z0-9-]+)")
                .matcher(page);
        if (!name.find(start)) {
            return "";
        }
        String tag = name.group(1);
        java.util.regex.Matcher tags = java.util.regex.Pattern
                .compile("<(/?)" + tag + "(?=[\\s>/])").matcher(page);
        int depth = 0;
        int from = start;
        while (tags.find(from)) {
            depth += tags.group(1).isEmpty() ? 1 : -1;
            from = tags.end();
            if (depth == 0) {
                int close = page.indexOf('>', tags.end());
                return page.substring(start, close + 1);
            }
        }
        return page.substring(start);
    }

    private static PlannedSessionService.MonthGrid mese() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(OGGI);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class))).thenReturn(List.of());
        return new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class))
                .month(ATHLETE, 0);
    }

    public static String render(String template, Map<String, Object> model) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.forEach(context::setVariable);
        return ((TemplateEngine) engine).process(template, java.util.Set.of("main"), context);
    }
}
