package app.myono.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.myono.dto.AdminCostsPage;
import app.myono.dto.AdminCostsPage.Grain;
import app.myono.dto.AdminCostsPage.Period;
import app.myono.model.PlanInForce;
import app.myono.repository.AiCostDayRepository;
import app.myono.repository.AiCostDayRepository.Totals;
import app.myono.security.AdminAccounts;

/**
 * La spesa del modello giorno per giorno, accanto agli utenti Pro: la scrive di notte e la mette in pagina per «Costi» degli
 * admin (01/12, Davide: «così vediamo come vanno le spese in relazione al numero di utenti»; DECISIONI 2026-12-01 (15)).
 *
 * <p><b>Perché una tabella e un lavoro di notte.</b> Il registro delle chiamate ({@code ai_calls}) si tiene
 * {@link NightlyJobs#KEEP_AI_CALLS_FOR} e poi se ne va, e quanti erano i Pro in un giorno passato non lo tiene nessuno. Ogni
 * notte, prima della pulizia del registro (03:50), {@link #snapshot} scrive ieri in {@code ai_cost_days} (V270): i dollari con
 * i prezzi di {@link AiSpendMeter#ledgerDollars} - gli stessi del menu, o la storia direbbe un'altra cifra per lo stesso
 * giorno - e i Pro di quel momento. E riempie i giorni ancora nel registro che la tabella non ha, senza i Pro: la prima notte
 * sono gli ultimi tre mesi, poi niente.
 *
 * <p><b>Il giorno è quello di Roma</b> ({@link RenewalMonth#ZONE}), per tutti: è una somma di tutta l'app, e il giorno deve
 * essere lo stesso per ogni riga e per l'admin che guarda.
 *
 * <p><b>Oggi, e un giorno non ancora scritto, si contano dal vivo</b> dal registro: la pagina mostra anche la giornata in
 * corso, e prima della prima notte i giorni del registro. A quelli i Pro li dà il conto di adesso solo per oggi e per ieri - lo
 * stesso numero che la notte scriverà per ieri; per gli altri non si sa.
 *
 * <p><b>Niente cache</b>: sono dati di tutti gli atleti, e una pagina degli admin non li tiene in memoria
 * (src/main/java/CLAUDE.md). Le somme le fa il database; Java mette i prezzi, che il database non ha.
 *
 * <p>Gira su un'istanza sola, come gli altri lavori di notte ({@link NightlyJobs}); e due giri sono innocui - ieri si
 * riscrive con gli stessi numeri, un giorno riempito non si tocca.
 */
@Service
public class AiCostDays {

    private static final Logger log = LoggerFactory.getLogger(AiCostDays.class);

    /** Il fuso dei giorni: quello dei mesi dei piani, Roma. */
    static final ZoneId ZONE = RenewalMonth.ZONE;

    /**
     * Quanti giorni interi il registro ha ancora: oggi e gli 89 prima. Il primo di questi comincia dopo il taglio della pulizia
     * (adesso meno novanta giorni), quindi è intero.
     */
    static final int LEDGER_DAYS = (int) NightlyJobs.KEEP_AI_CALLS_FOR.toDays();

    /** Quanti punti ha ogni periodo del grafico: 30 giorni, 26 settimane, 12 mesi; «Tutto» da quando c'è una riga. */
    static final int DAYS_SHOWN = 30;
    static final int WEEKS_SHOWN = 26;
    static final int MONTHS_SHOWN = 12;

    /** Il primo giorno che «Tutto» e la tabella dei mesi possono chiedere: prima di Myono. */
    static final LocalDate THE_BEGINNING = LocalDate.of(2026, 1, 1);

    private final AiCostDayRepository days;
    private final AiSpendMeter meter;
    private final AdminAccounts admins;
    private final PlanCaps caps;
    private final Clock clock;

    @Autowired
    public AiCostDays(AiCostDayRepository days, AiSpendMeter meter, AdminAccounts admins, PlanCaps caps) {
        this(days, meter, admins, caps, Clock.systemUTC().withZone(ZONE));
    }

    /** Con l'orologio che si vuole: per le prove, che fissano il giorno e l'ora. */
    AiCostDays(AiCostDayRepository days, AiSpendMeter meter, AdminAccounts admins, PlanCaps caps, Clock clock) {
        this.days = days;
        this.meter = meter;
        this.admins = admins;
        this.caps = caps;
        this.clock = clock;
    }

