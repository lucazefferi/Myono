package app.hybrx.view;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.hybrx.controller.WorkoutSessionController;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.Pages;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.TrainingHistoryService;
import app.hybrx.service.WorkoutSessionService;

/**
 * Lo storico allenamenti reso davvero, per le prove del taglio 5 (26/09): {@code /sessions}.
 *
 * <p><b>Il modello lo scrive il controller vero</b>, con i servizi finti, come {@link GymPages}: una
 * prova che rende un modello scritto a mano resta verde il giorno in cui il controller si dimentica
 * un attributo, e la pagina vera perde un pezzo (la lezione di {@code TheHomeBannersAreLitTest}). Le
 * righe sono quelle dell'app di prova: «Forza A — spinta» e «Forza B — tirata», le due più lunghe da
 * tenere intere a 360 punti, una corsa con il record, una seduta ancora aperta.
 */
public final class HistoryPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    private HistoryPages() {
    }

    /**
     * Il controller vero, con i servizi finti che una prova può ancora istruire, e chiamato per HTTP
     * ({@code MockMvc}): i parametri arrivano come li manda il browser ({@code ?inserisci}), e il
     * flash di un redirect entra nel modello come lo mette Spring.
     */
    public static final class Server {
        public final TrainingHistoryService history = mock(TrainingHistoryService.class);
        public final WorkoutSessionService sessions = mock(WorkoutSessionService.class);
        public final WorkoutSessionController controller;
        private final MockMvc mvc;

        public Server() {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
            controller = new WorkoutSessionController(sessions, history, current);
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        /**
         * {@code /sessions?page=N}, con queste righe e questo totale, dopo un redirect con questo
         * flash, e con i parametri in più dati a coppie ({@code "inserisci", "true"}).
         */
        public Map<String, Object> list(int page, long total, List<HistoryRow> rows,
                Map<String, Object> flash, String... params) {
            when(history.page(ATHLETE, Pages.within(page))).thenReturn(rows);
            when(history.count(ATHLETE)).thenReturn(total);
            MockHttpServletRequestBuilder get = MockMvcRequestBuilders.get("/sessions")
                    .param("page", String.valueOf(page));
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            try {
                MvcResult result = mvc.perform(get).andReturn();
                ModelAndView view = result.getModelAndView();
                if (view == null || !"session/list".equals(view.getViewName())) {
                    throw new IllegalStateException("lo storico non si e' aperto: " + view);
                }
                return new HashMap<>(view.getModel());
            } catch (Exception broken) {
                throw new IllegalStateException("/sessions non risponde", broken);
            }
        }

        public Map<String, Object> list(List<HistoryRow> rows) {
            return list(0, rows.size(), rows, Map.of());
        }
    }

    /** Il {@code <main>} di {@code /sessions}, con l'ora di Roma che nella pagina vera mette {@code ThemeAdvice}. */
    public static String render(Map<String, Object> model) {
        Map<String, Object> all = new HashMap<>(model);
        all.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TemplatePages.main("session/list", all);
    }

    /** Una seduta di palestra finita, con le serie fatte su quelle della scheda. */
    public static HistoryRow palestra(String name, Instant when, int done, int total) {
        return new HistoryRow(HistoryRow.Kind.GYM, UUID.randomUUID(), when, name, null, null, 55,
                null, done, total, false, null);
    }

    /** Una seduta di palestra ancora aperta. */
    public static HistoryRow aperta(String name, Instant when) {
        return new HistoryRow(HistoryRow.Kind.GYM, UUID.randomUUID(), when, name, null, null, null,
                null, 3, 15, true, null);
    }

    /** Una corsa importata, con i chilometri e i minuti. */
    public static HistoryRow corsa(String name, Instant when, double km, int minutes) {
        return new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), when, name, "RUNNING", km,
                minutes, 300.0, null, null, false, null);
    }

    /** Un'attività scritta a mano che non nomina una disciplina: «Altro», il segno generico. */
    public static HistoryRow altro(String name, Instant when, int minutes) {
        return new HistoryRow(HistoryRow.Kind.ACTIVITY, UUID.randomUUID(), when, name, "OTHER", null,
                minutes, null, null, null, false, null);
    }

    /** Le righe della prima pagina dell'app di prova: le due palestre lunghe, una corsa col record, una aperta. */
    public static List<HistoryRow> giulia() {
        return List.of(
                aperta("Forza B — tirata", Instant.parse("2026-09-26T16:00:00Z")),
                corsa("Corsa facile", Instant.parse("2026-09-24T07:10:00Z"), 8.0, 50)
                        .withPersonalBest("10k"),
                palestra("Forza A — spinta", Instant.parse("2026-09-23T18:30:00Z"), 4, 26),
                palestra("Forza B — tirata", Instant.parse("2026-09-21T18:30:00Z"), 15, 15),
                altro("Padel", Instant.parse("2026-09-20T17:00:00Z"), 60));
    }
}
