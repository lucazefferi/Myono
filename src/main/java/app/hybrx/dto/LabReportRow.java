package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un referto, come voce della pagina «Le tue analisi» e testata della sua pagina: il nome che l'atleta gli ha dato, il
 * prelievo, il laboratorio, quanti valori ha e quanti cadono fuori dal riferimento.
 */
public record LabReportRow(UUID id, String name, LocalDate takenOn, String lab, int values, int outside) {
}
