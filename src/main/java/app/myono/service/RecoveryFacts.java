package app.myono.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import app.myono.dto.HealthHeartView;
import app.myono.dto.HealthSleepView;
import app.myono.dto.HealthStepsView;

/**
 * Quanto ha dormito e quanto ha camminato, detto al coach in una volta sola.
 *
 * <p><b>Perché esiste.</b> Sonno e passi erano <i>mostrati e basta</i>: una tabella in Connessioni,
 * una casella sulla home, e niente che li portasse davanti a chi scrive i consigli. Era una
 * decisione aperta e scritta, non una dimenticanza — e la ragione per chiuderla è che sono i due
 * fatti che il coach non poteva dedurre da nessun'altra parte. <i>«Hai dormito 5h40 per tre
 * notti»</i> cambia cosa dire su una settimana carica, e nessun altro blocco del prompt lo sa.
 *
 * <p><b>È una classe e non un metodo privato</b>, per la regola che questo progetto ha già pagato:
 * un blocco scritto dentro a un servizio raggiunge quella superficie e nessun'altra — è così che le
 * caselle della dashboard hanno avuto le date segnate e la chat no. Qui le due superfici sono la
 * dashboard e la chat, e un test tiene che ci arrivino tutte e due.
 *
 * <p><b>I conti si fanno qui.</b> Medie, differenze e conversioni da minuti a ore non si lasciano al
 * modello: è la regola di {@code AthleteMoment}, e una media sbagliata detta con sicurezza è peggio
 * di un dato assente.
 */
final class RecoveryFacts {

    /** Quanti giorni indietro si guarda. Sette: una settimana è l'unità con cui si allena. */
    private static final int WINDOW_DAYS = 7;

    private RecoveryFacts() {
    }

    /**
     * Il blocco, o niente.
     *
     * <p>Niente e non «nessun dato»: a pilota spento, o per chi non ha mai sincronizzato, una riga
     * che dice «non so quanto dormi» è una riga che l'atleta paga a ogni chiamata per sapere una
     * cosa che non può cambiare da dentro il coach. Il blocco compare quando c'è qualcosa da dire.
     */
    static void appendTo(StringBuilder text, List<HealthSleepView> nights,
            List<HealthStepsView> days, LocalDate today) {
        appendTo(text, nights, days, List.of(), today);
    }

    /** With the resting heart rate and HRV of each day too (09/12): their lines and their reading rule only when present. */
    static void appendTo(StringBuilder text, List<HealthSleepView> nights,
            List<HealthStepsView> days, List<HealthHeartView> heart, LocalDate today) {
        appendTo(text, nights, days, heart, today, null);
    }

    /**
     * The same, with today's steps so far for the chat (12/12): asked «Quanto ho camminato oggi?», the chat had only the last
     * full day and said yesterday's 2.922 as today's, with 7.529 on the Home. Not for the Home's boxes, which would be
     * rewritten at every reading.
     *
     * @param stepsDay the day of the Home's steps box ({@code AthleteClock.dayOfEatingAt}), or null for none; before 04:00 it
     *     is yesterday, already the last full day, and nothing is added
     */
    static void appendTo(StringBuilder text, List<HealthSleepView> nights,
            List<HealthStepsView> days, List<HealthHeartView> heart, LocalDate today, LocalDate stepsDay) {
        String sleep = sleepLine(nights, today);
        String steps = join(stepsLine(days, today), today.equals(stepsDay) ? todaySoFar(days, today) : null);
        String resting = restingLine(heart, today);
        String hrv = hrvLine(heart, today);
        if (sleep == null && steps == null && resting == null && hrv == null) {
            return;
        }
        text.append("\nMEASURED RECOVERY (from the athlete's phone, not from what they told you)\n");
        for (String line : new String[] {sleep, steps, resting, hrv}) {
            if (line != null) {
                text.append(line);
            }
        }
        text.append(INSTRUCTIONS);
        if (resting != null || hrv != null) {
            text.append(HEART_INSTRUCTIONS);
        }
    }

    /** How to read the two heart values; an instruction, so it is part of the prompt's fingerprint. */
    static final String HEART_INSTRUCTIONS =
            "  - Resting heart rate and HRV are daily averages from the phone. Read them only against this athlete's own"
            + " average above: a resting rate clearly over it or an HRV clearly under it, for more than one day, can mean"
            + " fatigue or a short night; one day alone decides nothing. Never compare them with other people's values.\n";

