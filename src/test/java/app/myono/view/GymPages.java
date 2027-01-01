package app.myono.view;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.PhotoIntake;
import app.myono.controller.PhotoUploadLimit;
import app.myono.controller.TrainingPlanController;
import app.myono.dto.AthleteIntake;
import app.myono.dto.GymBuilderPage;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanSetView;
import app.myono.dto.TrainingPlanView;
import app.myono.model.Role;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GymBuilder;
import app.myono.service.ScheduleVisionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WorkoutSessionService;

/**
 * Le schede rese davvero, per le prove del taglio 4a (26/09): {@code /plans}, {@code /plans/new},
 * {@code /plans/{id}} e la risposta HTMX del costruttore.
 *
 * <p><b>Il modello lo scrive il controller vero</b>, costruito qui con i servizi finti: una prova che
 * rende un modello scritto a mano resta verde il giorno in cui il controller si dimentica
 * {@code writeAvailable} o {@code scanAvailable}, e la pagina vera perde una carta (critica del
 * server al piano, E11; la lezione di {@code TheHomeBannersAreLitTest}). Le schede sono dati di
 * prova: «Forza A — spinta» con cinque esercizi e quindici serie, un nome di ventidue lettere, una
 * scheda vuota; e una scheda letta con le serie scritte come le scrivevano i dati di prova del mock -
 * posizioni da 0, un buco, i carichi a due decimali come li restituisce la colonna.
 */
public final class GymPages {

    public static final UUID ATHLETE = UUID.randomUUID();

    private GymPages() {
    }

    /** Il controller vero, con i servizi finti che una prova può ancora istruire. */
    public static final class Server {
        public final TrainingPlanService plans = mock(TrainingPlanService.class);
        public final WorkoutSessionService sessions = mock(WorkoutSessionService.class);
        public final ScheduleVisionService vision = mock(ScheduleVisionService.class);
        public final UserService users = mock(UserService.class);
        public final PhotoUploadLimit photoLimit = mock(PhotoUploadLimit.class);
        public final PhotoIntake intake = mock(PhotoIntake.class);
        public final GymBuilder builder = mock(GymBuilder.class);
        public final app.myono.service.ScheduleTemplates templates = mock(app.myono.service.ScheduleTemplates.class);
        /** Il piano che prende le schede della creazione guidata (03/11): nessuno, finché una prova non ne dà uno. */
        public final app.myono.service.PlanBookService book = mock(app.myono.service.PlanBookService.class);
        /** Il Cestino (20/11): una scheda eliminata ci finisce. */
        public final app.myono.service.TrashService trash = mock(app.myono.service.TrashService.class);
        public final TrainingPlanController controller;

        /** Con il modello e la lettura delle foto accesi: le tre strade ci sono tutte. */
        public Server() {
            this(true, true);
        }

        public Server(boolean writeAvailable, boolean scanAvailable) {
            CurrentUserProvider current = mock(CurrentUserProvider.class);
            when(current.get()).thenReturn(new CurrentUser(ATHLETE, "a@b.c", "A", Role.USER));
            when(builder.isAvailable()).thenReturn(writeAvailable);
            when(vision.isAvailable()).thenReturn(scanAvailable);
            when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
            when(builder.page(eq(ATHLETE), any())).thenReturn(builderPage());
            controller = new TrainingPlanController(plans, sessions, vision, users, current,
                    photoLimit, intake, builder, templates, book, trash,
                app.myono.controller.GymWishesForTests.page(users), app.myono.controller.PlanPagesForTests.carousel());
        }

        /**
         * Il passo «Come» della palestra, {@code /plans/new?sport=STRENGTH}, con o senza {@code &strada=}: la creazione
         * guidata. Dal 24/10 {@code /plans/new} da solo porta a «Scegli la scheda» ({@link #withoutSport}).
         */
        public Map<String, Object> newPlan(String strada) {
            ExtendedModelMap model = new ExtendedModelMap();
            controller.newPlan(strada, app.myono.model.SportType.STRENGTH.id(), null, model);
            return new HashMap<>(model);
        }

        /** Lo stesso passo, arrivando con un flash: una foto letta (19/10) o un rifiuto. */
        public Map<String, Object> gymStepWith(Map<String, ?> flash) {
            ExtendedModelMap model = new ExtendedModelMap();
            model.addAllAttributes(flash);
            controller.newPlan(null, app.myono.model.SportType.STRENGTH.id(), null, model);
            return new HashMap<>(model);
        }

        /** {@code /plans/new} senza sport e senza strada. */
        public String withoutSport(Map<String, Object> into) {
            ExtendedModelMap model = new ExtendedModelMap();
            String view = controller.newPlan(null, model);
            into.putAll(model);
            return view;
        }

