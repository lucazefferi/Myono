package app.myono.view;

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


import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardService;
import app.myono.service.MemoryService;
import app.myono.service.PlannedSessionService;
import app.myono.service.PlannedSessionService.AgendaDay;
import app.myono.service.TrainingPlanService;

/**
 * L'agenda resa davvero, con il motore di Spring e i messaggi veri, per le prove del taglio 3 (26/09;
 * «Programma una settimana», l'altra pagina, e' andata il 09/10 con L7, e il suo foglio «Nuova seduta» e'
 * sull'agenda). Il motore sta in {@link TemplatePages} dal taglio 4a, che lo usa
 * anche per le schede.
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

    /** «Le prossime settimane» as the controller writes them, from the sessions outside the week (11/12). */
    public static void fuori(Map<String, Object> model, PlannedSessionView... sedute) {
        model.put("plannedWeeks", app.myono.dto.OutsideWeek.group(List.of(sedute), OGGI,
                app.myono.service.PlannedSessionService.outsideReachesTo(OGGI), List.of(),
                model.get("openSession") instanceof UUID open ? open : null));
        model.put("plannedTotal", sedute.length);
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
        model.put("plannedWeeks", List.of());
        model.put("plannedTotal", 0);
        model.put("plannedPage", 0);
        model.put("plannedBack", null);
        model.put("plannedForward", null);
        model.put("plansInAgenda", 0L);
        model.put("chosenDay", null);
        return model;
    }

    public static String planned(Consumer<Map<String, Object>> tweak) {
        Map<String, Object> model = agenda();
        tweak.accept(model);
        return render("training/planned", model);
    }

    /** L'elemento intero che contiene il primo {@code marker}: vedi {@link TemplatePages#element}. */
    public static String element(String page, String marker) {
        return TemplatePages.element(page, marker);
    }

    /** Un elemento intero dal suo tag d'apertura: vedi {@link TemplatePages#whole}. */
    public static String whole(String page, int start) {
        return TemplatePages.whole(page, start);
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

    /** Il {@code <main>} della pagina: il motore è in {@link TemplatePages}, comune alle prove che rendono. */
    public static String render(String template, Map<String, Object> model) {
        return TemplatePages.main(template, model);
    }
}
