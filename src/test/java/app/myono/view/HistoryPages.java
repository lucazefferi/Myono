package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.ModelAndView;

import app.myono.controller.WorkoutSessionController;
import app.myono.dto.HistoryRow;
import app.myono.dto.Pages;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TrainingHistoryService;
import app.myono.service.WorkoutSessionService;

/**
 * Lo storico allenamenti reso davvero, per le prove del taglio 5 (26/09): {@code /sessions}.
 *
 * <p><b>Il modello lo scrive il controller vero</b>, con i servizi finti, come {@link GymPages}: una
 * prova che rende un modello scritto a mano resta verde il giorno in cui il controller si dimentica
 * un attributo, e la pagina vera perde un pezzo (la lezione di {@code TheHomeBannersAreLitTest}). Le
 * righe sono quelle dell'app di prova: «Forza A — spinta» e «Forza B — tirata», le due più lunghe da
 * tenere intere a 360 punti, una corsa con il record, una seduta ancora aperta.
 *
 * <p>E dal taglio 8 (27/09) <b>le tre pagine di «Storico e record»</b> ({@link Storico}): gare,
 * infortuni e record, con i controller veri, i servizi veri e i repository finti - così un modulo si
 * manda per HTTP come lo manda il browser, e quello che il servizio scrive si guarda sul repository.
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
            controller = new WorkoutSessionController(sessions, history, current,
                    org.mockito.Mockito.mock(app.myono.service.WatchLaps.class),
                    org.mockito.Mockito.mock(app.myono.service.TrainingPlanService.class),
                    org.mockito.Mockito.mock(app.myono.service.ActivityService.class));
            mvc = MockMvcBuilders.standaloneSetup(controller).build();
        }

        /**
         * {@code /sessions?page=N}, con queste righe e questo totale, dopo un redirect con questo
         * flash, e con i parametri in più dati a coppie ({@code "inserisci", "true"}).
         */
        public Map<String, Object> list(int page, long total, List<HistoryRow> rows,
                Map<String, Object> flash, String... params) {
            // Una disciplina sola, cosi' le pastiglie non si disegnano: le prove di prima del 24/10 guardano l'elenco.
            return list(page, total == 0 ? Map.of() : Map.of(app.myono.model.SportType.STRENGTH, total), rows, flash,
                    params);
        }

        /**
         * {@code /sessions?page=N} con quanti allenamenti ha ogni disciplina (le pastiglie, 24/10) e queste righe, quale
         * che sia la disciplina chiesta ({@code "sport", "RUNNING"} fra i parametri).
         */
        public Map<String, Object> list(int page, Map<app.myono.model.SportType, Long> bySport, List<HistoryRow> rows,
                Map<String, Object> flash, String... params) {
            when(history.page(eq(ATHLETE), eq(Pages.within(page)), any())).thenReturn(rows);
            when(history.countBySport(ATHLETE)).thenReturn(bySport);
            AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get("/sessions")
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

    /** Sabato 26 settembre 2026, le 8:30 a Roma: il giorno dell'app di prova. */
    public static final app.myono.dto.AthleteNow NOW = BodyPages.NOW;
    public static final java.time.LocalDate TODAY = NOW.today();

    /**
     * «Storico e record» per HTTP: {@code HistoryController} e {@code AthleteEventController} veri,
     * {@code AthleteEventService}, {@code AthleteResultService} e {@code HistoryAndRecordsService} veri, i
     * repository finti che una prova istruisce e su cui guarda cosa si è scritto. Con il convertitore dei
     * decimali dell'applicazione ({@code BodyPages.conversions}).
     */
    public static final class Storico {
        public final app.myono.repository.AthleteEventRepository eventRows =
                mock(app.myono.repository.AthleteEventRepository.class);
        public final app.myono.repository.AthleteResultRepository resultRows =
                mock(app.myono.repository.AthleteResultRepository.class);
        public final app.myono.repository.AthleteRecordRepository recordRows =
                mock(app.myono.repository.AthleteRecordRepository.class);
        public final app.myono.repository.AthleteInjuryRepository injuryRows =
                mock(app.myono.repository.AthleteInjuryRepository.class);
        /** I dolori aperti della pagina «Dolori e infortuni» (06/10): vuoto finché una prova non ne mette. */
        public final app.myono.repository.PainReportRepository painRows =
                mock(app.myono.repository.PainReportRepository.class);
        public final app.myono.repository.HiddenRecordRepository hidden =
                mock(app.myono.repository.HiddenRecordRepository.class);
        public final app.myono.repository.ActivityQueryRepository activities =
                mock(app.myono.repository.ActivityQueryRepository.class);
        public final app.myono.repository.GymRecordRepository lifts =
                mock(app.myono.repository.GymRecordRepository.class);
        public final app.myono.util.RateLimiter limiter = mock(app.myono.util.RateLimiter.class);
        /** La X di un dolore passa da qui (03/11): lo toglie e rimette le sedute; vuoto finché una prova non dice altro. */
        public final app.myono.service.ChatService chat = mock(app.myono.service.ChatService.class);
        public final app.myono.service.AthleteEventService events;
        public final app.myono.service.AthleteResultService results;
        public final app.myono.service.HistoryAndRecordsService history;
        public final MockMvc mvc;

        private final List<app.myono.model.AthleteEvent> races = new java.util.ArrayList<>();
        private final List<app.myono.model.AthleteInjury> injuries = new java.util.ArrayList<>();
        private final List<app.myono.model.AthleteRecord> written = new java.util.ArrayList<>();
        private final List<app.myono.dto.GymRecord> lifted = new java.util.ArrayList<>();
        private final Map<UUID, app.myono.model.AthleteResult> resultOf = new HashMap<>();

        public Storico() {
            app.myono.service.AthleteClock clock = mock(app.myono.service.AthleteClock.class);
            when(clock.today(ATHLETE)).thenReturn(TODAY);
            when(clock.now(ATHLETE)).thenReturn(NOW);
            results = new app.myono.service.AthleteResultService(resultRows, eventRows,
                    mock(app.myono.service.DashboardService.class));
            events = new app.myono.service.AthleteEventService(eventRows, clock,
                    mock(app.myono.service.DashboardService.class), results,
                    mock(app.myono.service.RaceRuns.class));
            history = new app.myono.service.HistoryAndRecordsService(activities, lifts, recordRows,
                    injuryRows, hidden, new app.myono.service.ExerciseCatalog(app.myono.TestJson.mapper()), event -> { },
                    mock(app.myono.repository.ActivityRepository.class));
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "giulia@example.com", "Giulia", Role.USER));
            app.myono.controller.CurrentAthlete athlete = mock(app.myono.controller.CurrentAthlete.class);
            when(athlete.now()).thenReturn(NOW);
            when(limiter.tryConsumeFor(any(), any(), anyLong(), any())).thenReturn(true);

            // Le righe che la prova aggiunge sono quelle che i repository rispondono.
            when(eventRows.findByUserIdAndEventOnLessThanAndKindInOrderByEventOnDescIdDesc(eq(ATHLETE),
                    any(), any(), any())).thenAnswer(call -> {
                        org.springframework.data.domain.Pageable page = call.getArgument(3);
                        List<app.myono.model.AthleteEvent> past = races.stream()
                                .filter(race -> race.getEventOn().isBefore(TODAY))
                                .sorted(java.util.Comparator.comparing(app.myono.model.AthleteEvent::getEventOn)
                                        .reversed()).toList();
                        int from = (int) Math.min(page.getOffset(), past.size());
                        return past.subList(from, Math.min(from + page.getPageSize(), past.size()));
                    });
            when(eventRows.countByUserIdAndEventOnLessThanAndKindIn(eq(ATHLETE), any(), any()))
                    .thenAnswer(call -> races.stream().filter(race -> race.getEventOn().isBefore(TODAY)).count());
            when(eventRows.findByIdAndUserId(any(), eq(ATHLETE))).thenAnswer(call -> races.stream()
                    .filter(race -> race.getId().equals(call.getArgument(0))).findFirst());
            when(resultRows.findByUserIdAndEventIdIn(eq(ATHLETE), any())).thenAnswer(call -> {
                java.util.Collection<UUID> ids = call.getArgument(1);
                return ids.stream().map(resultOf::get).filter(java.util.Objects::nonNull).toList();
            });
            when(resultRows.findByEventIdAndUserId(any(), eq(ATHLETE))).thenAnswer(call ->
                    java.util.Optional.ofNullable(resultOf.get((UUID) call.getArgument(0))));
            // La riga «presa» da claim: quella che c'e', o una nuova, finta, su cui guardare record(...).
            when(resultRows.claim(any(), eq(ATHLETE), any(), any(), any())).thenAnswer(call -> {
                UUID event = call.getArgument(2);
                if (resultOf.containsKey(event)) {
                    return 0;
                }
                resultOf.put(event, result(event, null, null));
                return 1;
            });
            when(recordRows.findByUserIdOrderByAreaAscLabelAsc(ATHLETE)).thenAnswer(call -> List.copyOf(written));
            when(recordRows.findByIdAndUserId(any(), eq(ATHLETE))).thenAnswer(call -> written.stream()
                    .filter(row -> row.getId().equals(call.getArgument(0))).findFirst());
            when(lifts.bestLifts(eq(ATHLETE), any(), any())).thenAnswer(call -> List.copyOf(lifted));
            when(activities.records(eq(ATHLETE), any())).thenReturn(List.of());
            when(hidden.findByUserId(ATHLETE)).thenReturn(List.of());
            when(injuryRows.findByUserIdOrderByStartedOnDescIdDesc(eq(ATHLETE), any())).thenAnswer(call -> {
                org.springframework.data.domain.Pageable page = call.getArgument(1);
                List<app.myono.model.AthleteInjury> all = injuries.stream()
                        .sorted(java.util.Comparator.comparing(app.myono.model.AthleteInjury::getStartedOn)
                                .reversed()).toList();
                int from = (int) Math.min(page.getOffset(), all.size());
                return all.subList(from, Math.min(from + page.getPageSize(), all.size()));
            });
            when(injuryRows.countByUserId(ATHLETE)).thenAnswer(call -> (long) injuries.size());
            when(injuryRows.countByUserIdAndResolvedOnIsNull(ATHLETE))
                    .thenAnswer(call -> injuries.stream().filter(one -> !one.isResolved()).count());
            when(injuryRows.findByIdAndUserId(any(), eq(ATHLETE))).thenAnswer(call -> injuries.stream()
                    .filter(one -> one.getId().equals(call.getArgument(0))).findFirst());

            mvc = MockMvcBuilders.standaloneSetup(
                            new app.myono.controller.HistoryController(history, events, results,
                                    org.mockito.Mockito.mock(app.myono.service.RaceRuns.class), current, athlete,
                                    new app.myono.service.PainFollowUp(painRows, painMessages(),
                                            org.mockito.Mockito.mock(app.myono.service.WeekRearrangementService.class)),
                                    chat),
                            new app.myono.controller.AthleteEventController(events, results,
                                    org.mockito.Mockito.mock(app.myono.service.RaceRuns.class), current, athlete,
                                    limiter, 30))
                    .setConversionService(conversions()).build();
        }

        private static org.springframework.context.MessageSource painMessages() {
            org.springframework.context.support.ResourceBundleMessageSource messages =
                    new org.springframework.context.support.ResourceBundleMessageSource();
            messages.setBasename("messages");
            messages.setDefaultEncoding("UTF-8");
            return messages;
        }

        /**
         * Il convertitore dei decimali dell'applicazione sopra a quello di Spring, che legge anche le date
         * dei moduli ({@code @DateTimeFormat}): senza, ogni {@code LocalDate} era un 500.
         */
        private static org.springframework.format.support.FormattingConversionService conversions() {
            var conversions = new org.springframework.format.support.DefaultFormattingConversionService();
            new app.myono.config.LocaleConfig(null, null, null, null, null, null).addFormatters(conversions);
            return conversions;
        }

        /** Una gara (o un test) di tanti giorni fa, dell'atleta. */
        public app.myono.model.AthleteEvent race(String title, int daysAgo) {
            return marked(title, daysAgo, app.myono.model.EventKind.RACE);
        }

        public app.myono.model.AthleteEvent marked(String title, int daysAgo, app.myono.model.EventKind kind) {
            app.myono.model.AthleteEvent race = new app.myono.model.AthleteEvent(ATHLETE,
                    TODAY.minusDays(daysAgo), kind, title, null,
                    // Una gara dice il suo sport dal 01/11 (M6): senza, la correzione dal suo foglio sarebbe rifiutata.
                    kind == app.myono.model.EventKind.RACE ? app.myono.model.SportType.RUNNING : null);
            races.add(race);
            return race;
        }

        /**
         * Il risultato già salvato di una gara: un finto, perché l'entità non ha un costruttore pubblico
         * (la riga la crea {@code claim}); la prova guarda su di lui quello che il servizio riscrive.
         */
        public app.myono.model.AthleteResult resultOf(app.myono.model.AthleteEvent race, Integer seconds,
                java.math.BigDecimal metres) {
            app.myono.model.AthleteResult saved = result(race.getId(), seconds, metres);
            resultOf.put(race.getId(), saved);
            return saved;
        }

        /** Lo stesso, con la frequenza e il dislivello. */
        public app.myono.model.AthleteResult resultOf(app.myono.model.AthleteEvent race, Integer seconds,
                java.math.BigDecimal metres, Short heartRate, java.math.BigDecimal climb) {
            app.myono.model.AthleteResult saved = resultOf(race, seconds, metres);
            when(saved.getAverageHeartRate()).thenReturn(heartRate);
            when(saved.getElevationMetres()).thenReturn(climb);
            return saved;
        }

        /** Il risultato di questa gara, come il repository lo ha adesso. */
        public app.myono.model.AthleteResult resultOf(app.myono.model.AthleteEvent race) {
            return resultOf.get(race.getId());
        }

        private static app.myono.model.AthleteResult result(UUID event, Integer seconds,
                java.math.BigDecimal metres) {
            app.myono.model.AthleteResult saved = mock(app.myono.model.AthleteResult.class);
            when(saved.getEventId()).thenReturn(event);
            when(saved.getDurationSeconds()).thenReturn(seconds);
            when(saved.getDistanceMetres()).thenReturn(metres);
            return saved;
        }

        public app.myono.model.AthleteInjury injury(String name, int daysAgo, Integer healedDaysAgo) {
            app.myono.model.AthleteInjury hurt = new app.myono.model.AthleteInjury(ATHLETE, name,
                    TODAY.minusDays(daysAgo), null);
            if (healedDaysAgo != null) {
                hurt.resolvedOn(TODAY.minusDays(healedDaysAgo));
            }
            injuries.add(hurt);
            return hurt;
        }

        /** Un record scritto a mano. */
        public app.myono.model.AthleteRecord written(app.myono.model.RecordArea area, String label,
                String value) {
            app.myono.model.AthleteRecord row = new app.myono.model.AthleteRecord(ATHLETE, area, label,
                    new java.math.BigDecimal(value), null);
            written.add(row);
            return row;
        }

        /** Un massimale rilevato dalle serie spuntate. */
        public void lifted(String exercise, String kg, int daysAgo) {
            lifted.add(new app.myono.dto.GymRecord(exercise, new java.math.BigDecimal(kg), TODAY.minusDays(daysAgo),
                    null));
        }

        /** Un massimale rilevato da un esercizio collegato al catalogo. */
        public void lifted(String exercise, String catalogId, String kg, int daysAgo) {
            lifted.add(new app.myono.dto.GymRecord(exercise, new java.math.BigDecimal(kg), TODAY.minusDays(daysAgo),
                    catalogId));
        }

        public void noMoreLifts() {
            lifted.clear();
        }

        public BodyPages.Answer get(String path, Map<String, Object> flash, String... params) {
            // In italiano, come la pagina che render() disegna: i nomi dei dolori li scrive Java nella lingua della
            // richiesta (06/10), e una richiesta senza lingua li scriveva in inglese in una pagina italiana.
            AbstractMockHttpServletRequestBuilder<?> get = MockMvcRequestBuilders.get(path).locale(java.util.Locale.ITALIAN);
            if (!flash.isEmpty()) {
                get = get.flashAttrs(new HashMap<>(flash));
            }
            for (int i = 0; i + 1 < params.length; i += 2) {
                get = get.param(params[i], params[i + 1]);
            }
            return BodyPages.perform(mvc, get);
        }

        public BodyPages.Answer get(String path, String... params) {
            return get(path, Map.of(), params);
        }

        /** Un modulo, con i campi dati a coppie; un nome ripetuto parte due volte, come dal browser. */
        public BodyPages.Answer post(String path, String... fields) {
            AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(path);
            for (int i = 0; i + 1 < fields.length; i += 2) {
                post = post.param(fields[i], fields[i + 1]);
            }
            return BodyPages.perform(mvc, post);
        }

        /** Un modulo come lo manda il browser: i campi presi dalla pagina resa ({@link Form}). */
        public BodyPages.Answer post(Form form) {
            AbstractMockHttpServletRequestBuilder<?> post = MockMvcRequestBuilders.post(form.action());
            for (Map.Entry<String, String> field : form.sent()) {
                post = post.param(field.getKey(), field.getValue());
            }
            return BodyPages.perform(mvc, post);
        }

        /** Dove porta un redirect, con il suo flash: la pagina che il browser apre subito dopo. */
        public BodyPages.Answer follow(BodyPages.Answer redirect) {
            if (redirect.redirect() == null) {
                throw new IllegalStateException("nessun redirect: " + redirect.status());
            }
            String target = redirect.redirect().replaceFirst("#.*$", "");
            String path = target.contains("?") ? target.substring(0, target.indexOf('?')) : target;
            List<String> params = new java.util.ArrayList<>();
            if (target.contains("?")) {
                for (String pair : target.substring(target.indexOf('?') + 1).split("&")) {
                    String[] kv = pair.split("=", 2);
                    params.add(java.net.URLDecoder.decode(kv[0], java.nio.charset.StandardCharsets.UTF_8));
                    params.add(kv.length > 1 ? java.net.URLDecoder.decode(kv[1], java.nio.charset.StandardCharsets.UTF_8) : "");
                }
            }
            return get(path, redirect.flash(), params.toArray(String[]::new));
        }

        /** Il {@code <main>} della pagina di questa risposta. */
        public String render(BodyPages.Answer page) {
            if (page.view() == null || page.view().startsWith("redirect:")) {
                throw new IllegalStateException("non e' una pagina: " + page.view() + " " + page.redirect());
            }
            Map<String, Object> model = new HashMap<>(page.model());
            model.putIfAbsent("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
            return TemplatePages.main(page.view(), model);
        }
    }

    /**
     * Un {@code <form>} di una pagina resa, come lo manda il browser: ogni {@code input} (anche nascosto,
     * anche vuoto; le caselle e i radio solo se spuntati), la voce scelta di ogni {@code select} (o la
     * prima), ogni {@code textarea}. Un nome che compare due volte parte due volte - è così che il «+»
     * dei record mandava {@code value} due volte, e Spring li univa con la virgola (taglio 8, E1).
     */
    public record Form(String action, List<Field> fields) {

        /** Un campo: il nome con cui parte, l'id con cui la pagina lo chiama (o null), il valore. */
        public record Field(String name, String id, String value) {
        }

        private static final java.util.regex.Pattern INPUT = java.util.regex.Pattern.compile("<input\\b[^>]*>");
        private static final java.util.regex.Pattern SELECT =
                java.util.regex.Pattern.compile("(?s)<select\\b[^>]*>.*?</select>");
        private static final java.util.regex.Pattern OPTION =
                java.util.regex.Pattern.compile("<option\\b[^>]*>");
        private static final java.util.regex.Pattern TEXTAREA =
                java.util.regex.Pattern.compile("(?s)<textarea\\b([^>]*)>(.*?)</textarea>");

        /** Il modulo che contiene questo pezzo di testo, nella pagina resa. */
        public static Form around(String page, String marker) {
            int at = page.indexOf(marker);
            if (at < 0) {
                throw new IllegalStateException("non c'e' " + marker);
            }
            return parse(TemplatePages.whole(page, page.lastIndexOf("<form", at)));
        }

        /** Ogni modulo della pagina resa, nell'ordine. */
        public static List<Form> all(String page) {
            List<Form> forms = new java.util.ArrayList<>();
            java.util.regex.Matcher start = java.util.regex.Pattern.compile("<form\\b").matcher(page);
            while (start.find()) {
                forms.add(parse(TemplatePages.whole(page, start.start())));
            }
            return forms;
        }

        private static Form parse(String form) {
            String action = attribute(form.substring(0, form.indexOf('>') + 1), "action");
            // Nell'ordine del documento: input, select e textarea si leggono per posizione.
            java.util.TreeMap<Integer, Field> found = new java.util.TreeMap<>();
            java.util.regex.Matcher input = INPUT.matcher(form);
            while (input.find()) {
                String tag = input.group();
                String name = attribute(tag, "name");
                String type = attribute(tag, "type");
                if (name == null || tag.contains(" disabled") || "submit".equals(type)) {
                    continue;
                }
                boolean choice = "checkbox".equals(type) || "radio".equals(type);
                if (choice && !tag.contains(" checked")) {
                    continue;
                }
                String value = attribute(tag, "value");
                found.put(input.start(), new Field(name, attribute(tag, "id"),
                        value == null ? (choice ? "on" : "") : value));
            }
            java.util.regex.Matcher select = SELECT.matcher(form);
            while (select.find()) {
                String open = select.group().substring(0, select.group().indexOf('>') + 1);
                String name = attribute(open, "name");
                if (name == null) {
                    continue;
                }
                String chosen = null;
                java.util.regex.Matcher option = OPTION.matcher(select.group());
                while (option.find()) {
                    String value = attribute(option.group(), "value");
                    boolean selected = option.group().contains(" selected");
                    if (chosen == null || selected) {
                        chosen = value == null ? "" : value;
                    }
                    if (selected) {
                        break;
                    }
                }
                found.put(select.start(), new Field(name, attribute(open, "id"), chosen == null ? "" : chosen));
            }
            java.util.regex.Matcher area = TEXTAREA.matcher(form);
            while (area.find()) {
                String open = "<t " + area.group(1) + ">";
                String name = attribute(open, "name");
                if (name != null) {
                    found.put(area.start(), new Field(name, attribute(open, "id"), unescape(area.group(2))));
                }
            }
            return new Form(action, List.copyOf(found.values()));
        }

        /** Lo stesso modulo con il primo campo di questo nome scritto. */
        public Form typing(String name, String value) {
            return change(field -> field.name().equals(name), value, name);
        }

        /** Lo stesso modulo con il campo di questo id scritto: il campo che il dito tocca, qualunque nome abbia. */
        public Form typingInto(String id, String value) {
            return change(field -> id.equals(field.id()), value, "#" + id);
        }

        private Form change(java.util.function.Predicate<Field> which, String value, String said) {
            List<Field> changed = new java.util.ArrayList<>();
            boolean seen = false;
            for (Field field : fields) {
                if (!seen && which.test(field)) {
                    changed.add(new Field(field.name(), field.id(), value));
                    seen = true;
                } else {
                    changed.add(field);
                }
            }
            if (!seen) {
                throw new IllegalStateException("il modulo non ha il campo " + said + ": " + names());
            }
            return new Form(action, changed);
        }

        /** I campi come partono: nome e valore. */
        public List<Map.Entry<String, String>> sent() {
            return fields.stream().map(field -> Map.entry(field.name(), field.value())).toList();
        }

        public List<String> names() {
            return fields.stream().map(Field::name).toList();
        }

        static String attribute(String tag, String name) {
            java.util.regex.Matcher found = java.util.regex.Pattern
                    .compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
            return found.find() ? unescape(found.group(1)) : null;
        }

        private static String unescape(String text) {
            return text == null ? null : text.replace("&amp;", "&").replace("&quot;", "\"")
                    .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
        }
    }
}