        /** {@code /plans/new/blocks?sport=&modello=}: l'indirizzo della mattina del 09/10, che rimanda al passo «Scheda». */
        public String newBlocks(String sport, String modello) {
            return controller.newBlocks(sport, modello);
        }

        /** {@code /plans/{id}}, con o senza {@code ?riordina=}. */
        public Map<String, Object> open(TrainingPlanView plan, String riordina) {
            return open(plan, riordina, Map.of());
        }

        /**
         * {@code /plans/{id}} dopo un redirect: gli attributi del flash, che Spring mette nel modello
         * prima di chiamare il controller.
         */
        public Map<String, Object> open(TrainingPlanView plan, String riordina, Map<String, Object> flash) {
            return open(plan, riordina, null, flash);
        }

        /** {@code /plans/{id}} di una scheda a blocchi (V149): la pagina {@code plan/blocks}, con il flash di un rifiuto. */
        public Map<String, Object> openBlocks(TrainingPlanView plan, Map<String, Object> flash) {
            return openBlocks(plan, flash, null);
        }

        /** La stessa scheda con {@code ?riordina=}: «1» apre «Riordina» sui blocchi. */
        public Map<String, Object> openBlocks(TrainingPlanView plan, Map<String, Object> flash, String riordina) {
            when(plans.find(ATHLETE, plan.id())).thenReturn(Optional.of(plan));
            ExtendedModelMap model = new ExtendedModelMap();
            model.addAllAttributes(flash);
            String view = controller.open(plan.id(), riordina, null, null, model);
            if (!"plan/blocks".equals(view)) {
                throw new IllegalStateException("la scheda a blocchi non si e' aperta: " + view);
            }
            return new HashMap<>(model);
        }

        /** {@code /plans/new?sport=}: il passo «Come» di quello sport. */
        public String newPlan(String sport, Map<String, Object> into) {
            return newPlan(sport, null, into);
        }

        /** {@code /plans/new?sport=&scrive=&dopo=}: «Me lo scrive Myono» di Hyrox e CrossFit (25/11). */
        public String newPlanPicked(String sport, String scrive, String dopo, Map<String, Object> into) {
            return newPlanPicked(sport, null, scrive, dopo, into);
        }

        /** Lo stesso, con un modello di Myono toccato dopo la scelta ({@code &modello=}). */
        public String newPlanPicked(String sport, String modello, String scrive, String dopo, Map<String, Object> into) {
            ExtendedModelMap model = new ExtendedModelMap();
            model.addAllAttributes(into);
            String view = controller.newPlan(null, sport, modello, scrive, dopo, model);
            into.putAll(model);
            return view;
        }

        /** {@code /plans/new?sport=&modello=}: il passo «Scheda» di uno sport a blocchi riempito da un modello di Myono. */
        public String newPlan(String sport, String modello, Map<String, Object> into) {
            ExtendedModelMap model = new ExtendedModelMap();
            // Il flash di un redirect (una foto letta, un rifiuto): Spring lo mette nel modello prima del controller.
            model.addAllAttributes(into);
            String view = controller.newPlan(null, sport, modello, model);
            into.putAll(model);
            return view;
        }

        /** {@code /plans/{id}} senza «Modifica»: la scheda in lettura (11/12). */
        public Map<String, Object> reading(TrainingPlanView plan) {
            when(plans.find(ATHLETE, plan.id())).thenReturn(Optional.of(plan));
            ExtendedModelMap model = new ExtendedModelMap();
            String view = controller.open(plan.id(), null, null, null, model);
            if (!"plan/index".equals(view)) {
                throw new IllegalStateException("la scheda non si e' aperta: " + view);
            }
            return new HashMap<>(model);
        }

        /** {@code /plans/{id}?sostituisci=}: il foglio «Sostituisci» di quell'esercizio, aperto dal server. */
        public Map<String, Object> replacing(TrainingPlanView plan, UUID exerciseId) {
            return open(plan, null, exerciseId, Map.of());
        }

        /** {@code /plans/{id}} without «Modifica»: the exercises read, as the card first opens. */
        public Map<String, Object> read(TrainingPlanView plan) {
            when(plans.find(ATHLETE, plan.id())).thenReturn(Optional.of(plan));
            ExtendedModelMap model = new ExtendedModelMap();
            String view = controller.open(plan.id(), null, null, null, model);
            if (!"plan/index".equals(view)) {
                throw new IllegalStateException("la scheda non si e' aperta: " + view);
            }
            return new HashMap<>(model);
        }

