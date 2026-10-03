package app.hybrx.dto;

import app.hybrx.model.SportType;
import java.math.BigDecimal;

/**
 * One row of the "what do you train?" list on the profile form.
 *
 * <p>A mutable bean rather than a record because Spring's form binding writes into it, and because
 * the form shows *every* selectable sport whether or not the athlete picked it — the checkbox state
 * is part of the row, not the absence of the row. That also keeps the indexes in
 * {@code disciplines[0].weeklyKm} stable between the GET and the POST, which is what makes indexed
 * binding work at all.
 *
 * <p>The ranges are the CHECK constraints', applied by {@code within} below when the row is read.
 * They are wide but finite: there to catch a typed extra zero, not to have an opinion about anyone's
 * training.
 */
public class DisciplineChoice {

    private String sport;
    private boolean selected;

    private BigDecimal weeklyKm;

    private Integer weeklySessions;

    /**
     * The discipline this one is done on the same day as, as a {@link SportType} id, or blank.
     *
     * <p>"Faccio palestra e poi camminata sempre nello stesso giorno, percio' devo poterle unire in
     * modo che la programmazione capisca che deve metterle nello stesso giorno."
     *
     * <p>A plain String with no annotation, read through the enum below: anything that is not a
     * declarable sport becomes no pairing at all rather than a rejected form. This is a preference,
     * and a hand-made value should cost the athlete nothing.
     */
    private String sameDayAs;

    /*
     * Quello che l'atleta dichiara del proprio livello. Tutto facoltativo, e tutto STRINGA tranne
     * gli anni: "leggibile" e' gia' la validazione - un passo battuto a meta' ("5:") o un
     * massimale con la virgola non devono trasformare l'invio in un errore di binding che rifiuta
     * la schermata intera. E' la stessa scelta di PlanSaveForm, per lo stesso motivo.
     */
    private Integer yearsTraining;

    /**
     * Il passo sul chilometro secco, in due caselle: i minuti e i secondi, come si scrivono. In secondi qui, mai
     * nel template.
     *
     * <p>Due passi e non uno, perche' <i>"il passo che tieni di solito"</i> non ha una risposta: il
     * passo che si tiene dipende da quanto si corre. Un 3:40 sul chilometro e un 3:40 sui cinque
     * sono due atleti diversi, e la distanza fra i due numeri e' esattamente cio' che dice se uno
     * e' veloce o se e' resistente.
     *
     * <p><b>Due caselle dal 03/10</b> (Luca: <i>«il campo passo sui 5 km e km secchi deve essere sempre con le
     * caselle minuti e secondi con i placeholder»</i>): era un campo solo, «4:05», e la tastiera numerica del
     * telefono non ha i due punti - si scriveva «04.00», o «04,» che non si leggeva. Le caselle sono quelle di
     * ogni durata della casa ({@code fragments/time-box}), e il dato salvato non cambia: i secondi.
     */
    private String paceOneKmMin;

    private String paceOneKmSec;

    /** Il passo sui cinque chilometri. Lo sa chi l'ha misurato: facoltativo dichiarato. */
    private String paceFiveKmMin;

    private String paceFiveKmSec;

    private String bestSquatKg;

    private String bestBenchKg;

    public DisciplineChoice() {
        // Spring instantiates one per indexed field during binding.
    }

    public DisciplineChoice(SportType sport) {
        this.sport = sport.id();
    }

    /**
     * The row as something to store, or {@code null} when the athlete did not tick it.
     *
     * <p>Targets are cleared for the unit this sport does not use, so a value left behind by
     * switching a checkbox on and off cannot be saved against the wrong column.
     */
    public AthleteDiscipline toDiscipline() {
        if (!selected) {
            return null;
        }
        SportType type = SportType.normalize(sport);
        // Both, not one or the other. This used to keep only the kilometres for a distance sport
        // and only the sessions for the rest, which meant a runner who wrote "15 km a week" had
        // declared no sessions at all - and the dashboard's percentage counts sessions, so their
        // running was left out of both the numerator and the denominator. An athlete training six
        // times a week read "0% of the 3 sessions you set yourself" and was counted as doing
        // nothing. A week is a number of sessions whatever the sport; distance is the extra a
        // runner or a cyclist can add, and dropping it for a gym session is right because there
        // is no distance to drop.
        return new AthleteDiscipline(type,
                type.isDistanceBased() ? within(weeklyKm, MAX_WEEKLY_KM) : null,
                within(weeklySessions, 21), partner(type), level(type));
    }

