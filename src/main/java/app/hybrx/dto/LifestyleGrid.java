package app.hybrx.dto;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Una settimana di orari, a fasce di due ore: sette giorni per dodici fasce, lunedi' alle 0 per prima (docs/lavoro/DA-FARE.md §26).
 *
 * <p>Ogni fascia e' un carattere: {@code '.'} non disponibile, {@code 'A'} allenamento, {@code 'L'} lavoro. <b>Il vuoto e' la regola</b>
 * (Luca, 30/09: «basta il vuoto»): una fascia non colorata non e' disponibile, e il sonno arrivera' dal telefono. La stessa forma della
 * colonna ({@code char(84)} con il suo CHECK, V126), cosi' quello che il server accetta e' quello che il database tiene.
 */
public record LifestyleGrid(String cells) {

    public static final int DAYS = 7;
    public static final int SLOTS = 12;
    public static final int SIZE = DAYS * SLOTS;

    /** Le fasce della griglia diurna, 8-22, e di quella notturna, 22-8: le due viste del selettore. */
    public static final List<Integer> DAY_SLOTS = List.of(4, 5, 6, 7, 8, 9, 10);
    public static final List<Integer> NIGHT_SLOTS = List.of(11, 0, 1, 2, 3);

    public LifestyleGrid {
        if (cells == null || !cells.matches("[.AL]{" + SIZE + "}")) {
            throw new IllegalArgumentException("una griglia e' di " + SIZE + " caratteri fra . A L");
        }
    }

    public static LifestyleGrid empty() {
        return new LifestyleGrid(".".repeat(SIZE));
    }

    /**
     * La griglia da un modulo: {@code prefisso + indice} per ogni fascia, con {@code ""}, {@code "A"} o {@code "L"}.
     *
     * @return vuoto se un valore non e' uno dei tre: il modulo si rifiuta intero, e niente si scrive
     */
    public static Optional<LifestyleGrid> fromForm(Map<String, String> form, String prefix) {
        StringBuilder cells = new StringBuilder(SIZE);
        for (int i = 0; i < SIZE; i++) {
            String value = form.getOrDefault(prefix + i, "");
            switch (value) {
                case "" -> cells.append('.');
                case "A", "L" -> cells.append(value);
                default -> {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(new LifestyleGrid(cells.toString()));
    }

    public static int index(int day, int slot) {
        return day * SLOTS + slot;
    }

    /** {@code ""}, {@code "A"} o {@code "L"}: il valore dell'opzione nel modulo. */
    public String at(int index) {
        char c = cells.charAt(index);
        return c == '.' ? "" : String.valueOf(c);
    }

    public boolean isEmpty() {
        return cells.chars().allMatch(c -> c == '.');
    }

    /** Se il giorno ha almeno una fascia colorata: il puntino sotto al suo nome. */
    public boolean dayHasAny(int day) {
        return cells.substring(day * SLOTS, (day + 1) * SLOTS).chars().anyMatch(c -> c != '.');
    }
}