        private Map<String, Object> open(TrainingPlanView plan, String riordina, UUID sostituisci,
                Map<String, Object> flash) {
            when(plans.find(ATHLETE, plan.id())).thenReturn(Optional.of(plan));
            ExtendedModelMap model = new ExtendedModelMap();
            model.addAllAttributes(flash);
            // Gli esercizi aperti alla scrittura, come dopo «Modifica» (11/12): le prove dell'editor guardano quello.
            String view = controller.open(plan.id(), riordina, "1", sostituisci, model);
            if (!"plan/index".equals(view)) {
                throw new IllegalStateException("la scheda non si e' aperta: " + view);
            }
            return new HashMap<>(model);
        }
    }

    /**
     * La pagina del builder: tre volte a settimana già scelte, e cosa sa già Myono. Dal 14/10 i giorni non si spuntano, e dal
     * 28/11 li propone il coach che progetta le schede.
     */
    public static GymBuilderPage builderPage() {
        return new GymBuilderPage(3,
                new GymBuilderPage.Facts(34, new BigDecimal("78.4"), 2, List.of(SportType.RUNNING), 0, 3));
    }

    /** Una serie come la scrive la colonna: il carico con due decimali. */
    public static PlanSetView serie(int position, String reps, String kg, Integer rest) {
        return new PlanSetView(UUID.randomUUID(), (short) position, reps,
                kg == null ? null : new BigDecimal(kg), rest == null ? null : rest.shortValue());
    }

    /** Un esercizio con {@code sets} serie uguali, numerate da 1 come le scrive oggi il servizio. */
    public static PlanExerciseView esercizio(String name, int sets) {
        List<PlanSetView> rows = new ArrayList<>();
        for (int i = 1; i <= sets; i++) {
            rows.add(serie(i, "8", "60.00", 90));
        }
        return new PlanExerciseView(UUID.randomUUID(), name, null, rows, null);
    }

    public static TrainingPlanView scheda(String name, PlanExerciseView... exercises) {
        long sets = java.util.Arrays.stream(exercises).mapToLong(e -> e.sets().size()).sum();
        return new TrainingPlanView(UUID.randomUUID(), name, null, List.of(exercises), sets);
    }

    /** «Forza A — spinta»: cinque esercizi, quindici serie. */
    public static TrainingPlanView forzaA() {
        return scheda("Forza A — spinta", esercizio("Squat", 3), esercizio("Panca piana", 3),
                esercizio("Affondi con manubri", 3), esercizio("Military press", 3),
                esercizio("Plank", 3));
    }

    /** Un nome di ventidue lettere, che a 360 punti non sta intero accanto a «Esegui». */
    public static TrainingPlanView lunga() {
        return scheda("Spinta e trazioni lunga", esercizio("Trazioni", 4), esercizio("Rematore", 4));
    }

    public static TrainingPlanView vuota() {
        return scheda("Nuova scheda");
    }

    /**
     * Una scheda da leggere: le serie della panca alle posizioni 0-3, come le scrivevano i dati di
     * prova del mock (il servizio parte da 1), con i carichi «60.00» e «62.50»; quelle dello squat con
     * un buco (1 e 3, la seconda tolta senza salvare: {@code removeSet} non rinumera), un esercizio con
     * la nota e uno senza serie.
     */
    public static TrainingPlanView daLeggere() {
        PlanExerciseView panca = new PlanExerciseView(UUID.randomUUID(), "Panca piana",
                "Scapole addotte.", List.of(
                        serie(0, "8", "60.00", 90), serie(1, "8", "62.50", 90),
                        serie(2, "8", "62.50", 90), serie(3, "8", "62.50", 90)), null);
        PlanExerciseView squat = new PlanExerciseView(UUID.randomUUID(), "Squat", null, List.of(
                serie(1, "12", "102.50", 120), serie(3, "10", "17.5", null)), null);
        PlanExerciseView plank = new PlanExerciseView(UUID.randomUUID(), "Plank", null, List.of(), null);
        return new TrainingPlanView(UUID.randomUUID(), "Forza A — spinta", null,
                List.of(panca, squat, plank), 6);
    }

    /** La stessa scheda, scritta da Myono: con il perché. */
    public static TrainingPlanView diMyono() {
        TrainingPlanView plan = daLeggere();
        return new TrainingPlanView(plan.id(), plan.name(), "Spinta e gambe, per la base dell'Hyrox.",
                plan.exercises(), plan.totalSets());
    }

    public static String newPage(Map<String, Object> model) {
        return TemplatePages.main("plan/new", model);
    }

    public static String planPage(Map<String, Object> model) {
        return TemplatePages.main("plan/index", model);
    }
}
