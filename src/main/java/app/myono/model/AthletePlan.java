package app.myono.model;

import java.util.Arrays;
import java.util.Locale;

/**
 * Il piano salvato di un atleta, in {@code users.plan}: Gratuito, Pro o Premium.
 *
 * <p><b>I tre piani sono decisi</b> ({@code docs/DECISIONI.md} 2026-11-21 (6) «I piani» e (8)): fino al 22/11 qui c'erano solo
 * {@code FREE} e {@code PAID}, chi paga e chi no, perché i piani non c'erano ancora. {@code PAID} è diventato
 * {@link #PRO} (V245, la scelta di Luca del 22/11). Quello che un piano può fare - i tetti, le funzioni - non sta qui:
 * sta in chi lo legge ({@code AiBudgetGuard}), e le cifre in {@code docs/prodotto/LIMITI.md}.
 *
 * <p><b>Il piano salvato non è il piano in vigore.</b> Una prova di 14 giorni in corso, o un admin «Senza limiti»,
 * cambiano quello che l'atleta vive senza toccare questa colonna: li calcola {@code AthletePlans}, l'unico che chi
 * decide un tetto deve interrogare.
 *
 * <p><b>Chi lo scrive.</b> Un admin, dalla pagina «Utenti» (DA-FARE §97, lotto 2), e finché la pagina non c'è un
 * comando SQL a mano ({@code OPERAZIONI.md} §1.1), come si scrive a mano {@link AccountStatus#ACTIVE}. Un giorno i
 * pagamenti, che restano un segnaposto e non si presentano come funzionanti: cambierà chi scrive la colonna, non chi la
 * legge.
 *
 * <p>Un enum e un CHECK, non un booleano, per la ragione di {@link AccountStatus}: il valore torna dal database e decide
 * quanto qualcuno può spendere, quindi un valore che non si riconosce cade dal lato chiuso, {@link #FREE}.
 */
public enum AthletePlan {

    /** Gratuito. Dove parte ogni account, e dove cade tutto quello che non si riconosce. */
    FREE,

    /** Pro. Scritto a mano, o da un admin, finché non ci sono i pagamenti. */
    PRO,

    /** Premium. Il piano dei tester (DECISIONI 2026-11-21 (8), regola 7), e quello che la prova fa provare. */
    PREMIUM;

    /** The value stored in {@code users.plan}, and the suffix of its message key. */
    public String id() {
        return name();
    }

    /**
     * Parses a value read from the database.
     *
     * <p>Falls back to {@link #FREE}, never to a paying plan, and the direction is the whole point: a row edited by
     * hand into something this application does not recognise - {@code PAID} included, which V245 turned into
     * {@code PRO} - must not hand out the larger allowance. The same rule, and the same reason, as
     * {@link AccountStatus#fromIdOrPending}.
     */
    public static AthletePlan fromIdOrFree(String id) {
        if (id == null || id.isBlank()) {
            return FREE;
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(plan -> plan.name().equals(trimmed))
                .findFirst().orElse(FREE);
    }
}
