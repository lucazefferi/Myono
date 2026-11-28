package app.myono.model;

import java.util.Arrays;
import java.util.List;

/**
 * What the athlete is training for.
 *
 * <p>A closed set, for the same reason {@link SportType} and {@link SupportedLanguage} are: the
 * value arrives from a form, and validating against a fixed vocabulary means an unexpected one can
 * only be ignored, never stored and never reflected back.
 *
 * <p>Separate from {@code SportType}. A discipline is what an athlete *does* — running, weights —
 * and drives which figures the dashboard can compute. A goal is what they are doing it *for*, and
 * two people who both tick "running" want different things from the coach if one is training for a
 * marathon and the other runs to clear their head. The distinction is what makes both worth asking.
 *
 * <p>The {@link Category} is not decoration: it groups the checkboxes on the page, and it is how the
 * dashboard decides which sections an athlete has any use for.
 */
public enum AthleteGoal {

    RUN_5K(Category.RUNNING),
    RUN_10K(Category.RUNNING),
    HALF_MARATHON(Category.RUNNING),
    MARATHON(Category.RUNNING),
    ULTRA_MARATHON(Category.RUNNING),
    FREE_RUNNING(Category.RUNNING),

    BODYBUILDING(Category.GYM),
    FUNCTIONAL(Category.GYM),
    AEROBIC(Category.GYM),
    /** Strength and endurance in the same week. The three below are the shapes it takes. */
    HYBRID(Category.GYM),
    /** Obstacle course racing: how many obstacles, over what distance, and of what kind. */
    OCR(Category.GYM, Detail.OBSTACLE_COURSE),
    CALISTHENICS(Category.GYM, Detail.FREE_TEXT),
    CROSSFIT(Category.GYM, Detail.FREE_TEXT),

    /** Its own category rather than a gym goal: the race is the training plan. */
    HYROX(Category.HYROX, Detail.FREE_TEXT),

    /**
     * Losing weight, and gaining it: two goals rather than one "target weight", because they are
     * different intentions and the coach should not have to infer which one from the arithmetic.
     *
     * <p>Both carry the number (and since 28/11 recomposition too), and so meet {@code WeightGuardrail} — which refuses a
     * target below a safe weight for the athlete's height. That refusal is the reason losing weight
     * is a first-class goal here rather than a free-text wish: a floor can only block a number the
     * application knows about.
     */
    WEIGHT_LOSS(Category.WEIGHT, Detail.TARGET_WEIGHT),
    WEIGHT_GAIN(Category.WEIGHT, Detail.TARGET_WEIGHT),

    /**
     * Restare dove si e'.
     *
     * <p>Chiesto insieme all'esclusivita': <i>"negli obiettivi nella sezione peso ci deve essere
     * l'opzione mantenimento"</i>. Fino a qui la sezione offriva solo di cambiare peso, e chi sta
     * bene com'e' non aveva niente da spuntare - il che per il coach non e' la stessa cosa che non
     * aver risposto. "Non voglio cambiare peso" e' un obiettivo, ed e' quello che dice a chi scrive
     * la dieta di puntare al pareggio invece che a un deficit.
     *
     * <p>Nessun numero attaccato: il peso a cui si punta e' quello di adesso, e chiederlo sarebbe far
     * battere all'atleta un dato che l'applicazione ha gia'. Con il mantenimento il peso target si azzera
     * anche accanto alla ricomposizione ({@code GoalsForm.wantsWeightTarget}).
     */
    WEIGHT_MAINTENANCE(Category.WEIGHT),

    /**
     * Meno grasso e più muscolo. Fino al 28/11 senza numero («a parità di peso»); da allora porta il peso target come
     * dimagrire e prendere peso (Davide: «Ricomposizione deve valere come obiettivo»): con lei spuntata e un numero scritto
     * l'ingresso rispondeva «non hai detto cosa vuoi farne», e il numero si perdeva. Resta fuori dalle direzioni
     * ({@link #weightDirections}): si spunta insieme a una di loro o da sola.
     */
    BODY_RECOMPOSITION(Category.WEIGHT, Detail.TARGET_WEIGHT);