    /**
     * The column's range, as the page's {@code min}/{@code max} say it: out of it is "not said", as
     * for the pace below. Here and not in a {@code @Min}/{@code @Max}, which no handler triggered -
     * five of them bind this form without {@code @Valid} - so a request written by hand with 99
     * sessions reached the {@code CHECK} and came back a 500 (scan, giro 3, S-161).
     */
    private static Integer within(Integer value, int most) {
        return value != null && value >= 0 && value <= most ? value : null;
    }

    private static BigDecimal within(BigDecimal value, int most) {
        return value != null && value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(most)) <= 0
                ? value : null;
    }

    /** {@code chk_user_disciplines_km}. */
    private static final int MAX_WEEKLY_KM = 2000;

    /**
     * I km a settimana come si scrivono sulla pagina degli obiettivi: fino a quattro cifre, la virgola o
     * il punto, al più due decimali. Solo cifre ASCII, come {@link BodyWeightField#PATTERN}.
     *
     * <p>Il campo era {@code type="number"}, e Chromium in italiano perde la virgola: «12,5» diventava
     * 125, un numero valido, salvato in silenzio (26/09, taglio 6). Ora è di testo e il server controlla
     * la forma prima di leggerla ({@link #unreadableKm}). Sulla pagina il campo <b>non porta</b> questo
     * {@code pattern}: sta dentro «La tua settimana tipo», una piega chiusa per chi ha già risposto, e un campo
     * che il browser rifiuta dentro una piega chiusa non si può nemmeno segnalare - il modulo non parte
     * e non dice niente ({@code src/main/resources/templates/CLAUDE.md}). Il rifiuto lo fa il server,
     * che rimanda la pagina con la piega aperta e il testo scritto.
     *
     * <p>L'iscrizione ({@code onboarding/sports.html}) ha ancora il campo numerico: è il taglio 10.
     */
    public static final String KM_PATTERN = "[0-9]{1,4}([.,][0-9]{1,2})?";

    private static final java.util.regex.Pattern KM_SHAPE = java.util.regex.Pattern.compile(KM_PATTERN);

    /**
     * Qualcosa è stato scritto nei km, e non è una distanza che questo server scrive: una forma che
     * non è {@link #KM_PATTERN}, o più di {@value #MAX_WEEKLY_KM} km (che {@code within} avrebbe
     * tolto in silenzio). Il vuoto non lo è: vuol dire «nessun obiettivo di km».
     */
    public static boolean unreadableKm(String typed) {
        if (typed == null || typed.isBlank()) {
            return false;
        }
        String text = typed.strip();
        if (text.length() > TextLimits.WEEKLY_KM || !KM_SHAPE.matcher(text).matches()) {
            return true;
        }
        try {
            return Decimals.parse(text).compareTo(BigDecimal.valueOf(MAX_WEEKLY_KM)) > 0;
        } catch (NumberFormatException notANumber) {
            return true;
        }
    }

    /** I km come si leggono, per il {@code value} del campo: «12,5», «50», mai «12.50». */
    public static String kmForInput(BigDecimal km, java.util.Locale locale) {
        return BodyWeightField.forInput(km, locale);
    }

    /**
     * Il livello dichiarato, ripulito e tenuto solo dove vuol dire qualcosa.
     *
     * <p>Il passo solo a una disciplina che si misura in chilometri, i massimali solo alla forza:
     * un massimale di panca appeso al nuoto non e' un dato, e' un campo che qualcuno ha compilato
     * perche' era li'. Tenerli fuori qui - e non in chi legge - e' quello che rende la regola vera
     * ovunque invece che in chi se la ricorda.
     */
    private AthleteDiscipline.Level level(SportType type) {
        return new AthleteDiscipline.Level(
                within(yearsTraining, 80),
                type.isDistanceBased() ? paceInSeconds(paceOneKmMin, paceOneKmSec) : null,
                type.isDistanceBased() ? paceInSeconds(paceFiveKmMin, paceFiveKmSec) : null,
                type == SportType.STRENGTH ? decimal(bestSquatKg, 500) : null,
                type == SportType.STRENGTH ? decimal(bestBenchKg, 400) : null);
    }

    /**
     * Minuti e secondi in secondi, {@code 5} e {@code 30} in 330; null quando non e' detto o non si legge.
     *
     * <p>Qui illeggibile vuol dire "non l'ha detto": chi salva lo ha gia' rifiutato con la frase
     * ({@link #unreadablePace}, letto dal controller prima di salvare), e una richiesta scritta a mano che
     * arrivasse lo stesso non deve portare al database un valore fuori dal vincolo.
     */
    static Integer paceInSeconds(String minutes, String seconds) {
        if (blank(minutes) && blank(seconds)) {
            return null;
        }
        if (!WHOLE.matcher(minutes == null ? "" : minutes.strip()).matches()
                || !(blank(seconds) || WHOLE.matcher(seconds.strip()).matches())) {
            return null;
        }
        int sec = blank(seconds) ? 0 : Integer.parseInt(seconds.strip());
        if (sec > 59) {
            return null;
        }
        int total = Integer.parseInt(minutes.strip()) * 60 + sec;
        // Gli stessi estremi del vincolo sulla colonna, perche' un valore fuori intervallo non
        // deve arrivare al database e tornare indietro come un errore che nessuna schermata sa
        // spiegare: sotto i 2:00 c'e' il record del mondo, sopra i 15:00 si cammina.
        return total >= SHORTEST_PACE && total <= LONGEST_PACE ? total : null;
    }

    /**
     * Qualcosa e' stato scritto nelle due caselle del passo, e non e' un passo: i minuti mancano o non sono un
     * numero intero, i secondi non sono fra 0 e 59, o il tutto non sta fra 2:00 e 15:00 al km. Le due vuote non
     * lo sono: vuol dire «non lo so», ed e' facoltativo. I secondi vuoti con i minuti scritti sono zero, come
     * nel foglio del programma ({@code ProgrammeController.pace}).
     */
    public static boolean unreadablePace(String minutes, String seconds) {
        return !(blank(minutes) && blank(seconds)) && paceInSeconds(minutes, seconds) == null;
    }

    /** I minuti del passo come stanno nella casella, «4», dai secondi salvati; null se non c'e'. */
    public static String paceMinutes(Integer seconds) {
        return seconds == null ? null : String.valueOf(seconds / 60);
    }

    /** I secondi del passo come stanno nella casella, «05», dai secondi salvati; null se non c'e'. */
    public static String paceSeconds(Integer seconds) {
        return seconds == null ? null : String.format("%02d", seconds % 60);
    }

    /** Due minuti al chilometro: sotto c'e' il record del mondo. {@code chk_user_disciplines_pace}. */
    private static final int SHORTEST_PACE = 120;

    /** Quindici minuti al chilometro: oltre si cammina. {@code chk_user_disciplines_pace}. */
    private static final int LONGEST_PACE = 900;

    /** Una casella del passo: una o due cifre, come la lascia scrivere la pagina ({@code TextLimits.TIME_BOX}). */
    private static final java.util.regex.Pattern WHOLE = java.util.regex.Pattern.compile("[0-9]{1,2}");

    private static boolean blank(String typed) {
        return typed == null || typed.isBlank();
    }

    private static BigDecimal decimal(String typed, int most) {
        // Prima del numero: setScale qui sotto, su un «1e-99999999» che il confronto lascia passare,
        // lavora per secondi. Piu' lungo di quanto la pagina lascia scrivere vale come illeggibile.
        if (typed == null || typed.isBlank()
                || !TextLimits.fits(typed, TextLimits.DISCIPLINE_NUMBER)) {
            return null;
        }
        try {
            BigDecimal value = Decimals.parse(typed);
            return value.signum() >= 0 && value.compareTo(BigDecimal.valueOf(most)) <= 0
                    ? value.setScale(1, java.math.RoundingMode.HALF_UP) : null;
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    /** Vero solo per la forza: e' li' che i due massimali vogliono dire qualcosa. */
    public boolean isMaximalsAsked() {
        return SportType.normalize(sport) == SportType.STRENGTH;
    }

    public Integer getYearsTraining() {
        return yearsTraining;
    }

    public void setYearsTraining(Integer yearsTraining) {
        this.yearsTraining = yearsTraining;
    }

    public String getPaceOneKmMin() {
        return paceOneKmMin;
    }

    public void setPaceOneKmMin(String paceOneKmMin) {
        this.paceOneKmMin = paceOneKmMin;
    }

    public String getPaceOneKmSec() {
        return paceOneKmSec;
    }

    public void setPaceOneKmSec(String paceOneKmSec) {
        this.paceOneKmSec = paceOneKmSec;
    }

    public String getPaceFiveKmMin() {
        return paceFiveKmMin;
    }

    public void setPaceFiveKmMin(String paceFiveKmMin) {
        this.paceFiveKmMin = paceFiveKmMin;
    }

    public String getPaceFiveKmSec() {
        return paceFiveKmSec;
    }

    public void setPaceFiveKmSec(String paceFiveKmSec) {
        this.paceFiveKmSec = paceFiveKmSec;
    }

    /** Il passo sul km salvato, nelle due caselle: riaprire la schermata e salvare non lo deve cancellare. */
    public void setPaceOneKmSeconds(Integer seconds) {
        this.paceOneKmMin = paceMinutes(seconds);
        this.paceOneKmSec = paceSeconds(seconds);
    }

    /** Lo stesso per i cinque chilometri. */
    public void setPaceFiveKmSeconds(Integer seconds) {
        this.paceFiveKmMin = paceMinutes(seconds);
        this.paceFiveKmSec = paceSeconds(seconds);
    }

    public String getBestSquatKg() {
        return bestSquatKg;
    }

    public void setBestSquatKg(String bestSquatKg) {
        this.bestSquatKg = bestSquatKg;
    }

    public String getBestBenchKg() {
        return bestBenchKg;
    }

    public void setBestBenchKg(String bestBenchKg) {
        this.bestBenchKg = bestBenchKg;
    }

    /**
     * The declared partner, or null.
     *
     * <p>Null for anything that is not one of the sports somebody can declare, and null for itself:
     * "on the same day as itself" is not a statement. Which disciplines are actually selected is
     * settled when the set is stored — a pairing pointing at a discipline that was unticked in the
     * same submission is dropped there, where the whole set is visible.
     */
    private SportType partner(SportType self) {
        if (sameDayAs == null || sameDayAs.isBlank()) {
            return null;
        }
        for (SportType candidate : SportType.declarable()) {
            if (candidate.id().equals(sameDayAs) && candidate != self) {
                return candidate;
            }
        }
        return null;
    }

    /** True when a distance means something for this sport; the template adds a km field for it. */
    public String getSameDayAs() {
        return sameDayAs;
    }

    public void setSameDayAs(String sameDayAs) {
        this.sameDayAs = sameDayAs;
    }

    public boolean isDistanceBased() {
        return SportType.normalize(sport).isDistanceBased();
    }

    /** Whether the weekly-kilometres box belongs beside this one. See SportType.declaresWeeklyKm. */
    public boolean isWeeklyKmAsked() {
        return sport != null && SportType.valueOf(sport).declaresWeeklyKm();
    }

    /**
     * Which group of goals folds open under this discipline, or blank when it has none.
     *
     * <p>The page reads it to filter the goal rows: everything with this suffix belongs inside this
     * discipline's own fold. Blank for walking and trail, which have nothing to be training *for*
     * beyond doing them — and an empty fold under a checkbox promises something that is not there.
     */
    public String getGoalCategory() {
        SportType parsed = sport == null ? null : SportType.valueOf(sport);
        return parsed == null || parsed.goalCategory() == null
                ? "" : parsed.goalCategory().messageSuffix();
    }

    /** Whether anything opens under it at all. */
    public boolean isHasGoals() {
        return !getGoalCategory().isEmpty();
    }

    /** Lower-cased name, for building the {@code sport.*} message key in the template. */
    public String getMessageSuffix() {
        return SportType.normalize(sport).id().toLowerCase(java.util.Locale.ROOT);
    }

    public String getSport() {
        return sport;
    }

    public void setSport(String sport) {
        this.sport = sport;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public BigDecimal getWeeklyKm() {
        return weeklyKm;
    }

    public void setWeeklyKm(BigDecimal weeklyKm) {
        this.weeklyKm = weeklyKm;
    }

    public Integer getWeeklySessions() {
        return weeklySessions;
    }

    public void setWeeklySessions(Integer weeklySessions) {
        this.weeklySessions = weeklySessions;
    }
}
