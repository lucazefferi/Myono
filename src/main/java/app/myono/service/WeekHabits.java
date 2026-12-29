package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SkipReason;
import app.myono.model.SportType;

/**
 * Quello che le ultime settimane dicono di come l'atleta si allena, quando non l'ha detto lui.
 *
 * <p>Due cose sole, e tutte e due vengono dalla stessa lettura dell'agenda:
 *
 * <ul>
 *   <li><b>Corsa e palestra nello stesso giorno, o no.</b> Chiesto così: <i>«dovrebbe sapere che io
 *       corro e faccio palestra in giorni diversi»</i>. Si può dire nella pagina della settimana; se
 *       non è detto, lo dicono le sedute <b>fatte</b> - non quelle scritte, che possono venire da un
 *       programma - delle ultime otto settimane. Serve abbastanza storia per parlare: quattro giorni di
 *       corsa e tre di palestra. Nessun giorno con tutte e due vuol dire «separate»; due o più vuol
 *       dire che le mette insieme; in mezzo, non si sa.</li>
 *   <li><b>I giorni che salta spesso.</b> Tre sedute mancate nello stesso giorno della settimana in
 *       sei settimane: il mercoledì del lavoro. Il pianificatore evita di spostarci altro, e il coach
 *       può proporre di segnarlo come giorno senza allenamenti. Contano solo i salti che dipendono dal
 *       giorno (vedi {@link #isAMiss}).</li>
 * </ul>
 *
 * <p>Una classe senza database, come {@link WeekRearranger}: riceve righe e restituisce abitudini,
 * e le prove la eseguono su settimane scritte a mano.
 */
public final class WeekHabits {

    /** Quanto storico si guarda per le due domande. */
    static final int WEEKS_FOR_THE_SPLIT = 8;
    static final int WEEKS_FOR_THE_SKIPS = 6;

    /** Abbastanza storia per dire qualcosa sulla separazione. */
    static final int ENOUGH_RUN_DAYS = 4;
    static final int ENOUGH_GYM_DAYS = 3;

    /** Da quante mancate lo stesso giorno si parla di abitudine. */
    static final int SKIPS_THAT_MAKE_A_HABIT = 3;

    private WeekHabits() {
    }

