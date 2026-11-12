package app.myono.dto;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;

/**
 * Quello che il modello ha letto dalle foto di un referto, prima che l'atleta lo controlli (25/10).
 *
 * <p>Non si salva: viaggia nel flash fino al foglio «Controlla i valori», e da lì torna come modulo. Si salva solo
 * quello che l'atleta conferma - il modello sbaglia una cifra o una riga, e un valore sbagliato in uno storico è un
 * grafico che mente per anni.
 *
 * @param takenOn la data del prelievo scritta sul referto, o nulla quando il foglio non la dice
 * @param lab il laboratorio, o nullo
 * @param leftOut quanti esami il server ha lasciato fuori perché non si tengono (le sostanze, le infezioni, la
 *     gravidanza: {@code LabAnalyte.isLeftOut}), per la frase del foglio
 */
public record LabDraft(LocalDate takenOn, String lab, List<LabLine> lines, int leftOut) implements Serializable {

    public LabDraft {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /** Una lettura senza esami lasciati fuori. */
    public LabDraft(LocalDate takenOn, String lab, List<LabLine> lines) {
        this(takenOn, lab, lines, 0);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }
}
