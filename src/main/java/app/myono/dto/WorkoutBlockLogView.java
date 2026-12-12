package app.myono.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import app.myono.model.HyroxStation;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;
import app.myono.model.TrainingPlanBlock.Kind;

/**
 * Un blocco di una seduta a blocchi come il tracker lo disegna (V154, 09/10, mock approvati da Luca): una carta, una riga
 * per ripetuta, tre caselle - o due - e la spunta, come le serie della palestra.
 *
 * <p><b>Quali caselle lo decide il blocco, qui e non nel template</b>: un blocco a distanza ha il tempo, il passo
 * calcolato dal tempo e il recupero; uno a tempo ha il tempo, la distanza fatta e il recupero; una stazione di Hyrox che
 * non e' un ergometro, e CrossFit e OCR, il tempo e il recupero. Il passo e' per chilometro, per cento metri nel nuoto e per
 * cinquecento allo SkiErg e al vogatore, come lo leggono gli atleti di quello sport.
 *
 * <p>Il piano sta piccolo sopra la casella, ed e' quello della serie della ripetuta (V157, {@link #planOf}): il tempo
 * della serie, o quello che il suo passo dice («4:30/km» su un chilometro sono 4:30); il passo; il recupero. Le ripetute
 * di prima delle serie prendono il piano del blocco, senza recupero dopo l'ultima, come prima.
 *
 * <p>Quando le serie non sono tutte uguali il titolo dice quante sono («Ripetute · 4 serie»), sotto il totale e il passo
 * dal piu' svelto al piu' lento («5 km · passo 4:25–4:40»), e la riga di una serie con una misura diversa dalla prima la
 * dice sotto il numero («2 km»), come nel mock approvato.
 */