    /** The latest resting heart rate in the window and the average, on how many days. */
    private static String restingLine(List<HealthHeartView> heart, LocalDate today) {
        List<HealthHeartView> said = heart.stream().filter(row -> row.restingBpm() != null).toList();
        Map<LocalDate, Integer> perDay = bestPerDay(said, HealthHeartView::day, HealthHeartView::restingBpm, today);
        return perDay.isEmpty() ? null : dayLine("- Resting heart rate", perDay, " bpm", today);
    }

    /**
     * HRV from one provider only, the one of the latest day: Apple Health gives SDNN and Health Connect RMSSD, two measures
     * that are not averaged together.
     */
    private static String hrvLine(List<HealthHeartView> heart, LocalDate today) {
        HealthHeartView latest = heart.stream().filter(row -> row.hrvMs() != null && row.day() != null
                && !row.day().isAfter(today)).max(java.util.Comparator.comparing(HealthHeartView::day)).orElse(null);
        if (latest == null) {
            return null;
        }
        List<HealthHeartView> said = heart.stream().filter(row -> row.hrvMs() != null
                && latest.provider().equals(row.provider())).toList();
        Map<LocalDate, Integer> perDay = bestPerDay(said, HealthHeartView::day, HealthHeartView::hrvMs, today);
        if (perDay.isEmpty()) {
            return null;
        }
        String kind = "HEALTHKIT".equals(latest.provider()) ? "SDNN" : "RMSSD";
        return dayLine("- HRV (" + kind + ")", perDay, " ms", today);
    }

    private static String dayLine(String name, Map<LocalDate, Integer> perDay, String unit, LocalDate today) {
        LocalDate last = perDay.keySet().stream().max(LocalDate::compareTo).orElseThrow();
        StringBuilder line = new StringBuilder(name).append(", ")
                .append(last.equals(today) ? "today" : last.equals(today.minusDays(1)) ? "yesterday" : "on " + last)
                .append(": ").append(perDay.get(last)).append(unit);
        if (perDay.size() > 1) {
            int average = perDay.values().stream().mapToInt(Integer::intValue).sum() / perDay.size();
            line.append("; average ").append(average).append(unit).append(" over ").append(perDay.size())
                    .append(" of the last ").append(WINDOW_DAYS).append(" days");
        }
        return line.append('\n').toString();
    }

    /**
     * La riga che impedisce di confondere due risposte alla stessa domanda.
     *
     * <p>Il check-up chiede «come hai dormito» e riceve un giudizio; qui c'è un numero misurato da
     * un dispositivo, e i due possono divergere onestamente — una notte di sette ore vissuta male è
     * un dato, non una contraddizione da correggere.
     *
     * <p><b>Una costante con un nome</b> perché è un'istruzione, non un fatto, e le istruzioni
     * entrano nell'impronta che decide quando un consiglio in archivio va riscritto. Vedi
     * {@code DashboardCommentService.PROMPT_FINGERPRINT}: riscritta questa frase, le frasi scritte
     * contro quella vecchia si ritirano da sole, senza che nessuno debba ricordarsene.
     */
    static final String INSTRUCTIONS =
            "  - These are measurements. Where a daily check-up also reports how the athlete FELT"
            + " they slept, the two answer different questions: say what the measurement shows and"
            + " take the feeling as its own fact, never as an error to be corrected.\n";

    /**
     * La notte più recente e la media della settimana.
     *
     * <p><b>Stanotte è solo la notte che finisce oggi</b> (23/11, Luca sul buongiorno: <i>«menziona il dato di sonno della
     * notte precedente come se fosse l'attuale, non va bene»</i>). Il telefono manda il sonno quando l'app si apre, e alle 8
     * la notte appena passata spesso non c'è: la riga diceva «night ending» con la data, e il modello scriveva «il
     * telefono rileva 4h49» come se fosse stanotte. Ora dice che stanotte non è arrivata, nomina l'ultima misurata e vieta
     * di scambiarle.
     *
     * <p>La media dice <b>su quante notti</b> è calcolata. Senza, una media su due notti si legge
     * come una media su sette, ed è la differenza fra «dorme poco» e «ha dormito poco due volte».
     */
    private static String sleepLine(List<HealthSleepView> nights, LocalDate today) {
        Map<LocalDate, Integer> perDay = bestPerDay(nights, HealthSleepView::date,
                HealthSleepView::minutes, today);
        if (perDay.isEmpty()) {
            return null;
        }
        LocalDate last = perDay.keySet().stream().max(LocalDate::compareTo).orElseThrow();
        StringBuilder line = new StringBuilder("- Sleep, ");
        if (last.equals(today)) {
            line.append("last night: ").append(asHours(perDay.get(last)));
        } else {
            line.append(NOT_RECEIVED).append(". Latest measured: ")
                    .append(nightsAgo(last, today)).append(" (ending ").append(last).append("): ")
                    .append(asHours(perDay.get(last)))
                    .append(" - never present it as last night's sleep");
        }
        if (perDay.size() > 1) {
            int average = perDay.values().stream().mapToInt(Integer::intValue).sum()
                    / perDay.size();
            line.append("; average ").append(asHours(average)).append(" over ")
                    .append(perDay.size()).append(" of the last ").append(WINDOW_DAYS)
                    .append(" nights");
        }
        return line.append('\n').toString();
    }

