package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.ActivityLap;
import app.myono.dto.AthleteProfile;
import app.myono.dto.NewActivity;
import app.myono.dto.Pace;
import app.myono.dto.ParsedSample;
import app.myono.dto.RunningForm;
import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityLapsWritten;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityRepository;

/**
 * Un allenamento letto dallo screen di un orologio o di un'app, mandato in chat: dove va, e com'è scritto (10/10).
 *
 * <p>Luca, 10/10: <i>«posso caricare foto nella chat col coach [...] e analizzarli, oltre che a creare lui stesso una
 * copia dei dati integrandoli in app»</i>, e poi le regole: <i>«allenamento da foto conta per i record»</i>; <i>«se arriva
 * allenamento da fonte esterna vince lui, perché l'utente deve caricare foto solo se non ha orologio e fonti esterne»</i>;
 * <i>«le foto devono anche associarsi ad allenamenti inseriti a mano [...] se ha un dubbio deve chiedere se associarlo a
 * un allenamento già presente o crearne uno nuovo»</i>.
 *
 * <p><b>Il modello legge, Java decide.</b> I numeri li legge il modello dallo screen e li passa allo strumento; qui si
 * controllano ({@link #check}), e dove vanno lo decide {@link #find} sugli allenamenti di quel giorno, dello stesso
 * sport: uno di un dispositivo e la foto non serve; uno scritto a mano che torna con i numeri della foto e la foto va
 * su quello; uno che non torna, o due, ed è un dubbio da chiedere; nessuno ed è un allenamento nuovo. Niente si scrive
 * senza la conferma dell'atleta, che vede i numeri letti prima che diventino suoi: un 6×800 letto 6×880 si vede lì.
 *
 * <p><b>La foto non si tiene</b>, come ogni foto: restano i numeri, con la fonte {@link Activity#SOURCE_PHOTO}.
 */
@Service
public class WorkoutFromPhoto {

    private static final Logger log = LoggerFactory.getLogger(WorkoutFromPhoto.class);

    /** Una seduta più lunga non è un allenamento: è una lettura sbagliata (come il modulo a mano). */
    static final int MOST_SECONDS = 12 * 60 * 60;
    static final BigDecimal MOST_KM = new BigDecimal("300");
    /** Quanto indietro può essere lo screen: tre mesi. Più in là è storia, e la si importa da un orologio. */
    static final int MOST_DAYS_BACK = 90;
    /** I giri che si tengono da uno screen: una tabella che ne ha di più non sta in una foto. */
    static final int MOST_LAPS = 60;

    /**
     * Quando uno scritto a mano e la foto sono lo stesso allenamento: la distanza entro il 10% (e almeno 300 m), o senza
     * distanza la durata entro il 20% (e almeno cinque minuti). Scritto a mano vuol dire a memoria: «7,5 km in 38 minuti»
     * per i 7,47 in 38:12 dell'orologio è lo stesso allenamento; 5 contro 8 no, e lo si chiede.
     */
    static final double SAME_DISTANCE_SHARE = 0.10;
    static final double SAME_DISTANCE_LEAST_KM = 0.3;
    static final double SAME_DURATION_SHARE = 0.20;
    static final int SAME_DURATION_LEAST_S = 300;

    /** Un giro letto dallo screen: la distanza in metri, se c'è, e il tempo. */
    public record Lap(Integer distanceM, int seconds) {
    }

    /**
     * Un grafico letto dallo screen (14/10): la sua misura e i valori della curva da sinistra a destra, a passi uguali
     * dall'inizio alla fine dell'allenamento; null dove la curva non c'è. Luca: <i>«deve ricreare qualsiasi grafico gli
     * venga caricato o sincronizzato come coi file fit»</i>.
     *
     * @param metric una di {@link #CURVES}
     */
    public record Curve(String metric, List<Double> values) {

        public Curve {
            values = java.util.Collections.unmodifiableList(new ArrayList<>(values == null ? List.of() : values));
        }
    }

    /**
     * Le curve che si leggono, con l'unità in cui il modello le passa: il battito, il passo in secondi al km, la
     * velocità in km/h, la potenza, la cadenza come la mostra lo screen, la quota, e la dinamica di corsa -
     * l'oscillazione in centimetri, il rapporto in percento, il contatto in millisecondi.
     */
    public static final List<String> CURVES = List.of("HEART_RATE", "PACE", "SPEED", "POWER", "CADENCE", "ALTITUDE",
            "VERTICAL_OSCILLATION", "VERTICAL_RATIO", "GROUND_CONTACT");

    /** I punti di una curva: un grafico su uno screen non ne mostra di più, e una lettura più fitta li inventa. */
    static final int MOST_POINTS = 120;

    /** Ogni quanto si scrive una lettura delle curve ricostruite: i secondi che il tempo per zona conta per ognuna. */
    static final int GRID_SECONDS = 10;

