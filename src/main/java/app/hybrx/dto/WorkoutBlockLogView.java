package app.hybrx.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.hybrx.model.HyroxStation;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock.Kind;

/**
 * Un blocco di una seduta a blocchi come il tracker lo disegna (V154, 09/10, mock approvati da Luca): una carta, una riga
 * per ripetuta, tre caselle - o due - e la spunta, come le serie della palestra.
 *
 * <p><b>Quali caselle lo decide il blocco, qui e non nel template</b>: un blocco a distanza ha il tempo, il passo
 * calcolato dal tempo e il recupero; uno a tempo ha il tempo, la distanza fatta e il recupero; una stazione di Hyrox che
 * non e' un ergometro, e CrossFit e OCR, il tempo e il recupero. Il passo e' per chilometro, per cento metri nel nuoto e per
 * cinquecento allo SkiErg e al vogatore, come lo leggono gli atleti di quello sport.
 *
 * <p>Il piano sta piccolo sopra la casella: il tempo del blocco, o quello che il bersaglio dice («4:30/km» su un
 * chilometro sono 4:30); il passo del bersaglio; il recupero della scheda, tranne dopo l'ultima ripetuta.
 */
public record WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
        Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
        List<WorkoutBlockRepView> reps, String aiFeedback) {

    /** Senza il commento del coach: le viste costruite prima di «Chiedi al coach» sul blocco, nelle prove. */
    public WorkoutBlockLogView(UUID id, int number, Kind kind, Integer distanceM, Integer durationS, String target,
            Integer recoveryS, HyroxStation station, String note, boolean added, SportType sport,
            List<WorkoutBlockRepView> reps) {
        this(id, number, kind, distanceM, durationS, target, recoveryS, station, note, added, sport, reps, null);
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

    /** Una riga: la ripetuta e le sue caselle. */
    public record Row(WorkoutBlockRepView rep, List<Cell> cells) {
    }

    /** Il passo scritto nel bersaglio: «4:30/km», «1:45/100m», «2:05 /500 m». */
    private static final Pattern TARGET_PACE = Pattern.compile("(\\d{1,2}):([0-5]\\d)\\s*/\\s*(km|100\\s*m|500\\s*m)",
            Pattern.CASE_INSENSITIVE);

    /**
     * La chiave del nome del blocco: la stazione di Hyrox, «Corsa» per un lavoro di Hyrox senza stazione, «Ripetute» per
     * un lavoro ripetuto, altrimenti il tipo. Una regola sola per la carta e per il foglio del trend.
     */
    public String titleKey() {
        if (station != null) {
            return "programme.station." + station.messageSuffix();
        }
        if (sport == SportType.HYROX && kind == Kind.WORK) {
            return "sport.running";
        }
        if (kind == Kind.WORK && reps.size() > 1) {
            return "plan.blocks.kind.repeats";
        }
        return "plan.blocks.kind." + kind.name();
    }

    /** Le caselle di questo blocco, in ordine. */
    public List<Column> columns() {
        if (sport == SportType.CROSSFIT || sport == SportType.OCR) {
            return List.of(Column.TIME, Column.RECOVERY);
        }
        if (station != null && !ergometer()) {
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

    /** La misura del blocco per il titolo: «6 × 1000 m», «2 km», «10:00», «5 × 4:00»; vuoto senza misura. */
    public String measure() {
        String one;
        if (distanceM != null) {
            one = distanceM >= 1000 && distanceM % 100 == 0 && reps.size() == 1
                    ? BigDecimal.valueOf(distanceM).movePointLeft(3).stripTrailingZeros().toPlainString().replace('.', ',')
                            + " km"
                    : distanceM + " m";
        } else if (durationS != null) {
            one = BlockFields.clock(durationS);
        } else {
            return "";
        }
        return reps.size() > 1 ? reps.size() + " × " + one : one;
    }

    /** Le ripetute spuntate, per il «2/6» della testata della carta. */
    public long done() {
        return reps.stream().filter(WorkoutBlockRepView::completed).count();
    }

    /** Finito quando le ripetute ci sono tutte e sono tutte spuntate: un blocco senza righe non e' fatto. */
    public boolean allDone() {
        return !reps.isEmpty() && reps.stream().allMatch(WorkoutBlockRepView::completed);
    }

    /** Il passo del bersaglio, in secondi per {@link #paceMetres()}; null quando il bersaglio non ne scrive uno. */
    Integer targetPaceSeconds() {
        if (target == null) {
            return null;
        }
        Matcher pace = TARGET_PACE.matcher(target);
        if (!pace.find()) {
            return null;
        }
        int seconds = Integer.parseInt(pace.group(1)) * 60 + Integer.parseInt(pace.group(2));
        String per = pace.group(3).toLowerCase(Locale.ROOT).replace(" ", "");
        int metres = per.startsWith("100") ? 100 : per.startsWith("500") ? 500 : 1000;
        // Riportato alla misura della casella: un bersaglio per chilometro su una vasca vale per cento metri.
        return Math.round((float) seconds * paceMetres() / metres);
    }

    /** Il tempo previsto di una ripetuta: quello del blocco, o la distanza al passo del bersaglio. */
    String plannedTime() {
        if (durationS != null) {
            return BlockFields.clock(durationS);
        }
        Integer pace = targetPaceSeconds();
        if (distanceM == null || pace == null) {
            return "";
        }
        return BlockFields.clock(Math.round((float) pace * distanceM / paceMetres()));
    }

    /** Il passo di una ripetuta, dal suo tempo e dalla sua distanza; vuoto quando manca uno dei due. */
    String paceOf(WorkoutBlockRepView rep) {
        Integer metres = rep.distanceM() != null ? rep.distanceM() : distanceM;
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

    /** Le righe da disegnare, una per ripetuta, con le loro caselle. */
    public List<Row> rows() {
        List<Column> columns = columns();
        String pace = targetPaceSeconds() == null ? "" : BlockFields.clock(targetPaceSeconds());
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < reps.size(); i++) {
            WorkoutBlockRepView rep = reps.get(i);
            boolean last = i == reps.size() - 1;
            List<Cell> cells = new ArrayList<>();
            for (Column column : columns) {
                cells.add(switch (column) {
                    case TIME -> new Cell(column, rep.added() ? "" : plannedTime(), BlockFields.clock(rep.timeS()));
                    case PACE -> new Cell(column, rep.added() ? "" : pace, paceOf(rep));
                    case DISTANCE -> new Cell(column, "", distanceForInput(rep.distanceM()));
                    case RECOVERY -> new Cell(column, rep.added() || last ? "" : BlockFields.clock(recoveryS),
                            BlockFields.clock(rep.recoveryS()));
                });
            }
            rows.add(new Row(rep, cells));
        }
        return rows;
    }
}