    /**
     * I tre modi di volere qualcosa dal proprio peso, e sono uno solo per volta.
     *
     * <p>Dimagrire, prendere peso e mantenerlo sono tre istruzioni diverse sullo stesso numero: due
     * spuntate insieme non sono un obiettivo ambizioso, sono due direzioni opposte date a chi deve
     * scrivere una dieta.
     *
     * <p>La ricomposizione non e' fra queste ed e' deliberato: e' come cambia il corpo, meno grasso e
     * piu' muscolo, quindi sta bene con una qualsiasi delle tre o da sola; dal 28/11 porta anche il peso
     * target.
     */
    public static java.util.List<AthleteGoal> weightDirections() {
        return java.util.List.of(WEIGHT_LOSS, WEIGHT_GAIN, WEIGHT_MAINTENANCE);
    }

    /**
     * The three race goals: CrossFit, Hyrox and obstacle racing.
     *
     * <p>Each is a thing you train *for*, and each carries its own question (the WOD, the race, the obstacles and the
     * distance). Dal 03/10 sono anche discipline in {@link SportType} (Luca: <i>«rendile tutte discipline»</i>), e
     * sulla pagina l'obiettivo sta nella tendina della sua disciplina ({@link #discipline()}). Prima stavano qui
     * soltanto, perché nessun orologio registra un Hyrox - ed è ancora vero: le scrive l'atleta.
     *
     * <p>Ticking one means running and the gym, in the coach's eyes — see {@link #impliesRunningAndGym}.
     */
    public static java.util.List<AthleteGoal> ownDiscipline() {
        return java.util.List.of(CROSSFIT, HYROX, OCR);
    }

    /**
     * Whether ticking this goal is also a statement about what the athlete trains.
     *
     * <p>"CrossFit: coach deve prendere sia corsa che pesi", and for Hyrox and OCR the same when
     * nothing else says otherwise. Somebody who ticks Hyrox and declares no discipline is not
     * training for nothing — they run and they lift, and a coach that answered "you have declared no
     * disciplines" to a person training for Hyrox would be reading the form and not the athlete.
     */
    public boolean impliesRunningAndGym() {
        return ownDiscipline().contains(this);
    }

    /**
     * La disciplina sotto cui l'obiettivo si apre sulla pagina degli obiettivi, o null per il peso.
     *
     * <p>Dal 03/10 Hyrox, OCR e CrossFit sono discipline (Luca: <i>«rendile tutte discipline»</i>): il loro obiettivo -
     * il WOD, il tipo di gara, gli ostacoli e la distanza - sta nella tendina della loro disciplina, come la mezza
     * maratona sta sotto la corsa. Prima erano righe a parte accanto alle discipline, con la casella dell'obiettivo
     * che faceva da disciplina.
     */
    public SportType discipline() {
        return switch (this) {
            case HYROX -> SportType.HYROX;
            case OCR -> SportType.OCR;
            case CROSSFIT -> SportType.CROSSFIT;
            default -> switch (category) {
                case RUNNING -> SportType.RUNNING;
                case GYM -> SportType.STRENGTH;
                case HYROX -> SportType.HYROX;
                case WEIGHT -> null;
            };
        };
    }

    /** How the goals group, on the page and in the dashboard's decisions. */
    public enum Category {
        RUNNING, GYM, WEIGHT, HYROX;

        public String messageSuffix() {
            return name().toLowerCase();
        }
    }

    /**
     * What a goal needs beyond being ticked.
     *
     * <p>One value per goal rather than a flag per question. Three booleans on an enum is how the
     * fourth kind of detail arrives and finds two of them already true by accident; this way the
     * page renders exactly one thing beside a checkbox and the answer is always in one place.
     */
    public enum Detail {
        /** Nothing. Most goals are a yes or a no. */
        NONE,
        /** A weight in kilograms, which the guardrail then has an opinion about. */
        TARGET_WEIGHT,
        /** One line: the workout of the day, or the kind of race. */
        FREE_TEXT,
        /** How many obstacles, how far, and what kind of obstacles. */
        OBSTACLE_COURSE
    }

    private final Category category;
    private final Detail detail;

    AthleteGoal(Category category) {
        this(category, Detail.NONE);
    }

    AthleteGoal(Category category, Detail detail) {
        this.category = category;
        this.detail = detail;
    }

    /** What this goal asks for beyond the tick. */
    public Detail detail() {
        return detail;
    }

    public Category category() {
        return category;
    }

    /** The stored value, and the form value. Short enough for the column, stable enough to store. */
    public String id() {
        return name();
    }

