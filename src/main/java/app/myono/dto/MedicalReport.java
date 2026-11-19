package app.myono.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import app.myono.model.BodyArea;

/**
 * Un referto medico dell'atleta (V237, 20/11): il testo che ha controllato e confermato, mai l'immagine.
 *
 * @param area         la zona, o nulla per un referto che non è di una zona («altro»)
 * @param side         il lato; {@link BodyArea.Side#NONE} quando non c'è
 * @param kind         il tipo di esame
 * @param reportedOn   la data del referto, quando il foglio la dice
 * @param center       il centro che ha fatto l'esame, quando il foglio lo dice
 * @param explanation  la spiegazione in parole semplici, quando l'atleta l'ha chiesta
 * @param explainedAt  quando è stata scritta
 */
public record MedicalReport(UUID id, String name, Kind kind, BodyArea area, BodyArea.Side side, LocalDate takenOn,
        LocalDate reportedOn, String center, String body, String explanation, Instant explainedAt, Instant createdAt) {

    /** Il tipo di esame: un elenco chiuso, perché lo sceglie il modello dal foglio e lo corregge l'atleta. */
    public enum Kind {
        MRI, ULTRASOUND, XRAY, CT, VISIT, OTHER;

        public String messageKey() {
            return "reports.kind." + name().toLowerCase(java.util.Locale.ROOT);
        }

        /** Il tipo scritto, o {@link #OTHER}: mai un'eccezione su una risposta malformata. */
        public static Kind of(String raw) {
            if (raw != null) {
                for (Kind kind : values()) {
                    if (kind.name().equalsIgnoreCase(raw.strip())) {
                        return kind;
                    }
                }
            }
            return OTHER;
        }
    }

    public boolean explained() {
        return explanation != null && !explanation.isBlank();
    }
}
