package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un valore salvato, con il prelievo a cui appartiene: una riga della pagina «Le tue analisi», un punto del grafico di
 * un esame, una riga di un referto.
 */
public record LabReading(UUID reportId, LocalDate takenOn, String lab, LabLine line) {
}
