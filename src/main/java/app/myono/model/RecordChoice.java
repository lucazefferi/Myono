package app.myono.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Una voce della tendina «Dove va» del foglio di un record: l'area, e se è il record della distanza più lunga.
 *
 * <p>Luca, 05/10: <i>«Devo poter inserire anche record di distanza massima per corsa camminata trekking trail running e
 * nuoto»</i>. La corsa e il trail misurano i loro record in tempo, quindi la distanza più lunga non è un altro nome nella
 * stessa area ma un'altra misura: una voce a parte, «Corsa · distanza più lunga», che si salva nell'area della corsa con
 * la misura in metri e un nome fisso ({@link #LONGEST}). Così la tendina resta una sola, e la pagina la mette con gli altri
 * record della sua disciplina.
 *
 * @param area dove va
 * @param longest se è il record della distanza più lunga
 */
public record RecordChoice(RecordArea area, boolean longest) {

    /** Il nome con cui si salva il record della distanza più lunga; la pagina lo dice con {@code records.longest}. */
    public static final String LONGEST = "longest";

    private static final String SUFFIX = "-" + LONGEST;

    /** Il valore dell'opzione: {@code run}, {@code run-longest}. */
    public String id() {
        return longest ? area.id() + SUFFIX : area.id();
    }

    /** La misura del numero: metri per la distanza più lunga, quella dell'area per il resto. */
    public RecordMeasure measure() {
        return longest ? RecordMeasure.DISTANCE : area.measure();
    }

    /**
     * Come si chiama il record: {@code fixed} dove si sceglie da un elenco chiuso (le distanze della corsa), {@code none}
     * dove il nome è fisso (la distanza più lunga), {@code free} dove si scrive.
     */
    public String labels() {
        if (longest) {
            return "none";
        }
        return area.fixedLabels().isEmpty() ? "free" : "fixed";
    }

    /**
     * Every choice for a new record, in area order, each followed by its longest distance where it has one. Swimming left
     * the choices on 12/12: its records still show, a new one is not offered.
     */
    public static List<RecordChoice> all() {
        List<RecordChoice> choices = new ArrayList<>();
        for (RecordArea area : RecordArea.values()) {
            if (area == RecordArea.SWIM) {
                continue;
            }
            choices.add(new RecordChoice(area, false));
            if (area.hasLongest()) {
                choices.add(new RecordChoice(area, true));
            }
        }
        return List.copyOf(choices);
    }

    /** Mai {@code valueOf} su ciò che arriva da un modulo: una voce inventata è «Altro». */
    public static RecordChoice from(String id) {
        String wanted = id == null ? "" : id.strip();
        boolean longest = wanted.endsWith(SUFFIX);
        RecordArea area = RecordArea.from(longest ? wanted.substring(0, wanted.length() - SUFFIX.length()) : wanted);
        return new RecordChoice(area, longest && area.hasLongest());
    }
}
