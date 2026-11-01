package app.hybrx.dto;

import java.util.UUID;

import app.hybrx.model.AthleteEvent;

/**
 * Una gara finita che aspetta il suo risultato, come la legge una schermata.
 *
 * <p>Un record e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di raggiungere
 * un controller, e la regola esiste perché un'entità in un template è una sessione aperta finché
 * la pagina non ha finito di renderla.
 */
public record ResultPrompt(UUID eventId, String title, java.time.LocalDate eventOn, long daysAgo) {

    /** Una gara senza il suo giorno: le prove scritte prima della carta «Risultati». */
    public ResultPrompt(UUID eventId, String title) {
        this(eventId, title, null, 0);
    }

    /** La gara, e quanti giorni fa e' stata rispetto a oggi: 0 oggi, 1 ieri. */
    public static ResultPrompt of(AthleteEvent event, java.time.LocalDate today) {
        return new ResultPrompt(event.getId(), event.getTitle(), event.getEventOn(),
                Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(event.getEventOn(), today)));
    }

    /** Il giorno nella casella della carta, «1». */
    public int dayNumber() {
        return eventOn == null ? 0 : eventOn.getDayOfMonth();
    }

    /** Il mese nella casella, «NOV», come la carta della gara. */
    public String monthLabel(java.util.Locale locale) {
        return eventOn == null ? "" : Days.month(eventOn, locale);
    }
}