    /**
     * Ogni notte alle 03:15 di Roma, prima della pulizia del registro (03:50): ieri con i Pro di adesso, poi i giorni del
     * registro che la tabella non ha, senza i Pro.
     */
    @Scheduled(cron = "${app.ai.cost-days-cron:0 15 3 * * *}", zone = "Europe/Rome")
    public void snapshot() {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate yesterday = today.minusDays(1);
        int pro = days.countProUsers(admins.emails());
        Map<LocalDate, Totals> spent = spentFromTheLedger(yesterday, yesterday);
        days.writeDay(yesterday, spent.getOrDefault(yesterday, Totals.NOTHING), pro);

        LocalDate first = today.minusDays(LEDGER_DAYS - 1);
        LocalDate last = yesterday.minusDays(1);
        Set<LocalDate> written = new HashSet<>(days.writtenDays(first, last));
        int missing = (int) java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1 - written.size();
        int filled = 0;
        if (missing > 0) {
            // Un giorno senza chiamate nel registro è un giorno da zero dollari, e si scrive: altrimenti la notte dopo lo
            // cercherebbe di nuovo, e con lui rileggerebbe tre mesi di registro.
            Map<LocalDate, Totals> before = spentFromTheLedger(first, last);
            for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
                if (!written.contains(day) && days.fillDay(day, before.getOrDefault(day, Totals.NOTHING))) {
                    filled++;
                }
            }
        }
        log.info("AI cost of {} written with {} Pro user(s); {} earlier day(s) filled from the ledger", yesterday, pro,
                filled);
    }

    /**
     * La pagina «Costi»: il periodo scelto, il mese in corso, i mesi.
     *
     * @param range il periodo del grafico
     */
    public AdminCostsPage page(AdminCostsPage.Range range) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        LocalDate yesterday = today.minusDays(1);
        int proNow = days.countProUsers(admins.emails());
        Map<LocalDate, Period> live = liveDays(today, proNow);

        // Gli ultimi trenta giorni ci sono sempre: il grafico «G», e l'ultimo giorno finito.
        List<Period> lastDays = withEveryDay(merged(Grain.DAY, days.periods(Grain.DAY, today.minusDays(DAYS_SHOWN - 1),
                today), live), today.minusDays(DAYS_SHOWN - 1), today);
        Period finished = lastDays.stream().filter(p -> p.start().equals(yesterday)).findFirst()
                .orElse(new Period(yesterday, BigDecimal.ZERO, null));

        List<Period> months = merged(Grain.MONTH, days.periods(Grain.MONTH, THE_BEGINNING, today), live);
        LocalDate monthFirst = today.withDayOfMonth(1);
        BigDecimal monthSpent = months.stream().filter(p -> p.start().equals(monthFirst)).map(Period::dollars)
                .findFirst().orElse(BigDecimal.ZERO);

        LocalDate from = switch (range) {
            case G -> today.minusDays(DAYS_SHOWN - 1);
            case S -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(WEEKS_SHOWN - 1);
            case M -> monthFirst.minusMonths(MONTHS_SHOWN - 1);
            case TUTTO -> THE_BEGINNING;
        };
        List<Period> shown = switch (range) {
            case G -> lastDays;
            case S -> merged(Grain.WEEK, days.periods(Grain.WEEK, from, today), live);
            case M, TUTTO -> months.stream().filter(p -> !p.start().isBefore(from)).toList();
        };

        List<AdminCostsPage.MonthRow> rows = new ArrayList<>();
        for (int i = months.size() - 1; i >= 0; i--) {
            Period month = months.get(i);
            rows.add(new AdminCostsPage.MonthRow(month.start(), month.pro(), month.dollars()));
        }
        return new AdminCostsPage(range, new AdminCostsPage.Day(yesterday, finished.dollars(), finished.pro()),
                new AdminCostsPage.Month(monthFirst, monthSpent, proNow, estimate(monthSpent, monthFirst, now),
                        caps.of(PlanInForce.PRO).monthDollars()),
                AdminCostsPage.Chart.of(range.grain(), shown, from, today), rows);
    }

    /**
     * La stima della fine del mese al passo di adesso: la spesa finora divisa per la parte di mese passata. Null nel primo
     * giorno, dove poche ore non sono un passo e la stima sarebbe trenta volte una colazione.
     */
    static BigDecimal estimate(BigDecimal spent, LocalDate monthFirst, Instant now) {
        Instant start = RenewalMonth.startOf(monthFirst);
        Instant end = RenewalMonth.startOf(monthFirst.plusMonths(1));
        Duration passed = Duration.between(start, now);
        if (passed.compareTo(Duration.ofDays(1)) < 0) {
            return null;
        }
        double share = (double) passed.toSeconds() / Duration.between(start, end).toSeconds();
        return spent.divide(BigDecimal.valueOf(Math.min(1, share)), 4, java.math.RoundingMode.HALF_UP);
    }

    /**
     * I giorni del registro che la tabella non ha ancora, contati dal vivo: oggi sempre, ieri prima della notte, e prima della
     * prima notte tutti quelli del registro. Una query sola sul registro, dal primo che manca.
     */
    private Map<LocalDate, Period> liveDays(LocalDate today, int proNow) {
        LocalDate first = today.minusDays(LEDGER_DAYS - 1);
        Set<LocalDate> written = new HashSet<>(days.writtenDays(first, today));
        LocalDate firstMissing = null;
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            if (!written.contains(day)) {
                firstMissing = day;
                break;
            }
        }
        Map<LocalDate, Period> live = new TreeMap<>();
        if (firstMissing == null) {
            return live;
        }
        Map<LocalDate, Totals> spent = spentFromTheLedger(firstMissing, today);
        for (LocalDate day = firstMissing; !day.isAfter(today); day = day.plusDays(1)) {
            if (!written.contains(day)) {
                Totals totals = spent.getOrDefault(day, Totals.NOTHING);
                boolean recent = !day.isBefore(today.minusDays(1));
                live.put(day, new Period(day, totals.dollars(), recent ? Integer.valueOf(proNow) : null));
            }
        }
        return live;
    }

    /**
     * I periodi scritti con i giorni contati dal vivo dentro: la spesa si somma al suo periodo, e i Pro di un giorno dal vivo -
     * oggi o ieri, i più recenti - sono l'ultimo valore del periodo.
     */
    static List<Period> merged(Grain grain, List<Period> written, Map<LocalDate, Period> live) {
        Map<LocalDate, Period> byStart = new TreeMap<>();
        for (Period period : written) {
            byStart.put(period.start(), period);
        }
        for (Period day : live.values()) {
            LocalDate start = startOf(grain, day.start());
            Period there = byStart.get(start);
            if (there == null) {
                byStart.put(start, new Period(start, day.dollars(), day.pro()));
            } else {
                byStart.put(start, new Period(start, there.dollars().add(day.dollars()),
                        day.pro() != null ? day.pro() : there.pro()));
            }
        }
        return new ArrayList<>(byStart.values());
    }

    /** Il primo giorno del periodo di un giorno: lui, il lunedì della sua settimana, il primo del mese. */
    static LocalDate startOf(Grain grain, LocalDate day) {
        return switch (grain) {
            case DAY -> day;
            case WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> day.withDayOfMonth(1);
        };
    }

    /**
     * Ogni giorno fra due date, con zero dollari dove non c'è una riga: negli ultimi trenta giorni il registro c'è tutto, e un
     * giorno che manca è un giorno senza chiamate. Solo i periodi fuori fanno restare un buco.
     */
    private static List<Period> withEveryDay(List<Period> periods, LocalDate from, LocalDate to) {
        Map<LocalDate, Period> byDay = new TreeMap<>();
        for (Period period : periods) {
            if (!period.start().isBefore(from) && !period.start().isAfter(to)) {
                byDay.put(period.start(), period);
            }
        }
        List<Period> every = new ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            every.add(byDay.getOrDefault(day, new Period(day, BigDecimal.ZERO, null)));
        }
        return every;
    }

    /** Il registro fra due giorni di Roma (compresi), una query sola, in dollari e token per giorno. */
    private Map<LocalDate, Totals> spentFromTheLedger(LocalDate from, LocalDate to) {
        Map<LocalDate, Totals> byDay = new TreeMap<>();
        for (AiCostDayRepository.DayModelSpend row : days.spendByDayAndModel(RenewalMonth.startOf(from),
                RenewalMonth.startOf(to.plusDays(1)))) {
            Totals priced = new Totals(meter.ledgerDollars(row.model(), row.input(), row.cached(), row.output()),
                    row.calls(), row.input(), row.cached(), row.output());
            byDay.merge(row.day(), priced, Totals::plus);
        }
        return byDay;
    }
}
