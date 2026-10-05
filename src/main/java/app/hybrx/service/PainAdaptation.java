package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import app.hybrx.model.BodyArea;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;

/**
 * Un dolore e le sedute dei prossimi sette giorni: quali caricano la zona, e cosa proporre per ognuna (05/10).
 *
 * <p>Chiesto così: <i>«se mi fa male la gamba e domani ho le gambe, il coach propone di ridurre il carico o di
 * spostare; se ho il petto, niente»</i>, per ogni zona e ogni disciplina, e solo dove la zona c'entra. Le regole le
 * decide Java, come la settimana ({@link WeekRearranger}): il modello capisce dove fa male, il server chiede quanto,
 * e qui si conta. Pura: niente database, niente atleta, così ogni regola ha la sua prova.
 *
 * <p><b>Le fasce vengono dal modello di monitoraggio del dolore</b> (Silbernagel e altri, 2007, ripreso nella
 * riabilitazione dei tendini e del ginocchio): da 0 a 2 su 10 ci si allena, da 3 a 5 si continua riducendo il
 * carico, sopra 5 la zona non si carica. Il 20% in meno è il margine alto della riduzione da 10-20% dei protocolli
 * di ritorno alla corsa; i tre giorni sono le 72 ore in cui un dolore muscolare dopo uno sforzo tocca il massimo
 * (Cheung, Hume e Maxwell, 2003). I numeri li rivede Davide.
 *
 * <p><b>Fuori, di proposito</b>: la palestra (si riduce esercizio per esercizio, lotto 2: una scheda carica zone
 * diverse da un esercizio all'altro), una disciplina di cui non si sa cosa carica (un corso, «altro»: inventarlo
 * sarebbe peggio di non dire niente), e la gara, che non si tocca mai.
 */
final class PainAdaptation {

    /** Quanti giorni guarda, oggi compreso: deciso da Luca, la settimana che arriva. */
    static final int DAYS_AHEAD = 7;

    /** Per quanti giorni un dolore forte vuol dire non caricare la zona: le 72 ore del picco. */
    static final int SEVERE_DAYS = 3;

    /** Quanto resta di una seduta con un dolore da 3 a 5, e dopo i primi tre giorni di uno forte: il 20% in meno. */
    static final BigDecimal MODERATE_KEEPS = new BigDecimal("0.8");

    /** Quanto resta di una seduta nei primi tre giorni di un dolore forte, se l'atleta sceglie di ridurla: metà. */
    static final BigDecimal SEVERE_KEEPS = new BigDecimal("0.5");

    /** Da qui in su il messaggio dice di farlo vedere: un dolore così non è uno da gestire con il calendario. */
    static final int SEE_SOMEONE_FROM = 7;

    /** Da 1 a 2, da 3 a 5, da 6 a 10. */
    enum Band {
        MILD, MODERATE, SEVERE;

        static Band of(int intensity) {
            return intensity <= 2 ? MILD : intensity <= 5 ? MODERATE : SEVERE;
        }
    }

    /** Una seduta ancora da fare, con quello che serve per dire se carica la zona e quanto toglierle. */
    record Planned(UUID id, SportType sport, SessionKind kind, LocalDate day, BigDecimal km, Short minutes) {
    }

    /**
     * Cosa proporre per una seduta.
     *
     * @param reduce il passo che la riduce, o null quando non ha né km né minuti da ridurre
     * @param drop   il passo che la toglie, solo nei primi tre giorni di un dolore forte
     * @param why    la chiave del perché, che la proposta scrive accanto alla riga
     */
    record Row(Planned session, WeekRearrangementService.Step reduce, WeekRearrangementService.Step drop, String why) {
    }

    /**
     * Le sedute dei sette giorni che toccano la zona, e i giorni di palestra, che qui non si cambiano: la proposta
     * lo dice, invece di far credere che una scheda di gambe sia stata guardata.
     */
    record Week(List<Row> rows, List<LocalDate> gymDays) {
    }

    private PainAdaptation() {
    }

    /** Un dolore così, o gonfio, o che fa male da fermo: il messaggio dice di farlo vedere a un medico o a un fisioterapista. */
    static boolean seeSomeone(int intensity, boolean swellingOrPainAtRest) {
        return swellingOrPainAtRest || intensity >= SEE_SOMEONE_FROM;
    }

