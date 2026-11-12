package app.myono.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un valore salvato, con il prelievo a cui appartiene: una riga della pagina «Le tue analisi», un punto del grafico di
 * un esame, una riga di un referto.
 *
 * @param id il valore, per la sua penna (25/10: si corregge e si elimina un valore solo); nullo dove non serve
 */
public record LabReading(UUID reportId, LocalDate takenOn, String lab, LabLine line, UUID id) {

    /** Un valore senza il suo id: le prove e il grafico, che non lo cambiano. */
    public LabReading(UUID reportId, LocalDate takenOn, String lab, LabLine line) {
        this(reportId, takenOn, lab, line, null);
    }
}
