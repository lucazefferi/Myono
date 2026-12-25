package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import app.myono.config.CacheConfig;
import app.myono.dto.ActivitySummary;
import app.myono.dto.Cadence;
import app.myono.dto.HistoryRow;
import app.myono.dto.Pace;
import app.myono.dto.RecordRow;
import app.myono.model.AthleteInjury;
import app.myono.model.DailyCheckIn;
import app.myono.model.PlannedStatus;
import app.myono.model.PlannedSession;
import app.myono.model.RecordArea;
import app.myono.model.SportType;
import app.myono.model.WeightEntry;
import app.myono.repository.ActivityQueryRepository.FirstOnRecord;
import app.myono.repository.ActivityQueryRepository.MonthFigures;

/**
 * Sei mesi dell'atleta, mese per mese, contati dal server: il riassunto lungo che ogni coach legge.
 *
 * <p>Luca, 03/10: <i>«voglio che il riassunto dei 6 mesi sia dettagliato il più possibile,
 * ovviamente senza esagerare con i costi, deve includere info non solo di corsa ma tutte le info degli
 * altri sport, gare, infortuni ecc.»</i>. Fino ad allora i sei mesi erano una riga di chilometri a
 * settimana delle sole discipline contate dal grafico della home, il peso, e - solo per chi scrive un
 * piano - gli infortuni guariti. Qui ogni mese ha le sedute per disciplina con chilometri e ore, il
 * programma fatto su quello in agenda, le medie del check-up e il peso medio; sotto, gli infortuni del
 * periodo con le date e i record stabiliti. Le gare e i test restano nel blocco delle date segnate,
 * che ogni coach ha già.
 *
 * <p><b>Come sono state corse, e da quando</b> (04/10). Alla domanda <i>«come era la cadenza quando ho
 * iniziato a correre?»</i> la chat ha risposto di non avere i dati, e Luca: <i>«deve valere per tutti i
 * dati presenti nei grafici»</i>. Così ogni disciplina di ogni mese porta le medie delle cifre che la
 * pagina dell'allenamento disegna - passo, frequenza cardiaca, cadenza, potenza, dislivello - e sotto
 * c'è il primo allenamento registrato di ogni disciplina: i sei mesi cominciano sei mesi fa, non
 * quando l'atleta ha cominciato, e senza quella riga il mese più vecchio del blocco sembrava l'inizio.
 *
 * <p><b>E gli ultimi allenamenti con una misura</b> (04/10, la sera stessa): quattro righe con tutte le
 * cifre, perché le sedute più recenti possono non averne nessuna - una corsa scritta a mano - e allora
 * la chat rispondeva «non ho accesso» alla frequenza e alla potenza, e dava il passo come cadenza.
 *
 * <p><b>Costo.</b> Zero chiamate al modello. Le letture sono quelle già provate (la storia per data,
 * le sedute in agenda per intervallo, i check-up, le pesate, gli infortuni, i record) più tre: due
 * raggruppate dal database, una riga per mese e disciplina e una per disciplina, e le ultime quattro
 * attività con una misura; il resto del conto è in Java. Per chi si allena quasi ogni giorno in tre
 * discipline il blocco è di circa 4.200 caratteri, cioè circa 1.650 token: è quasi tutto cifre, e il
 * tokenizzatore le spezza a gruppi di tre (misurato il 04/10; i commenti dicevano 400, 600 e 700, e nessuno
 * l'aveva contato - {@code SixMonthsTest} lo rende e lo tiene sotto un tetto). Si
 * calcola una volta ogni sei ore per atleta
 * ({@link CacheConfig#SIX_MONTHS}): un allenamento appena finito ci entra al prossimo giro, e il
 * titolo dice fin dove arriva. Una cancellazione no: chi cancella i suoi dati lo svuota subito ({@link #forget}).
 */
@Component
public class SixMonths {

    /**
     * Quanti allenamenti si leggono al più per i sei mesi: un tetto, non la finestra. Chi si allena
     * due volte al giorno per sei mesi ne ha circa trecentosessanta; oltre seicento, i più vecchi
     * restano fuori dal conto e il titolo lo dice.
     */
    static final int MOST_ROWS = 600;

    /** Quanti infortuni e quanti record si elencano al più: oltre, il resto è «e altri N». */
    static final int MOST_LISTED = 8;

    /**
     * Quanti degli ultimi allenamenti con una frequenza, una cadenza, una potenza o un dislivello si
     * scrivono, uno per riga. Quattro: abbastanza per una direzione, e un centinaio di token.
     */
    static final int MEASURED_LISTED = 4;

