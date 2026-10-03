package app.hybrx.dto;

import java.util.List;
import java.util.UUID;

/**
 * Una settimana di un piano come la mostra la sua pagina: il numero, le date e le sedute che sono nel
 * calendario.
 *
 * <p>Le sedute sono quelle vere, lette dal calendario: spostate, fatte o saltate compaiono come sono, e non
 * come il generatore le direbbe oggi. Il titolo e la spiegazione sono la nota della seduta, divisa al primo
 * «·»: la stessa frase che il calendario mostra aprendo la seduta.
 *
 * @param current la settimana di oggi, per il comando che ci riporta
 */
public record PlanWeekView(int number, int total, int current, String fromLabel, String toLabel,
        List<Row> rows) {

    /**
     * Una seduta della settimana.
     *
     * @param sportKey il suffisso della chiave {@code sport.*}
     * @param icon il nome dell'icona, o il segno generico
     * @param how i numeri e cosa fare: la nota dopo il titolo
     */
    public record Row(UUID id, String day, String sportKey, String icon, String title, String how,
            boolean done, boolean skipped) {
    }

    public boolean hasPrevious() {
        return number > 1;
    }

    public boolean hasNext() {
        return number < total;
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }
}
