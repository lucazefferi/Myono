package app.hybrx.dto;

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
 */
public record LabDraft(LocalDate takenOn, String lab, List<LabLine> lines) implements Serializable {

    public LabDraft {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }
}