    private final TrainingHistoryService training;
    private final PlannedSessionService planned;
    private final DailyCheckInService checkIns;
    private final WeightLogService weights;
    private final HistoryAndRecordsService history;
    private final DashboardService dashboard;
    private final ActivityQueryService activities;
    private final AthleteClock clock;

    public SixMonths(TrainingHistoryService training, PlannedSessionService planned, DailyCheckInService checkIns,
            WeightLogService weights, HistoryAndRecordsService history, DashboardService dashboard,
            ActivityQueryService activities, AthleteClock clock) {
        this.training = training;
        this.planned = planned;
        this.checkIns = checkIns;
        this.weights = weights;
        this.history = history;
        this.dashboard = dashboard;
        this.activities = activities;
        this.clock = clock;
    }

    /** Il blocco per questo atleta, calcolato una volta ogni sei ore (la chiave è l'atleta). */
    @Cacheable(value = CacheConfig.SIX_MONTHS, key = "#userId")
    public String render(UUID userId) {
        LocalDate today = clock.today(userId);
        ZoneId zone = clock.zoneOf(userId);
        LocalDate from = today.minusDays(LongMemory.DAYS);
        return render(today, zone,
                training.since(userId, from, zone, MOST_ROWS),
                planned.between(userId, from, today),
                checkIns.lastDays(userId, LongMemory.DAYS),
                weights.readingsOverSixMonths(userId),
                history.injuries(userId, 0),
                history.records(userId, zone),
                dashboard.weeklyKmOverSixMonths(userId),
                activities.monthlyFigures(userId, from.atStartOfDay(zone).toInstant(), zone),
                activities.firstOnRecord(userId),
                activities.newestMeasured(userId, MEASURED_LISTED));
    }

    /** Drops the summary kept for this athlete: whoever erases their data calls it after the commit. */
    @CacheEvict(value = CacheConfig.SIX_MONTHS, key = "#userId")
    public void forget(UUID userId) {
        // The annotation does the work, as in DashboardService#invalidate.
    }