    /**
     * Cosa dice lo storico.
     *
     * @param apart     true: le tiene separate; false: le mette insieme; null: non si sa
     * @param sharedDays quanti giorni avevano tutte e due, per poterlo dire con il numero
     */
    public record Learned(Boolean apart, int runDays, int gymDays, int sharedDays,
            Set<DayOfWeek> oftenSkipped) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Learned {
            oftenSkipped = oftenSkipped == null ? null : java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(oftenSkipped));
        }

        public static Learned nothing() {
            return new Learned(null, 0, 0, 0, EnumSet.noneOf(DayOfWeek.class));
        }
    }

    /**
     * Le abitudini, dalle sedute dell'agenda.
     *
     * @param sessions le sedute delle ultime settimane, di qualunque stato; basta che coprano le otto
     *     settimane prima di oggi
     */
    public static Learned learn(List<PlannedSession> sessions, LocalDate today) {
        LocalDate splitFrom = today.minusWeeks(WEEKS_FOR_THE_SPLIT);
        LocalDate skipsFrom = today.minusWeeks(WEEKS_FOR_THE_SKIPS);
        Set<LocalDate> runDays = new HashSet<>();
        Set<LocalDate> gymDays = new HashSet<>();
        Map<DayOfWeek, Set<LocalDate>> missed = new EnumMap<>(DayOfWeek.class);

        for (PlannedSession session : sessions) {
            LocalDate day = session.getPlannedOn();
            if (day == null || !day.isBefore(today)) {
                continue;
            }
            if (session.getStatus() == PlannedStatus.DONE && !day.isBefore(splitFrom)) {
                if (session.getSport() != null && session.getSport().isRun()) {
                    runDays.add(day);
                } else if (session.getSport() == SportType.STRENGTH
                        || session.getSport() == SportType.TRAINING) {
                    gymDays.add(day);
                }
            }
            if (!day.isBefore(skipsFrom) && isAMiss(session)) {
                missed.computeIfAbsent(day.getDayOfWeek(), d -> new HashSet<>()).add(day);
            }
        }

        Set<LocalDate> shared = new HashSet<>(runDays);
        shared.retainAll(gymDays);
        Boolean apart = null;
        if (runDays.size() >= ENOUGH_RUN_DAYS && gymDays.size() >= ENOUGH_GYM_DAYS) {
            if (shared.isEmpty()) {
                apart = Boolean.TRUE;
            } else if (shared.size() >= 2) {
                apart = Boolean.FALSE;
            }
        }
        Set<DayOfWeek> often = EnumSet.noneOf(DayOfWeek.class);
        missed.forEach((weekday, days) -> {
            if (days.size() >= SKIPS_THAT_MAKE_A_HABIT) {
                often.add(weekday);
            }
        });
        return new Learned(apart, runDays.size(), gymDays.size(), shared.size(), often);
    }

    /**
     * Saltata per un motivo che dipende dal giorno, o lasciata lì senza che nessuno la chiudesse.
     *
     * <p>Contano l'imprevisto, «altro» e il salto senza motivo. Non conta l'infortunio - è il corpo,
     * non il giorno - e non conta «ho deciso di non farlo», che è una scelta: è anche il motivo con
     * cui una riorganizzazione confermata fa saltare una seduta, e quella non deve insegnare che il
     * giorno è un giorno difficile.
     */
    private static boolean isAMiss(PlannedSession session) {
        if (session.getStatus() == PlannedStatus.PLANNED) {
            return true;
        }
        if (session.getStatus() != PlannedStatus.SKIPPED) {
            return false;
        }
        SkipReason why = session.getSkipReason();
        return why == null || why == SkipReason.UNEXPECTED || why == SkipReason.OTHER;
    }

    /**
     * Le regole con cui riorganizzare: quello che ha detto vince, poi quello che lo storico dice.
     *
     * @param stated la sua scelta sulla separazione, o null
     */
    public static WeekRearranger.Habits habits(Boolean stated, Set<DayOfWeek> never, Learned learned) {
        return habits(stated, never, learned, Set.of());
    }

    /**
     * Le stesse regole, piu' quelle che la notte ha imparato dai dati ({@code MemoryService.habitKeys}):
     * la chiave {@code after.run.consecutive.sore.*} dice che dopo due corse di fila gli fa male
     * qualcosa, e il riordino tiene le corse separate quando puo' (03/10, lotto B8). Un'abitudine
     * nascosta dall'atleta non arriva qui: il servizio la salta.
     *
     * @param learnedFromData le chiavi delle abitudini che reggono stanotte
     */
    public static WeekRearranger.Habits habits(Boolean stated, Set<DayOfWeek> never, Learned learned,
            Set<String> learnedFromData) {
        boolean hard = stated != null ? stated : Boolean.TRUE.equals(learned.apart());
        boolean soft = stated == null && learned.apart() == null;
        boolean runsHurtBackToBack = learnedFromData != null
                && learnedFromData.stream().anyMatch(key -> key.startsWith(RUNS_BACK_TO_BACK_HURT));
        return new WeekRearranger.Habits(hard, soft,
                never == null || never.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(never),
                learned.oftenSkipped().isEmpty() ? EnumSet.noneOf(DayOfWeek.class)
                        : EnumSet.copyOf(learned.oftenSkipped()),
                runsHurtBackToBack);
    }

    /** Il prefisso delle chiavi di {@code TrainingAfterEffects} che parlano di due corse di fila. */
    static final String RUNS_BACK_TO_BACK_HURT = "after.run.consecutive.";
}
