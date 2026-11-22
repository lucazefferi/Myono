package app.myono.model;

/**
 * Il piano che un atleta vive adesso: calcolato a ogni lettura da {@code AthletePlans}, mai salvato.
 *
 * <p>Il piano salvato ({@link AthletePlan}, {@code users.plan}) dice cosa l'atleta ha; questo dice cosa vale oggi, e le
 * due cose differiscono in due casi soltanto ({@code docs/DECISIONI.md} 2026-11-21 (6) «I piani» e (8), 2026-11-22 (10)):
 * <ul>
 *   <li>{@link #TRIAL}: i 14 giorni di Premium che un account nuovo riceve all'attivazione;</li>
 *   <li>{@link #UNLIMITED}: un admin ({@code ADMIN_ACCOUNTS}) che non ha scelto di vivere un piano, «Senza limiti».</li>
 * </ul>
 * Salvarlo sarebbe una seconda verità accanto a {@code users.plan}, e una prova finita resterebbe scritta finché
 * qualcuno non la toglie: per questo si calcola, e la colonna resta l'unica fonte del piano.
 */
public enum PlanInForce {

    FREE,
    PRO,
    PREMIUM,

    /** La prova: vale come il Premium per le funzioni, e per i tetti ha i suoi (1,50 € in tutto, lotto 4). */
    TRIAL,

    /** Un admin «Senza limiti»: nessun tetto per atleta (AiBudgetGuard), il fusibile di tutti sì. */
    UNLIMITED;

    /** Il piano in vigore di chi vive il suo piano salvato. */
    public static PlanInForce of(AthletePlan saved) {
        if (saved == null) {
            return FREE;
        }
        return switch (saved) {
            case FREE -> FREE;
            case PRO -> PRO;
            case PREMIUM -> PREMIUM;
        };
    }

    /** Il suffisso della sua parola, {@code privacy.plan.<id>}. */
    public String id() {
        return name();
    }
}
