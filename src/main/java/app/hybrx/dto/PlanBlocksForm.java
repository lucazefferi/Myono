package app.hybrx.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Il modulo di una scheda a blocchi: il nome e tutti i blocchi, mandati insieme dal salva in fondo (V149, DA-FARE §37
 * L1).
 *
 * <p>Ogni numero arriva come testo, come nel modulo della palestra ({@code PlanSaveForm}): un decimale scritto a meta'
 * non diventa un errore di binding che butta la richiesta, e la forma la guarda il server ({@link BlockFields}).
 *
 * <p><b>Ogni riga porta l'id del suo blocco</b>, e il servizio scrive per id, mai per posizione: un blocco aggiunto da
 * un'altra scheda aperta fra la resa e l'invio non sposta i numeri sul blocco accanto. Un id che la scheda non ha si
 * ignora.
 */
public class PlanBlocksForm {

    private String name;
    private String sport;
    private List<BlockRow> blocks = new ArrayList<>();

    /** L'id dello sport scelto fra le pastiglie in cima ({@code RUNNING}); null quando la pagina non lo manda. */
    public String getSport() {
        return sport;
    }

    public void setSport(String sport) {
        this.sport = sport;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<BlockRow> getBlocks() {
        return blocks;
    }

    public void setBlocks(List<BlockRow> blocks) {
        this.blocks = blocks;
    }

    /** Un blocco come e' scritto nei campi. */
    public static class BlockRow {
        private UUID id;
        private String kind;
        private String repeats;
        private String distance;
        private String unit;
        private String duration;
        private String target;
        private String recovery;
        private String station;

        public UUID getId() {
            return id;
        }

        public void setId(UUID id) {
            this.id = id;
        }

        public String getKind() {
            return kind;
        }

        public void setKind(String kind) {
            this.kind = kind;
        }

        public String getRepeats() {
            return repeats;
        }

        public void setRepeats(String repeats) {
            this.repeats = repeats;
        }

        public String getDistance() {
            return distance;
        }

        public void setDistance(String distance) {
            this.distance = distance;
        }

        public String getUnit() {
            return unit;
        }

        public void setUnit(String unit) {
            this.unit = unit;
        }

        public String getDuration() {
            return duration;
        }

        public void setDuration(String duration) {
            this.duration = duration;
        }

        public String getTarget() {
            return target;
        }

        public void setTarget(String target) {
            this.target = target;
        }

        public String getRecovery() {
            return recovery;
        }

        public void setRecovery(String recovery) {
            this.recovery = recovery;
        }

        public String getStation() {
            return station;
        }

        public void setStation(String station) {
            this.station = station;
        }
    }
}
