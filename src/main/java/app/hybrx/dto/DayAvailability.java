package app.hybrx.dto;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Optional;

import app.hybrx.model.SportType;

/**
 * Un giorno della settimana di «Stile di vita e orari» (Luca, 29/10): quanto tempo c'è per allenarsi e la disciplina che
 * l'atleta preferirebbe, facoltativa e non vincolante. In che momenti della giornata non c'è più dal 02/11 (Luca: «Elimina
 * selezione fascia, non la usiamo e non ci interessa per ora»): nessuna regola la leggeva, solo i testi.
 *
 * @param minutes da {@link #FEWEST} a {@link #MOST} a passi di {@link #STEP}, o null: un giorno di riposo. Fino al 30/10 la
 *                scala era da 60 a 600 a mezz'ore; le settimane scritte prima tengono i loro minuti, e la pagina mostra
 *                le ore intere (Luca, 30/10: «ore solo intere»)
 * @param sport   la disciplina preferita, o null; mai senza i minuti
 */
public record DayAvailability(DayOfWeek day, Integer minutes, SportType sport) {

    public static final int FEWEST = 60;
    public static final int MOST = 360;
    public static final int STEP = 60;

    /** Un giorno senza allenamento. */
    public static DayAvailability rest(DayOfWeek day) {
        return new DayAvailability(day, null, null);
    }

    public boolean trains() {
        return minutes != null;
    }

    /** I minuti che la pagina offre: 60, 120, … 360, una casella per ora. Una lista sola per la pagina e per il server. */
    public static List<Integer> choices() {
        return java.util.stream.IntStream.iterate(FEWEST, minutes -> minutes <= MOST, minutes -> minutes + STEP)
                .boxed().toList();
    }

    /** «1h30», sulla casella del giorno: corto, sta in una colonna da 40 punti. */
    public static String shortLabel(int minutes) {
        return minutes / 60 + "h" + (minutes % 60 == 0 ? "" : String.valueOf(minutes % 60));
    }

    /** «1 h 30′», nelle righe della settimana. */
    public static String longLabel(int minutes) {
        // Sotto l'ora, i minuti soli: gli orari partono da 60, ma un giorno stretto da «Ripianifica» no (30/10, «0 h 30′»).
        if (minutes < 60) {
            return minutes + "′";
        }
        return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "′");
    }

    /**
     * Il giorno come lo manda la pagina, o vuoto se il server non lo accetta: minuti fuori dalla scala, una disciplina che
     * non esiste. Il riposo è il valore vuoto dei minuti, e allora la disciplina non conta.
     */
    public static Optional<DayAvailability> read(DayOfWeek day, String minutes, String sport) {
        if (minutes == null || minutes.isBlank()) {
            return Optional.of(rest(day));
        }
        int value;
        try {
            value = Integer.parseInt(minutes.strip());
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
        if (!choices().contains(value)) {
            return Optional.empty();
        }
        SportType preferred = null;
        if (sport != null && !sport.isBlank()) {
            preferred = SportType.selectable().stream().filter(s -> s.name().equals(sport.strip())).findFirst()
                    .orElse(null);
            if (preferred == null) {
                return Optional.empty();
            }
        }
        return Optional.of(new DayAvailability(day, value, preferred));
    }
}
