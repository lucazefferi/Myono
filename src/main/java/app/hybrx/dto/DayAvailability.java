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
 * @param minutes da {@link #FEWEST} a {@link #MOST} a passi di {@link #STEP}, o null: un giorno di riposo. Fino al 30/10 la
 *                scala era da 60 a 600 a mezz'ore; le settimane scritte prima tengono i loro minuti, e la pagina mostra
 *                le ore intere (Luca, 30/10: «ore solo intere»)
 * @param moments almeno uno quando ci sono i minuti, nessuno quando non ci sono; tutti e cinque sono «Indifferente»
 * @param sport   la disciplina preferita, o null; mai senza i minuti
 */
public record DayAvailability(DayOfWeek day, Integer minutes, Set<DayMoment> moments, SportType sport) {

    public static final int FEWEST = 60;
    public static final int MOST = 360;
    public static final int STEP = 60;

    /** Il valore di «Indifferente» nel modulo: tutti i momenti, così il database e chi legge gli orari non cambiano. */
    public static final String ANY_TIME = "ALL";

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

    /** «Indifferente»: un giorno con tutti i momenti. */
    public boolean isAnyTime() {
        return moments.size() == DayMoment.values().length;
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

    /** I momenti in ordine, per la pagina e per il coach. */
    public List<DayMoment> momentsInOrder() {
        return List.of(DayMoment.values()).stream().filter(moments::contains).toList();
    }

    /**
     * Il giorno come lo manda la pagina, o vuoto se il server non lo accetta: minuti fuori dalla scala, un momento o una
     * disciplina che non esistono. Il riposo è il valore vuoto dei minuti, e allora momenti e disciplina non contano.
     * «Indifferente» ({@link #ANY_TIME}), o nessun momento, sono tutti i momenti: ogni tocco salva (30/10), e le ore si
     * scelgono prima del momento - fino ad allora un giorno con i minuti e senza momenti era rifiutato.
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
            if (ANY_TIME.equals(moment)) {
                chosen.addAll(EnumSet.allOf(DayMoment.class));
                continue;
            }
            try {
                chosen.add(DayMoment.valueOf(moment));
            } catch (IllegalArgumentException | NullPointerException unknown) {
                return Optional.empty();
            }
        }
        if (chosen.isEmpty()) {
            chosen.addAll(EnumSet.allOf(DayMoment.class));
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
