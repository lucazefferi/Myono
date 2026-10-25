package app.hybrx.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Un referto nell'elenco «I referti caricati»: il prelievo, il laboratorio e quanti valori ha. */
public record LabReportRow(UUID id, LocalDate takenOn, String lab, int values) {
}
