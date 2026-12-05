package app.myono.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Il battito di un allenamento del telefono, secondo per secondo (05/12, Luca: <i>«Battito e grafici da Salute strada
 * A»</i>): un allenamento per richiesta, dopo il suo riepilogo ({@link HealthWorkoutUpload}). Il telefono lo legge da Salute o
 * da Health Connect e lo riduce lui a medie di qualche secondo, al più {@code TelemetryIntake.MOST_SAMPLES_KEPT}
 * punti: 3.600 coppie stanno sotto i 64 KiB del corpo ({@code HealthRequestFilter.MAX_WORKOUT_BYTES}).
 *
 * <p>Due elenchi della stessa lunghezza, in secondi dall'inizio dell'allenamento come il telefono l'ha mandato e in battiti al
 * minuto; numeri interi veri ({@link HealthWorkoutUpload.StrictInteger}), mai testo o decimali. Nessuna posizione e
 * nessun istante assoluto: l'inizio è quello del riepilogo già arrivato, e l'allenamento lo trova il server dal suo id.
 * Un'app installata prima del 05/12 questa richiesta non la fa.
 */
public record HealthSeriesUpload(
        @NotBlank @Size(max = 36) String ticket,
        @NotNull @AssertTrue Boolean consent,
        @NotBlank @Pattern(regexp = "HEALTHKIT|HEALTH_CONNECT") String provider,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._:-]{1,120}") String externalId,
        @NotNull @Size(min = 1, max = MOST_POINTS)
        @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@NotNull @Min(0) @Max(604800) Integer> offsets,
        @NotNull @Size(min = 1, max = MOST_POINTS)
        @JsonDeserialize(contentUsing = HealthWorkoutUpload.StrictInteger.class)
        List<@NotNull @Min(25) @Max(250) Integer> heartRate) {

    /** Come {@code TelemetryIntake.MOST_SAMPLES_KEPT}: il telefono non ne manda di più, e il server non ne tiene di più. */
    public static final int MOST_POINTS = 3_600;

    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HealthSeriesUpload {
        offsets = offsets == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(offsets));
        heartRate = heartRate == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(heartRate));
    }

    /** Le due liste vanno in coppia, e i secondi solo avanti: un corpo che non lo fa non è un battito, è un rifiuto. */
    @AssertTrue
    public boolean isPaired() {
        if (offsets == null || heartRate == null || offsets.size() != heartRate.size()) {
            return false;
        }
        for (int i = 1; i < offsets.size(); i++) {
            if (offsets.get(i) == null || offsets.get(i - 1) == null || offsets.get(i) <= offsets.get(i - 1)) {
                return false;
            }
        }
        return true;
    }
}
