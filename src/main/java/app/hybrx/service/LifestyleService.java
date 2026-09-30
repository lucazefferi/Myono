package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;

/**
 * «Stile di vita e orari» (docs/lavoro/DA-FARE.md §26, Luca, 30/09): quando l'atleta puo' allenarsi e quando lavora, e su quali
 * settimane.
 *
 * <p>Due modi. <b>Sempre uguali</b>: una settimana tipo, ripetuta per un mese, tre mesi o l'anno, o sulle settimane toccate una per una.
 * <b>Turni che cambiano</b>: una griglia per settimana. Per ora la pagina scrive e basta: il calendario che le legge, e il coach che
 * valuta le modifiche, sono il resto della §26.
 */
@Service
public class LifestyleService {

    public static final String TIPO = "TIPO";
    public static final String TURNI = "TURNI";
    /** Quanto avanti si guarda e si scrive: un anno e una settimana, cioe' «tutto l'anno» intero. */
    public static final int WEEKS_AHEAD = 53;
    /** Le durate della settimana tipo, in mesi: «Un mese», «Tre mesi», «Tutto l'anno». */
    public static final List<Integer> SPANS = List.of(1, 3, 12);

    /** Un giorno di una riga del mese. */
    public record Day(LocalDate date, boolean inMonth, boolean today) {
    }

    /** Una settimana del mese: si sceglie intera, con i giorni del mese prima e dopo. */
    public record WeekRow(LocalDate start, List<Day> days, boolean repeated, boolean shift, boolean editing, boolean past) {
    }

    /** Quello che la pagina disegna. */
    public record Page(String mode, LifestyleGrid typical, LocalDate editing, LifestyleGrid editingGrid, boolean night,
            YearMonth month, YearMonth previous, YearMonth next, List<WeekRow> rows, List<LocalDate> hiddenRepeated,
            Integer span) {
    }

    private final LifestyleRepository repository;

    public LifestyleService(LifestyleRepository repository) {
        this.repository = repository;
    }

    static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Le settimane da questa in avanti per {@code months} mesi: quelle che cominciano prima che i mesi finiscano. */
    static List<LocalDate> spanWeeks(LocalDate today, int months) {
        LocalDate start = monday(today);
        LocalDate stop = today.plusMonths(months);
        List<LocalDate> weeks = new ArrayList<>();
        for (LocalDate w = start; w.isBefore(stop); w = w.plusWeeks(1)) {
            weeks.add(w);
        }
        return weeks;
    }

    public Page page(UUID userId, LocalDate today, YearMonth askedMonth, LocalDate askedWeek, boolean night) {
        LocalDate thisMonday = monday(today);
        LocalDate horizon = thisMonday.plusWeeks(WEEKS_AHEAD);
        YearMonth first = YearMonth.from(today);
        YearMonth last = YearMonth.from(horizon.minusDays(1));
        YearMonth month = askedMonth == null || askedMonth.isBefore(first) || askedMonth.isAfter(last) ? first : askedMonth;

        LifestyleRepository.Settings settings = repository.settings(userId)
                .orElse(new LifestyleRepository.Settings(TIPO, LifestyleGrid.empty()));
        LocalDate editing = askedWeek == null || askedWeek.isBefore(thisMonday) || !askedWeek.isBefore(horizon)
                ? thisMonday : monday(askedWeek);

        LocalDate viewFrom = monday(month.atDay(1));
        LocalDate viewUntil = month.atEndOfMonth().plusDays(1);
        Map<LocalDate, LifestyleGrid> weeks = repository.weeks(userId, thisMonday.isBefore(viewFrom) ? thisMonday : viewFrom, horizon);

        List<WeekRow> rows = new ArrayList<>();
        for (LocalDate w = viewFrom; w.isBefore(viewUntil); w = w.plusWeeks(1)) {
            List<Day> days = new ArrayList<>(7);
            for (int i = 0; i < 7; i++) {
                LocalDate d = w.plusDays(i);
                days.add(new Day(d, YearMonth.from(d).equals(month), d.equals(today)));
            }
            boolean has = weeks.containsKey(w);
            rows.add(new WeekRow(w, days, has && weeks.get(w) == null, has && weeks.get(w) != null, w.equals(editing),
                    w.isBefore(thisMonday)));
        }
        List<LocalDate> hidden = weeks.entrySet().stream()
                .filter(e -> e.getValue() == null && !e.getKey().isBefore(thisMonday)
                        && (e.getKey().isBefore(viewFrom) || !e.getKey().isBefore(viewUntil)))
                .map(Map.Entry::getKey).toList();

        List<LocalDate> repeated = weeks.entrySet().stream()
                .filter(e -> e.getValue() == null && !e.getKey().isBefore(thisMonday)).map(Map.Entry::getKey).toList();
        Integer span = SPANS.stream().filter(m -> !repeated.isEmpty() && spanWeeks(today, m).equals(repeated)).findFirst().orElse(null);

        LifestyleGrid editingGrid = Optional.ofNullable(weeks.get(editing)).orElse(LifestyleGrid.empty());
        return new Page(settings.mode(), settings.typical(), editing, editingGrid, night, month,
                month.equals(first) ? null : month.minusMonths(1), month.equals(last) ? null : month.plusMonths(1),
                rows, hidden, span);
    }

