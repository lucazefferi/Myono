package app.hybrx.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;

/**
 * Una data segnata, come la legge chi la guarda sulla home.
 *
 * <p>I giorni che mancano sono contati qui, in Java, non nel foglio: è la stessa regola che vale per
 * il prompt del coach — <i>non far ricavare un numero a chi legge</i> — e vale anche per una pagina,
 * perché Thymeleaf non sa sottrarre due date senza che qualcuno gli scriva l'espressione giusta, e
 * quell'espressione è il posto dove il fuso orario si perde.
 *
 * <p>{@code daysAway} è negativo per ciò che è già passato, zero per oggi. Il segno è l'unica cosa
 * che distingue <i>"fra tre giorni"</i> da <i>"tre giorni fa"</i>, ed è il verso che il coach aveva
 * sbagliato: la gara di ieri chiamata "in arrivo".
 */
public record AthleteEventView(UUID id, LocalDate eventOn, EventKind kind, String title,
        String note, app.hybrx.model.SportType sport, long daysAway) {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * @param today il giorno dell'atleta, passato da fuori: questo record non sa dove si trova
     */
    public static AthleteEventView of(AthleteEvent event, LocalDate today) {
        return new AthleteEventView(event.getId(), event.getEventOn(), event.getKind(),
                event.getTitle(), event.getNote(), event.getSport(),
                ChronoUnit.DAYS.between(today, event.getEventOn()));
    }

    /**
     * Il suffisso della disciplina per l'icona, o {@code null} quando la data non ne ha una.
     *
     * <p>È quello che fa comparire la scarpa - nel colore della stella - sulla colonna della
     * domenica in cui c'è una gara di corsa. Il titolo lo direbbe meglio, ma "10k Manesseno" non sta
     * in una colonna da cinquanta pixel e una sagoma sì.
     */
    public String sportSuffix() {
        return sport == null ? null : sport.name().toLowerCase(Locale.ROOT);
    }

    /** Il suffisso della chiave del tipo, così nessun template scrive "gara" di suo. */
    public String kindSuffix() {
        return kind.messageSuffix();
    }

    /** "12/10/2026". Per esteso l'anno, perché una gara può essere fra otto mesi. */
    public String dayLabel() {
        return DAY.format(eventOn);
    }

    /**
     * Il giorno della settimana nella lingua dell'atleta, dai dati di Java e non da sette chiavi per
     * lingua: i nomi dei giorni non sono una traduzione che questa applicazione debba mantenere.
     */
    public String dayName(Locale locale) {
        return eventOn.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    public boolean isPast() {
        return daysAway < 0;
    }

    public boolean isToday() {
        return daysAway == 0;
    }

    /** Quanti giorni, sempre positivi: il verso lo dice la chiave scelta, non il numero. */
    public long days() {
        return Math.abs(daysAway);
    }

    public boolean hasNote() {
        return note != null && !note.isBlank();
    }

    /**
     * La prossima data che deve ancora arrivare, oggi compreso, o {@code null} se non ce n'e'.
     *
     * <p>Sta qui e non nel controller perche' e' la stessa scelta in tre posti - il promemoria sotto
     * la striscia, la striscia stessa, il calendario del mese - e "la prossima" scritta tre volte e'
     * "la prossima" che un giorno vuol dire tre cose diverse.
     *
     * <p>Oggi conta come prossima: il giorno della gara e' il giorno in cui il promemoria serve di
     * piu', e farlo sparire la mattina stessa sarebbe la stessa perdita del verso del tempo che
     * questa funzione e' nata per chiudere, dall'altro lato.
     *
     * @param marked le date dell'atleta in ordine di giorno, come le restituisce il servizio
     */
    public static AthleteEventView nextOf(List<AthleteEventView> marked) {
        return marked == null ? null
                : marked.stream().filter(event -> !event.isPast()).findFirst().orElse(null);
    }
}
