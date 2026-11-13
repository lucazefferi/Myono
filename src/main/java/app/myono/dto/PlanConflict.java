package app.myono.dto;

import java.util.List;

/**
 * «Il piano non torna»: una seduta chiave della settimana salta, e la pagina dice di quanto la settimana resta sotto il piano e
 * cosa si può fare (fase B2 della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §3.8; il riquadro del mock della
 * carta del mattino approvato da Luca il 29/10). Lo stesso riquadro sulla carta del mattino e nell'anteprima di «Riorganizza».
 *
 * @param why     il motivo, a parole e con i numeri della settimana: «Il lungo è la seduta chiave della settimana: senza,
 *                arrivi a 24 km dei 42 che chiede il piano.»
 * @param options le soluzioni dell'elenco chiuso che valgono oggi, nell'ordine; la prima è scelta
 */
public record PlanConflict(String why, List<Option> options) {

    public PlanConflict {
        options = List.copyOf(options);
    }

    /**
     * Una soluzione.
     *
     * @param code quello che la pagina rimanda: {@code move}, {@code shorten}, {@code accept}, {@code replan}; il server la
     *             ricalcola, e una che non c'è più non si applica
     * @param text «Spostarlo a martedì, che ha 2 h»
     */
    public record Option(String code, String text) {
    }
}
