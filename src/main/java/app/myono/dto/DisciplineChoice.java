package app.myono.dto;

import app.myono.model.SportType;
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
     * Le sedute a settimana, al massimo: 18 (25/10, Luca: «Valore massimo 18»; era 21, tre al giorno). Un numero solo per
     * «Obiettivi», la configurazione guidata e il coach - prima erano tre 21 scritti a mano. Il database ne lascia 21
     * ({@code chk_user_disciplines_*}, V8): una riga vecchia da 19 a 21 resta leggibile, e la pagina la ferma al primo
     * salva.
     */
    public static final int MAX_WEEKLY_SESSIONS = 18;

    /*
     * Quello che l'atleta dichiara del proprio livello. Tutto facoltativo, e tutto STRINGA tranne
     * gli anni: "leggibile" e' gia' la validazione - un passo battuto a meta' ("5:") o un
     * massimale con la virgola non devono trasformare l'invio in un errore di binding che rifiuta
     * la schermata intera. E' la stessa scelta di PlanSaveForm, per lo stesso motivo.
     */
    private Integer yearsTraining;

    /**
     * Il passo sul chilometro secco, come si scrive: {@code 4:05}. In secondi qui, mai nel
     * template.
     *
     * <p>Due passi e non uno, perche' <i>"il passo che tieni di solito"</i> non ha una risposta: il
     * passo che si tiene dipende da quanto si corre. Un 3:40 sul chilometro e un 3:40 sui cinque
     * sono due atleti diversi, e la distanza fra i due numeri e' esattamente cio' che dice se uno
     * e' veloce o se e' resistente.
     */
    private String paceOneKm;

    /** Il passo sui cinque chilometri. Lo sa chi l'ha misurato: facoltativo dichiarato. */
    private String paceFiveKm;

    private String bestSquatKg;

    private String bestBenchKg;

    /** Il passo sui 100 m del nuoto, come si scrive: {@code 1:45} (V190). */
    private String paceHundredM;

    /** Il miglior tempo su Hyrox intero, come si scrive: {@code 1:25:00} (V190). */
    private String hyroxFull;

    /** Il miglior tempo su mezzo Hyrox, come si scrive: {@code 0:42:00} o {@code 42:00} (V190). */
    private String hyroxHalf;

    /** Il livello di CrossFit e OCR, il nome di {@link app.myono.model.SkillLevel} o vuoto (V190). */
    private String skillLevel;

    /** Da quanto la pratica, il nome di {@link app.myono.model.Experience} o vuoto: la tendina di «Obiettivi» (V293, 16/12). */
    private String experience;

    /**
     * Il nome della disciplina che l'app non ha, sulla riga {@link SportType#OTHER} (28/11, V261): «La tua disciplina non è
     * tra queste? Inseriscila qui». La riga c'è quando il nome c'è: vuoto, non si tiene.
     */
    private String sportName;

    /**
     * Le caselle dei tempi, una per parte (26/11): {@code oneKmM} e {@code oneKmS} per il passo sul km, {@code fiveKm…},
     * {@code hundred…}, e {@code fullH}, {@code fullM}, {@code fullS} (e {@code half…}) per i tempi di Hyrox. Un tester su
     * iPhone non poteva scrivere il passo: il campo era uno solo, «5:30», con la tastiera numerica, e la tastiera numerica
     * dell'iPhone non ha i due punti. Le parti si leggono con {@link #joined}; il tempo intero ({@code paceOneKm}…) resta
     * per chi lo scrive com'era (le prove, una pagina aperta prima del rilascio) e per riempire le caselle da quello salvato.
     */
    private final java.util.Map<String, String> parts = new java.util.HashMap<>();

    /**
     * Quanto è lungo al più un tempo di gara scritto intero, «1:25:00». Dal 26/11 nessuna pagina lo scrive più intero (le
     * caselle, ognuna con {@link TextLimits#TIME_BOX}): il limite resta qui, per il tempo intero che arriva da una pagina di
     * prima, ed era {@code TextLimits.RACE_TIME}.
     */
    private static final int A_WHOLE_TIME = 8;

    /** Quante caselle ha ogni tempo: due per un passo (minuti, secondi), tre per un tempo di gara (ore, minuti, secondi). */
    private static final java.util.Map<String, Integer> PARTS_OF = java.util.Map.of(
            "oneKm", 2, "fiveKm", 2, "hundred", 2, "full", 3, "half", 3);

    public DisciplineChoice() {
        // Spring instantiates one per indexed field during binding.
    }

    public DisciplineChoice(SportType sport) {
        this.sport = sport.id();
    }

    /**
     * The row as something to store, or {@code null} when the athlete did not tick it - or, for the {@link SportType#OTHER}
     * row, did not write a name.
     *
     * <p>Targets are cleared for the unit this sport does not use, so a value left behind by
     * switching a checkbox on and off cannot be saved against the wrong column.
     */
    public AthleteDiscipline toDiscipline() {
        if (!selected) {
            return null;
        }
        SportType type = SportType.normalize(sport);
        // Una disciplina scritta a mano è il suo nome, ripulito come quello di una seduta «Altro» (cleanSportName: arriva
        // al coach dentro ai dati dell'atleta); senza nome non c'è niente da tenere. Ha solo gli anni.
        if (type == SportType.OTHER) {
            String name = app.myono.model.PlannedSession.cleanSportName(sportName);
            return name == null ? null : new AthleteDiscipline(type, null, null, level(type), name);
        }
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
                within(weeklySessions, MAX_WEEKLY_SESSIONS), level(type));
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
     * L'ordine delle otto tessere di «Cosa alleni» nell'ingresso (28/11, Davide: «corsa, palestra, hyrox, trail running,
     * crossfit, OCR, camminata», poi «il trekking mettilo a fianco alla camminata»; il nuoto, ultimo, è uscito il 12/12).
     * Solo lì: {@link app.myono.model.SportType#declarable()} resta l'ordine delle altre pagine e del prompt.
     */
    public static final java.util.List<SportType> ONBOARDING_GRID = java.util.List.of(
            SportType.RUNNING, SportType.STRENGTH, SportType.HYROX,
            SportType.TRAIL, SportType.CROSSFIT, SportType.OCR,
            SportType.WALKING, SportType.HIKING);

    /**
     * Le quattro fasce degli anni di pratica nell'ingresso (28/11, il ridisegno: Davide ha voluto quattro tessere, «meno di
     * 1», «1-3», «3-5», «più di 5», al posto del numero esatto): il valore che ogni tessera manda, il numero che sta nel
     * mezzo della sua fascia.
     */
    public static final java.util.List<Integer> YEARS_BANDS = java.util.List.of(0, 2, 4, 6);

    /**
     * La tessera accesa per gli anni salvati o scritti: il numero della sua fascia, o null se non c'è niente o non si
     * legge.
     */
    public static Integer yearsBand(Object years) {
        if (years == null) {
            return null;
        }
        int value;
        try {
            value = Integer.parseInt(years.toString().strip());
        } catch (NumberFormatException unreadable) {
            return null;
        }
        return value < 1 ? 0 : value <= 3 ? 2 : value <= 5 ? 4 : 6;
    }

    /**
     * I km a settimana come si scrivono sulla pagina degli obiettivi: fino a quattro cifre, la virgola o
     * il punto, al più due decimali. Solo cifre ASCII, come {@link BodyWeightField#PATTERN}.
     *
     * <p>Il campo era {@code type="number"}, e Chromium in italiano perde la virgola: «12,5» diventava
     * 125, un numero valido, salvato in silenzio (26/09, taglio 6). Ora è di testo e il server controlla
     * la forma prima di leggerla ({@link #unreadableKm}). Sulla pagina il campo <b>non porta</b> questo
     * {@code pattern}: sta dentro «Cosa alleni?», una piega chiusa per chi ha già risposto, e un campo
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
     * <p>Ogni dato alla disciplina che lo chiede (31/10, «le informazioni più appropriate» per ogni sport): il passo sul km
     * a corsa e trail, quello sui 100 m al nuoto, i massimali alla forza, i tempi a Hyrox, il livello a parole a CrossFit e
     * OCR. Un massimale di panca appeso al nuoto non e' un dato, e' un campo che qualcuno ha compilato perche' era li'.
     * Tenerli fuori qui - e non in chi legge - e' quello che rende la regola vera ovunque invece che in chi se la ricorda.
     */
    private AthleteDiscipline.Level level(SportType type) {
        // La fascia detta scrive anche gli anni, che le regole di prima leggono (meno di un anno è un esordio).
        app.myono.model.Experience band = app.myono.model.Experience.fromForm(experience);
        return new AthleteDiscipline.Level(
                band != null ? Integer.valueOf(band.years()) : within(yearsTraining, 80),
                runs(type) ? paceInSeconds(time("oneKm")) : null,
                runs(type) ? paceInSeconds(time("fiveKm")) : null,
                type == SportType.STRENGTH ? decimal(bestSquatKg, 500) : null,
                type == SportType.STRENGTH ? decimal(bestBenchKg, 400) : null,
                type == SportType.SWIMMING ? secondsBetween(time("hundred"), 40, 600) : null,
                type == SportType.HYROX ? secondsBetween(time("full"), 2700, 14400) : null,
                type == SportType.HYROX ? secondsBetween(time("half"), 1200, 9000) : null,
                rated(type) ? app.myono.model.SkillLevel.fromForm(skillLevel) : null, band);
    }

    /** Il tempo intero scritto com'era, per nome: {@code oneKm} è {@link #paceOneKm}, e così via. */
    private String whole(String time) {
        return switch (time) {
            case "oneKm" -> paceOneKm;
            case "fiveKm" -> paceFiveKm;
            case "hundred" -> paceHundredM;
            case "full" -> hyroxFull;
            case "half" -> hyroxHalf;
            default -> throw new IllegalArgumentException(time);
        };
    }

    /** I suffissi delle caselle, dalla più grande: minuti e secondi, o ore, minuti e secondi. */
    private static String[] suffixes(String time) {
        return PARTS_OF.get(time) == 3 ? new String[] {"H", "M", "S"} : new String[] {"M", "S"};
    }

    /** Il tempo da leggere: dalle caselle quando ne arriva almeno una, altrimenti il tempo intero. */
    String time(String time) {
        String[] suffixes = suffixes(time);
        String[] typed = new String[suffixes.length];
        for (int i = 0; i < suffixes.length; i++) {
            typed[i] = parts.get(time + suffixes[i]);
        }
        return joined(whole(time), typed);
    }

    /**
     * Le caselle in un tempo, dalla più grande: «4» e «45» fanno «4:45», «1», «25» e «0» fanno «1:25:00», e le ore vuote si
     * tolgono («», «42», «0» fanno «42:00»). Senza nessuna casella scritta torna il tempo intero. Una casella che non è un
     * numero di una o due cifre rende il tempo illeggibile (null): illeggibile vuol dire «non l'ha detto», come sempre qui.
     */
    static String joined(String whole, String... typed) {
        boolean any = false;
        for (String part : typed) {
            any |= part != null && !part.isBlank();
        }
        if (!any) {
            return whole;
        }
        StringBuilder time = new StringBuilder();
        for (int i = 0; i < typed.length; i++) {
            String part = typed[i] == null ? "" : typed[i].strip();
            if (!part.isEmpty() && !part.matches("\\d{1,2}")) {
                return null;
            }
            boolean first = time.length() == 0;
            if (first && part.isEmpty() && i < typed.length - 2) {
                continue; // le ore vuote di un tempo di gara
            }
            if (!first) {
                time.append(':');
            }
            String number = part.isEmpty() ? "0" : part;
            time.append(first ? number : (number.length() == 1 ? "0" + number : number));
        }
        return time.toString();
    }

    /**
     * Cosa scrive la pagina in una casella: quello che è arrivato, o la parte del tempo salvato ({@code 4:45} dà «4» e
     * «45»; un tempo di gara senza le ore, «42:00», lascia vuota la casella delle ore).
     *
     * @param time  il nome del tempo ({@code oneKm}, {@code full}…)
     * @param index la casella, dalla più grande
     */
    public String part(String time, int index) {
        String[] suffixes = suffixes(time);
        String typed = parts.get(time + suffixes[index]);
        if (typed != null) {
            return typed;
        }
        String saved = whole(time);
        if (saved == null || saved.isBlank()) {
            return null;
        }
        String[] pieces = saved.strip().split("[:.']");
        int offset = suffixes.length - pieces.length;
        int at = index - offset;
        return at < 0 || at >= pieces.length ? null : pieces[at];
    }

    /**
     * Se la riga dice un passo della corsa, quando lo chiede (26/11, Luca: «Almeno uno dei due deve essere obbligatoriamente
     * inserito»): corsa e trail dicono il chilometro secco o il passo sui 5 km, da cui il km secco si ricava
     * ({@link AthleteDiscipline.Level#flatKilometre}), perché tutti i passi dei piani escono da lui; gli altri sport non lo
     * chiedono.
     */
    public boolean saysARunPace() {
        return !runs(SportType.normalize(sport)) || paceInSeconds(time("oneKm")) != null
                || paceInSeconds(time("fiveKm")) != null;
    }

    /*
     * Una casella per setter (Spring le riempie da disciplines[i].oneKmM…): un getter della mappa la dava a chiunque, e
     * SpotBugs lo bloccava (EI_EXPOSE_REP, CI della PR #221). La mappa resta di questa classe.
     */
    public void setOneKmM(String value) {
        parts.put("oneKmM", value);
    }

    public void setOneKmS(String value) {
        parts.put("oneKmS", value);
    }

    public void setFiveKmM(String value) {
        parts.put("fiveKmM", value);
    }

    public void setFiveKmS(String value) {
        parts.put("fiveKmS", value);
    }

    public void setHundredM(String value) {
        parts.put("hundredM", value);
    }

    public void setHundredS(String value) {
        parts.put("hundredS", value);
    }

    public void setFullH(String value) {
        parts.put("fullH", value);
    }

    public void setFullM(String value) {
        parts.put("fullM", value);
    }

    public void setFullS(String value) {
        parts.put("fullS", value);
    }

    public void setHalfH(String value) {
        parts.put("halfH", value);
    }

    public void setHalfM(String value) {
        parts.put("halfM", value);
    }

    public void setHalfS(String value) {
        parts.put("halfS", value);
    }

    /** Corsa e trail: il passo sul km secco e sui cinque. */
    private static boolean runs(SportType type) {
        return type == SportType.RUNNING || type == SportType.TRAIL;
    }

    /** CrossFit e OCR: il livello a parole, perché non c'è un numero che lo misuri. */
    private static boolean rated(SportType type) {
        return type == SportType.CROSSFIT || type == SportType.OCR;
    }

    /**
     * {@code 1:45}, {@code 42:00} o {@code 1:25:00} in secondi, se fra i due estremi (quelli dei {@code CHECK} di V190), o
     * null: illeggibile vuol dire «non l'ha detto», come per il passo.
     */
    static Integer secondsBetween(String typed, int least, int most) {
        if (typed == null || typed.isBlank() || !TextLimits.fits(typed, A_WHOLE_TIME)) {
            return null;
        }
        java.util.regex.Matcher written = java.util.regex.Pattern
                .compile("^\\s*(?:(\\d{1,2})[:.])?(\\d{1,2})[:.'](\\d{2})\\s*$").matcher(typed);
        if (!written.matches()) {
            return null;
        }
        int hours = written.group(1) == null ? 0 : Integer.parseInt(written.group(1));
        int minutes = Integer.parseInt(written.group(2));
        int seconds = Integer.parseInt(written.group(3));
        if (seconds > 59 || (written.group(1) != null && minutes > 59)) {
            return null;
        }
        int total = hours * 3600 + minutes * 60 + seconds;
        return total >= least && total <= most ? total : null;
    }

    /**
     * {@code 5:30} in 330, oppure null.
     *
     * <p>Illeggibile vuol dire "non l'ha detto", non "e' un errore": un campo facoltativo battuto
     * a meta' non puo' rifiutare una schermata che l'atleta ha per il resto compilato.
     */
    static Integer paceInSeconds(String typed) {
        // Piu' lungo di quanto la pagina lascia scrivere vale come illeggibile (TextLimits).
        if (typed == null || typed.isBlank()
                || !TextLimits.fits(typed, TextLimits.DISCIPLINE_NUMBER)) {
            return null;
        }
        java.util.regex.Matcher written =
                java.util.regex.Pattern.compile("^\\s*(\\d{1,2})[:.'](\\d{1,2})\\s*$").matcher(typed);
        if (!written.matches()) {
            return null;
        }
        int seconds = Integer.parseInt(written.group(1)) * 60 + Integer.parseInt(written.group(2));
        // Gli stessi estremi del vincolo sulla colonna, perche' un valore fuori intervallo non
        // deve arrivare al database e tornare indietro come un errore che nessuna schermata sa
        // spiegare: sotto i 2:00 c'e' il record del mondo, sopra i 15:00 si cammina.
        return seconds >= 120 && seconds <= 900 ? seconds : null;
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

    /** Corsa e trail: i due passi sul km. */
    public boolean isPaceAsked() {
        return runs(SportType.normalize(sport));
    }

    /** Camminata e trekking: i km medi a settimana, come livello (31/10). */
    public boolean isKmAsked() {
        SportType type = SportType.normalize(sport);
        return type == SportType.WALKING || type == SportType.HIKING;
    }

    /** Il nuoto: il passo sui 100 m. */
    public boolean isSwimPaceAsked() {
        return SportType.normalize(sport) == SportType.SWIMMING;
    }

    /** Hyrox: i tempi sull'intero e sul mezzo. */
    public boolean isHyroxTimesAsked() {
        return SportType.normalize(sport) == SportType.HYROX;
    }

    /** CrossFit e OCR: principiante, intermedio, avanzato. */
    public boolean isSkillAsked() {
        return rated(SportType.normalize(sport));
    }

    public String getPaceHundredM() {
        return paceHundredM;
    }

    public void setPaceHundredM(String paceHundredM) {
        this.paceHundredM = paceHundredM;
    }

    public String getHyroxFull() {
        return hyroxFull;
    }

    public void setHyroxFull(String hyroxFull) {
        this.hyroxFull = hyroxFull;
    }

    public String getHyroxHalf() {
        return hyroxHalf;
    }

    public void setHyroxHalf(String hyroxHalf) {
        this.hyroxHalf = hyroxHalf;
    }

    public String getExperience() {
        return experience;
    }

    public void setExperience(String experience) {
        this.experience = experience;
    }

    public String getSkillLevel() {
        return skillLevel;
    }

    public void setSkillLevel(String skillLevel) {
        this.skillLevel = skillLevel;
    }

    public Integer getYearsTraining() {
        return yearsTraining;
    }

    public void setYearsTraining(Integer yearsTraining) {
        this.yearsTraining = yearsTraining;
    }

    public String getPaceOneKm() {
        return paceOneKm;
    }

    public void setPaceOneKm(String paceOneKm) {
        this.paceOneKm = paceOneKm;
    }

    public String getPaceFiveKm() {
        return paceFiveKm;
    }

    public void setPaceFiveKm(String paceFiveKm) {
        this.paceFiveKm = paceFiveKm;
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

    /** True when a distance means something for this sport; the template adds a km field for it. */
    public boolean isDistanceBased() {
        return SportType.normalize(sport).isDistanceBased();
    }

    /** Whether the weekly-kilometres box belongs beside this one. See SportType.declaresWeeklyKm. */
    public boolean isWeeklyKmAsked() {
        return sport != null && SportType.valueOf(sport).declaresWeeklyKm();
    }

    /**
     * Whether anything opens under it at all: a goal whose discipline is this one ({@code AthleteGoal.discipline}).
     * Hyrox, OCR e CrossFit hanno il loro obiettivo, dal 03/10 nella loro tendina.
     */
    public boolean isHasGoals() {
        return sport != null && java.util.Arrays.stream(app.myono.model.AthleteGoal.values())
                .anyMatch(goal -> goal.discipline() != null && goal.discipline().name().equals(sport));
    }

    /** Lower-cased name, for building the {@code sport.*} message key in the template. */
    public String getMessageSuffix() {
        return SportType.normalize(sport).id().toLowerCase(java.util.Locale.ROOT);
    }

    public String getSport() {
        return sport;
    }

    public String getSportName() {
        return sportName;
    }

    public void setSportName(String sportName) {
        this.sportName = sportName;
    }

    /** La riga della disciplina che l'app non ha: l'ingresso la disegna sotto alla griglia, non come una tessera. */
    public boolean isOwnDiscipline() {
        return SportType.normalize(sport) == SportType.OTHER;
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
