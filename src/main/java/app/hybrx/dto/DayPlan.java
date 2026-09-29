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
     * Quale foto ha la carta di questo giorno, o niente (Luca, 29/09: le foto della corsa, del nuoto, di Hyrox e di
     * CrossFit per la carta «In programma · oggi»).
     *
     * <p>La corsa e il nuoto la hanno dalla disciplina della seduta. Hyrox e CrossFit non sono discipline di una
     * seduta - una seduta è forza o «allenamento» - ma dell'atleta: quando la giornata ha una seduta di forza o di
     * allenamento e l'atleta ha dichiarato Hyrox, la foto è di Hyrox, e se ha dichiarato CrossFit, quella di CrossFit.
     * Con tutte e due dichiarate vince Hyrox, che è la più specifica. Il camminare, o una giornata di sola forza per
     * chi non ha dichiarato né l'uno né l'altro, non ha una foto: una carta senza foto è quella di sempre.
     *
     * <p>La prima seduta che ne ha una decide: con una corsa e una palestra nello stesso giorno, e in quest'ordine,
     * la corsa.
     *
     * @param declared la disciplina dell'atleta che dà la foto alla forza e all'allenamento: {@code "hyrox"},
     *     {@code "crossfit"} o nulla
     * @return {@code "run"}, {@code "swim"}, {@code "hyrox"}, {@code "crossfit"} o {@code null}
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
                    if (declared != null) {
                        return declared;
                    }
                }
                default -> {
                    // il resto non ha una foto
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
