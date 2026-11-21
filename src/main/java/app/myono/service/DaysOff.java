package app.myono.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import app.myono.dto.AvailableWeek;
import app.myono.dto.DayAvailability;

/**
 * I giorni in cui l'atleta non si allena, scritti per il coach - in un posto solo, per ogni coach.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti i dati contenuti in
 * stile di vita e orari, come fa per il profilo»</i>. Il blocco entra nella chat, nei riquadri della home e nel ritratto di chi
 * scrive un piano o una scheda; {@code EveryCoachKnowsTheDaysOffTest} lo chiede.
 *
 * <p><b>Dal 13/11 niente ore</b> (Luca: <i>«Togliamo la gestione degli orari»</i>): per questa settimana e la prossima, i giorni
 * di riposo come li legge {@link WeekAvailabilityService} - i giorni «no» dei piani, e quelli toccati in «Riorganizza la
 * settimana» per quella settimana sola, detti a parte. Fino ad allora erano i minuti di ogni giorno e la disciplina preferita
 * di «Stile di vita e orari», e la classe si chiamava {@code LifestyleHours}. Un riposo il blocco lo dice, perché un modello
 * che non lo sa legge un giorno vuoto come un giorno libero; e dice che le ore non le sa, perché non le immagini.
 *
 * <p>Perché una classe e non un metodo privato: la regola di {@link OpenInjuries} e {@link AthleteNotes}.
 */
@Component
public class DaysOff {

    /** Settimane scritte giorno per giorno: questa e la prossima, le due che «Riorganizza» sistema. */
    static final int WEEKS_WRITTEN = 2;

    /**
     * L'istruzione del blocco: nell'impronta dei riquadri della home ({@code DashboardCommentService.PROMPT_FINGERPRINT}), così
     * un consiglio scritto quando il blocco parlava di ore si riscrive.
     */
    public static final String HEADER = "\nDAYS THEY DO NOT TRAIN (the «no» days they gave when they created their plans,"
            + " and the days they changed for one week only in «Riorganizza la settimana»): a rest day is a REST day - do not"
            + " propose training there. Their hours are not known: do not assume a time of day or how long they have on a"
            + " day, ask.\n";

    private final WeekAvailabilityService weeks;

    public DaysOff(WeekAvailabilityService weeks) {
        this.weeks = weeks;
    }

    /** Il blocco per questo atleta, sempre: anche senza un giorno di riposo, e allora lo dice. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        text.append(render(weeksFrom(userId, today, null)));
    }

    /**
     * I giorni come impronta, per la cache dei riquadri della home: un riposo cambiato è un fatto cambiato, e il consiglio
     * scritto sui giorni di prima va riscritto. Le date non entrano: un lunedì nuovo con gli stessi giorni non riscrive niente.
     */
    public String fingerprint(UUID userId, LocalDate today) {
        return fingerprint(userId, today, null);
    }

    /**
     * La stessa impronta sulle settimane che la pagina ha già letto (20/11, {@link OnePageReads}): la domenica e il lunedì la
     * Home le leggeva anche per la carta «Sistema la settimana».
     *
     * @param reads le letture di questa pagina, o null per leggere qui
     */
    public String fingerprint(UUID userId, LocalDate today, OnePageReads reads) {
        return weeksFrom(userId, today, reads).stream()
                .map(week -> week.days().stream().map(DaysOff::keyOf).collect(Collectors.joining(",")))
                .collect(Collectors.joining("|"));
    }

    /** I giorni di riposo della settimana del lunedì {@code monday}, per chi sceglie i giorni delle schede. */
    public Set<DayOfWeek> restDays(UUID userId, LocalDate monday) {
        return weeks.week(userId, monday).restDays();
    }

    private List<AvailableWeek> weeksFrom(UUID userId, LocalDate today, OnePageReads reads) {
        LocalDate monday = TrainingWeek.containing(today).monday();
        List<AvailableWeek> written = new ArrayList<>(WEEKS_WRITTEN);
        for (int i = 0; i < WEEKS_WRITTEN; i++) {
            written.add(weeks.week(userId, monday.plusWeeks(i), reads));
        }
        return written;
    }

    private static String keyOf(DayAvailability day) {
        return (day.trains() ? "1" : "0") + (day.touched() ? "t" : "");
    }

    /** Il testo, separato dalla lettura perché una prova possa renderlo senza un database. */
    static String render(List<AvailableWeek> written) {
        StringBuilder text = new StringBuilder(HEADER);
        for (int i = 0; i < written.size(); i++) {
            AvailableWeek week = written.get(i);
            text.append("- Week of ").append(week.monday()).append(i == 0 ? " (this week" : " (next week")
                    .append(week.confirmed() ? ", already sorted out by them): " : "): ");
            List<String> rest = week.days().stream().filter(day -> !day.trains()).map(DaysOff::name).toList();
            text.append(rest.isEmpty() ? "no rest day" : "rest on " + String.join(", ", rest));
            List<String> changed = week.days().stream().filter(DayAvailability::touched)
                    .map(day -> name(day) + (day.trains() ? " trains" : " rest")).toList();
            if (!changed.isEmpty()) {
                text.append("; changed by them for this week only: ").append(String.join(", ", changed));
            }
            text.append('\n');
        }
        return text.toString();
    }

    private static String name(DayAvailability day) {
        return day.day().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }
}
