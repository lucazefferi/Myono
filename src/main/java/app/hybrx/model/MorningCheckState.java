package app.hybrx.model;

/**
 * Com'è finita la proposta del controllo del mattino ({@code week_adaptations.state}, V183): scritta come testo, e il suo
 * {@code CHECK} la elenca (EveryStoredEnumFitsItsCheckIT).
 */
public enum MorningCheckState {
    /** Sulla home, in attesa. */
    PROPOSED,
    /** «Approva»: i passi sono stati applicati. */
    APPROVED,
    /** «Lascia com'è»: la giornata resta come il piano. */
    KEPT
}