    /** Il testo, separato dalle letture perché una prova possa renderlo senza un database. */
    static String render(LocalDate today, ZoneId zone, List<HistoryRow> workouts, List<PlannedSession> booked,
            List<DailyCheckIn> checkUps, List<WeightEntry> weighIns, List<AthleteInjury> injuries,
            Map<RecordArea, List<RecordRow>> records, List<Double> weeklyKm, List<MonthFigures> figures,
            List<FirstOnRecord> firsts, List<ActivitySummary> measured) {
        LocalDate from = today.minusDays(LongMemory.DAYS);
        // Il giorno in cui cominciano, scritto: al «sì» a guardare più indietro il coach legge fino a lì, e una
        // data da contare all'indietro è il conto che il modello sbaglia (04/10).
        StringBuilder text = new StringBuilder("\nSIX MONTHS, MONTH BY MONTH (counted by the server from their record,"
                + " every discipline, each with the monthly averages of the figures its workouts recorded;"
                + " oldest first, first and last month partial; races and tests are under DATES THEY MARKED;"
                + " the period starts on " + from + ", six months ago, not when they started - see FIRST WORKOUT"
                + " ON RECORD):\n");
        if (workouts.size() >= MOST_ROWS) {
            text.append("- More than ").append(MOST_ROWS).append(" workouts in the period: the oldest are not counted.\n");
        }
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(today)); month = month.plusMonths(1)) {
            text.append("- ").append(month).append(": ")
                    .append(monthLine(month, zone, workouts, booked, checkUps, weighIns, figures, today))
                    .append('\n');
        }
        text.append(LongMemory.volumeLine(weeklyKm));
        appendFirsts(text, firsts, zone);
        appendMeasured(text, measured, zone, today);
        appendInjuries(text, injuries, from);
        appendRecords(text, records, from);
        return text.toString();
    }

    /** Un mese in una riga: discipline, programma, check-up, peso; «nothing recorded» quando è vuoto. */
    private static String monthLine(YearMonth month, ZoneId zone, List<HistoryRow> workouts, List<PlannedSession> booked,
            List<DailyCheckIn> checkUps, List<WeightEntry> weighIns, List<MonthFigures> figures, LocalDate today) {
        List<String> parts = new ArrayList<>();

        Map<String, double[]> bySport = new LinkedHashMap<>();
        for (HistoryRow row : workouts) {
            if (row.when() == null || !YearMonth.from(row.when().atZone(zone).toLocalDate()).equals(month)) {
                continue;
            }
            String sport = row.isGym() ? "strength" : row.sport() == null ? "other" : row.sport().toLowerCase(Locale.ROOT);
            double[] tally = bySport.computeIfAbsent(sport, s -> new double[3]);
            tally[0]++;
            tally[1] += row.distanceKm() == null ? 0 : row.distanceKm();
            tally[2] += row.durationMin() == null ? 0 : row.durationMin();
        }
        for (Map.Entry<String, double[]> sport : bySport.entrySet()) {
            double[] t = sport.getValue();
            StringBuilder part = new StringBuilder(sport.getKey()).append(' ').append((int) t[0]).append(" sessions");
            if (t[1] >= 1) {
                part.append(", ").append(Math.round(t[1])).append(" km");
            }
            if (t[2] >= 30) {
                part.append(", ").append(String.format(Locale.ROOT, "%.1f", t[2] / 60)).append(" h");
            }
            for (MonthFigures these : figures) {
                if (these.month().equals(month) && these.sportType() != null
                        && sport.getKey().equals(these.sportType().toLowerCase(Locale.ROOT))) {
                    appendFigures(part, these);
                }
            }
            parts.add(part.toString());
        }

        int planned = 0;
        int done = 0;
        for (PlannedSession session : booked) {
            if (session.getPlannedOn() == null || !YearMonth.from(session.getPlannedOn()).equals(month)
                    || session.getPlannedOn().isAfter(today)) {
                continue;
            }
            planned++;
            if (session.getStatus() == PlannedStatus.DONE || session.getDoneActivityId() != null) {
                done++;
            }
        }
        if (planned > 0) {
            parts.add("plan done " + done + " of " + planned);
        }

        int count = 0;
        double sleep = 0;
        double fatigue = 0;
        double stress = 0;
        for (DailyCheckIn day : checkUps) {
            if (day.getCheckInDate() == null || !YearMonth.from(day.getCheckInDate()).equals(month)) {
                continue;
            }
            count++;
            sleep += day.getSleepQuality();
            fatigue += day.getFatigueLevel();
            stress += day.getStressLevel();
        }
        if (count > 0) {
            parts.add(String.format(Locale.ROOT, "check-ups %d: sleep %.1f/5, fatigue %.1f/5, stress %.1f/5",
                    count, sleep / count, fatigue / count, stress / count));
        }

        BigDecimal total = BigDecimal.ZERO;
        int weighed = 0;
        for (WeightEntry reading : weighIns) {
            if (reading.getWeighedOn() == null || reading.getWeightKg() == null
                    || !YearMonth.from(reading.getWeighedOn()).equals(month)) {
                continue;
            }
            total = total.add(reading.getWeightKg());
            weighed++;
        }
        if (weighed > 0) {
            parts.add("weight " + total.divide(BigDecimal.valueOf(weighed), 1, RoundingMode.HALF_UP).toPlainString()
                    + " kg avg");
        }
        return parts.isEmpty() ? "nothing recorded" : String.join("; ", parts);
    }

    /**
     * Le cifre dei grafici di una disciplina in un mese, già nell'unità in cui le legge chi fa quello
     * sport: il passo al chilometro a piedi e ai cento metri in acqua, la velocità in bici, la cadenza
     * in passi con tutti e due i piedi ({@link Cadence}). Una cifra che nessun allenamento del mese ha
     * registrato non si scrive.
     */
    private static void appendFigures(StringBuilder part, MonthFigures figures) {
        SportType sport = SportType.normalize(figures.sportType());
        Double pace = figures.paceSecondsPerKm();
        if (pace != null && pace > 0) {
            if (sport.cadencePerLeg()) {
                part.append(", pace ").append(Pace.perKm(pace)).append(" /km");
            } else if (sport == SportType.CYCLING) {
                part.append(", speed ").append(String.format(Locale.ROOT, "%.1f", 3600 / pace)).append(" km/h");
            } else if (sport == SportType.SWIMMING) {
                part.append(", pace ").append(Pace.perKm(pace / 10)).append(" /100 m");
            }
        }
        if (figures.avgHeartRate() != null) {
            part.append(", HR ").append(figures.avgHeartRate()).append(" bpm avg");
            if (figures.maxHeartRate() != null) {
                part.append(" (").append(figures.maxHeartRate()).append(" max)");
            }
        }
        Double cadence = Cadence.asRead(figures.sportType(), figures.avgCadence());
        if (cadence != null && cadence > 0) {
            part.append(", cadence ").append(Math.round(cadence)).append(' ')
                    .append(Cadence.unitFor(figures.sportType()).code());
        }
        if (figures.avgPowerWatts() != null) {
            part.append(", power ").append(figures.avgPowerWatts()).append(" W avg");
        }
        if (figures.climbMeters() != null && figures.climbMeters() >= 1) {
            part.append(", climb ").append(Math.round(figures.climbMeters())).append(" m");
        }
    }

    /**
     * Il primo allenamento registrato di ogni disciplina, nel giorno dell'atleta: la risposta a
     * «quando ho iniziato a correre?», e la data da cui leggere quelle prime sedute. «Registrato»
     * perché chi è arrivato in primavera può correre da anni, e il coach non deve dire il contrario.
     */
    private static void appendFirsts(StringBuilder text, List<FirstOnRecord> firsts, ZoneId zone) {
        text.append("FIRST WORKOUT ON RECORD in this application, by discipline (they may have trained before"
                + " it): ");
        List<String> lines = new ArrayList<>();
        for (FirstOnRecord first : firsts) {
            if (first.sportType() == null || first.startedAt() == null) {
                continue;
            }
            lines.add(first.sportType().toLowerCase(Locale.ROOT) + " "
                    + first.startedAt().atZone(zone).toLocalDate());
        }
        text.append(lines.isEmpty() ? "none" : String.join("; ", lines)).append('\n');
    }

    /**
     * Gli ultimi allenamenti che hanno registrato una frequenza, una cadenza, una potenza o un
     * dislivello, uno per riga con tutte le cifre, come le sedute recenti della chat.
     *
     * <p>Luca, 04/10: chiesta la cadenza, la chat ha risposto con il passo; chiesta la potenza massima e
     * la frequenza media, «non ho accesso». Le ultime corse erano scritte con chilometri e minuti e
     * basta, e la corsa del 15 luglio con 162 passi, 346 W e 165 bpm stava più indietro di ogni riga
     * del prompt: c'era solo la media del mese, e la potenza massima da nessuna parte.
     */
    private static void appendMeasured(StringBuilder text, List<ActivitySummary> measured, ZoneId zone,
            LocalDate today) {
        text.append("LATEST WORKOUTS WITH MEASUREMENTS (the newest that recorded heart rate, cadence, power or"
                + " climb, newest first; a session in RECENT TRAINING may be newer and have none of them):");
        if (measured == null || measured.isEmpty()) {
            text.append(" none recorded\n");
            return;
        }
        text.append('\n');
        for (ActivitySummary workout : measured) {
            text.append("- ").append(CoachPrompt.describeSession(workout, zone, today)).append('\n');
        }
    }

    /** Gli infortuni aperti o chiusi nel periodo, con le date: una storia, non solo lo stato. */
    private static void appendInjuries(StringBuilder text, List<AthleteInjury> injuries, LocalDate from) {
        List<AthleteInjury> inPeriod = injuries.stream()
                .filter(injury -> injury.getResolvedOn() == null
                        || !injury.getResolvedOn().isBefore(from)
                        || (injury.getStartedOn() != null && !injury.getStartedOn().isBefore(from)))
                .toList();
        text.append("INJURIES IN THE PERIOD: ");
        if (inPeriod.isEmpty()) {
            text.append("none\n");
            return;
        }
        List<String> lines = new ArrayList<>();
        for (AthleteInjury injury : inPeriod.stream().limit(MOST_LISTED).toList()) {
            lines.add(injury.getName() + " from " + injury.getStartedOn()
                    + (injury.getResolvedOn() == null ? ", still open" : " to " + injury.getResolvedOn()));
        }
        if (inPeriod.size() > MOST_LISTED) {
            lines.add("and " + (inPeriod.size() - MOST_LISTED) + " more");
        }
        text.append(String.join("; ", lines)).append('\n');
    }

    /** I record stabiliti nel periodo: quelli con una data dentro i sei mesi. */
    private static void appendRecords(StringBuilder text, Map<RecordArea, List<RecordRow>> records, LocalDate from) {
        List<String> lines = new ArrayList<>();
        int total = 0;
        for (Map.Entry<RecordArea, List<RecordRow>> area : records.entrySet()) {
            for (RecordRow row : area.getValue()) {
                if (row.when() == null || row.when().isBefore(from)) {
                    continue;
                }
                total++;
                if (lines.size() < MOST_LISTED) {
                    lines.add(area.getKey().id() + ", " + row.label() + ": " + row.value() + " (" + row.when() + ")");
                }
            }
        }
        text.append("RECORDS SET IN THE PERIOD: ");
        if (lines.isEmpty()) {
            text.append("none\n");
            return;
        }
        if (total > lines.size()) {
            lines.add("and " + (total - lines.size()) + " more");
        }
        text.append(String.join("; ", lines)).append('\n');
    }
}
