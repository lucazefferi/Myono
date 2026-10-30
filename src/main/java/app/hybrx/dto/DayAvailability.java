package app.hybrx.dto;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import app.hybrx.model.DayMoment;
import app.hybrx.model.SportType;

/**
 * Un giorno della settimana di «Stile di vita e orari» (Luca, 29/10): quanto tempo c'è per allenarsi, in che momenti, e la
 * disciplina che l'atleta preferirebbe, facoltativa e non vincolante.
 *
 * @param minutes da {@link #FEWEST} a {@link #MOST} a passi di {@link #STEP}, o null: «Non mi alleno questo giorno»
 * @param moments almeno uno quando ci sono i minuti, nessuno quando non ci sono
 * @param sport   la disciplina preferita, o null; mai senza i minuti
 */
public record DayAvailability(DayOfWeek day, Integer minutes, Set<DayMoment> moments, SportType sport) {

    public static final int FEWEST = 60;
    public static final int MOST = 600;
    public static final int STEP = 30;

    public DayAvailability {
        moments = moments.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(moments));
    }

    /** Un giorno senza allenamento. */
    public static DayAvailability rest(DayOfWeek day) {
        return new DayAvailability(day, null, Set.of(), null);
    }

    public boolean trains() {
        return minutes != null;
    }

    /** I minuti che il foglio offre: 60, 90, … 600. Una lista sola per la tendina e per il controllo del server. */
    public static List<Integer> choices() {
        return java.util.stream.IntStream.iterate(FEWEST, minutes -> minutes <= MOST, minutes -> minutes + STEP)
                .boxed().toList();
    }

    /** «1h30», sulla casella del giorno: corto, sta in una colonna da 40 punti. */
    public static String shortLabel(int minutes) {
        return minutes / 60 + "h" + (minutes % 60 == 0 ? "" : String.valueOf(minutes % 60));
    }

    /** «1 h 30′», nella tendina e nelle righe della settimana. */
    public static String longLabel(int minutes) {
        // Sotto l'ora, i minuti soli: gli orari partono da 60, ma un giorno stretto da «Ripianifica» no (30/10, «0 h 30′»).
        if (minutes < 60) {
            return minutes + "′";
        }
        return minutes / 60 + " h" + (minutes % 60 == 0 ? "" : " " + minutes % 60 + "′");
    }

    /** I momenti in ordine, per la pagina e per il coach. */
    public List<DayMoment> momentsInOrder() {
        return List.of(DayMoment.values()).stream().filter(moments::contains).toList();
    }

    /**
     * Il giorno come lo manda il foglio, o vuoto se il server non lo accetta: minuti fuori dalla scala, nessun momento su un
     * giorno con i minuti, un momento o una disciplina che non esistono. «Non mi alleno» è il valore vuoto dei minuti, e
     * allora momenti e disciplina non contano: il foglio li lascia come sono, il giorno è di riposo.
     */
    public static Optional<DayAvailability> read(DayOfWeek day, String minutes, List<String> moments, String sport) {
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
        EnumSet<DayMoment> chosen = EnumSet.noneOf(DayMoment.class);
        for (String moment : moments == null ? List.<String>of() : moments) {
            try {
                chosen.add(DayMoment.valueOf(moment));
            } catch (IllegalArgumentException | NullPointerException unknown) {
                return Optional.empty();
            }
        }
        if (chosen.isEmpty()) {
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
        return Optional.of(new DayAvailability(day, value, chosen, preferred));
    }
}
