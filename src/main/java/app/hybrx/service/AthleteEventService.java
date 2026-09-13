package app.hybrx.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.repository.AthleteEventRepository;

/**
 * Le date che l'atleta ha segnato, e cosa il coach deve saperne.
 *
 * <p><b>Il difetto che questa classe chiude.</b> Il giorno <em>dopo</em> una gara di 5 km il coach ha
 * scritto <i>"con la gara di 5 km in arrivo, è fondamentale accumulare più chilometri"</i>. Non aveva
 * sbagliato a leggere: leggeva una nota dell'atleta che diceva <i>"oggi ho una gara da 5 km"</i>,
 * scritta due giorni prima. Una frase con dentro "oggi" è vera un giorno solo, e le note non
 * scadono.
 *
 * <p>Una data invece si può sottrarre. Il coach non riceve più una frase da datare: riceve
 * <i>"RACE «Gara 5 km» — 1 giorno fa"</i> oppure <i>"fra 23 giorni"</i>, contato qui. È la regola
 * della casa — non far ricavare un numero al modello — applicata alla differenza fra due date, che è
 * il conto che sbaglia più spesso.
 */
@Service
public class AthleteEventService {

    /** Quanto indietro guardare: un evento di due mesi fa non decide più l'allenamento di oggi. */
    private static final int DAYS_BEHIND = 60;

    /**
     * Quanto avanti: oltre, una gara è un progetto, non qualcosa che cambia questa settimana.
     *
     * <p>Visibile perché è lo stesso limite che il coach deve rispettare quando <em>propone</em> una
     * data in chat: due numeri per la stessa finestra sono due numeri che un giorno divergono, e il
     * giorno in cui divergono il coach propone una gara che la home non mostrerebbe.
     */
    static final int DAYS_AHEAD = 180;

    private final AthleteEventRepository events;
    private final AthleteClock clock;
    private final DashboardService dashboard;

    public AthleteEventService(AthleteEventRepository events, AthleteClock clock,
            DashboardService dashboard) {
        this.events = events;
        this.clock = clock;
        this.dashboard = dashboard;
    }

    /**
     * Gli eventi come li legge la home: quelli che contano ancora, con i giorni gia' contati.
     *
     * <p>Non tutti. Una gara di marzo, a settembre, non e' una cosa da fare ma una cosa da
     * ricordare, e una lista che cresce per sempre e' una lista che nessuno guarda piu'. La finestra
     * e' la stessa che vede il coach, e per la stessa ragione: se una data non cambia piu' niente,
     * non sta ne' sulla pagina ne' nel prompt.
     */
    @Transactional(readOnly = true)
    public List<AthleteEventView> forTheDashboard(UUID userId) {
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(
                        userId, today.minusDays(DAYS_BEHIND), today.plusDays(DAYS_AHEAD))
                .stream()
                .map(event -> AthleteEventView.of(event, today))
                .toList();
    }

    /**
     * Ne aggiunge uno.
     *
     * <p>Il titolo è l'unica cosa obbligatoria oltre alla data: senza, la riga direbbe "GARA" e
     * basta, e fra un mese l'atleta non saprebbe quale.
     */
    @Transactional
    public boolean add(UUID userId, LocalDate when, EventKind kind, String title, String note) {
        if (when == null || title == null || title.isBlank()) {
            return false;
        }
        events.save(new AthleteEvent(userId, when, kind,
                trimmed(title, 120), note == null || note.isBlank() ? null : trimmed(note, 300)));
        // La stessa invalidazione delle sedute: la lettura del coach cambia, quindi va rifatta.
        dashboard.invalidate(userId);
        return true;
    }

    /** Lo toglie. Per id e per atleta, come ogni cosa qui dentro. */
    @Transactional
    public boolean remove(UUID userId, UUID eventId) {
        return events.findByIdAndUserId(eventId, userId).map(event -> {
            events.delete(event);
            dashboard.invalidate(userId);
            return true;
        }).orElse(false);
    }

    /**
     * Gli eventi attorno a oggi, già datati in giorni, per il prompt del coach.
     *
     * <p>Restituisce righe già scritte e non oggetti: il conto dei giorni è la cosa che serve, ed è
     * la cosa che il modello sbaglia. <i>"1 giorno fa"</i> e <i>"fra 23 giorni"</i> sono fatti; due
     * date da sottrarre sono un compito.
     *
     * <p><b>Il passato è dichiarato passato in lettere.</b> Non basta dare la data: è esattamente
     * così che una gara di ieri è diventata <i>"la gara in arrivo"</i>. La riga dice DONE o UPCOMING
     * prima di ogni altra cosa.
     */
    @Transactional(readOnly = true)
    public List<String> forThePrompt(UUID userId) {
        LocalDate today = clock.today(userId);
        return events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(
                        userId, today.minusDays(DAYS_BEHIND), today.plusDays(DAYS_AHEAD))
                .stream()
                .map(event -> describe(event, today))
                .toList();
    }

    /** Una riga sola, con il verso del tempo davanti a tutto. */
    private static String describe(AthleteEvent event, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, event.getEventOn());
        String when = days == 0 ? "TODAY"
                : days > 0 ? "UPCOMING, in " + days + " day(s)"
                : "ALREADY HAPPENED, " + (-days) + " day(s) ago";

        StringBuilder line = new StringBuilder("- ")
                .append(event.getKind().name()).append(" \"").append(event.getTitle())
                .append("\" on ").append(event.getEventOn())
                .append(" — ").append(when);
        if (event.getNote() != null) {
            line.append(". Their note: \"").append(event.getNote()).append('"');
        }
        return line.toString();
    }

    private static String trimmed(String text, int most) {
        String clean = text.strip().replaceAll("\\s+", " ");
        return clean.length() > most ? clean.substring(0, most) : clean;
    }
}
