package app.myono.dto;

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
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlanWeekView {
        rows = rows == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(rows));
    }

    /**
     * Una seduta della settimana.
     *
     * @param sportKey il suffisso della chiave {@code sport.*}
     * @param icon il nome dell'icona, o il segno generico
     * @param how i numeri e cosa fare: la nota dopo il titolo
     * @param tag la chiave di chi l'ha scritta, al posto della disciplina - «Scritta da te» per una seduta scritta a mano
     *     che il piano conta fra le sue (02/11) - o null per una seduta del piano
     * @param card la scheda dell'atleta che la seduta porta, letta dalla sua libreria, o null: la riga apre la scheda
     *     ({@code /plans/{id}}, 03/11), da dove si cambia e si esegue
     * @param sportName the name of a sport the athlete wrote, said in place of «Altro» (12/12), or null
     * @param on the session's day, for the bubble of the proposal's month (12/12), or null
     */
    public record Row(UUID id, String day, String sportKey, String icon, String title, String how,
            boolean done, boolean skipped, String tag, UUID card, String sportName, java.time.LocalDate on) {

        /** A row of one of our sports, without a written name. */
        public Row(UUID id, String day, String sportKey, String icon, String title, String how,
                boolean done, boolean skipped, String tag, UUID card) {
            this(id, day, sportKey, icon, title, how, done, skipped, tag, card, null, null);
        }

        /** The name the row is known by: the written sport's, or the title. */
        public String name() {
            return title == null || title.isBlank() ? sportName : title;
        }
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
