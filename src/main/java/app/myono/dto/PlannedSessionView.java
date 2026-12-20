package app.myono.dto;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.UUID;

import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * One planned session, as a page shows it.
 *
 * <p>A DTO rather than the entity, which is a rule here and not a preference: templates never see a
 * JPA entity, so nothing can lazy-load mid-render and no template can reach a field it has no
 * business reading.
 *
 * <p>The formatting lives in this record instead of in the template because every one of these
 * decisions has a wrong answer that looks fine. A missing time must print nothing rather than
 * midnight; a distance must print "8 km" and not "8.0 km"; a weekday must come from the athlete's
 * own locale rather than from a hard-coded list. Each of those is one method here and one expression
 * in the page.
 *
 * @param planName the gym routine's name when the session points at one, else null — resolved by the
 *     service, because a template asking for it row by row is a query per row
 * @param actualKm what was actually recorded, when a workout closed this session; null otherwise
 * @param actualMin the same for the length of it, in minutes
 * @param sportName il nome che l'atleta ha scritto per «Altro sport» (V222), o null: lo dice {@link #ownName()}
 */
public record PlannedSessionView(
        UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
        BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
        String note, PlannedStatus status, BigDecimal actualKm, Integer actualMin, SessionKind kind,
        String skipNote, Short stations, String sportName) {

    /** Senza il nome di «Altro sport» (V222): la forma di prima, che ogni prova gia' costruisce. */
    public PlannedSessionView(UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
            String note, PlannedStatus status, BigDecimal actualKm, Integer actualMin, SessionKind kind,
            String skipNote, Short stations) {
        this(id, sport, plannedOn, plannedAt, distanceKm, durationMin, planId, planName, note, status, actualKm,
                actualMin, kind, skipNote, stations, null);
    }

    /** Senza le stazioni (V141): la forma di prima, che ogni prova gia' costruisce. */
    public PlannedSessionView(UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
            String note, PlannedStatus status, BigDecimal actualKm, Integer actualMin, SessionKind kind,
            String skipNote) {
        this(id, sport, plannedOn, plannedAt, distanceKm, durationMin, planId, planName, note, status, actualKm,
                actualMin, kind, skipNote, null);
    }

    /** Una seduta senza le parole del salto: la forma di prima di V129, che ogni prova gia' costruisce. */
    public PlannedSessionView(UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
            String note, PlannedStatus status, BigDecimal actualKm, Integer actualMin, SessionKind kind) {
        this(id, sport, plannedOn, plannedAt, distanceKm, durationMin, planId, planName, note, status, actualKm,
                actualMin, kind, null);
    }

    /** Una seduta di cui non si sa il tipo: scritta a mano, o proposta e non ancora sul calendario. */
    public PlannedSessionView(UUID id, SportType sport, LocalDate plannedOn, LocalTime plannedAt,
            BigDecimal distanceKm, Short durationMin, UUID planId, String planName,
            String note, PlannedStatus status, BigDecimal actualKm, Integer actualMin) {
        this(id, sport, plannedOn, plannedAt, distanceKm, durationMin, planId, planName, note, status, actualKm,
                actualMin, null);
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    /** A session with nothing recorded against it yet, which is most of them. */
    public static PlannedSessionView of(PlannedSession session, String planName) {
        return of(session, planName, null, null);
    }

    public static PlannedSessionView of(PlannedSession session, String planName,
            BigDecimal actualKm, Integer actualMin) {
        return new PlannedSessionView(
                session.getId(), session.getSport(), session.getPlannedOn(), session.getPlannedAt(),
                session.getDistanceKm(), session.getDurationMin(), session.getPlanId(), planName,
                session.getNote(), session.getStatus(), actualKm, actualMin, session.getSessionKind(),
                session.getSkipNote(), session.getStations(), session.getSportName());
    }

    /** The message-key suffix for the discipline, so no template spells a sport of its own. */
    public String sportSuffix() {
        return sport.name().toLowerCase(Locale.ROOT);
    }

    /** The colour of the session in the calendar, by discipline and kind ({@link SessionTint}). */
    public String tint() {
        return SessionTint.of(sportSuffix(), kind);
    }

    /** The discipline's shape, or the initial of a written sport ({@link SportType#iconFor(String, String)}). */
    public String iconName() {
        return SportType.iconFor(sportSuffix(), sportName);
    }

    /**
     * Il nome che l'atleta ha scritto per uno sport che l'app non ha («Motocross», 08/11), o null: le pagine scrivono
     * {@code ${s.ownName()} ?: #{'sport.' + ${s.sportSuffix()}}}, e dove l'atleta non ha scritto niente resta «Altro sport».
     */
    public String ownName() {
        return sport == SportType.OTHER && sportName != null && !sportName.isBlank() ? sportName : null;
    }

    /**
     * The weekday in the athlete's language — "giovedì", "Thursday".
     *
     * <p>From Java's own locale data rather than eight message keys per language: the names of the
     * days are not something this application should be maintaining a translation of.
     *
     * @param locale the request's locale, which is the athlete's chosen language
     */
    public String dayName(Locale locale) {
        return plannedOn.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    /** "13/08", for the line under the weekday. */
    public String dayLabel() {
        return DAY.format(plannedOn);
    }

    /**
     * Il giorno della settimana corto, «gio», per la riga piccola di una riga d'elenco: a 360 punti
     * il nome intero si prende lo spazio dei numeri.
     */
    public String dayShort(Locale locale) {
        return plannedOn.getDayOfWeek().getDisplayName(TextStyle.SHORT, locale);
    }

    /** Il numero del giorno, «12», nella casella della riga (taglio 3, come la riga di una gara). */
    public String dayNumber() {
        return Days.number(plannedOn);
    }

    /**
     * Il mese, «OTT», sotto il numero nella casella: la stessa funzione della riga di una gara
     * ({@link Days#month}). L'elenco fuori settimana arriva a un mese avanti e alla settimana
     * scorsa, e «3 GIO» non direbbe di quale mese.
     */
    public String monthLabel(Locale locale) {
        return Days.month(plannedOn, locale);
    }

    /**
     * L'anno, «2027», solo quando non è quello di oggi; altrimenti {@code null}. A fine dicembre
     * l'elenco arriva a gennaio, e «12 GEN» da solo si leggerebbe all'indietro.
     *
     * @param today l'oggi dell'atleta, che questo record non conosce
     */
    public String yearLabel(LocalDate today) {
        return today == null || plannedOn.getYear() == today.getYear() ? null
                : Integer.toString(plannedOn.getYear());
    }

    /** "18:30", or an empty string when the athlete only committed to a day. */
    public String timeLabel() {
        return plannedAt == null ? "" : CLOCK.format(plannedAt);
    }

    public boolean hasTime() {
        return plannedAt != null;
    }

    public boolean hasDistance() {
        return distanceKm != null;
    }

    public boolean hasDuration() {
        return durationMin != null;
    }

    public boolean hasPlan() {
        return planId != null && planName != null;
    }

    /** Le stazioni di una seduta di Hyrox (V141), quando le ha. */
    public boolean hasStations() {
        return stations != null && stations > 0;
    }

    public boolean hasNote() {
        return note != null && !note.isBlank();
    }

    /**
     * La chiave del nome del tipo di seduta - «Ripetute», «Lungo», «Fondo lento» - o null quando il tipo non dice
     * niente di piu' della disciplina.
     *
     * <p>Il titolo della carta «In programma · oggi» si adatta a quello che c'e' in programma (Luca, 29/09:
     * <i>«non sempre le ripetute: "corsa lungo lento", "corsa easy run" ecc., idem per le altre discipline»</i>), e il
     * tipo lo scrive il generatore del programma nella colonna che serve a riorganizzare la settimana, non lo si
     * indovina da una nota. Forza e riposo no: «Palestra» e' gia' quello che si fa, e senza tipo il titolo e' la sola
     * disciplina (Luca, 29/09: «se non ci sono tipi di seduta per una disciplina metti solo il nome della disciplina e stop»).
     */
    public String kindKey() {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case EASY_RUN, LONG_RUN, QUALITY, COMPROMISED, RACE, METCON -> "programme.kind." + kind.messageSuffix();
            case STRENGTH, REST -> null;
        };
    }

    /**
     * Quale foto ha la carta di QUESTA seduta, o niente (Luca, 29/09: <i>«quando sono previste piu' discipline devono
     * esserci altrettante card, ognuna con la sua immagine della disciplina, una sopra l'altra in home»</i>).
     *
     * <p>La corsa e il nuoto la hanno dalla disciplina; la forza e l'allenamento generico hanno quella della palestra
     * ({@code "gym"}), o quella di Hyrox o di CrossFit se l'atleta ha dichiarato uno dei due ({@code declared}, che oggi la
     * home non passa: le due foto sono pronte e la logica che le sceglie no). La camminata ha la sua, sul tapis roulant
     * (Luca, 29/09): scura e in bianco e nero, come le altre.
     *
     * @param declared {@code "hyrox"}, {@code "crossfit"} o nulla, e allora quella della palestra
     * @return {@code "run"}, {@code "swim"}, {@code "walk"}, {@code "trek"}, {@code "gym"}, {@code "hyrox"},
     *         {@code "ocr"}, {@code "crossfit"}, {@code "other"} (lo sport scritto dall'atleta, 08/11) o {@code null}
     */
    public String photo(String declared) {
        String photo = photoOf(sport);
        return "gym".equals(photo) && declared != null ? declared : photo;
    }

    /**
     * La foto della carta di una disciplina, o null: la stessa per una seduta e per la carta di un test di quella disciplina
     * (03/11, Luca: «con stessa foto della disciplina del test»), una tabella sola.
     */
    public static String photoOf(SportType sport) {
        if (sport == null) {
            return null;
        }
        return switch (sport) {
            case RUNNING -> "run";
            case SWIMMING -> "swim";
            case WALKING -> "walk";
            // Dal 03/10: il trekking ha le sue tre foto, e Hyrox, OCR e CrossFit, discipline, le loro.
            case HIKING -> "trek";
            case TRAIL -> "trail";
            case HYROX -> "hyrox";
            case OCR -> "ocr";
            case CROSSFIT -> "crossfit";
            case STRENGTH, TRAINING -> "gym";
            // Dal 08/11 lo sport scritto dall'atleta ha la sua, il riquadro «Custom activity» (Luca).
            case OTHER -> "other";
            default -> null;
        };
    }

    /**
     * "8 km", never "8.0 km" — and "8,5" for an athlete reading in Italian.
     *
     * <p>Two decisions in one method. The trailing zero goes because the column is a one-decimal
     * numeric, so a whole number arrives as {@code 8.0}: the tenth matters when somebody plans 8.5
     * and is noise when they plan 8. And the separator follows the athlete's language, because the
     * rest of the application already prints {@code 8,4 km} through Thymeleaf's own number
     * formatting — a page spelling it {@code 8.4} would be the only one that did.
     *
     * <p>It also closes a small dishonesty: the form accepts {@code 8,5} from an Italian keyboard,
     * so printing it back as {@code 8.5} is answering somebody's own number in a different
     * language.
     *
     * @param locale the request's locale, which is the athlete's chosen language
     */
    public String distanceLabel(Locale locale) {
        return format(distanceKm, locale);
    }

    public boolean isOpen() {
        return status == PlannedStatus.PLANNED;
    }

    public boolean isDone() {
        return status == PlannedStatus.DONE;
    }

    /** Saltata: né da fare né fatta, di proposito o per un giorno passato senza. */
    public boolean isSkipped() {
        return status == PlannedStatus.SKIPPED;
    }

    /**
     * Still open, and the day has passed.
     *
     * <p>Shown differently rather than hidden: a session nobody did and nobody skipped is the most
     * useful thing on this page, and quietly dropping it would make the page a record of successes.
     *
     * @param today the athlete's today, passed in because this record does not know where they are
     */
    public boolean isOverdue(LocalDate today) {
        return isOpen() && today != null && plannedOn.isBefore(today);
    }

    /**
     * Passata da più di tre giorni: la pagina non offre più i fogli delle caselle, «Salta», «Rimetti» ed «Elimina»
     * (04/11, {@link app.myono.model.PlannedSession#isFinal}). Il servizio li rifiuta comunque.
     */
    public boolean isFinal(LocalDate today) {
        return app.myono.model.PlannedSession.isFinal(plannedOn, today);
    }

    /**
     * Con «Inizia» nelle sue caselle (06/11): da fare, non una gara e non passata da più di tre giorni. Di un altro giorno
     * anche: iniziandola passa a oggi ({@code PlannedSessionService.bringToToday}).
     */
    public boolean isStartable(LocalDate today) {
        return isOpen() && today != null && !isFinal(today) && kind != SessionKind.RACE;
    }

    /** Fatta o definitiva: le sue caselle si leggono e non aprono niente. */
    public boolean isLocked(LocalDate today) {
        return isDone() || isFinal(today);
    }

    // ---------- una seduta di ripetute: il totale, e di cosa ----------

    /**
     * Le ripetute scritte nella nota: {@code 4×1.000 m}, {@code 5×1,000 m}, {@code 8×400 m}.
     *
     * <p>La nota la scrive il programma con {@code programme.detail.reps}, i metri formattati nella
     * lingua dell'atleta - quindi il separatore delle migliaia può essere un punto o una virgola.
     * Una nota scritta a mano che dice la stessa cosa si legge allo stesso modo, ed è giusto: dice
     * la stessa cosa.
     */
    private static final java.util.regex.Pattern REPS = java.util.regex.Pattern.compile(
            "(\\d{1,2})\\s*[×xX]\\s*(\\d{1,2}[.,]\\d{3}|\\d{2,4})\\s*m(?![A-Za-z])");

    /**
     * Se i chilometri di questa seduta sono un totale con dentro delle ripetute.
     *
     * <p>Riportato così: <i>«Continua a parlare di 8 km di corsa oggi ma in realtà ho previsto 4 km
     * di ripetute»</i>. Il programma scrive una seduta di ripetute come {@code 4 + ripetute} km
     * ({@code ProgrammeWriter.Intervals.totalKm}): 4×1000 è una seduta da 8, con riscaldamento e
     * defaticamento dentro. Il totale è giusto e resta - è quello che conta nel chilometraggio della
     * settimana - ma nessuno lo diceva: la tessera scriveva «Corsa 8 km» sopra «4×1.000 m», e il
     * coach ne ha fatto «ripetute di 8 km».
     *
     * <p>Calcolato in lettura e non scritto nella riga, perché le sedute già in agenda devono dirlo
     * anche loro. Solo per la corsa, e solo quando dopo le ripetute resta qualcosa: 4×1000 su una
     * seduta da 4 km sono già tutta la seduta, e dividerla vorrebbe dire inventare un riscaldamento.
     */
    public boolean hasSplit() {
        BigDecimal work = intervalKm();
        return work != null && distanceKm.compareTo(work) > 0;
    }

    /** I chilometri delle ripetute soltanto: «4» in una seduta da 8 con 4×1000. */
    public String intervalKmLabel(Locale locale) {
        return hasSplit() ? format(intervalKm(), locale) : "";
    }

    /**
     * Il riscaldamento, che è anche il defaticamento: il resto diviso a metà.
     *
     * <p>A metà perché il programma non dice altro - scrive un totale - e metà prima e metà dopo è
     * come si corre una seduta di ripetute. Un numero solo per tutti e due, così la tessera e il
     * prompt non possono dire due metà diverse.
     */
    public String warmUpKmLabel(Locale locale) {
        if (!hasSplit()) {
            return "";
        }
        return format(distanceKm.subtract(intervalKm())
                .divide(BigDecimal.valueOf(2), 1, java.math.RoundingMode.HALF_UP), locale);
    }

    private BigDecimal intervalKm() {
        if (sport != SportType.RUNNING || distanceKm == null) {
            return null;
        }
        return intervalKmIn(note);
    }

    /**
     * I chilometri di ripetute scritti in una nota, o null se la nota non ne scrive.
     *
     * <p>Pubblico perche' la stessa lettura decide anche che una seduta scritta a mano e' di
     * qualita' ({@code WeekRearranger.kindOf}): due modi di riconoscere "4×1000" sarebbero due
     * risposte diverse sulla stessa riga.
     */
    public static BigDecimal intervalKmIn(String note) {
        if (note == null) {
            return null;
        }
        java.util.regex.Matcher reps = REPS.matcher(note);
        if (!reps.find()) {
            return null;
        }
        int times = Integer.parseInt(reps.group(1));
        int metres = Integer.parseInt(reps.group(2).replace(".", "").replace(",", ""));
        return BigDecimal.valueOf((long) times * metres).movePointLeft(3);
    }

    // ---------- what actually happened ----------

    /**
     * Whether there is a recorded workout to set beside the plan.
     *
     * <p>A closed session with no figures is normal, not a fault: a gym session is counted in
     * minutes and a walk from a watch with no GPS has no distance. The page shows what it has.
     */
    public boolean hasActual() {
        return actualKm != null || actualMin != null;
    }

    public String actualDistanceLabel(Locale locale) {
        return format(actualKm, locale);
    }

    /**
     * A distance the way the athlete writes one: at most one decimal, none when it is whole, and the
     * separator of their own language.
     *
     * <p>A fresh {@link DecimalFormat} each call rather than a shared one: the class is not
     * thread-safe, and a static instance shared across requests would eventually format one
     * athlete's kilometres with another's separator — a bug that appears only under load and looks
     * like nothing at all in a test.
     *
     * <p>Public because the seven-column strip prints kilometres too, and a second rule for writing
     * "7" and "7,5" would be a second rule to keep in step with this one.
     */
    public static String kilometres(BigDecimal km, Locale locale) {
        return format(km, locale);
    }

    private static String format(BigDecimal km, Locale locale) {
        if (km == null) {
            return "";
        }
        DecimalFormat oneDecimal = new DecimalFormat("0.#",
                DecimalFormatSymbols.getInstance(locale == null ? Locale.ROOT : locale));
        return oneDecimal.format(km);
    }

    /**
     * The gap between what was planned and what was done, as a percentage of the plan.
     *
     * <p>Only where both figures exist and the plan had a number in it. Null everywhere else, and
     * the page says nothing rather than inventing a comparison — "you did 100% of a session you
     * described as 'legs'" is not a fact about anything.
     *
     * <p>Distance where the plan was a distance, minutes where it was minutes: comparing a planned
     * distance against a recorded duration is the same category error the volume chart avoids.
     */
    public Integer percentOfPlan() {
        if (distanceKm != null && actualKm != null && distanceKm.signum() > 0) {
            return actualKm.multiply(BigDecimal.valueOf(100))
                    .divide(distanceKm, 0, java.math.RoundingMode.HALF_UP).intValue();
        }
        if (durationMin != null && actualMin != null && durationMin > 0) {
            return Math.round(actualMin * 100f / durationMin);
        }
        return null;
    }

    /**
     * Today or tomorrow, which read better than a date. Null for anything further out.
     *
     * <p>Sull'agenda apre la riga piccola di una seduta fuori settimana: la domenica, il lunedì dopo
     * sta in quell'elenco e si legge «domani», non «lun».
     */
    public String nearnessKey(LocalDate today) {
        if (today == null) {
            return null;
        }
        if (plannedOn.equals(today)) {
            return "planned.today";
        }
        return plannedOn.equals(today.plusDays(1)) ? "planned.tomorrow" : null;
    }
}
