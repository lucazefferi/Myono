package app.hybrx.dto;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Quello che l'atleta ha chiesto per la settimana, scritto a parole in «Ripianifica la settimana» (Luca, 30/10) e letto in un
 * elenco chiuso: i giorni in cui non può, una seduta da mettere in un giorno preciso, i giorni con meno tempo. Lo stesso
 * vocabolario dello strumento del coach in chat ({@code proposeWeekRearrangement}), più i minuti. Il calendario lo calcola
 * {@code WeekRearranger}: questa è solo la domanda.
 *
 * @param cannot    i giorni in cui non si allena
 * @param pinned    la seduta da mettere in un giorno preciso, o null
 * @param pinnedDay quel giorno, o null
 * @param minutes   i giorni con meno tempo di quello degli orari, in minuti
 */
public record WeekRequest(Set<LocalDate> cannot, UUID pinned, LocalDate pinnedDay, Map<LocalDate, Integer> minutes) {

    /** Pochi minuti non fanno un allenamento: sotto, il giorno vale come uno in cui non si può. */
    public static final int LEAST_MINUTES = 15;

    /** Un giorno intero, al più: lo stesso tetto dei sette giorni degli orari. */
    public static final int MOST_MINUTES = 600;

    public WeekRequest {
        cannot = cannot == null ? Set.of() : Set.copyOf(cannot);
        minutes = minutes == null ? Map.of() : Map.copyOf(minutes);
        if (pinned == null || pinnedDay == null) {
            pinned = null;
            pinnedDay = null;
        }
    }

    /** Se chiede qualcosa: senza, non c'è niente da ripianificare. */
    public boolean asksAnything() {
        return !cannot.isEmpty() || pinned != null || !minutes.isEmpty();
    }
}
