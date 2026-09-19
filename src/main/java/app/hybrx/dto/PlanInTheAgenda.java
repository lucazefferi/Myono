package app.hybrx.dto;

import app.hybrx.model.RaceGoal;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Un piano di allenamento e quanto occupa dell'agenda.
 *
 * <p><b>Chiesto così:</b> <i>"Attualmente non esiste possibilità di cancellare un piano di
 * allenamento prolungato, e più piani di allenamento generano più allenamenti che si sovrappongono
 * agli altri."</i>
 *
 * <p>Il difetto è questo: aprire un piano nuovo <b>abbandona</b> quello di prima — un blocco aperto
 * alla volta, per non avere due risposte alla domanda «cosa faccio martedì» — ma le sedute che il
 * primo aveva già scritto in agenda restano dove sono. Era deliberato (vedi la migrazione V84: un
 * blocco che finisce non può cancellare dall'agenda le sedute che l'atleta ha già davanti) e non
 * prevedeva il caso in cui il piano non finisce, si sostituisce. Due piani, due programmi
 * sovrapposti sullo stesso mese, e nessuna riga sullo schermo che dica da quale dei due viene una
 * seduta.
 *
 * <p>Questa vista è la risposta alla prima metà: <b>l'elenco dei piani che occupano ancora
 * l'agenda</b>, con quante sedute ciascuno ci tiene. È il pezzo che mancava per poter decidere quale
 * eliminare — prima non c'era nessun posto in cui un piano abbandonato fosse visibile.
 *
 * <p>Una vista e non l'entità: {@code LayeredArchitectureTest} vieta alle entità JPA di raggiungere
 * un controller. La data della gara esce già formattata, come ovunque qui — il template non conosce
 * nessun formato, e la stessa data non può uscire in due modi diversi da due pagine.
 *
 * @param upcoming quante sedute di questo piano cadono da oggi in avanti: è il numero che dice
 *     quanto pesa ancora sul calendario, e l'unico che conta per decidere se eliminarlo
 * @param done quante ne sono già state eseguite: quelle restano anche eliminando il piano, perché
 *     un allenamento fatto è un fatto e cancellare il piano non lo disfa
 */
public record PlanInTheAgenda(
        UUID id,
        RaceGoal goal,
        LocalDate raceOn,
        String raceLabel,
        boolean active,
        long upcoming,
        long done) {

    /** La chiave nel bundle per il nome della gara, come in {@link CycleView}. */
    public String goalKey() {
        return goal.messageSuffix();
    }

    /** Se questo piano non tiene più niente in agenda: l'elenco lo dice invece di mostrare «0». */
    public boolean isEmpty() {
        return upcoming == 0;
    }
}