    /**
     * L'icona accanto all'obiettivo, o {@code null} quando non ne ha una.
     *
     * <p><b>Chiesto cosi':</b> <i>"affianca tutte le icone alla disciplina nella sezione di selezione
     * delle attivita' che l'utente allena e obiettivi"</i>. Un elenco di sedici caselle di testo si
     * scorre leggendolo; con le sagome accanto si trova quella che si cerca senza leggere.
     *
     * <p>Dalla categoria e non da un elenco di sedici righe: corsa e palestra sono gia' divise cosi',
     * e una seconda divisione qui sarebbe libera di smettere di combaciare con la prima. Le eccezioni
     * sono due sole ed entrambe hanno una ragione: CrossFit e Hyrox sono gare a se' - si allenano in
     * palestra, ma dare loro il bilanciere le confonderebbe con la palestra e basta. CrossFit ha la
     * sua icona (la sbarra delle trazioni, 28/09), e Hyrox la sua (il kettlebell con il manubrio).
     *
     * <p>Il peso non aveva icona, di proposito: perdere o prendere peso non e' un attrezzo ne' un gesto, e l'unica sagoma
     * disponibile - una bilancia - direbbe "pesati". Dal 24/10 ne ha, nel mock A di «Obiettivi» che Luca ha scelto
     * («più mobile friendly»): non una bilancia ma la direzione - la freccia giu', quella su, la spunta del restare dove
     * si e'. La ricomposizione aveva la freccia del rialzo, lo stesso disegno della freccia su accanto a
     * «Prendere peso»; dal 24/10 (<i>«Si falle diverse»</i>) ha le due frecce affiancate, una giu' e una su.
     */
    public String iconName() {
        // CrossFit ha la sua dal 28/09: la persona alla sbarra delle trazioni, disegnata da Luca.
        if (this == CROSSFIT) {
            return "sport-crossfit";
        }
        // E calisthenics la sua (28/09): la figura sulle parallele. Era il bilanciere della palestra.
        if (this == CALISTHENICS) {
            return "goal-calisthenics";
        }
        // E l'aerobico la sua (28/09): la figura che salta sulla pedana.
        if (this == AEROBIC) {
            return "goal-aerobic";
        }
        // E l'OCR la sua (28/09): la figura che scavalca l'ostacolo.
        if (this == OCR) {
            return "sport-ocr";
        }
        // E l'ibrido la sua (28/09): nuoto, bici e corsa.
        if (this == HYBRID) {
            return "goal-hybrid";
        }
        if (this == HYROX) {
            return "sport-hyrox";
        }
        return switch (category) {
            case RUNNING -> "sport-running";
            case GYM -> "sport-strength";
            case HYROX -> "sport-hyrox";
            case WEIGHT -> switch (this) {
                case WEIGHT_LOSS -> "trend-down";
                case WEIGHT_GAIN -> "trend-up";
                case WEIGHT_MAINTENANCE -> "check";
                default -> "recomp";
            };
        };
    }

    /**
     * Message key suffix. Deriving the key from the value is what makes a label impossible to
     * forget: {@code AthleteGoalTest} walks every value and fails the build if either bundle is
     * missing one, which is the same guard {@code SportTypeTest} exists for after an athlete saw
     * {@code ??SPORT.WEIGHTTRAINING_IT??} where the name of their workout should have been.
     */
    public String messageSuffix() {
        return name().toLowerCase();
    }

    /** Whether this goal is meaningless without a number beside it. */
    public boolean needsTargetWeight() {
        return detail == Detail.TARGET_WEIGHT;
    }

    /** Whether the page shows a line of text beside the checkbox. */
    public boolean needsText() {
        return detail == Detail.FREE_TEXT || detail == Detail.OBSTACLE_COURSE;
    }

    /** Whether it also shows the obstacle count and the distance. */
    public boolean needsObstacleCourse() {
        return detail == Detail.OBSTACLE_COURSE;
    }

    /** Every goal in one category, in declaration order, for the page to render a group. */
    public static List<AthleteGoal> of(Category category) {
        return Arrays.stream(values()).filter(goal -> goal.category == category).toList();
    }

    /**
     * The value with this id, or null when it is not one of ours.
     *
     * <p>Null rather than an exception: an unknown id is a stale page or a hand-edited form, and the
     * right response is to ignore that checkbox, not to fail the whole save.
     */
    public static AthleteGoal fromId(String id) {
        if (id == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(goal -> goal.name().equalsIgnoreCase(id.strip()))
                .findFirst().orElse(null);
    }
}