    /**
     * Quello che lo screen dice, controllato.
     *
     * @param start l'ora d'inizio quando lo screen la mostra, o null
     * @param cadence come la mostra lo screen: passi al minuto per una corsa
     */
    public record Read(SportType sport, LocalDate day, LocalTime start, int durationSeconds, BigDecimal km,
            Integer avgHr, Integer maxHr, Integer cadence, Integer elevationM, Integer kcal, Integer avgWatts,
            Integer maxWatts, List<Lap> laps, RunningForm form, List<Curve> curves) {

        public Read {
            laps = laps == null ? List.of() : List.copyOf(laps);
            // Una proposta salvata prima del 14/10 non ha né la dinamica né le curve.
            form = form == null ? RunningForm.NONE : form;
            curves = curves == null ? List.of() : List.copyOf(curves);
        }
    }

    /** Il controllo: la lettura buona, o perché no. */
    public record Checked(Read read, String reason) {

        static Checked refused(String reason) {
            return new Checked(null, reason);
        }
    }

    /** Dove va la foto. */
    public enum Where {
        /**
         * Un dispositivo ha già quell'allenamento: vincono i suoi numeri, e la foto aggiunge solo quello che gli manca
         * ({@link #missingFrom}, dal 01/11); se non gli manca niente, non si scrive niente.
         */
        ALREADY_RECORDED,
        /**
         * Uno scritto a mano, o letto da una foto di prima, che torna; o una seduta dell'app nella stessa ora (04/12): la
         * foto va su quello.
         */
        ON_THE_ONE_WRITTEN,
        /** Uno scritto a mano che non torna, o più d'uno: si chiede. */
        IN_DOUBT,
        /** Nessuno: un allenamento nuovo. */
        NEW
    }

    /** Dove va, e l'allenamento di cui si parla: quello già registrato, quello scritto a mano, o null. */
    public record Found(Where where, Activity activity) {
    }

    private final ActivityRepository activities;
    private final ActivityService writer;
    private final ActivityLapRepository laps;
    private final TrainingLoadCalculator load;
    private final ManualEffort effort;
    private final UserService users;
    private final AthleteClock clock;
    private final MessageSource messages;
    private final ApplicationEventPublisher events;
    private final TelemetryIntake intake;

    public WorkoutFromPhoto(ActivityRepository activities, ActivityService writer, ActivityLapRepository laps,
            TrainingLoadCalculator load, ManualEffort effort, UserService users, AthleteClock clock,
            MessageSource messages, ApplicationEventPublisher events, TelemetryIntake intake) {
        this.intake = intake;
        this.activities = activities;
        this.writer = writer;
        this.laps = laps;
        this.load = load;
        this.effort = effort;
        this.users = users;
        this.clock = clock;
        this.messages = messages;
        this.events = events;
    }

    /**
     * I numeri come li ha letti il modello, controllati: uno fuori misura rifiuta la lettura intera, perché un battito a
     * 400 vuol dire che lo screen è stato letto male, e allora anche il resto. I giri no: uno da fermo (zero metri) resta
     * senza distanza, e uno che non si legge esce lui solo (17/10).
     *
     * @param isoDate il giorno sullo screen, AAAA-MM-GG, o null per oggi
     * @param startTime l'ora d'inizio, HH:mm, o null
     */
    public static Checked check(String sport, String isoDate, String startTime, Double km, Integer seconds,
            Integer avgHr, Integer maxHr, Integer cadence, Integer elevationM, Integer kcal, Integer avgWatts,
            Integer maxWatts, List<Lap> laps, LocalDate today) {
        return check(sport, isoDate, startTime, km, seconds, avgHr, maxHr, cadence, elevationM, kcal, avgWatts,
                maxWatts, laps, null, null, null, null, today);
    }

