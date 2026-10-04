package app.hybrx.service;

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

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import app.hybrx.config.CacheConfig;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.RecordRow;
import app.hybrx.model.AthleteInjury;
import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.RecordArea;
import app.hybrx.model.WeightEntry;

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
 * <p><b>Costo.</b> Zero chiamate al modello e nessuna query nuova: le letture sono quelle già provate
 * (la storia per data, le sedute in agenda per intervallo, i check-up, le pesate, gli infortuni, i
 * record), con i loro tetti, e il conto è in Java. Il blocco vale circa quattrocento token e si
 * calcola una volta ogni sei ore per atleta ({@link CacheConfig#SIX_MONTHS}): un allenamento appena
 * finito ci entra al prossimo giro, e il titolo dice fin dove arriva.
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

    private final TrainingHistoryService training;
    private final PlannedSessionService planned;
    private final DailyCheckInService checkIns;
    private final WeightLogService weights;
    private final HistoryAndRecordsService history;
    private final DashboardService dashboard;
    private final AthleteClock clock;

    public SixMonths(TrainingHistoryService training, PlannedSessionService planned, DailyCheckInService checkIns,
            WeightLogService weights, HistoryAndRecordsService history, DashboardService dashboard,
            AthleteClock clock) {
        this.training = training;
        this.planned = planned;
        this.checkIns = checkIns;
        this.weights = weights;
        this.history = history;
        this.dashboard = dashboard;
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
                dashboard.weeklyKmOverSixMonths(userId));
    }

    /** Il testo, separato dalle letture perché una prova possa renderlo senza un database. */
    static String render(LocalDate today, ZoneId zone, List<HistoryRow> workouts, List<PlannedSession> booked,
            List<DailyCheckIn> checkUps, List<WeightEntry> weighIns, List<AthleteInjury> injuries,
            Map<RecordArea, List<RecordRow>> records, List<Double> weeklyKm) {
        LocalDate from = today.minusDays(LongMemory.DAYS);
        StringBuilder text = new StringBuilder("\nSIX MONTHS, MONTH BY MONTH (counted by the server from their record,"
                + " every discipline; oldest first, first and last month partial; races and tests are under"
                + " DATES THEY MARKED):\n");
        if (workouts.size() >= MOST_ROWS) {
            text.append("- More than ").append(MOST_ROWS).append(" workouts in the period: the oldest are not counted.\n");
        }
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(today)); month = month.plusMonths(1)) {
            text.append("- ").append(month).append(": ").append(monthLine(month, zone, workouts, booked, checkUps, weighIns, today))
                    .append('\n');
        }
        text.append(LongMemory.volumeLine(weeklyKm));
        appendInjuries(text, injuries, from);
        appendRecords(text, records, from);
        return text.toString();
    }

    /** Un mese in una riga: discipline, programma, check-up, peso; «nothing recorded» quando è vuoto. */
    private static String monthLine(YearMonth month, ZoneId zone, List<HistoryRow> workouts, List<PlannedSession> booked,
            List<DailyCheckIn> checkUps, List<WeightEntry> weighIns, LocalDate today) {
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