public record WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
        Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
        List<WorkoutBlockRepView> reps, app.myono.model.TrainingPlanBlock.Recovery recovery, Integer recoveryM,
        String catalogId, String title, String how) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public WorkoutBlockLogView {
        reps = reps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(reps));
    }

    /** Without words (V285): every block but one of another sport. */
    public WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
            List<WorkoutBlockRepView> reps, app.myono.model.TrainingPlanBlock.Recovery recovery, Integer recoveryM,
            String catalogId) {
        this(id, number, kind, distanceM, durationS, target, recoveryS, station, note, added, sport, reps, recovery,
                recoveryM, catalogId, null, null);
    }

    /** Senza il modo del recupero (V178): un blocco di prima, o di una scheda che non lo dice. */
    public WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
            List<WorkoutBlockRepView> reps) {
        this(id, number, kind, distanceM, durationS, target, recoveryS, station, note, added, sport, reps, null, null,
                null);
    }

    /** Senza l'esercizio del catalogo (V251): un blocco che non ne nomina, e quelli di prima. */
    public WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
            List<WorkoutBlockRepView> reps, app.myono.model.TrainingPlanBlock.Recovery recovery, Integer recoveryM) {
        this(id, number, kind, distanceM, durationS, target, recoveryS, station, note, added, sport, reps, recovery,
                recoveryM, null);
    }

    /** Con il modo ma senza i metri del recupero (V179): un recupero a tempo. */
    public WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
            List<WorkoutBlockRepView> reps, app.myono.model.TrainingPlanBlock.Recovery recovery) {
        this(id, number, kind, distanceM, durationS, target, recoveryS, station, note, added, sport, reps, recovery,
                null, null);
    }

    /** Una casella della riga: cosa misura, e se si scrive o si calcola. */
    public enum Column {
        TIME, PACE, DISTANCE, RECOVERY;

        /** Il nome del campo nel modulo, prima dell'id della ripetuta; null per il passo, che non si scrive. */
        public String field() {
            return switch (this) {
                case TIME -> "time";
                case DISTANCE -> "dist";
                case RECOVERY -> "rec";
                case PACE -> null;
            };
        }
    }

    /** Una casella disegnata: il piano sopra, il valore dentro, e se l'atleta la scrive. */
    public record Cell(Column column, String plan, String value) {

        public boolean derived() {
            return column == Column.PACE;
        }

        public String field() {
            return column.field();
        }
    }

    /**
     * Una riga: la ripetuta e le sue caselle, la sua misura quando non e' quella della prima serie («2 km», vuoto
     * altrimenti), e il recupero del piano, da cui parte il timer quando la casella e' vuota.
     */
    public record Row(WorkoutBlockRepView rep, List<Cell> cells, String measure, Integer restPlan) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Row {
            cells = cells == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(cells));
        }
    }

    /** La chiave del nome del blocco: la regola della scheda ({@link BlockFields#titleKey}), con le ripetute della seduta. */
    public String titleKey() {
        return BlockFields.titleKey(kind, reps.size(), station, sport);
    }

    /** Le caselle di questo blocco, in ordine. */
    public List<Column> columns() {
        if (sport == SportType.CROSSFIT || sport == SportType.OCR) {
            return List.of(Column.TIME, Column.RECOVERY);
        }
        // Una stazione che non è un ergometro, e dal 25/11 un esercizio che un blocco di Hyrox nomina: il tempo e il
        // recupero, come la slitta. Un passo al chilometro su cinquanta metri di affondi non vuol dire niente.
        if (station != null && !ergometer() || catalogId != null) {
            return List.of(Column.TIME, Column.RECOVERY);
        }
        if (distanceM != null) {
            return List.of(Column.TIME, Column.PACE, Column.RECOVERY);
        }
        if (durationS != null) {
            return List.of(Column.TIME, Column.DISTANCE, Column.RECOVERY);
        }
        return List.of(Column.TIME, Column.RECOVERY);
    }

    /**
     * Se il blocco ha un trend da aprire: un blocco a distanza si confronta sul tempo, uno a tempo con la casella della
     * distanza sulla distanza fatta. Un blocco aggiunto in seduta non ha un posto nella scheda, e uno solo a tempo di
     * CrossFit o di una stazione non ha un numero che cambi.
     */
    public boolean hasTrend() {
        return !added && (distanceM != null || columns().contains(Column.DISTANCE));
    }

    /** Due caselle invece di tre: la griglia ha una colonna in meno. */
    public boolean twoColumns() {
        return columns().size() == 2;
    }

    /** SkiErg e vogatore si leggono a passo per cinquecento metri. */
    private boolean ergometer() {
        return station == HyroxStation.SKI_ERG || station == HyroxStation.ROWING;
    }

    /** Ogni quanti metri si conta il passo: mille, cento nel nuoto, cinquecento agli ergometri. */
    public int paceMetres() {
        if (ergometer()) {
            return 500;
        }
        return sport == SportType.SWIMMING ? 100 : 1000;
    }

    /** La chiave dell'intestazione del passo: «Passo», «Passo /100 m», «Passo /500 m». */
    public String paceHeaderKey() {
        return switch (paceMetres()) {
            case 100 -> "session.blocks.col.pace100";
            case 500 -> "session.blocks.col.pace500";
            default -> "session.blocks.col.pace";
        };
    }

    /** La distanza fatta su un blocco a tempo si scrive in metri nel nuoto, in chilometri altrove. */
    public String distanceUnit() {
        return sport == SportType.SWIMMING ? "m" : "km";
    }

    /**
     * La misura del blocco per il titolo: «6 × 1000 m», «2 km», «10:00», «5 × 4:00» ({@link BlockFields#measure}). Con le
     * serie diverse e' la misura della prima, «1000 m»: quella che il trend confronta, e il titolo dice quante serie.
     */
    public String measure() {
        return BlockFields.measure(distanceM, durationS, uniform() ? reps.size() : 1);
    }

    /**
     * I giri di un AMRAP fatti dal vivo (V273), per la testata della carta al posto di «1/1»: «4 giri». Null fuori da un
     * AMRAP.
     */
    public Integer rounds() {
        return reps.stream().map(WorkoutBlockRepView::rounds).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** Le ripetute spuntate, per il «2/6» della testata della carta. */
    public long done() {
        return reps.stream().filter(WorkoutBlockRepView::completed).count();
    }

    /** Finito quando le ripetute ci sono tutte e sono tutte spuntate: un blocco senza righe non e' fatto. */
    public boolean allDone() {
        return !reps.isEmpty() && reps.stream().allMatch(WorkoutBlockRepView::completed);
    }

    /**
     * Il passo della serie di una ripetuta (V157), in secondi per {@link #paceMetres()}; null senza un passo. Lo leggono
     * anche i giri dell'orologio, per riconoscere una ripetuta ({@code WatchLaps}).
     */
    public Integer targetPaceSeconds(WorkoutBlockRepView rep) {
        TrainingPlanBlock.SetPlan plan = planOf(rep);
        return plan == null ? null : paceSeconds(plan.target());
    }

    /** Un passo scritto, riportato alla misura della casella ({@link BlockFields#pace}). */
    private Integer paceSeconds(String text) {
        BlockFields.Pace pace = BlockFields.pace(text, paceMetres());
        return pace == null ? null : pace.per(paceMetres());
    }

    /**
     * Il piano di una ripetuta: quello della sua serie (V157), o quello del blocco per le ripetute di prima delle serie -
     * senza recupero dopo l'ultima, come prima. Null per una ripetuta aggiunta in seduta, che non ha un piano.
     */
    public TrainingPlanBlock.SetPlan planOf(WorkoutBlockRepView rep) {
        if (rep.plan() != null) {
            return rep.plan();
        }
        if (rep.added()) {
            return null;
        }
        boolean last = !reps.isEmpty() && reps.get(reps.size() - 1).equals(rep);
        return new TrainingPlanBlock.SetPlan(distanceM, durationS, target, last ? null : recoveryS,
                last ? null : recoveryM, null);
    }

    /**
     * Se le serie del blocco sono tutte uguali - la stessa misura e lo stesso passo - e il titolo le dice con «6 × 1000 m».
     * Le ripetute aggiunte in seduta non contano.
     */
    public boolean uniform() {
        TrainingPlanBlock.SetPlan first = null;
        for (WorkoutBlockRepView rep : reps) {
            TrainingPlanBlock.SetPlan plan = planOf(rep);
            if (plan == null) {
                continue;
            }
            if (first == null) {
                first = plan;
            } else if (!Objects.equals(first.distanceM(), plan.distanceM())
                    || !Objects.equals(first.durationS(), plan.durationS())
                    || !Objects.equals(first.target(), plan.target())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Le ripetizioni e i chili del piano (V272), come si leggono: «50 × 6 kg», della prima serie con un piano; null quando
     * il blocco non ne ha (la corsa, gli ergometri, le schede di prima).
     */
    public String load() {
        for (WorkoutBlockRepView rep : reps) {
            TrainingPlanBlock.SetPlan plan = planOf(rep);
            if (plan != null) {
                return BlockFields.load(plan.reps(), plan.weightKg());
            }
        }
        return null;
    }

    /** Il totale del piano, quando le serie non sono uguali: «5 km», «6:00»; vuoto senza misure. */
    public String planTotal() {
        int metres = 0;
        int seconds = 0;
        for (WorkoutBlockRepView rep : reps) {
            TrainingPlanBlock.SetPlan plan = planOf(rep);
            if (plan != null) {
                metres += plan.distanceM() == null ? 0 : plan.distanceM();
                seconds += plan.durationS() == null ? 0 : plan.durationS();
            }
        }
        return BlockFields.measure(metres == 0 ? null : metres, seconds == 0 ? null : seconds, 1);
    }

    /** Il passo delle serie, dal piu' svelto al piu' lento: «4:25–4:40», «4:30» se e' uno; vuoto senza passi. */
    public String paceRange() {
        Integer fastest = null;
        Integer slowest = null;
        for (WorkoutBlockRepView rep : reps) {
            Integer pace = targetPaceSeconds(rep);
            if (pace != null) {
                fastest = fastest == null ? pace : Math.min(fastest, pace);
                slowest = slowest == null ? pace : Math.max(slowest, pace);
            }
        }
        if (fastest == null) {
            return "";
        }
        return fastest.equals(slowest) ? BlockFields.clock(fastest)
                : BlockFields.clock(fastest) + "\u2013" + BlockFields.clock(slowest);
    }

    /**
     * Di quanti secondi una ripetuta e' sopra il tempo che il passo della sua serie vuole sulla sua distanza (sotto e'
     * negativo): la riga «nel passo» della carta «Dall'orologio». Null senza un passo, senza distanza o senza tempo.
     */
    public Integer secondsOverPace(WorkoutBlockRepView rep) {
        Integer pace = targetPaceSeconds(rep);
        TrainingPlanBlock.SetPlan plan = planOf(rep);
        if (pace == null || plan.distanceM() == null || rep.timeS() == null) {
            return null;
        }
        return rep.timeS() - Math.round((float) pace * plan.distanceM() / paceMetres());
    }

    /** Il tempo previsto di una ripetuta: quello della sua serie, o la sua distanza al suo passo. */
    String plannedTime(WorkoutBlockRepView rep) {
        TrainingPlanBlock.SetPlan plan = planOf(rep);
        if (plan == null) {
            return "";
        }
        if (plan.durationS() != null) {
            return BlockFields.clock(plan.durationS());
        }
        Integer pace = paceSeconds(plan.target());
        if (plan.distanceM() == null || pace == null) {
            return "";
        }
        return BlockFields.clock(Math.round((float) pace * plan.distanceM() / paceMetres()));
    }

    /** Il passo di una ripetuta, dal suo tempo e dalla sua distanza - scritta, o quella della sua serie. */
    String paceOf(WorkoutBlockRepView rep) {
        TrainingPlanBlock.SetPlan plan = planOf(rep);
        Integer metres = rep.distanceM() != null ? rep.distanceM() : plan == null ? distanceM : plan.distanceM();
        if (rep.timeS() == null || metres == null || metres <= 0) {
            return "";
        }
        return BlockFields.clock(Math.max(1, Math.round((float) rep.timeS() * paceMetres() / metres)));
    }

    /** La distanza fatta come si scrive nella sua unita': «2,5» km, «400» m. */
    String distanceForInput(Integer metres) {
        if (metres == null) {
            return "";
        }
        if ("m".equals(distanceUnit())) {
            return String.valueOf(metres);
        }
        return BigDecimal.valueOf(metres).divide(BigDecimal.valueOf(1000), 3, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.', ',');
    }

    /**
     * Il recupero della serie sopra la casella: «1:30», o i metri di un recupero a distanza (V179), «200 m». La casella
     * resta il tempo che il recupero e' durato: e' quello che si misura.
     */
    static String plannedRecovery(TrainingPlanBlock.SetPlan plan) {
        if (plan == null) {
            return "";
        }
        return plan.recoveryM() != null ? plan.recoveryM() + " m" : BlockFields.clock(plan.recoveryS());
    }

    /** Le righe da disegnare, una per ripetuta, con le caselle e il piano della sua serie. */
    public List<Row> rows() {
        List<Column> columns = columns();
        boolean uniform = uniform();
        List<Row> rows = new ArrayList<>();
        for (WorkoutBlockRepView rep : reps) {
            TrainingPlanBlock.SetPlan plan = planOf(rep);
            Integer pace = targetPaceSeconds(rep);
            List<Cell> cells = new ArrayList<>();
            for (Column column : columns) {
                cells.add(switch (column) {
                    case TIME -> new Cell(column, plannedTime(rep), BlockFields.clock(rep.timeS()));
                    case PACE -> new Cell(column, pace == null ? "" : BlockFields.clock(pace), paceOf(rep));
                    case DISTANCE -> new Cell(column, "", distanceForInput(rep.distanceM()));
                    case RECOVERY -> new Cell(column, plannedRecovery(plan), BlockFields.clock(rep.recoveryS()));
                });
            }
            boolean other = !uniform && plan != null && (!Objects.equals(plan.distanceM(), distanceM)
                    || !Objects.equals(plan.durationS(), durationS));
            rows.add(new Row(rep, cells, other ? BlockFields.measure(plan.distanceM(), plan.durationS(), 1) : "",
                    plan == null ? null : plan.recoveryS()));
        }
        return rows;
    }
}
