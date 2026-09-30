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
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;

/**
 * «Stile di vita e orari» (docs/lavoro/DA-FARE.md §26, Luca, 30/09): quando l'atleta puo' allenarsi e quando lavora, settimana per
 * settimana.
 *
 * <p><b>Una griglia per settimana, e una settimana aperta alla volta</b> (Luca, 30/09 sera: <i>«le settimane in cui ho gia' salvato
 * fasce orarie devono essere cerchiate di bianco e cliccandole mi deve mostrare la griglia coi blocchi salvati»</i>). La pagina mostra
 * la griglia della settimana aperta; toccare un'altra settimana salva quella aperta e apre l'altra. Il salva dipende dal modo:
 * <b>Sempre uguali</b> copia la griglia aperta sulle settimane della durata scelta (un mese, tre mesi, l'anno) a partire dalla
 * settimana aperta, e senza durata sulla sola settimana aperta; <b>Turni che cambiano</b> salva la sola settimana aperta. Per ora la
 * pagina scrive e basta: il calendario che legge gli orari, e il coach che valuta le modifiche, sono il resto della §26.
 */
@Service
public class LifestyleService {

    public static final String TIPO = "TIPO";
    public static final String TURNI = "TURNI";
    /** Quanto avanti si guarda e si scrive: un anno e una settimana, cioe' «tutto l'anno» intero. */
    public static final int WEEKS_AHEAD = 53;
    /** Le durate di «Sempre uguali», in mesi: «Un mese», «Tre mesi», «Tutto l'anno». */
    public static final List<Integer> SPANS = List.of(1, 3, 12);

    /** Un giorno di una riga del mese. */
    public record Day(LocalDate date, boolean inMonth, boolean today) {
    }

    /** Una settimana del mese: si apre intera, con i giorni del mese prima e dopo. {@code saved}: ha delle fasce salvate. */
    public record WeekRow(LocalDate start, List<Day> days, boolean saved, boolean open, boolean past) {
    }

    /** Quello che la pagina disegna. {@code span}: la durata su cui la griglia aperta e' gia' ripetuta, se c'e'. */
    public record Page(String mode, LocalDate open, LifestyleGrid grid, boolean night, YearMonth month, YearMonth previous,
            YearMonth next, List<WeekRow> rows, Integer span) {
    }

    private final LifestyleRepository repository;

    public LifestyleService(LifestyleRepository repository) {
        this.repository = repository;
    }

    static LocalDate monday(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /** Le settimane da {@code start} (un lunedi') per {@code months} mesi, fino all'orizzonte: quelle che cominciano prima della fine. */
    static List<LocalDate> spanWeeks(LocalDate start, int months, LocalDate horizon) {
        LocalDate stop = start.plusMonths(months);
        List<LocalDate> weeks = new ArrayList<>();
        for (LocalDate w = start; w.isBefore(stop) && w.isBefore(horizon); w = w.plusWeeks(1)) {
            weeks.add(w);
        }
        return weeks;
    }

    /** La griglia di una settimana: la sua, la settimana tipo per una riga di prima senza griglia, vuota se non c'e'. */
    private static LifestyleGrid gridOf(Map<LocalDate, LifestyleGrid> weeks, LocalDate week, LifestyleGrid typical) {
        if (!weeks.containsKey(week)) {
            return LifestyleGrid.empty();
        }
        LifestyleGrid grid = weeks.get(week);
        return grid == null ? typical : grid;
    }

    public Page page(UUID userId, LocalDate today, YearMonth askedMonth, LocalDate askedWeek, boolean night) {
        LocalDate thisMonday = monday(today);
        LocalDate horizon = thisMonday.plusWeeks(WEEKS_AHEAD);
        LocalDate open = askedWeek == null || askedWeek.isBefore(thisMonday) || !askedWeek.isBefore(horizon)
                ? thisMonday : monday(askedWeek);
        YearMonth first = YearMonth.from(today);
        YearMonth last = YearMonth.from(horizon.minusDays(1));
        YearMonth month = askedMonth == null ? YearMonth.from(open) : askedMonth;
        if (month.isBefore(first) || month.isAfter(last)) {
            month = first;
        }

        LifestyleRepository.Settings settings = repository.settings(userId)
                .orElse(new LifestyleRepository.Settings(TIPO, LifestyleGrid.empty()));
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
            rows.add(new WeekRow(w, days, !gridOf(weeks, w, settings.typical()).isEmpty(), w.equals(open), w.isBefore(thisMonday)));
        }

        LifestyleGrid grid = gridOf(weeks, open, settings.typical());
        Integer span = null;
        if (!grid.isEmpty()) {
            for (int months : SPANS) {
                List<LocalDate> covered = spanWeeks(open, months, horizon);
                if (covered.stream().allMatch(w -> gridOf(weeks, w, settings.typical()).equals(grid))) {
                    span = months;
                }
            }
        }
        return new Page(settings.mode(), open, grid, night, month, month.equals(first) ? null : month.minusMonths(1),
                month.equals(last) ? null : month.plusMonths(1), rows, span);
    }

    /**
     * Salva quello che il modulo manda. <b>Tutto o niente, e prima si legge tutto</b>: una fascia che non e' una delle tre, una settimana
     * che non e' un lunedi' dentro l'anno, una durata che non e' 1, 3 o 12 - e non si scrive niente (un rifiuto a meta' non annulla la
     * transazione: LifestyleServiceTest.aBadFormWritesNothing).
     *
     * @param form i campi del modulo: {@code modo}, {@code per}, {@code settimana} (quella aperta), {@code vai} (dove andare: vuoto per il
     *             salva) e le fasce {@code w0..w83}
     * @return vuoto se il modulo e' rifiutato
     */
    @Transactional
    public Optional<String> save(UUID userId, LocalDate today, Map<String, String> form) {
        String mode = form.get("modo");
        if (!TIPO.equals(mode) && !TURNI.equals(mode)) {
            return Optional.empty();
        }
        Optional<LifestyleGrid> grid = LifestyleGrid.fromForm(form, "w");
        LocalDate thisMonday = monday(today);
        LocalDate horizon = thisMonday.plusWeeks(WEEKS_AHEAD);
        Optional<LocalDate> open = week(form.getOrDefault("settimana", ""));
        if (grid.isEmpty() || open.isEmpty() || open.get().isBefore(thisMonday) || !open.get().isBefore(horizon)) {
            return Optional.empty();
        }
        boolean explicit = form.getOrDefault("vai", "").isEmpty();
        List<LocalDate> weeks = List.of(open.get());
        if (explicit && TIPO.equals(mode)) {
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
                weeks = spanWeeks(open.get(), months, horizon);
            }
        }
        if (explicit && TIPO.equals(mode)) {
            repository.saveSettings(userId, mode, grid.get());
        } else {
            repository.saveMode(userId, mode);
        }
        repository.saveWeeks(userId, weeks, grid.get());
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
