package app.myono.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.BlockFields;
import app.myono.dto.CatalogWorkout;
import app.myono.dto.PlanBlocksForm;
import app.myono.model.Sex;
import app.myono.model.SkillLevel;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock.Kind;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;

/**
 * <b>Le schede che propone Myono, scritte da Java</b> (DA-FARE §37 L6, decisione 11 dell'08/10): modelli fissi - il
 * lento, le ripetute, la soglia, il lungo, il fartlek, le vasche, la simulazione Hyrox - con i passi dell'atleta. Costo zero di
 * modello: «prima Java, poi il modello» ({@code src/main/java/app/myono/service/CLAUDE.md}). La foto di una scheda di
 * corsa e il modello che sceglie fra candidati sono dopo.
 *
 * <p><b>I passi sono quelli dei piani di Myono</b>: il chilometro secco dichiarato dall'atleta (la domanda della
 * configurazione, {@code AthleteDiscipline.Level.paceOneKm}), 5:00 se non l'ha detto, e gli stessi scarti che usa
 * {@link PlanWriter} per le sue sedute ({@link PlanWriter#EASY_OFFSET} e i fratelli): una regola in un posto.
 *
 * <p><b>I modelli di Hyrox vengono dal catalogo degli allenamenti</b> ({@link WorkoutCatalog}, 24/11, DA-FARE §108): la
 * simulazione e «Corsa e wall ball» erano scritti qui, con le stazioni senza metri; ora sono due allenamenti del catalogo,
 * nella versione del livello dell'atleta ({@link PlanWriter#hyroxLevel}), con la corsa al suo passo di gara e il peso di
 * gara in chili per il suo sesso ({@link WorkoutBlocks}).
 *
 * <p><b>Il modello riempie la pagina e non salva niente</b>: «Nuova scheda» si apre con i blocchi gia' scritti, e la
 * scheda nasce quando l'atleta preme «Salva la scheda» - si corregge prima, come la proposta della palestra.
 */
@Service
public class ScheduleTemplates {

    /** Il chilometro secco di chi non l'ha detto né si ricava ({@link #flatPaceOf}): lo stesso ripiego di {@code PlanCalendar.specOf}. */
    static final int PACE_IF_UNSAID = 300;
    /** I cento metri in vasca di chi non l'ha detto: quelli del piano ({@link PlanWriter#SWIM_PACE_IF_UNSAID}). */
    static final int SWIM_PACE_IF_UNSAID = PlanWriter.SWIM_PACE_IF_UNSAID;

    private final UserDisciplineRepository disciplines;
    private final org.springframework.context.MessageSource messages;
    private final WorkoutCatalog workouts;
    private final WorkoutBlocks blocks;
    private final UserAccountRepository accounts;

    public ScheduleTemplates(UserDisciplineRepository disciplines, org.springframework.context.MessageSource messages,
            WorkoutCatalog workouts, WorkoutBlocks blocks, UserAccountRepository accounts) {
        this.accounts = accounts;
        this.disciplines = disciplines;
        this.messages = messages;
        this.workouts = workouts;
        this.blocks = blocks;
    }

    /**
     * Un modello: la sua chiave (nell'indirizzo e nei messaggi), lo sport, e per quelli che vengono dal catalogo degli
     * allenamenti l'id dell'allenamento.
     */
    public enum Template {
        RUN_EASY(SportType.RUNNING), RUN_INTERVALS(SportType.RUNNING), RUN_THRESHOLD(SportType.RUNNING),
        RUN_LONG(SportType.RUNNING), RUN_PROGRESSIVE(SportType.RUNNING), RUN_FARTLEK(SportType.RUNNING),
        TRAIL_EASY(SportType.TRAIL), TRAIL_LONG(SportType.TRAIL),
        WALK_BRISK(SportType.WALKING), HIKE_LONG(SportType.HIKING),
        SWIM_EASY(SportType.SWIMMING), SWIM_PACE(SportType.SWIMMING), SWIM_LONG(SportType.SWIMMING),
        HYROX_SIMULATION(SportType.HYROX, "hyrox_full_simulation"),
        HYROX_STATIONS(SportType.HYROX, "hyrox_run_wall_balls"),
        CROSSFIT_AMRAP(SportType.CROSSFIT, "cf_amrap_pull_push_squat"),
        CROSSFIT_FOR_TIME(SportType.CROSSFIT, "cf_thruster_pull_up_21_15_9"),
        CROSSFIT_EMOM(SportType.CROSSFIT, "cf_emom_swing_burpee");