    /**
     * Come sopra, con la dinamica di corsa e i grafici (14/10). Una delle tre misure fuori da quello che un corpo fa si
     * toglie lei sola ({@link RunningForm}); una curva di una misura che non si legge, o con più punti di
     * {@link #MOST_POINTS}, si toglie lei sola: è una forma approssimata, e il resto della lettura vale lo stesso. Lo
     * stesso per un giro: senza tempo o oltre i cento chilometri esce lui solo, e uno a zero metri - il recupero da fermo
     * di un'interval - resta senza distanza.
     *
     * @param verticalOscillationCm l'oscillazione verticale come la mostra lo screen, in centimetri
     */
    public static Checked check(String sport, String isoDate, String startTime, Double km, Integer seconds,
            Integer avgHr, Integer maxHr, Integer cadence, Integer elevationM, Integer kcal, Integer avgWatts,
            Integer maxWatts, List<Lap> laps, Double verticalOscillationCm, Double verticalRatioPercent,
            Integer groundContactMs, List<Curve> curves, LocalDate today) {
        SportType kind = SportType.normalize(sport);
        if (kind == SportType.OTHER) {
            return Checked.refused("unknown_sport");
        }
        LocalDate day;
        try {
            day = isoDate == null || isoDate.isBlank() ? today : LocalDate.parse(isoDate.strip());
        } catch (java.time.format.DateTimeParseException unreadable) {
            return Checked.refused("unreadable_date");
        }
        if (day.isAfter(today) || day.isBefore(today.minusDays(MOST_DAYS_BACK))) {
            return Checked.refused("date_out_of_range");
        }
        LocalTime start = null;
        if (startTime != null && !startTime.isBlank()) {
            try {
                start = LocalTime.parse(startTime.strip());
            } catch (java.time.format.DateTimeParseException unreadable) {
                return Checked.refused("unreadable_start_time");
            }
        }
        if (seconds == null || seconds < 60 || seconds > MOST_SECONDS) {
            return Checked.refused("duration_out_of_range");
        }
        BigDecimal distance = null;
        if (km != null) {
            distance = BigDecimal.valueOf(km).setScale(3, RoundingMode.HALF_UP);
            if (distance.signum() <= 0 || distance.compareTo(MOST_KM) > 0) {
                return Checked.refused("distance_out_of_range");
            }
        }
        if (outside(avgHr, 30, 240) || outside(maxHr, 30, 240)
                || (avgHr != null && maxHr != null && maxHr < avgHr)) {
            return Checked.refused("heart_rate_out_of_range");
        }
        if (outside(cadence, 10, 260) || outside(elevationM, 0, 10_000) || outside(kcal, 1, 10_000)) {
            return Checked.refused("figure_out_of_range");
        }
        // La potenza (10/10, la corsa di Luca con i 348 W che lo strumento non prendeva): un ciclista arriva sopra i
        // duemila in uno scatto, una media oltre non e' una media.
        if (outside(avgWatts, 1, 2_500) || outside(maxWatts, 1, 2_500)
                || (avgWatts != null && maxWatts != null && maxWatts < avgWatts)) {
            return Checked.refused("power_out_of_range");
        }
        // Un giro da fermo (il «Riposo» di Garmin, zero metri) resta, senza distanza; un giro che non si legge esce lui
        // solo, come una curva (17/10, Luca: «Non ha caricato i dati» - un giro a zero metri rifiutava la lettura intera).
        List<Lap> kept = new ArrayList<>();
        for (Lap lap : laps == null ? List.<Lap>of() : laps) {
            if (lap == null || lap.seconds() <= 0 || lap.seconds() > MOST_SECONDS
                    || (lap.distanceM() != null && lap.distanceM() > 100_000)) {
                continue;
            }
            kept.add(lap.distanceM() != null && lap.distanceM() < 1 ? new Lap(null, lap.seconds()) : lap);
        }
        if (kept.size() > MOST_LAPS) {
            return Checked.refused("too_many_laps");
        }
        RunningForm form = new RunningForm(
                verticalOscillationCm == null ? null : BigDecimal.valueOf(verticalOscillationCm * 10.0),
                verticalRatioPercent == null ? null : BigDecimal.valueOf(verticalRatioPercent), groundContactMs);
        List<Curve> drawn = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Curve curve : curves == null ? List.<Curve>of() : curves) {
            String metric = curve == null || curve.metric() == null ? null : curve.metric().strip().toUpperCase(Locale.ROOT);
            if (metric == null || !CURVES.contains(metric) || !seen.add(metric) || curve.values().size() < 2
                    || curve.values().size() > MOST_POINTS || curve.values().stream().allMatch(java.util.Objects::isNull)) {
                continue;
            }
            drawn.add(new Curve(metric, curve.values()));
        }
        return new Checked(new Read(kind, day, start, seconds, distance, avgHr, maxHr, cadence, elevationM, kcal,
                avgWatts, maxWatts, kept, form, drawn), null);
    }

    /**
     * Le curve dello screen come letture, una ogni {@link #GRID_SECONDS} dall'inizio alla fine: ogni curva si stende su
     * tutta la durata e si legge per interpolazione fra i suoi due punti più vicini, così tutte stanno sulle stesse
     * letture e un grafico non ha buchi dove un altro ha un punto. Un punto vuoto della curva resta vuoto. Le unità
     * diventano quelle del database: il passo dà anche la velocità, l'oscillazione in millimetri, la cadenza di una
     * corsa per gamba.
     */
    static List<ParsedSample> samplesOf(Read read, Instant start) {
        if (read.curves().isEmpty()) {
            return List.of();
        }
        int count = Math.min(TelemetryIntake.MOST_SAMPLES_KEPT, read.durationSeconds() / GRID_SECONDS + 1);
        List<ParsedSample> samples = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double at = count == 1 ? 0 : i / (double) (count - 1);
            Double heart = valueAt(read, "HEART_RATE", at);
            Double pace = valueAt(read, "PACE", at);
            Double kmh = valueAt(read, "SPEED", at);
            // Un if e non un ternario: «a ? double : null» spacchetta il null, e la lettura senza velocita' cadeva.
            Double speed = null;
            if (kmh != null) {
                speed = kmh / 3.6;
            } else if (pace != null && pace > 0) {
                speed = 1000.0 / pace;
            }
            if (pace == null && kmh != null && kmh > 0) {
                pace = 3600.0 / kmh;
            }
            Double cadence = valueAt(read, "CADENCE", at);
            if (cadence != null && read.sport().cadencePerLeg()) {
                cadence = cadence / 2.0;
            }
            Double oscillation = valueAt(read, "VERTICAL_OSCILLATION", at);
            samples.add(new ParsedSample(start.plusMillis(Math.round(at * read.durationSeconds() * 1000.0)),
                    asInt(heart), asFloat(speed), asFloat(pace), asInt(valueAt(read, "POWER", at)), asInt(cadence),
                    asFloat(valueAt(read, "ALTITUDE", at)), null,
                    asFloat(oscillation == null ? null : oscillation * 10.0),
                    asFloat(valueAt(read, "VERTICAL_RATIO", at)), asInt(valueAt(read, "GROUND_CONTACT", at))));
        }
        return samples;
    }

    /** Il valore di una curva a una frazione dell'allenamento, fra i suoi due punti più vicini; null fuori o vuoto. */
    private static Double valueAt(Read read, String metric, double at) {
        List<Double> values = read.curves().stream().filter(curve -> curve.metric().equals(metric))
                .map(Curve::values).findFirst().orElse(null);
        if (values == null) {
            return null;
        }
        double position = at * (values.size() - 1);
        int below = (int) Math.floor(position);
        int above = Math.min(values.size() - 1, below + 1);
        Double low = values.get(below);
        Double high = values.get(above);
        if (low == null || high == null) {
            return position - below < 0.5 ? low : high;
        }
        return low + (high - low) * (position - below);
    }

    private static Integer asInt(Double value) {
        return value == null ? null : (int) Math.round(value);
    }

    private static Float asFloat(Double value) {
        return value == null ? null : value.floatValue();
    }

    private static boolean outside(Integer value, int least, int most) {
        return value != null && (value < least || value > most);
    }

    /**
     * Dove va la lettura, con l'allenamento che l'atleta ha scelto dal «+» della sua riga (13/10): su di lui, senza
     * cercarlo per giorno e orario, se e' scritto a mano, letto da una foto o una seduta dell'app (04/12); se l'ha misurato
     * un dispositivo, quello vince ({@link Where#ALREADY_RECORDED}). Un allenamento che non c'e' fa come {@link #find}.
     */
    public Found find(UUID userId, Read read, UUID chosen) {
        Activity activity = chosen == null ? null : activities.findByIdAndUserId(chosen, userId).orElse(null);
        if (activity == null) {
            return find(userId, read);
        }
        // Una seduta dell'app scelta dal suo «+» è come una scritta a mano (04/12, Luca: «se io carico gli screen su un
        // allenamento vuol dire che sono di quello»): fino ad allora si cercava per giorno e ora, saltando le sedute
        // dell'app, e la chat proponeva un allenamento nuovo.
        boolean byHand = (Activity.SOURCE_MANUAL.equals(activity.getSource())
                || Activity.SOURCE_PHOTO.equals(activity.getSource())
                || Activity.SOURCE_IN_APP.equals(activity.getSource()))
                && !writer.measuredBySomething(userId, activity.getId());
        return new Found(byHand ? Where.ON_THE_ONE_WRITTEN : Where.ALREADY_RECORDED, activity);
    }

    /**
     * Dove va la foto, fra gli allenamenti di quel giorno dello stesso sport. Uno che un dispositivo ha misurato con gli
     * stessi numeri vince, anche se accanto ce n'è uno scritto a mano; uno con numeri diversi è un altro allenamento (i
     * 15 km del mattino con l'orologio, i 7 della sera senza) e non conta. Uno letto da una foto di prima è come uno
     * scritto a mano: la lettura nuova ci va sopra. Una seduta dell'app che parte a meno di un'ora dallo screen è
     * quell'allenamento, e passa davanti agli scritti a mano ({@link #sameSession}, 04/12).
     */
    public Found find(UUID userId, Read read) {
        ZoneId zone = clock.zoneOf(userId);
        List<Activity> sameSport = activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(userId,
                        read.day().atStartOfDay(zone).toInstant(), read.day().plusDays(1).atStartOfDay(zone).toInstant())
                .stream()
                .filter(activity -> SportType.normalize(activity.getSportType()) == read.sport())
                .toList();
        List<Activity> written = new ArrayList<>();
        Activity appSession = null;
        for (Activity activity : sameSport) {
            // Una seduta dell'app - dal vivo, a blocchi, con «Esegui» - nella stessa ora è quell'allenamento, e la foto
            // ci va sopra (04/12): le ripetute registrate dal vivo alle 17:40 e gli screen di Garmin della stessa corsa.
            // Fino ad allora le sedute dell'app si saltavano, la chat proponeva un allenamento nuovo, e al «sì» la porta
            // degli import lo univa comunque alla seduta: «non fa nulla», perché un allenamento nuovo non c'era.
            if (Activity.SOURCE_IN_APP.equals(activity.getSource())
                    && !writer.measuredBySomething(userId, activity.getId())) {
                if (appSession == null && sameSession(userId, activity, read)) {
                    appSession = activity;
                }
                continue;
            }
            // Scritto a mano, o letto da una foto di prima: una lettura nuova ci va sopra (10/10, «non ha caricato tutti i
            // dati che gli ho dato»). Uno che un dispositivo ha misurato no.
            boolean byHand = (Activity.SOURCE_MANUAL.equals(activity.getSource())
                    || Activity.SOURCE_PHOTO.equals(activity.getSource()))
                    && !writer.measuredBySomething(userId, activity.getId());
            if (!byHand) {
                if (sameWorkout(activity, read)) {
                    return new Found(Where.ALREADY_RECORDED, activity);
                }
                continue;
            }
            written.add(activity);
        }
        if (appSession != null) {
            return new Found(Where.ON_THE_ONE_WRITTEN, appSession);
        }
        if (written.isEmpty()) {
            return new Found(Where.NEW, null);
        }
        Activity closest = written.stream().min(Comparator.comparingDouble(activity -> apart(activity, read)))
                .orElseThrow();
        return written.size() == 1 && sameWorkout(closest, read)
                ? new Found(Where.ON_THE_ONE_WRITTEN, closest)
                : new Found(Where.IN_DOUBT, closest);
    }

    /**
     * Una seduta dell'app e la foto sono lo stesso allenamento se partono a meno di un'ora, la regola con cui la porta degli
     * import le unisce ({@link DuplicateWorkoutMerge#SAME_DISCIPLINE_WINDOW}): il telefono in mano misura altri metri
     * dell'orologio, e la distanza non lo dice. Senza l'ora sullo screen, come per uno scritto a mano.
     */
    private boolean sameSession(UUID userId, Activity session, Read read) {
        if (read.start() == null) {
            return sameWorkout(session, read);
        }
        Instant start = startOf(userId, read, null);
        return Duration.between(session.getStartTime(), start).abs()
                .compareTo(DuplicateWorkoutMerge.SAME_DISCIPLINE_WINDOW) < 0;
    }

    /** Lo stesso allenamento: la distanza, quando tutti e due l'hanno, o la durata (vedi {@link #SAME_DISTANCE_SHARE}). */
    static boolean sameWorkout(Activity written, Read read) {
        if (written.getDistanceMeters() != null && read.km() != null) {
            double theirs = written.getDistanceMeters().doubleValue() / 1000.0;
            double mine = read.km().doubleValue();
            return Math.abs(theirs - mine) <= Math.max(SAME_DISTANCE_LEAST_KM, Math.max(theirs, mine) * SAME_DISTANCE_SHARE);
        }
        Integer theirs = written.getDurationSeconds();
        return theirs != null && Math.abs(theirs - read.durationSeconds())
                <= Math.max(SAME_DURATION_LEAST_S, Math.max(theirs, read.durationSeconds()) * SAME_DURATION_SHARE);
    }

    /** Quanto è lontano uno scritto a mano dalla foto, per scegliere il più vicino: in parti della foto. */
    private static double apart(Activity written, Read read) {
        if (written.getDistanceMeters() != null && read.km() != null) {
            return Math.abs(written.getDistanceMeters().doubleValue() / 1000.0 - read.km().doubleValue())
                    / read.km().doubleValue();
        }
        Integer theirs = written.getDurationSeconds();
        return theirs == null ? Double.MAX_VALUE : Math.abs(theirs - read.durationSeconds()) / (double) read.durationSeconds();
    }

    /**
     * Un allenamento nuovo con i numeri della foto, dalla porta di ogni import: un dispositivo che lo ha già in quel
     * momento lo riceve come una sua seconda registrazione, e un orologio che arriva dopo ci si unisce e vince.
     *
     * @return l'allenamento, nuovo o quello a cui si è unito
     */
    @Transactional
    public UUID create(UUID userId, Read read, Locale locale) {
        Instant start = startOf(userId, read, null);
        NewActivity row = asImport(userId, read, start, UUID.randomUUID().toString());
        ActivityService.WriteResult written = writer.createWithResult(userId, row, sportName(read.sport(), locale));
        writeTheLaps(userId, written.activityId(), read);
        writeTheCharts(userId, written.activityId(), read, start);
        events.publishEvent(new ActivityImportedEvent(userId, written.activityId()));
        log.info("Recorded a {} workout read from a photo for user {} ({})", read.sport().id(), userId,
                written.disposition());
        return written.activityId();
    }

    /**
     * I numeri della foto sopra allo scritto a mano ({@link ActivityService#takeThePhoto}).
     *
     * @return false quando nel frattempo un dispositivo ci si è unito, o non è più dell'atleta: non si scrive niente
     */
    @Transactional
    public boolean attach(UUID userId, UUID activityId, Read read) {
        Activity written = activities.findByIdAndUserId(activityId, userId).orElse(null);
        if (written == null) {
            return false;
        }
        if (writer.measuredBySomething(userId, activityId)) {
            return fill(userId, written, missingFrom(userId, written, read));
        }
        if (Activity.SOURCE_IN_APP.equals(written.getSource())) {
            return onTheAppSession(userId, written, read);
        }
        Instant start = startOf(userId, read, written.getStartTime());
        String observation = writer.photoObservationOf(userId, activityId);
        if (!writer.takeThePhoto(userId, activityId, asImport(userId, read, start,
                observation != null ? observation : UUID.randomUUID().toString()))) {
            return false;
        }
        writeTheLaps(userId, activityId, read);
        writeTheCharts(userId, activityId, read, start);
        log.info("Put the figures of a photo on hand-written activity {} for user {}", activityId, userId);
        return true;
    }

    /**
     * Quello che manca a un allenamento che un dispositivo ha misurato, dalla foto (01/11, Luca: <i>«ho caricato screen ma
     * non ha voluto integrare i dati mancanti solo perché alcuni lo aveva già»</i>): la lettura con dentro solo le cifre
     * che il dispositivo non ha - il battito, la cadenza, il dislivello, le calorie, la potenza, la dinamica di corsa - i
     * giri se non ne ha, e i grafici se non ha una serie sua. Distanza, durata e giorno restano quelli della lettura, ma
     * scrivendo non prendono il posto dei suoi ({@code DuplicateWorkoutMerge.enrich}).
     */
    public Read missingFrom(UUID userId, Activity measured, Read read) {
        RunningForm form = read.form();
        RunningForm missingForm = new RunningForm(
                measured.getAvgVerticalOscillationMm() == null ? form.verticalOscillationMm() : null,
                measured.getAvgVerticalRatio() == null ? form.verticalRatioPercent() : null,
                measured.getAvgGroundContactMs() == null ? form.groundContactMs() : null);
        boolean hasLaps = laps.withLaps(userId, List.of(measured.getId())).contains(measured.getId());
        boolean hasSeries = intake.hasSeries(userId, measured.getId());
        return new Read(read.sport(), read.day(), read.start(), read.durationSeconds(), read.km(),
                measured.getAvgHr() == null ? read.avgHr() : null,
                measured.getMaxHr() == null ? read.maxHr() : null,
                measured.getAvgCadence() == null ? read.cadence() : null,
                measured.getElevationGainMeters() == null ? read.elevationM() : null,
                measured.getCalories() == null ? read.kcal() : null,
                measured.getAvgPowerWatts() == null ? read.avgWatts() : null,
                measured.getMaxPowerWatts() == null ? read.maxWatts() : null,
                hasLaps ? List.of() : read.laps(), missingForm, hasSeries ? List.of() : read.curves());
    }

    /** Se la lettura porta qualcosa oltre a distanza e durata: quello che {@link #missingFrom} lascia da aggiungere. */
    public static boolean addsSomething(Read read) {
        return read.avgHr() != null || read.maxHr() != null || read.cadence() != null || read.elevationM() != null
                || read.kcal() != null || read.avgWatts() != null || read.maxWatts() != null || read.laps().size() >= 2
                || !read.form().isEmpty() || !read.curves().isEmpty();
    }

    /** Quello che manca, scritto su un allenamento del dispositivo: i suoi numeri restano, l'inizio resta il suo. */
    private boolean fill(UUID userId, Activity measured, Read missing) {
        if (!addsSomething(missing)) {
            return false;
        }
        String observation = writer.photoObservationOf(userId, measured.getId());
        NewActivity row = asImport(userId, missing, measured.getStartTime(),
                observation != null ? observation : UUID.randomUUID().toString());
        if (!writer.fillFromPhoto(userId, measured.getId(), row, missing.form())) {
            return false;
        }
        writeTheLaps(userId, measured.getId(), missing);
        writeTheCurves(userId, measured.getId(), missing, measured.getStartTime());
        log.info("Filled what a device left empty on activity {} for user {} from a photo", measured.getId(), userId);
        return true;
    }

    /**
     * La foto su una seduta dell'app che nessun dispositivo ha misurato (04/12): la riga resta della seduta - il suo
     * inizio, preso dall'orologio del server, e il collegamento alle ripetute e alle serie - e prende i numeri della foto
     * come da un orologio ({@link ActivityService#photoOnTheAppSession}), con i giri se non ne ha e i grafici.
     */
    private boolean onTheAppSession(UUID userId, Activity session, Read read) {
        String observation = writer.photoObservationOf(userId, session.getId());
        NewActivity row = asImport(userId, read, session.getStartTime(),
                observation != null ? observation : UUID.randomUUID().toString());
        if (!writer.photoOnTheAppSession(userId, session.getId(), row)) {
            return false;
        }
        writeTheLaps(userId, session.getId(), read);
        writeTheCharts(userId, session.getId(), read, session.getStartTime());
        log.info("Put the figures of a photo on app session {} for user {}", session.getId(), userId);
        return true;
    }

    /**
     * L'inizio: il giorno e l'ora dello screen. Senza l'ora, quella dello scritto a mano; senza nessuno dei due, adesso
     * per una foto di oggi e mezzogiorno per un giorno passato - un'ora inventata, ma su quel giorno.
     */
    private Instant startOf(UUID userId, Read read, Instant written) {
        ZoneId zone = clock.zoneOf(userId);
        if (read.start() != null) {
            return read.day().atTime(read.start()).atZone(zone).toInstant();
        }
        if (written != null) {
            return written;
        }
        Instant now = Instant.now();
        return read.day().equals(now.atZone(zone).toLocalDate()) ? now
                : read.day().atTime(LocalTime.NOON).atZone(zone).toInstant();
    }

    /**
     * La riga come la legge ogni import. La cadenza di una corsa si salva per gamba, come la salva Garmin
     * ({@code Cadence}): lo screen dice 172 passi, la colonna 86. Il carico è il TRIMP dal battito quando lo screen lo
     * dà, la stima dello scritto a mano quando no; le calorie quelle dello screen, o niente, e la pagina le stima.
     */
    NewActivity asImport(UUID userId, Read read, Instant start, String externalId) {
        Double meters = read.km() == null ? null : read.km().doubleValue() * 1000.0;
        Double pace = read.km() == null ? null : read.durationSeconds() / read.km().doubleValue();
        Integer cadence = read.cadence() == null ? null
                : read.sport().cadencePerLeg() ? Integer.valueOf(Math.round(read.cadence() / 2f)) : read.cadence();
        return new NewActivity(start, read.sport().id(), read.durationSeconds(), read.durationSeconds(), meters,
                read.avgHr(), read.maxHr(), pace, read.avgWatts(), read.maxWatts(), cadence,
                read.elevationM() == null ? null : read.elevationM().doubleValue(), read.kcal(),
                trainingLoad(userId, read), externalId, Activity.SOURCE_PHOTO);
    }

    private Double trainingLoad(UUID userId, Read read) {
        AthleteProfile profile = profileOf(userId);
        if (read.avgHr() != null) {
            Integer most = profile == null ? null : profile.effectiveMaxHr();
            if (most == null || (read.maxHr() != null && read.maxHr() > most)) {
                most = read.maxHr();
            }
            Double fromTheHeart = load.calculate(read.durationSeconds(), read.avgHr(), most, null);
            if (fromTheHeart != null) {
                return fromTheHeart;
            }
        }
        BigDecimal meters = read.km() == null ? null : read.km().multiply(BigDecimal.valueOf(1000));
        return effort.of(read.sport(), meters, read.durationSeconds(), profile, null).trainingLoad();
    }

    private AthleteProfile profileOf(UUID userId) {
        try {
            return users.getProfile(userId);
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** I giri dello screen, con la fonte: quelli di un dispositivo arrivato dopo li sostituiscono. */
    private void writeTheLaps(UUID userId, UUID activityId, Read read) {
        if (read.laps().size() < 2) {
            return;
        }
        List<ActivityLap> asLaps = new ArrayList<>();
        for (Lap lap : read.laps()) {
            asLaps.add(new ActivityLap(asLaps.size() + 1, lap.seconds(),
                    lap.distanceM() == null ? null : lap.distanceM().doubleValue()));
        }
        if (laps.writeIfNone(userId, activityId, Activity.SOURCE_PHOTO, asLaps) > 0) {
            events.publishEvent(new ActivityLapsWritten(userId, activityId));
        }
    }

    /**
     * La dinamica di corsa e i grafici dello screen (14/10). Le curve entrano come stima ({@link
     * TelemetryIntake#acceptEstimate}): su un allenamento che un dispositivo ha già misurato non si scrivono, e la serie
     * di un orologio (il suo .FIT) che arriva dopo le sostituisce. Su un allenamento creato da una foto la dinamica è
     * della foto; dove si unisce un .FIT, è del .FIT.
     */
    private void writeTheCharts(UUID userId, UUID activityId, Read read, Instant start) {
        writer.recordRunningForm(userId, activityId, read.form());
        writeTheCurves(userId, activityId, read, start);
    }

    /** I grafici soli: su un allenamento che un dispositivo ha misurato la dinamica la scrive {@link #fill}, solo dove manca. */
    private void writeTheCurves(UUID userId, UUID activityId, Read read, Instant start) {
        List<ParsedSample> samples = samplesOf(read, start);
        if (!samples.isEmpty()) {
            TelemetryIntake.Result taken = intake.acceptEstimate(userId, activityId, start, read.durationSeconds(),
                    samples);
            log.info("Charts of a photo on activity {} for user {}: {} ({} readings)", activityId, userId,
                    taken.outcome(), taken.written());
        }
    }

    // ---------- le parole ----------

    /** «Corsa del 10/10: 7,47 km in 38:12 (5:07/km), battito medio 158, massimo 176, 6 giri». */
    public String describe(Read read, Locale locale) {
        String time = ActivityLap.time(read.durationSeconds(), false);
        String main = read.km() != null
                ? message(locale, "workout.photo.distance", kmLabel(read.km(), locale), time,
                        Pace.perKm(read.durationSeconds() / read.km().doubleValue()))
                : message(locale, "workout.photo.time", time);
        StringBuilder text = new StringBuilder(message(locale, "workout.photo.head",
                sportName(read.sport(), locale), dayLabel(read.day(), locale), main));
        extras(read, locale).forEach(piece -> text.append(", ").append(piece));
        return text.toString();
    }

    /** Quello che una lettura aggiunge a distanza e durata, «battito medio 169, massimo 183, 10 giri…»: per la domanda. */
    public String describeTheExtras(Read read, Locale locale) {
        return String.join(", ", extras(read, locale));
    }

    private List<String> extras(Read read, Locale locale) {
        List<String> more = new ArrayList<>();
        if (read.avgHr() != null && read.maxHr() != null) {
            more.add(message(locale, "workout.photo.heart", read.avgHr(), read.maxHr()));
        } else if (read.avgHr() != null) {
            more.add(message(locale, "workout.photo.heartAverage", read.avgHr()));
        }
        if (read.cadence() != null) {
            more.add(message(locale, "workout.photo.cadence", read.cadence()));
        }
        if (read.elevationM() != null) {
            more.add(message(locale, "workout.photo.elevation", read.elevationM()));
        }
        if (read.kcal() != null) {
            more.add(message(locale, "workout.photo.kcal", read.kcal()));
        }
        if (read.avgWatts() != null && read.maxWatts() != null) {
            more.add(message(locale, "workout.photo.power", read.avgWatts(), read.maxWatts()));
        } else if (read.avgWatts() != null) {
            more.add(message(locale, "workout.photo.powerAverage", read.avgWatts()));
        }
        if (read.laps().size() >= 2) {
            more.add(message(locale, "workout.photo.laps", read.laps().size()));
        }
        // La dinamica di corsa e i grafici (14/10): l'atleta vede che sono stati letti prima di dire sì.
        java.text.NumberFormat one = java.text.NumberFormat.getNumberInstance(locale);
        one.setMaximumFractionDigits(1);
        one.setMinimumFractionDigits(1);
        if (read.form().verticalOscillationMm() != null) {
            more.add(message(locale, "workout.photo.oscillation",
                    one.format(read.form().verticalOscillationMm().doubleValue() / 10.0)));
        }
        if (read.form().verticalRatioPercent() != null) {
            more.add(message(locale, "workout.photo.ratio", one.format(read.form().verticalRatioPercent())));
        }
        if (read.form().groundContactMs() != null) {
            more.add(message(locale, "workout.photo.contact", read.form().groundContactMs()));
        }
        if (!read.curves().isEmpty()) {
            more.add(message(locale, "workout.photo.charts", read.curves().size()));
        }
        return more;
    }

    /** «Corsa delle 21:29, 7,5 km in 38:00»: lo scritto a mano, come l'atleta lo riconosce. */
    public String describe(Activity written, Locale locale) {
        ZoneId zone = clock.zoneOf(written.getUserId());
        String hour = written.getStartTime().atZone(zone).toLocalTime()
                .format(DateTimeFormatter.ofPattern("HH:mm", locale));
        String time = written.getDurationSeconds() == null ? "" : ActivityLap.time(written.getDurationSeconds(), false);
        String name = written.getTitle() == null || written.getTitle().isBlank()
                ? sportName(SportType.normalize(written.getSportType()), locale) : written.getTitle();
        return written.getDistanceMeters() == null
                ? message(locale, "workout.photo.writtenTime", name, hour, time)
                : message(locale, "workout.photo.written", name, hour,
                        kmLabel(written.getDistanceMeters().divide(BigDecimal.valueOf(1000)), locale), time);
    }

    /** «che avevi scritto a mano», «letto da una foto prima»: da dove vengono i numeri che la foto sostituisce. */
    public String origin(Activity written, Locale locale) {
        return message(locale, Activity.SOURCE_PHOTO.equals(written.getSource()) ? "workout.photo.origin.photo"
                : Activity.SOURCE_IN_APP.equals(written.getSource()) ? "workout.photo.origin.app"
                : "workout.photo.origin.manual");
    }

    private String sportName(SportType sport, Locale locale) {
        return messages.getMessage("sport." + sport.id().toLowerCase(Locale.ROOT), null, locale);
    }

    private String dayLabel(LocalDate day, Locale locale) {
        return day.format(DateTimeFormatter.ofPattern(message(locale, "workout.photo.dayPattern"), locale));
    }

    /** «7,47», «7,5», «10»: due decimali al più, senza gli zeri in coda. */
    static String kmLabel(BigDecimal km, Locale locale) {
        java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(locale);
        format.setMaximumFractionDigits(2);
        format.setMinimumFractionDigits(0);
        format.setGroupingUsed(false);
        return format.format(km.setScale(2, RoundingMode.HALF_UP));
    }

    private String message(Locale locale, String key, Object... arguments) {
        return messages.getMessage(key, arguments, locale);
    }
}
