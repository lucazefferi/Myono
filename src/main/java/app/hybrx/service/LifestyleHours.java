package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.repository.LifestyleRepository;

/**
 * Quando l'atleta può allenarsi e quando lavora, scritto per il coach - in un posto solo, per ogni coach.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti
 * i dati contenuti in stile di vita e orari, come fa per il profilo»</i>. La pagina «Stile di vita e
 * orari» (DA-FARE §26, V126) c'era dal 30/09 e nessun prompt la leggeva: il coach proponeva una corsa
 * alle sette di mattina a chi alle sette monta in turno.
 *
 * <p>Due settimane riga per riga - questa e la prossima, la regola del 03/10 per il dettaglio - e il
 * modo con cui l'atleta le ha date: una settimana tipo che si ripete, o turni settimana per settimana.
 * Le fasce sono di due ore e si scrivono come intervalli («train 18-22, work 08-18»), **il vuoto è non
 * disponibile** («basta il vuoto», Luca, 30/09) e il blocco lo dice, perché un modello che non lo
 * sa legge un giorno vuoto come un giorno libero. Il blocco entra nella chat, nei riquadri della home
 * e nel ritratto di chi scrive un piano o una scheda; {@code EveryCoachKnowsTheHoursTest} lo chiede.
 *
 * <p>Perché una classe e non un metodo privato: la regola di {@link OpenInjuries} e {@link AthleteNotes}.
 */
@Component
public class LifestyleHours {

    /** Settimane scritte riga per riga: questa e la prossima, come il dettaglio delle sedute. */
    static final int WEEKS_WRITTEN = 2;

    private final LifestyleRepository lifestyle;

    public LifestyleHours(LifestyleRepository lifestyle) {
        this.lifestyle = lifestyle;
    }

    /** Il blocco per questo atleta, sempre: anche quando non ha compilato niente, e allora lo dice. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        text.append(render(userId, today));
    }

    /**
     * Le fasce come impronta, per la cache dei riquadri della home: una fascia cambiata è un fatto
     * cambiato, e il consiglio scritto sulle fasce di prima va riscritto. Un lunedì nuovo no.
     */
    public String fingerprint(UUID userId, LocalDate today) {
        LocalDate monday = mondayOf(today);
        return fingerprint(lifestyle.settings(userId).orElse(null), weeksFrom(userId, monday), monday);
    }

    private String render(UUID userId, LocalDate today) {
        LocalDate monday = mondayOf(today);
        return render(lifestyle.settings(userId).orElse(null), weeksFrom(userId, monday), monday);
    }