        private final SportType sport;
        private final String workout;

        Template(SportType sport) {
            this(sport, null);
        }

        Template(SportType sport, String workout) {
            this.sport = sport;
            this.workout = workout;
        }

        /** L'id dell'allenamento del catalogo da cui viene, o null per un modello scritto qui. */
        String workout() {
            return workout;
        }

        public SportType sport() {
            return sport;
        }

        /** La chiave dell'indirizzo, minuscola: {@code run_intervals}. */
        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static List<Template> of(SportType sport) {
            return Arrays.stream(values()).filter(template -> template.sport == sport).toList();
        }
    }

    /** Il modello di questo sport con questa chiave, o null: una chiave sconosciuta e' nessun modello. */
    public static Template find(SportType sport, String id) {
        return Template.of(sport).stream().filter(template -> template.id().equals(id)).findFirst().orElse(null);
    }

    /**
     * La scheda del modello, scritta come la pagina la legge: il nome e i blocchi con i passi dell'atleta. Le righe non
     * hanno id: la scheda nasce al salvataggio ({@code TrainingPlanService.createBlocks}).
     *
     * @param locale la lingua della pagina, per il nome della scheda ({@code plan.template.*})
     */
    public PlanBlocksForm fill(UUID userId, Template template, java.util.Locale locale) {
        String name = messages.getMessage("plan.template." + template.id(), null, template.id(), locale);
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName(name);
        form.setSport(template.sport().id());
        if (template.workout() != null) {
            CatalogWorkout workout = workouts.find(template.workout())
                    .orElseThrow(() -> new IllegalStateException("allenamenti: manca " + template.workout()));
            form.setBlocks(fromTheCatalog(disciplines.findFor(userId), template.sport(), workout,
                    accounts.findById(userId).map(UserAccount::getSex).orElse(null), locale));
            return form;
        }
        Integer declared = flatPaceOf(disciplines.findFor(userId));
        int flat = declared != null ? declared : PACE_IF_UNSAID;
        int swim = swimPaceOf(userId);
        List<PlanBlocksForm.BlockRow> rows = new ArrayList<>();
        switch (template) {
            case RUN_EASY, TRAIL_EASY -> {
                rows.add(row(Kind.WORK, 1, 8000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_INTERVALS -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 6, 1000, null, km(flat + PlanWriter.INTERVALS_OFFSET), 90, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_THRESHOLD -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 3, null, 600, km(flat + PlanWriter.THRESHOLD_OFFSET), 60, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case RUN_LONG, TRAIL_LONG -> {
                rows.add(row(Kind.WORK, 1, 16000, null, km(flat + PlanWriter.LONG_OFFSET), null, null));
            }
            case RUN_PROGRESSIVE -> {
                rows.add(row(Kind.WORK, 1, 4000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 1, 3000, null, km(flat + PlanWriter.PROGRESSIVE_END_OFFSET), null, null));
                rows.add(row(Kind.COOLDOWN, 1, 1000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            // Il fartlek (Luca, 09/10: «Come metodo di allenamento corsa metti anche fartlek»): a tempo e non a
            // distanza, perche' il gioco di velocita' si corre a sensazione e non su un chilometro misurato. Otto tratti
            // svelti da due minuti al passo della soglia, due minuti di corsa lenta fra uno e l'altro. I numeri sono da
            // rivedere con Davide, come quelli degli altri modelli.
            case RUN_FARTLEK -> {
                rows.add(row(Kind.WARMUP, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
                rows.add(row(Kind.WORK, 8, null, 120, km(flat + PlanWriter.THRESHOLD_OFFSET), 120, null));
                rows.add(row(Kind.COOLDOWN, 1, 2000, null, km(flat + PlanWriter.EASY_OFFSET), null, null));
            }
            case WALK_BRISK -> {
                rows.add(row(Kind.WARMUP, 1, null, 600, null, null, null));
                rows.add(row(Kind.WORK, 5, null, 300, "Z3", 120, null));
            }
            case HIKE_LONG -> {
                rows.add(row(Kind.WORK, 1, 12000, null, "Z2", null, null));
            }
            case SWIM_EASY -> {
                rows.add(row(Kind.WARMUP, 1, 200, null, null, null, null));
                rows.add(row(Kind.WORK, 1, 1000, null, hundred(swim + PlanWriter.SWIM_EASY_OFFSET), null, null));
                rows.add(row(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_PACE -> {
                rows.add(row(Kind.WARMUP, 1, 300, null, null, null, null));
                rows.add(row(Kind.WORK, 10, 100, null, hundred(swim + PlanWriter.SWIM_PACE_OFFSET), 20, null));
                rows.add(row(Kind.COOLDOWN, 1, 200, null, null, null, null));
            }
            case SWIM_LONG -> {
                rows.add(row(Kind.WORK, 1, 2000, null, hundred(swim + PlanWriter.SWIM_LONG_OFFSET), null, null));
            }
            // I modelli di Hyrox e di CrossFit sono usciti sopra: vengono dal catalogo degli allenamenti.
            case HYROX_SIMULATION, HYROX_STATIONS, CROSSFIT_AMRAP, CROSSFIT_FOR_TIME, CROSSFIT_EMOM -> { }
        }
        form.setBlocks(rows);
        return form;
    }

    /**
     * Il nome dell'esercizio del catalogo che un blocco nomina (V251), nella lingua della pagina, o null: quello che la
     * pagina della scheda scrive nel campo «Esercizio», e che il salvataggio riconosce.
     */
    public String exerciseName(String catalogId, java.util.Locale locale) {
        return blocks.exerciseName(catalogId, locale);
    }

    /**
     * Un allenamento del catalogo scritto come la scheda di questo atleta in {@code sport}, col nome dell'allenamento:
     * quello che il piano salva per una sua seduta ({@link CatalogCards}; DA-FARE §108, lotto 4). Le discipline e il sesso
     * li ha già letti chi chiama, una volta per tutte le schede di un piano.
     */
    public PlanBlocksForm written(List<AthleteDiscipline> mine, Sex sex, SportType sport, CatalogWorkout workout,
            java.util.Locale locale) {
        PlanBlocksForm form = new PlanBlocksForm();
        form.setName("en".equals(locale.getLanguage()) ? workout.nameEn() : workout.nameIt());
        form.setSport(sport.id());
        form.setBlocks(fromTheCatalog(mine, sport, workout, sex, locale));
        return form;
    }

    /**
     * Che allenamento chiede chi preme «Me lo scrive Myono» in «Nuovo WOD» o «Nuovo circuito» (25/11, Luca: «Abbiamo messo
     * apposta nuovi esercizi per creare WOD e Hyrox e CrossFit, perché è ancora così?», poi «Sì, fallo»): lo stimolo del
     * catalogo, e per l'Hyrox la simulazione a parte, che a «ritmo gara» non si chiede per sbaglio. Java sceglie
     * l'allenamento ({@link #pickFor}), il modello non entra: niente costa e niente si conta.
     */
    public enum Pick {
        RACE_PACE, SIMULATION, THRESHOLD, STRENGTH_ENDURANCE, AEROBIC;

        /** La parola dell'indirizzo e dei messaggi, minuscola: {@code race_pace}. */
        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** La scelta dell'indirizzo, o vuoto: una parola sconosciuta, o nessuna, non è una scelta. */
        public static java.util.Optional<Pick> of(String id) {
            return Arrays.stream(values()).filter(pick -> pick.id().equals(id)).findFirst();
        }

        /** Se un allenamento risponde a questa scelta. */
        boolean takes(CatalogWorkout workout) {
            boolean simulation = workout.format() == CatalogWorkout.Format.SIMULATION;
            return switch (this) {
                case SIMULATION -> simulation;
                case RACE_PACE -> !simulation && workout.stimulus() == CatalogWorkout.Stimulus.RACE_PACE;
                case THRESHOLD -> workout.stimulus() == CatalogWorkout.Stimulus.THRESHOLD;
                case STRENGTH_ENDURANCE -> workout.stimulus() == CatalogWorkout.Stimulus.STRENGTH_ENDURANCE;
                case AEROBIC -> workout.stimulus() == CatalogWorkout.Stimulus.AEROBIC;
            };
        }
    }

    /**
     * Un allenamento scelto da Myono, e se ce n'è un altro per la stessa scelta («Un altro»). La scheda la scrive
     * {@link #writtenFor}: il modulo cambia, e un record non lo tiene.
     */
    public record Picked(CatalogWorkout workout, boolean another) {
    }

    /** L'allenamento scritto come la scheda di questo atleta: il suo livello, i suoi passi, i chili del suo sesso. */
    public PlanBlocksForm writtenFor(UUID userId, SportType sport, CatalogWorkout workout, java.util.Locale locale) {
        Sex sex = accounts.findById(userId).map(UserAccount::getSex).orElse(null);
        return written(disciplines.findFor(userId), sex, sport, workout, locale);
    }

    /**
     * Le scelte che questo atleta ha in {@code sport}: quelle con almeno un allenamento che si fa dove si allena. Vuoto per
     * uno sport senza allenamenti nel catalogo (la corsa, il nuoto, l'OCR fino al lotto 3): lì la carta resta «A breve».
     */
    public List<Pick> picksFor(UUID userId, SportType sport) {
        List<CatalogWorkout> fit = fitting(userId, sport);
        return Arrays.stream(Pick.values()).filter(pick -> fit.stream().anyMatch(pick::takes)).toList();
    }

    /**
     * L'allenamento di questa scelta per questo atleta, fra quelli che si fanno dove si allena ({@link CatalogSessions.Where},
     * la regola del piano). Il primo, o quello dopo {@code after} nell'ordine del catalogo, e dopo l'ultimo si ricomincia:
     * «Un altro» li fa girare tutti. Vuoto se la scelta non ne ha.
     *
     * @param after l'id dell'allenamento mostrato prima, o null
     */
    public java.util.Optional<Picked> pickFor(UUID userId, SportType sport, Pick pick, String after) {
        List<CatalogWorkout> fit = fitting(userId, sport).stream().filter(pick::takes).toList();
        if (fit.isEmpty()) {
            return java.util.Optional.empty();
        }
        int at = 0;
        for (int i = 0; i < fit.size(); i++) {
            if (fit.get(i).id().equals(after)) {
                at = (i + 1) % fit.size();
            }
        }
        return java.util.Optional.of(new Picked(fit.get(at), fit.size() > 1));
    }

    /** Gli allenamenti di {@code sport} che l'atleta può fare dove si allena, nell'ordine del catalogo. */
    private List<CatalogWorkout> fitting(UUID userId, SportType sport) {
        if (sport == null) {
            return List.of();
        }
        CatalogSessions.Where where = CatalogSessions.Where.at(
                accounts.findById(userId).map(UserAccount::getTrainingPlace).orElse(null), workouts);
        return workouts.all().stream()
                .filter(one -> one.sports().contains(sport))
                .filter(one -> (!one.standIn() || where.standIns()) && where.fits().test(one))
                .toList();
    }

    /**
     * Il livello di un atleta in uno sport del catalogo. Di Hyrox viene dal tempo dichiarato
     * ({@link PlanWriter#hyroxLevel}); di CrossFit è quello detto in «Cosa alleni» (V190), e chi non l'ha detto prende la
     * versione di chi comincia - la scelta prudente, come per l'Hyrox senza un tempo: una scheda con le trazioni a chi non
     * ne fa è peggio di una troppo facile, che si cambia.
     */
    public static SkillLevel levelOf(List<AthleteDiscipline> mine, SportType sport) {
        AthleteDiscipline.Level declared = declared(mine, sport);
        return sport == SportType.HYROX
                ? PlanWriter.hyroxLevel(declared.hyroxFull(), declared.hyroxHalf(), declared.yearsTraining())
                : declared.skill() != null ? declared.skill() : SkillLevel.BEGINNER;
    }

    /**
     * Il chilometro secco dell'atleta, in secondi, o null se non si sa: quello detto per la corsa, o ricavato dal suo passo
     * sui 5 km ({@link AthleteDiscipline.Level#flatKilometre}, 26/11); altrimenti, per chi ha
     * detto il tempo di Hyrox ma non il passo di corsa, la corsa di gara meno lo scarto dei piani
     * ({@link PlanWriter#HYROX_RUN_OVER_FLAT}). Una regola sola per il piano ({@code PlanCalendar.specOf}), per i modelli e
     * per le schede del catalogo (lotto 4, 24/11): prima chi non aveva detto il passo aveva il ripiego di 5:00 ovunque, e
     * a chi corre l'Hyrox a 4:30 la soglia e le ripetute uscivano più lente del passo di gara.
     */
    public static Integer flatPaceOf(List<AthleteDiscipline> mine) {
        // Il km secco detto, o ricavato dai 5 km con Riegel (26/11, Luca: «basandosi sul chilometro secco o i 5 km»).
        Integer running = mine.stream()
                .filter(row -> row.sport() == SportType.RUNNING && row.level() != null && row.level().flatKilometre() != null)
                .map(row -> row.level().flatKilometre()).filter(pace -> pace > 0).findFirst().orElse(null);
        if (running != null) {
            return running;
        }
        AthleteDiscipline.Level hyrox = declared(mine, SportType.HYROX);
        Integer race = PlanWriter.hyroxRunPace(hyrox.hyroxFull(), hyrox.hyroxHalf());
        return race == null ? null : race - PlanWriter.HYROX_RUN_OVER_FLAT;
    }

    private static AthleteDiscipline.Level declared(List<AthleteDiscipline> mine, SportType sport) {
        return mine.stream().filter(row -> row.sport() == sport && row.level() != null)
                .map(AthleteDiscipline::level).findFirst().orElse(AthleteDiscipline.Level.NOTHING_DECLARED);
    }

    /**
     * I blocchi di un allenamento del catalogo per questo atleta: la versione del suo livello ({@link #levelOf}), i passi
     * di corsa dai suoi numeri e dagli scarti dei piani, e i chili del suo sesso.
     *
     * <p><b>La corsa di gara</b> è quella dell'Hyrox: dal tempo dichiarato, o il chilometro secco più
     * {@link PlanWriter#HYROX_RUN_OVER_FLAT}. Un allenamento di CrossFit non la usa ({@link WorkoutCatalog}).
     *
     * <p>Il chilometro secco è quello di {@link #flatPaceOf}, lo stesso del piano.
     */
    private List<PlanBlocksForm.BlockRow> fromTheCatalog(List<AthleteDiscipline> mine, SportType sport,
            CatalogWorkout workout, Sex sex, java.util.Locale locale) {
        AthleteDiscipline.Level hyrox = declared(mine, SportType.HYROX);
        Integer race = PlanWriter.hyroxRunPace(hyrox.hyroxFull(), hyrox.hyroxHalf());
        Integer declared = flatPaceOf(mine);
        int flat = declared != null ? declared : PACE_IF_UNSAID;
        return blocks.rows(workout.versions().get(levelOf(mine, sport)),
                new WorkoutBlocks.Paces(flat + PlanWriter.EASY_OFFSET,
                        race != null ? race : flat + PlanWriter.HYROX_RUN_OVER_FLAT,
                        flat + PlanWriter.THRESHOLD_OFFSET, flat + PlanWriter.INTERVALS_OFFSET),
                sex, locale, sport);
    }

    /**
     * Il passo del nuoto sui 100 m: quello dichiarato in «Cosa alleni» (V190, 31/10), o per una riga scritta prima il passo sul
     * km di allora diviso dieci, o il ripiego. Leggeva solo il secondo, vuoto per chi ha salvato il nuoto dopo il 31/10: i
     * modelli davano a tutti 2:00 (03/11, trovato rileggendo).
     */
    private int swimPaceOf(UUID userId) {
        return disciplines.findFor(userId).stream()
                .filter(row -> row.sport() == SportType.SWIMMING && row.level() != null)
                .map(row -> row.level().paceHundredM() != null ? row.level().paceHundredM()
                        : row.level().paceOneKm() != null ? Integer.valueOf(row.level().paceOneKm() / 10) : null)
                .filter(pace -> pace != null && pace > 0)
                .findFirst().orElse(SWIM_PACE_IF_UNSAID);
    }

    /** Un blocco del modello: {@code repeats} serie uguali, i metri o i secondi di ognuna, il recupero fra l'una e l'altra. */
    private static PlanBlocksForm.BlockRow row(Kind kind, int repeats, Integer metres, Integer seconds, String target,
            Integer recoveryS, String station) {
        return PlanBlocksForm.BlockRow.uniform(kind, repeats, metres, seconds, target, recoveryS, station);
    }

    /** «4:38/km». */
    static String km(int secondsPerKm) {
        return BlockFields.clock(secondsPerKm) + "/km";
    }

    /** «1:55/100m». */
    static String hundred(int secondsPerHundred) {
        return BlockFields.clock(Math.max(45, secondsPerHundred)) + "/100m";
    }
}