    /**
     * Le zone che una disciplina carica.
     *
     * <p>Un {@code switch} senza {@code default}: una disciplina nuova non compila finché qualcuno non dice cosa carica.
     */
    static Set<BodyArea> loadedBy(SportType sport) {
        return switch (sport) {
            case RUNNING, TRAIL -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);
            case WALKING -> EnumSet.of(BodyArea.HIP, BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT);
            // Salite, discese e lo zaino.
            case HIKING -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.CALF, BodyArea.ANKLE_FOOT, BodyArea.LOWER_BACK);
            // La pedalata e la posizione in sella.
            case CYCLING -> EnumSet.of(BodyArea.HIP, BodyArea.GLUTES, BodyArea.QUADS, BodyArea.HAMSTRINGS,
                    BodyArea.KNEE, BodyArea.LOWER_BACK);
            // La bracciata, e il collo che ruota per respirare.
            case SWIMMING -> EnumSet.of(BodyArea.NECK, BodyArea.SHOULDER, BodyArea.CHEST, BodyArea.UPPER_BACK,
                    BodyArea.TRICEPS, BodyArea.ELBOW);
            // Corsa, slitte, wall ball, prese, ostacoli: tutto il corpo.
            case HYROX, OCR, CROSSFIT -> EnumSet.allOf(BodyArea.class);
            // La palestra si guarda esercizio per esercizio (lotto 2); un corso o «altro» non si sa cosa carichino.
            case STRENGTH, TRAINING, OTHER -> EnumSet.noneOf(BodyArea.class);
        };
    }

    /**
     * Le sedute dei prossimi sette giorni che caricano la zona, ognuna con cosa proporre. Vuoto per un dolore da 1
     * a 2, che non cambia niente.
     *
     * @param planned le sedute ancora da fare da oggi in avanti; quelle oltre i sette giorni si lasciano
     */
    static List<Row> rows(BodyArea area, int intensity, LocalDate today, List<Planned> planned) {
        Band band = Band.of(intensity);
        List<Row> rows = new ArrayList<>();
        if (band == Band.MILD) {
            return rows;
        }
        for (Planned session : planned) {
            long inDays = ChronoUnit.DAYS.between(today, session.day());
            if (inDays < 0 || inDays >= DAYS_AHEAD || !loadedBy(session.sport()).contains(area)
                    || WeekRearranger.weightOf(session.kind(), session.sport()) == WeekRearranger.Weight.RACE) {
                continue;
            }
            boolean early = band == Band.SEVERE && inDays < SEVERE_DAYS;
            WeekRearrangementService.Step reduce = reduced(session, early ? SEVERE_KEEPS : MODERATE_KEEPS);
            WeekRearrangementService.Step drop = early ? new WeekRearrangementService.Step("DROP", session.id(),
                    session.day().toString(), session.km(), null, null) : null;
            if (reduce == null && drop == null) {
                continue;
            }
            boolean hard = WeekRearranger.weightOf(session.kind(), session.sport()) == WeekRearranger.Weight.HARD;
            String why = early ? "pain.why.severeEarly"
                    : band == Band.SEVERE ? "pain.why.severeLater"
                    : hard ? "pain.why.moderateHard" : "pain.why.moderate";
            rows.add(new Row(session, reduce, drop, why));
        }
        return rows;
    }

    /** I giorni di palestra dei prossimi sette, ancora da fare: la palestra si guarda esercizio per esercizio (lotto 2). */
    static List<LocalDate> gymDays(LocalDate today, List<Planned> planned) {
        return planned.stream().filter(session -> session.sport() == SportType.STRENGTH)
                .map(Planned::day).filter(day -> !day.isBefore(today) && day.isBefore(today.plusDays(DAYS_AHEAD)))
                .distinct().sorted().toList();
    }

    /**
     * La seduta più corta: i km arrotondati in giù al mezzo chilometro, o i minuti ai cinque, quando non ha km. Null
     * quando non ha nessuno dei due, o quando ne resterebbe meno di mezzo chilometro o di cinque minuti.
     */
    static WeekRearrangementService.Step reduced(Planned session, BigDecimal keeps) {
        if (session.km() != null && session.km().signum() > 0) {
            BigDecimal km = session.km().multiply(keeps).multiply(BigDecimal.TWO)
                    .setScale(0, RoundingMode.FLOOR).divide(BigDecimal.TWO, 1, RoundingMode.UNNECESSARY);
            return km.signum() <= 0 ? null : new WeekRearrangementService.Step("SHORTEN", session.id(),
                    session.day().toString(), session.km(), null, km);
        }
        if (session.minutes() != null && session.minutes() > 0) {
            int minutes = keeps.multiply(BigDecimal.valueOf(session.minutes())).intValue() / 5 * 5;
            return minutes <= 0 ? null : WeekRearrangementService.Step.minutes("SHORTEN_MIN", session.id(),
                    session.day().toString(), session.minutes(), minutes);
        }
        return null;
    }
}