    private static LocalDate mondayOf(LocalDate today) {
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private Map<LocalDate, LifestyleGrid> weeksFrom(UUID userId, LocalDate monday) {
        return lifestyle.weeks(userId, monday, monday.plusWeeks(WEEKS_WRITTEN));
    }

    /**
     * Le fasce e basta, senza le date: il blocco reso porta «Week of <lunedì>», e come impronta
     * riscriveva tutti i riquadri di ogni atleta con gli orari ogni lunedì, a settimana tipo immutata
     * (analisi del 03/10). Con i turni le due settimane cambiano davvero il lunedì, e l'impronta con loro.
     */
    static String fingerprint(LifestyleRepository.Settings settings, Map<LocalDate, LifestyleGrid> weeks, LocalDate monday) {
        if (settings == null) {
            return "none";
        }
        StringBuilder key = new StringBuilder(settings.mode()).append('|').append(settings.typical().cells());
        for (int i = 0; i < WEEKS_WRITTEN; i++) {
            LocalDate week = monday.plusWeeks(i);
            key.append('|').append(!weeks.containsKey(week) ? "-"
                    : weeks.get(week) == null ? "=" : weeks.get(week).cells());
        }
        return key.toString();
    }

    /** Il testo, separato dalla lettura perché una prova possa renderlo senza un database. */
    static String render(LifestyleRepository.Settings settings, Map<LocalDate, LifestyleGrid> weeks, LocalDate monday) {
        StringBuilder text = new StringBuilder("\nWHEN THEY CAN TRAIN AND WHEN THEY WORK (their own «Stile di vita e orari»"
                + " page, two-hour slots; a slot not listed is NOT available - do not propose training there):\n");
        boolean typical = settings == null || "TIPO".equals(settings.mode());
        LifestyleGrid standing = settings == null ? LifestyleGrid.empty() : settings.typical();
        if (settings == null || (typical && standing.isEmpty() && weeks.isEmpty())) {
            text.append("- Not filled in yet. Assume nothing about their hours, and ask before proposing"
                    + " a time of day.\n");
            return text.toString();
        }
        text.append(typical
                ? "- They set a typical week that repeats.\n"
                : "- They work shifts and set each week on its own.\n");
        for (int i = 0; i < WEEKS_WRITTEN; i++) {
            LocalDate week = monday.plusWeeks(i);
            LifestyleGrid grid = gridOf(settings, weeks, week);
            text.append("- Week of ").append(week).append(i == 0 ? " (this week): " : " (next week): ");
            if (grid == null || grid.isEmpty()) {
                text.append(typical ? "nothing marked" : "not filled in for this week").append('\n');
                continue;
            }
            List<String> days = new ArrayList<>();
            for (int day = 0; day < LifestyleGrid.DAYS; day++) {
                String ranges = rangesOf(grid, day);
                days.add(DayOfWeek.of(day + 1).getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " "
                        + (ranges.isEmpty() ? "-" : ranges));
            }
            text.append(String.join("; ", days)).append('\n');
        }
        return text.toString();
    }

    /**
     * Le fasce di una settimana: quella scritta per lei, o la settimana tipo quando si ripete, o null quando
     * l'atleta lavora a turni e quella settimana non l'ha scritta. Una regola sola per il blocco del coach e
     * per il builder delle schede, che mostra sotto ogni giorno quando ci si può allenare (04/10).
     */
    static LifestyleGrid gridOf(LifestyleRepository.Settings settings, Map<LocalDate, LifestyleGrid> weeks,
            LocalDate week) {
        if (settings == null) {
            return null;
        }
        boolean typical = "TIPO".equals(settings.mode());
        if (weeks.containsKey(week)) {
            return weeks.get(week) == null ? settings.typical() : weeks.get(week);
        }
        return typical ? settings.typical() : null;
    }

    /**
     * Quando ci si può allenare ogni giorno di una settimana, da lunedì: «19–21», più fasce separate da una
     * virgola, o null dove non c'è niente segnato. Per le caselle dei giorni del builder delle schede.
     */
    public List<String> trainingWindows(UUID userId, LocalDate monday) {
        LifestyleGrid grid = gridOf(lifestyle.settings(userId).orElse(null),
                lifestyle.weeks(userId, monday, monday.plusWeeks(1)), monday);
        List<String> windows = new ArrayList<>();
        for (int day = 0; day < LifestyleGrid.DAYS; day++) {
            windows.add(grid == null ? null : trainingRangesOf(grid, day));
        }
        return windows;
    }

    /** Le fasce «allenamento» di un giorno, fuse: «19–21», o null. */
    static String trainingRangesOf(LifestyleGrid grid, int day) {
        List<String> ranges = runsOf(grid, day, 'A').stream()
                .map(run -> run[0] + "\u2013" + run[1])
                .toList();
        return ranges.isEmpty() ? null : String.join(", ", ranges);
    }

    /** «train 18-22, work 08-18»: le fasce di un giorno fuse in intervalli, per lettera. */
    private static String rangesOf(LifestyleGrid grid, int day) {
        List<String> parts = new ArrayList<>();
        for (char letter : new char[] {'A', 'L'}) {
            List<String> ranges = runsOf(grid, day, letter).stream()
                    .map(run -> String.format(Locale.ROOT, "%02d-%02d", run[0], run[1]))
                    .toList();
            if (!ranges.isEmpty()) {
                parts.add((letter == 'A' ? "train " : "work ") + String.join(" ", ranges));
            }
        }
        return String.join(", ", parts);
    }

    /**
     * Le fasce di un giorno segnate con quella lettera, fuse: coppie di ore {@code [da, a]}. Una per il
     * prompt e una per le caselle del builder leggono da qui, così le due non si allontanano.
     */
    private static List<int[]> runsOf(LifestyleGrid grid, int day, char letter) {
        List<int[]> runs = new ArrayList<>();
        int start = -1;
        for (int slot = 0; slot <= LifestyleGrid.SLOTS; slot++) {
            boolean on = slot < LifestyleGrid.SLOTS && grid.cells().charAt(LifestyleGrid.index(day, slot)) == letter;
            if (on && start < 0) {
                start = slot;
            } else if (!on && start >= 0) {
                runs.add(new int[] {start * 2, slot * 2});
                start = -1;
            }
        }
        return runs;
    }
}
