package app.myono.dto;

import java.time.LocalDate;

import app.myono.model.BodyArea;

/**
 * Quello che la lettura di un referto ha trovato, prima che l'atleta lo controlli (20/11): non è salvato da nessuna parte,
 * viaggia nel flash fino al foglio «Controlla cosa ho letto».
 *
 * @param area  la zona scelta dal modello nell'elenco chiuso, o nulla
 */
public record ReportDraft(String name, MedicalReport.Kind kind, BodyArea area, BodyArea.Side side, LocalDate takenOn,
        LocalDate reportedOn, String center, String body, java.util.UUID injuryId) implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    /** Una bozza senza collegamento a un infortunio (V239): la lettura di una foto non ne sceglie uno. */
    public ReportDraft(String name, MedicalReport.Kind kind, BodyArea area, BodyArea.Side side, LocalDate takenOn,
            LocalDate reportedOn, String center, String body) {
        this(name, kind, area, side, takenOn, reportedOn, center, body, null);
    }

    /** Un foglio vuoto: nessuna lettura è arrivata a niente. */
    public boolean isEmpty() {
        return body == null || body.isBlank();
    }
}
