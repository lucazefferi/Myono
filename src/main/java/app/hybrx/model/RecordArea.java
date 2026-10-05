package app.hybrx.model;

import java.util.Locale;

/** Dove va mostrato un record scritto a mano. Il suffisso è anche la chiave del messaggio. */
public enum RecordArea {
    RUN, GYM, HYROX, SWIM, OTHER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Mai {@code valueOf} su ciò che arriva da un modulo: una stringa inventata sarebbe un 500. */
    public static RecordArea from(String id) {
        for (RecordArea area : values()) {
            if (area.id().equalsIgnoreCase(id == null ? "" : id.trim())) {
                return area;
            }
        }
        return OTHER;
    }

    /**
     * Che genere di numero ha senso per quest'area, e quindi quale campo mostra il modulo.
     *
     * <p>Qui e non nel template, perché è una regola: <i>«Hyrox va solo in base al tempo perché le
     * stazioni sono statiche»</i> — la distanza è la stessa per tutti, quindi un record Hyrox che
     * non fosse un tempo non sarebbe un record. La palestra è un carico. Il nuoto è una distanza
     * fatta in un tempo dato, quindi la distanza è il numero che cambia.
     */
    public RecordMeasure measure() {
        return switch (this) {
            case GYM -> RecordMeasure.LOAD;
            case SWIM -> RecordMeasure.DISTANCE;
            default -> RecordMeasure.TIME;
        };
    }

    /**
     * Le distanze fra cui si sceglie, dove l'area ne ha un elenco chiuso.
     *
     * <p>Solo la corsa: lì il nome non è testo dell'atleta ma una delle cinque distanze che la
     * query sa ritagliare, e sceglierla da un menu è ciò che fa combaciare un tempo scritto a mano
     * con uno misurato. Vuoto per le altre, dove il nome è un nome — «panca piana», «Hyrox Milano».
     */
    public java.util.List<RunDistance> fixedLabels() {
        return this == RUN ? java.util.List.of(RunDistance.values()) : java.util.List.of();
    }

    /**
     * Se il nome di un record di quest'area è un esercizio del catalogo: la palestra. Lì il modulo offre il menu a
     * tendina del catalogo, e il record scritto si accoppia con quello calcolato per esercizio (05/10, lotto 6). Nelle
     * altre il nome è una gara o una nuotata, e il catalogo della palestra non c'entra.
     */
    public boolean namesAnExercise() {
        return this == GYM;
    }

    /**
     * La sagoma dell'area, presa da {@code fragments/icons} e non inventata qui.
     *
     * <p>In Java e non nel template perché è una regola sui dati, la stessa che decide la misura:
     * il nome dell'icona di un'area sta in un posto solo, e la schermata che la disegna non deve
     * conoscere l'elenco. È anche la sagoma che la stessa disciplina ha già nello storico e dove
     * le discipline si scelgono — <i>«stesse icone»</i>: una seconda sagoma per la stessa cosa è
     * una cosa in più da riconoscere.
     */
    public String iconName() {
        return switch (this) {
            case RUN -> "sport-running";
            case GYM -> "sport-strength";
            case SWIM -> "sport-swimming";
            case HYROX -> "sport-hyrox";
            case OTHER -> "record";
        };
    }
}
