package app.myono.view;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.ActivityController;
import app.myono.dto.ActivityDetail;
import app.myono.dto.ActivityLap;
import app.myono.dto.ActivityLaps;
import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.ActivityQueryService;
import app.myono.service.ActivityService;
import app.myono.service.DashboardService;
import app.myono.service.TelemetryQueryService;

/**
 * La pagina di un'attività resa davvero, per le prove del taglio 5 (26/09): {@code /activities/{id}}.
 *
 * <p>Il modello lo scrive il controller vero con i servizi finti, come {@link GymPages} e
 * {@link HistoryPages}; e le richieste che scrivono passano per HTTP ({@link Server#mvc}, con il
 * gestore degli errori della produzione), perché un valore che il browser manda e il server non sa
 * leggere finisce nel gestore, non nel metodo - «5.0» nel tempo effettivo era una pagina 404.
 *
 * <p>Le attività si costruiscono qui, in un posto: la prossima colonna di {@link ActivityDetail} si
 * aggiunge una volta.
 */
public final class ActivityPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    private ActivityPages() {
    }

    /** Il controller vero, con i servizi finti che una prova può ancora istruire. */
    public static final class Server {
        public final ActivityQueryService queries = mock(ActivityQueryService.class);
        public final ActivityService activities = mock(ActivityService.class);
        public final DashboardService dashboard = mock(DashboardService.class);
        public final TelemetryQueryService telemetry = mock(TelemetryQueryService.class);
        /** Il Cestino (20/11): ogni allenamento eliminato ci finisce, con questa riga. */
        public final app.myono.service.TrashService trash = mock(app.myono.service.TrashService.class);
        public static final java.util.UUID KEPT = java.util.UUID.fromString("00000000-0000-0000-0000-00000000ce57");
        public final ActivityController controller;
        public final MockMvc mvc;

        public Server() {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
            when(trash.throwAwayActivity(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                    .thenReturn(java.util.Optional.of(KEPT));
            controller = new ActivityController(queries, activities, dashboard, telemetry, current, trash);
            mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalMvcExceptionHandler(app.myono.controller.LayoutModels.anonymous()))
                    .build();
        }

        /** {@code /activities/{id}} dopo un redirect con questo flash, senza grafici né lap. */
        public Map<String, Object> open(ActivityDetail activity, Map<String, Object> flash) {
            return open(activity, flash, false, new ActivityLaps(List.of()));
        }

        public Map<String, Object> open(ActivityDetail activity, Map<String, Object> flash,
                boolean detailed, ActivityLaps laps) {
            when(queries.detail(activity.id(), ATHLETE)).thenReturn(activity);
            when(queries.laps(activity.id(), ATHLETE)).thenReturn(laps);
            when(telemetry.hasDetailedData(activity.id(), ATHLETE)).thenReturn(detailed);
            ExtendedModelMap model = new ExtendedModelMap();
            model.addAllAttributes(flash);
            String view = controller.detail(activity.id(), null, null, model);
            if (!"activity/detail".equals(view)) {
                throw new IllegalStateException("l'attivita' non si e' aperta: " + view);
            }
            return new HashMap<>(model);
        }
    }

    /** Il {@code <main>} della pagina, con l'ora di Roma che nella pagina vera mette {@code ThemeAdvice}. */
    public static String render(Map<String, Object> model) {
        Map<String, Object> all = new HashMap<>(model);
        all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TemplatePages.main("activity/detail", all);
    }

    /** Una corsa da un .FIT, «Corsa facile»: 8 km in 49:00, del 24/09 alle 09:10 di Roma. */
    public static ActivityDetail corsa() {
        return detail("RUNNING", "Corsa facile", 2940, 8000.0, 367.5, 152, false);
    }

    /** La stessa corsa senza un titolo: la pagina la chiama con il nome della disciplina. */
    public static ActivityDetail senzaTitolo() {
        return detail("RUNNING", null, 2940, 8000.0, 367.5, 152, false);
    }

    /** Una seduta di palestra importata dall'orologio: la durata e il battito, niente distanza. */
    public static ActivityDetail palestra() {
        return detail("STRENGTH", "Forza A", 3000, null, null, 128, false);
    }

    /** Un'attività scritta a mano, «Altro». */
    public static ActivityDetail altro() {
        return detail("OTHER", "Padel", 3600, null, null, null, false);
    }

    /** La stessa corsa, che e' il record dell'atleta su quella distanza ({@code "10k"}). */
    public static ActivityDetail record(String distance) {
        return detail("RUNNING", "Corsa facile", 2940, 10000.0, 294.0, 152, false, distance);
    }

    private static ActivityDetail detail(String sport, String title, Integer seconds, Double metres,
            Double pace, Integer heartRate, boolean effective) {
        return detail(sport, title, seconds, metres, pace, heartRate, effective, null);
    }

    /** Il costruttore, in un posto solo: la prossima colonna di {@link ActivityDetail} si aggiunge qui. */
    private static ActivityDetail detail(String sport, String title, Integer seconds, Double metres,
            Double pace, Integer heartRate, boolean effective,
            String personalBest) {
        return new ActivityDetail(UUID.randomUUID(), Instant.parse("2026-09-24T07:10:00Z"), sport, title,
                seconds, metres, pace, heartRate, null, null, null, List.of(),
                seconds, effective, personalBest, null, null, false, null);
    }

    /** Tre lap, due con la distanza e l'ultimo corto. */
    public static ActivityLaps treLap() {
        return new ActivityLaps(List.of(new ActivityLap(1, 317.7, 1000.0),
                new ActivityLap(2, 309.8, 1000.0), new ActivityLap(3, 1.5, 7.5)));
    }
}
