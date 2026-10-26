package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un referto, come voce della pagina «Le tue analisi» e testata della sua pagina: il nome che l'atleta gli ha dato, il
 * prelievo, il laboratorio, quanti valori ha e quanti cadono fuori dal riferimento.
 *
 * @param notes gli appunti dell'atleta su questa voce (26/10: considerazioni, come stava), o nulli
 */
public record LabReportRow(UUID id, String name, LocalDate takenOn, String lab, int values, int outside,
        String notes) {

    /** Una voce senza appunti. */
    public LabReportRow(UUID id, String name, LocalDate takenOn, String lab, int values, int outside) {
        this(id, name, takenOn, lab, values, outside, null);
    }
}