    /**
     * Salva quello che il modulo manda. <b>Tutto o niente</b>: una fascia che non e' una delle tre, una settimana che non e' una data,
     * troppe settimane - e non si scrive niente.
     *
     * @param form i campi del modulo: {@code modo}, {@code per}, {@code settimana}, e le fasce {@code t0..t83} (la settimana tipo) e
     *             {@code w0..w83} (la settimana dei turni)
     * @param chosen le settimane toccate una per una, in «Sempre uguali»
     * @return vuoto se il modulo e' rifiutato
     */
    @Transactional
    public Optional<String> save(UUID userId, LocalDate today, Map<String, String> form, List<String> chosen) {
        String mode = form.get("modo");
        if (!TIPO.equals(mode) && !TURNI.equals(mode)) {
            return Optional.empty();
        }
        Optional<LifestyleGrid> typical = LifestyleGrid.fromForm(form, "t");
        Optional<LifestyleGrid> shift = LifestyleGrid.fromForm(form, "w");
        if (typical.isEmpty() || shift.isEmpty() || chosen.size() > WEEKS_AHEAD + 10) {
            return Optional.empty();
        }
        LocalDate thisMonday = monday(today);
        LocalDate horizon = thisMonday.plusWeeks(WEEKS_AHEAD);
        // Prima si legge tutto, poi si scrive: un rifiuto a meta' non annulla la transazione, e la settimana tipo sarebbe gia' scritta
        // (LifestyleServiceTest.aBadFormWritesNothing l'ha trovato).
        TreeSet<LocalDate> weeks = new TreeSet<>();
        LocalDate shiftWeek = null;
        if (TIPO.equals(mode)) {
            String per = form.getOrDefault("per", "");
            if (!per.isEmpty()) {
                int months;
                try {
                    months = Integer.parseInt(per);
                } catch (NumberFormatException e) {
                    return Optional.empty();
                }
                if (!SPANS.contains(months)) {
                    return Optional.empty();
                }
                weeks.addAll(spanWeeks(today, months));
            } else {
                for (String value : chosen) {
                    Optional<LocalDate> week = week(value);
                    if (week.isEmpty()) {
                        return Optional.empty();
                    }
                    if (!week.get().isBefore(thisMonday) && week.get().isBefore(horizon)) {
                        weeks.add(week.get());
                    }
                }
            }
        } else {
            Optional<LocalDate> week = week(form.getOrDefault("settimana", ""));
            if (week.isEmpty() || week.get().isBefore(thisMonday) || !week.get().isBefore(horizon)) {
                return Optional.empty();
            }
            shiftWeek = week.get();
        }
        repository.saveSettings(userId, mode, typical.get());
        if (TIPO.equals(mode)) {
            repository.replaceRepeatedWeeks(userId, thisMonday, weeks);
        } else {
            repository.saveShiftWeek(userId, thisMonday, shiftWeek, shift.get());
        }
        return Optional.of(mode);
    }

    /** Un lunedi' scritto {@code AAAA-MM-GG}; nient'altro. */
    static Optional<LocalDate> week(String value) {
        try {
            LocalDate date = LocalDate.parse(value);
            return date.getDayOfWeek() == DayOfWeek.MONDAY ? Optional.of(date) : Optional.empty();
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
