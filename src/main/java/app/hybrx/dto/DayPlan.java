package app.hybrx.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * Una giornata della striscia, con dentro quello che c'è in programma.
 *
 * <p><b>Chiesto così:</b> <i>"Cliccando le varie giornate nella home deve aprirmi un box uguale a
 * quello «in programma oggi» ma con scritto «in programma mercoledì» — il giorno corrispondente — coi
 * dettagli dell'attività programmata e un link «modifica o sposta attività» che rimanda alla
 * programmazione settimanale."</i>
 *
 * <p>Le sette colonne dicono <b>cosa</b> e <b>se</b> — una sagoma dentro un cerchio, una spunta — e
 * non hanno posto per dire quanto: quaranta pixel non contengono «Palestra 60 min». Il riquadro
 * sotto lo diceva per un giorno solo, quello più vicino, quindi per sapere cosa c'era giovedì
 * bisognava aprire un'altra pagina.
 *
 * <p><b>Perché un record e non le colonne della striscia.</b> {@link WeekAtAGlance.Day} porta le
 * discipline in forma di nome e stato: è quello che serve a disegnare un cerchio, e apposta non
 * porta i numeri — sono stati tolti da lì su richiesta, perché sotto una sagoma non si leggono. Qui
 * servono per intero, quindi questo record porta le sedute vere e le due griglie restano due letture
 * diverse della stessa settimana, ognuna con il dettaglio che le serve.
 *
 * @param day il giorno, che è anche la chiave con cui il riquadro si aggancia alla sua colonna
 * @param sessions le sedute programmate di quel giorno, in ordine di ora
 */
public record DayPlan(LocalDate day, List<PlannedSessionView> sessions) {

    /**
     * Le sedute del giorno, senza quelle saltate.
     *
     * <p>Il riquadro si chiama «In programma» (S-086): una palestra tolta dalla chat restava elencata
     * sotto «domani» come se ci fosse ancora. Si rimette dall'agenda, dove ha il suo segno.
     */
    public DayPlan {
        sessions = sessions == null ? List.of()
                : sessions.stream().filter(session -> !session.isSkipped()).toList();
    }

    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    /**
     * L'identificatore che lega la colonna al suo riquadro.
     *
     * <p>La data in forma ISO e non un indice: gli indici ripartono da zero in ogni settimana del
     * carosello, e tre pannelli con gli stessi sette identificatori sono ventuno etichette che ne
     * aprono sette.
     */
    public String key() {
        return day.toString();
    }

    /**
     * Quale foto ha la carta di questo giorno, o niente (Luca, 29/09).
     *
     * <p><b>Ogni giorno ha la foto della prima disciplina, fra quelle che ne hanno una</b> (Luca: <i>«quando ci sono
     * diverse attivita' programmate in un giorno si deve mostrare sempre l'immagine della disciplina per cui hai
     * l'attivita'; se ce ne sono di piu' con l'immagine, solo quella della prima disciplina esposta; camminata e
     * palestra: l'immagine della palestra, perche' quella della camminata non ce l'abbiamo; nuoto e palestra:
     * quella del nuoto»</i>). «Prima» e' l'ordine in cui il titolo le scrive. La corsa e il nuoto la hanno dalla
     * disciplina; la forza e l'allenamento generico hanno quella della palestra (<code>gym</code>), o quella di Hyrox o
     * di CrossFit se l'atleta ha dichiarato uno dei due ({@code declared}, che oggi la home non passa: le due foto
     * sono pronte e la logica che le sceglie no). La camminata non ne ha, e si salta: il giorno prende quella della
     * disciplina dopo di lei. Un giorno di sola camminata non ha una foto: e' la carta di sempre.
     *
     * @param declared la disciplina dell'atleta che da' la foto alla forza e all'allenamento: {@code "hyrox"},
     *     {@code "crossfit"} o nulla, e allora quella della palestra
     * @return {@code "run"}, {@code "swim"}, {@code "gym"}, {@code "hyrox"}, {@code "crossfit"} o {@code null}
     */
    public String photo(String declared) {
        for (PlannedSessionView session : sessions) {
            switch (session.sport()) {
                case RUNNING -> {
                    return "run";
                }
                case SWIMMING -> {
                    return "swim";
                }
                case STRENGTH, TRAINING -> {
                    return declared != null ? declared : "gym";
                }
                default -> {
                    // una disciplina senza foto (la camminata): si passa alla prossima
                }
            }
        }
        return null;
    }

    /** Niente in programma: il riquadro lo dice, invece di non comparire. */
    public boolean isEmpty() {
        return sessions.isEmpty();
    }

    public String dayName(Locale locale) {
        return day.getDayOfWeek().getDisplayName(TextStyle.FULL, locale);
    }

    public String dayLabel() {
        return SHORT.format(day);
    }

    /**
     * «Oggi» e «domani», che si leggono meglio di un nome di giorno.
     *
     * <p>Le stesse due chiavi di {@link PlannedSessionView#nearnessKey}, e non è una copia da tenere
     * in pari a mano: sono le parole che il riquadro diceva già quando parlava di una seduta sola, e
     * cambiarle qui senza cambiarle là vorrebbe dire che lo stesso giovedì si chiama in due modi in
     * due riquadri della stessa carta.
     */
    public String nearnessKey(LocalDate today) {
        if (today == null) {
            return null;
        }
        if (day.equals(today)) {
            return "planned.today";
        }
        return day.equals(today.plusDays(1)) ? "planned.tomorrow" : null;
    }
}
