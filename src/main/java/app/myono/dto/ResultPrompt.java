package app.myono.dto;

import java.util.UUID;

import app.myono.model.AthleteEvent;

/**
 * Una gara finita che aspetta il suo risultato, come la legge una schermata.
 *
 * <p>Un record e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di raggiungere
 * un controller, e la regola esiste perché un'entità in un template è una sessione aperta finché
 * la pagina non ha finito di renderla.
 */
public record ResultPrompt(UUID eventId, String title, java.time.LocalDate eventOn, long daysAgo,
        app.myono.model.EventKind kind, app.myono.model.SportType sport) {

    /** Una gara senza il suo giorno: le prove scritte prima della carta «Risultati». */
    public ResultPrompt(UUID eventId, String title) {
        this(eventId, title, null, 0);
    }

    /** Una gara: la forma di prima del 03/11, quando il tipo e la disciplina non servivano alla carta. */
    public ResultPrompt(UUID eventId, String title, java.time.LocalDate eventOn, long daysAgo) {
        this(eventId, title, eventOn, daysAgo, app.myono.model.EventKind.RACE, null);
    }

    /** Se è il risultato di un test (03/11): la carta gialla, con la foto della sua disciplina. */
    public boolean isTest() {
        return kind == app.myono.model.EventKind.TEST;
    }

    /**
     * La foto della disciplina, come la carta prima del giorno (09/11, Luca: «Risultato aggiungere sotto "test corsa" "gara
     * corsa" ecc in piccolo con foto della disciplina»): per un test la sua disciplina (03/11), per una gara di corsa la pista,
     * per un'altra gara la foto della sua disciplina; le medaglie solo per una gara senza disciplina. Fino al 09/11 ogni gara
     * aveva le medaglie.
     */
    public String cardPhoto() {
        if (isTest()) {
            return PlannedSessionView.photoOf(sport);
        }
        if (sport == null) {
            return "race";
        }
        String photo = sport == app.myono.model.SportType.RUNNING ? "race-run" : PlannedSessionView.photoOf(sport);
        return photo == null ? "race" : photo;
    }

    /** La disciplina nel nome dei messaggi, «running»: «Test corsa», «Gara corsa» sotto il nome (09/11). */
    public String sportSuffix() {
        return sport == null ? null : sport.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** La gara, e quanti giorni fa e' stata rispetto a oggi: 0 oggi, 1 ieri. */
    public static ResultPrompt of(AthleteEvent event, java.time.LocalDate today) {
        return new ResultPrompt(event.getId(), event.getTitle(), event.getEventOn(),
                Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(event.getEventOn(), today)), event.getKind(),
                event.getSport());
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
