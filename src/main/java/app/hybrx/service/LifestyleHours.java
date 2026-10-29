package app.hybrx.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.DayMoment;

/**
 * Quando l'atleta può allenarsi, scritto per il coach - in un posto solo, per ogni coach.
 *
 * <p>Luca, 03/10: <i>«il modello, se fa un'azione, si deve portare in pancia come dato fisso anche tutti i dati contenuti in
 * stile di vita e orari, come fa per il profilo»</i>. Il blocco entra nella chat, nei riquadri della home e nel ritratto di chi
 * scrive un piano o una scheda; {@code EveryCoachKnowsTheHoursTest} lo chiede.
 *
 * <p><b>Dal 29/10 sono i sette giorni</b> di «Stile di vita e orari» ({@link WeekAvailabilityService}): per ogni giorno i minuti
 * per allenarsi, i momenti e la disciplina preferita, questa settimana e la prossima. Prima erano le fasce di due ore della
 * griglia, con il lavoro; la pagina nuova il lavoro non lo chiede. Un giorno senza tempo è un riposo, e il blocco lo dice,
 * perché un modello che non lo sa legge un giorno vuoto come un giorno libero; la disciplina preferita è un desiderio, e il
 * blocco lo dice anche di lei (Luca: «non vincolante»).
 *
 * <p>Perché una classe e non un metodo privato: la regola di {@link OpenInjuries} e {@link AthleteNotes}.
 */
@Component
public class LifestyleHours {

    /** Settimane scritte giorno per giorno: questa e la prossima, come il dettaglio delle sedute. */
    static final int WEEKS_WRITTEN = 2;

    private final WeekAvailabilityService weeks;

    public LifestyleHours(WeekAvailabilityService weeks) {
        this.weeks = weeks;
    }

    /** Il blocco per questo atleta, sempre: anche quando non ha impostato niente, e allora lo dice. */
    public void appendTo(StringBuilder text, UUID userId, LocalDate today) {
        text.append(render(weeksFrom(userId, today)));
    }

    /**
     * I giorni come impronta, per la cache dei riquadri della home: un giorno cambiato è un fatto cambiato, e il consiglio
     * scritto sui giorni di prima va riscritto. Un lunedì nuovo con la stessa settimana copiata no: le date non entrano.
     */
    public String fingerprint(UUID userId, LocalDate today) {
        return weeksFrom(userId, today).stream()
                .map(week -> week.isSet() ? week.days().stream().map(LifestyleHours::keyOf).collect(Collectors.joining(","))
                        : "-")
                .collect(Collectors.joining("|"));
    }

    private List<AvailableWeek> weeksFrom(UUID userId, LocalDate today) {
        LocalDate monday = TrainingWeek.containing(today).monday();
        List<AvailableWeek> written = new ArrayList<>(WEEKS_WRITTEN);
        for (int i = 0; i < WEEKS_WRITTEN; i++) {
            written.add(weeks.week(userId, monday.plusWeeks(i)));
        }
        return written;
    }

    private static String keyOf(DayAvailability day) {
        return day.trains() ? day.minutes() + "/" + DayMoment.maskOf(day.moments()) + "/" + day.sport() : "0";
    }

    /** Il testo, separato dalla lettura perché una prova possa renderlo senza un database. */
    static String render(List<AvailableWeek> written) {
        StringBuilder text = new StringBuilder("\nWHEN THEY CAN TRAIN (their own «Stile di vita e orari» page, set week by week:"
                + " for each day the minutes they have and the moments of the day; a day without time is a REST day - do not"
                + " propose training there, nor anything longer than the minutes of its day. A preferred discipline is a wish,"
                + " not a rule: follow it when it fits the plan and their condition, and say so when it does not):\n");
        if (written.stream().noneMatch(AvailableWeek::isSet)) {
            text.append("- Not set yet. Assume nothing about their hours, and ask before proposing a time of day.\n");
            return text.toString();
        }
        for (int i = 0; i < written.size(); i++) {
            AvailableWeek week = written.get(i);
            text.append("- Week of ").append(week.monday()).append(i == 0 ? " (this week, " : " (next week, ")
                    .append(stateOf(week)).append("): ");
            if (!week.isSet()) {
                text.append("not set\n");
                continue;
            }
            text.append(week.days().stream().map(LifestyleHours::dayLine).collect(Collectors.joining("; "))).append('\n');
        }
        return text.toString();
    }

    private static String stateOf(AvailableWeek week) {
        return switch (week.state()) {
            case CONFIRMED -> "confirmed by them";
            case OWN -> "set, not confirmed yet";
            case COPIED -> "copied from the week of " + week.source() + ", which counts until they change it";
            case NEVER_SET -> "never set";
        };
    }

    /** «Mon 90 min, evening 19-22 (prefers STRENGTH)», o «Tue rest». */
    private static String dayLine(DayAvailability day) {
        String name = day.day().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        if (!day.trains()) {
            return name + " rest";
        }
        String moments = day.momentsInOrder().stream()
                .map(moment -> moment.name().toLowerCase(Locale.ROOT).replace('_', ' ') + " "
                        + moment.from() + "-" + moment.until())
                .collect(Collectors.joining(", "));
        return name + " " + day.minutes() + " min, " + moments
                + (day.sport() == null ? "" : " (prefers " + day.sport().name() + ")");
    }

    /**
     * Quando ci si può allenare ogni giorno di una settimana, da lunedì: «1h30 · 19–22», o null dove non c'è tempo o la
     * settimana non è mai stata impostata. Per le caselle dei giorni del builder delle schede.
     */
    public List<String> trainingWindows(UUID userId, LocalDate monday) {
        AvailableWeek week = weeks.week(userId, monday);
        List<String> windows = new ArrayList<>(7);
        for (DayOfWeek day : DayOfWeek.values()) {
            DayAvailability available = week.day(day);
            windows.add(!week.isSet() || !available.trains() ? null
                    : DayAvailability.shortLabel(available.minutes()) + " · " + available.momentsInOrder().stream()
                            .map(DayMoment::hours).collect(Collectors.joining(", ")));
        }
        return windows;
    }
}
