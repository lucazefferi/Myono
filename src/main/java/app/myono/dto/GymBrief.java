package app.myono.dto;

import java.time.DayOfWeek;
import java.util.List;

import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymPlace;
import app.myono.model.GymSplit;

/**
 * Quello che l'atleta ha detto al builder delle schede prima di chiedere la proposta (04/10, Luca:
 * <i>«Hybrx prima di creare la scheda deve raccogliere più dati, che saranno utili per creare la/le
 * schede; il builder deve permettere di creare o una singola scheda o più schede in base ai giorni
 * selezionati»</i>).
 *
 * @param days        i giorni della settimana in palestra, da lunedì a domenica, almeno uno: dal 14/10 li sceglie
 *                    Hybrx dalle volte a settimana ({@code GymBuilder.chooseDays})
 * @param oneCard     una scheda sola da ripetere in tutti i giorni, invece di una per giorno
 * @param split       come dividere i giorni, quando le schede sono più di una
 * @param minutes     quanto dura una seduta, riscaldamento compreso
 * @param focus       a cosa serve la palestra
 * @param experience  da quanto si allena in palestra
 * @param place       dove si allena, cioè con che cosa
 * @param preferences gli esercizi che vuole o non vuole, con le sue parole, o null
 */
public record GymBrief(List<DayOfWeek> days, boolean oneCard, GymSplit split, int minutes, GymFocus focus,
        GymExperience experience, GymPlace place, String preferences) implements java.io.Serializable {

    /**
     * Le volte a settimana che si possono chiedere: sette, tutti i giorni (Luca, 14/10, «valori da 1 a 7»). Erano sei,
     * «uno deve restare di riposo», quando i giorni si spuntavano.
     */
    public static final int MOST_DAYS = 7;

    /** Le durate fra cui si sceglie: una pastiglia ciascuna. */
    public static final List<Integer> MINUTES = List.of(30, 45, 60, 75, 90);

    /** Quella già scelta quando la pagina si apre: un'ora, la seduta più comune. */
    public static final int DEFAULT_MINUTES = 60;

    public GymBrief {
        days = List.copyOf(days);
    }

    /** Quante schede si chiedono: una per giorno, o una sola. */
    public int cards() {
        return oneCard ? 1 : days.size();
    }

    /**
     * Se le schede scritte si possono dare ai giorni: tante quante chieste. Il modello che ne scrive meno ne
     * ha scartata una (un giorno senza esercizi, {@code GymPlanWriter.parse}) e quale non si sa: la scheda
     * del giovedì finirebbe sul martedì. Allora niente giorni sulle linguette e niente calendario.
     */
    public boolean fitsTheDays(int written) {
        return written == cards();
    }
}
