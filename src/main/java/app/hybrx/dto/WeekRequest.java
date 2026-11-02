package app.hybrx.dto;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Quello che l'atleta ha chiesto per la settimana, scritto a parole in «Ripianifica la settimana» (Luca, 30/10) e letto in un
 * elenco chiuso: i giorni in cui non può, le sedute da mettere in un giorno preciso, i giorni con meno tempo. Lo stesso
 * vocabolario dello strumento del coach in chat ({@code proposeWeekRearrangement}), con più sedute e i minuti. Il calendario
 * lo calcola {@code WeekRearranger}: questa è solo la domanda.
 *
 * @param cannot  i giorni in cui non si allena
 * @param moves   le sedute da mettere in un giorno preciso, ognuna con il suo giorno (Luca, 30/10: «Ripianifica deve
 *                spostare anche più sedute alla volta»; fino ad allora una sola)
 * @param minutes i giorni con meno tempo di quello degli orari, in minuti
 * @param handMoved la risposta a «Hai spostato manualmente delle sedute» (Luca, 30/10): null finché non è stata chiesta, vero
 *                  per «Spostale», falso per «Lasciale così» - e allora le sedute spostate a mano restano ferme, tranne
 *                  quelle che la richiesta nomina
 * @param doubles   la risposta a «Per non far saltare delle sedute dovrei metterne due nello stesso giorno» (Luca, 02/11): null
 *                  finché non è stata chiesta, vero per «Due nello stesso giorno», falso per «Lascia saltare». Senza il vero il
 *                  riorganizzatore non affianca mai due sedute
 */
public record WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
        Boolean handMoved, Boolean doubles) {

    /** Pochi minuti non fanno un allenamento: sotto, il giorno vale come uno in cui non si può. */
    public static final int LEAST_MINUTES = 15;

    /** Un giorno intero, al più: lo stesso tetto dei sette giorni degli orari. */
    public static final int MOST_MINUTES = 600;

    public WeekRequest {
        cannot = cannot == null ? Set.of() : Set.copyOf(cannot);
        minutes = minutes == null ? Map.of() : Map.copyOf(minutes);
        moves = moves == null ? Map.of() : Map.copyOf(moves);
    }

    /** Prima della domanda sulle sedute spostate a mano. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes) {
        this(cannot, moves, minutes, null, null);
    }

    /** Prima della domanda sulle due sedute nello stesso giorno. */
    public WeekRequest(Set<LocalDate> cannot, Map<UUID, LocalDate> moves, Map<LocalDate, Integer> minutes,
            Boolean handMoved) {
        this(cannot, moves, minutes, handMoved, null);
    }

    /** La stessa richiesta con la risposta sulle sedute spostate a mano. */
    public WeekRequest answering(Boolean moveThem) {
        return new WeekRequest(cannot, moves, minutes, moveThem, doubles);
    }

    /** La stessa richiesta con la risposta sulle due sedute nello stesso giorno. */
    public WeekRequest doubling(Boolean together) {
        return new WeekRequest(cannot, moves, minutes, handMoved, together);
    }

    /** Se l'atleta ha detto che due sedute nello stesso giorno vanno bene: «Due nello stesso giorno». */
    public boolean allowsDoubles() {
        return Boolean.TRUE.equals(doubles);
    }

    /** Se le sedute spostate a mano restano dove sono: «Lasciale così». */
    public boolean keepsTheHandMoved() {
        return Boolean.FALSE.equals(handMoved);
    }

    /** Se chiede di mettere questa seduta in un giorno preciso. */
    public boolean asksToMove(UUID session) {
        return moves.containsKey(session);
    }

    /** Se chiede qualcosa: senza, non c'è niente da ripianificare. */
    public boolean asksAnything() {
        return !cannot.isEmpty() || !moves.isEmpty() || !minutes.isEmpty();
    }
}