    /**
     * Quale notte è, detto come lo direbbe l'atleta: il conto dei giorni lo fa Java, non il modello ({@code AthleteMoment}).
     */
    private static String nightsAgo(LocalDate last, LocalDate today) {
        long ago = java.time.temporal.ChronoUnit.DAYS.between(last, today);
        return ago == 1 ? "the night before last" : "the night that ended " + ago + " days ago";
    }

    /**
     * Le parole della riga quando la notte appena passata non è arrivata (23/11): il coach non legge una notte vecchia come
     * quella di stanotte. Fino al 01/12 {@code DayBookends} le riconosceva anche, per il messaggio sul sonno arrivato dopo.
     */
    static final String NOT_RECEIVED = "last night: not received from the phone yet";

    /**
     * I passi dell'ultimo giorno <b>finito</b>, e la media.
     *
     * <p>Oggi non si conta e non e' pignoleria: alle nove del mattino sono tremila, e un coach che
     * ci costruisce sopra un consiglio sta leggendo un giorno a un terzo. Il giorno in corso lo
     * vede l'atleta sulla home, dove e' un numero che cresce e non una conclusione.
     */
    private static String stepsLine(List<HealthStepsView> days, LocalDate today) {
        Map<LocalDate, Integer> perDay = bestPerDay(days, HealthStepsView::date,
                HealthStepsView::steps, today.minusDays(1));
        if (perDay.isEmpty()) {
            return null;
        }
        LocalDate last = perDay.keySet().stream().max(LocalDate::compareTo).orElseThrow();
        StringBuilder line = new StringBuilder("- Steps on ").append(last).append(": ")
                .append(perDay.get(last));
        if (perDay.size() > 1) {
            int average = perDay.values().stream().mapToInt(Integer::intValue).sum()
                    / perDay.size();
            line.append("; average ").append(average).append(" over ").append(perDay.size())
                    .append(" of the last ").append(WINDOW_DAYS).append(" full days");
        }
        return line.append('\n').toString();
    }

    /** Today's steps so far, the highest reading of that day as for the full days; null without one. */
    static String todaySoFar(List<HealthStepsView> days, LocalDate day) {
        Integer best = null;
        for (HealthStepsView row : days) {
            if (day.equals(row.date()) && (best == null || row.steps() > best)) {
                best = row.steps();
            }
        }
        return best == null ? null : "- Steps TODAY so far (" + day + ", the day is not over; counted at the phone's last"
                + " reading, the number on their Home): " + best + "\n";
    }

    private static String join(String first, String second) {
        if (first == null) {
            return second;
        }
        return second == null ? first : first + second;
    }

    /**
     * Un valore per giorno, dentro alla finestra, prendendo il più alto.
     *
     * <p><b>Il più alto e non la somma.</b> La tabella tiene una riga per atleta, <i>provider</i> e
     * giorno: un telefono e un orologio che scrivono la stessa giornata sono due righe, e sommarle
     * darebbe ventimila passi a chi ne ha fatti diecimila. È lo stesso ragionamento per cui il
     * lettore nativo unisce gli intervalli di sonno sovrapposti invece di sommarli.
     */
    private static <T> Map<LocalDate, Integer> bestPerDay(List<T> rows,
            java.util.function.Function<T, LocalDate> day,
            java.util.function.ToIntFunction<T> value, LocalDate newest) {
        Map<LocalDate, Integer> perDay = new TreeMap<>();
        LocalDate oldest = newest.minusDays(WINDOW_DAYS - 1L);
        for (T row : rows) {
            LocalDate on = day.apply(row);
            if (on == null || on.isAfter(newest) || on.isBefore(oldest)) {
                continue;
            }
            int now = value.applyAsInt(row);
            Integer held = perDay.get(on);
            if (held == null || now > held) {
                perDay.put(on, now);
            }
        }
        return perDay;
    }

    /** «6h40», non 400 minuti: l'unita' in cui si pensa al sonno. */
    private static String asHours(int minutes) {
        return minutes / 60 + "h" + String.format("%02d", minutes % 60);
    }
}
