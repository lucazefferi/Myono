package app.myono.dto;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.myono.dto.ScannedSchedule.ScannedExercise;

/**
 * Una scheda di palestra proposta dal coach, prima che l'atleta la confermi.
 *
 * <p>Dal 28/11 la scrive tutta il modello ({@code GymDesigner}): fino ad allora erano due forme, una per la creazione
 * guidata e una per la chat, e questa era un record dentro allo scrittore della chat.
 *
 * @param name      che cosa allena, «Spinta», «Gambe e core»; null quando la risposta non l'ha detto
 * @param day       il giorno della settimana che il coach propone per la scheda, o null: quando una scheda sola si
 *                  ripete, quando i giorni li decide un piano, e nelle proposte salvate prima del 28/11
 * @param summary   «Perché questa scheda», per questo atleta: due o tre frasi; null quando non c'è, e allora la pagina
 *                  non mostra il blocco
 * @param exercises nell'ordine in cui si fanno, ognuno con il suo id del catalogo
 */
public record GymCard(String name, DayOfWeek day, String summary, List<ScannedExercise> exercises)
        implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    /** Le collezioni copiate: questo record esce dalla richiesta, in sessione o in una proposta salvata. */
    public GymCard {
        exercises = exercises == null ? null : Collections.unmodifiableList(new ArrayList<>(exercises));
    }

    /** Una scheda senza un giorno suo. */
    public GymCard(String name, String summary, List<ScannedExercise> exercises) {
        this(name, null, summary, exercises);
    }
}
