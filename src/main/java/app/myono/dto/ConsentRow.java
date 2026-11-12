package app.myono.dto;

import java.time.Instant;

import app.myono.model.PhoneRead;

/**
 * Una riga di «Dal telefono» sulla pagina «I tuoi consensi» (23/10): la lettura, il suo stato e da quando.
 *
 * @param since la data del consenso per una lettura accesa (null per il GPS, che un consenso di Hybrx non ce l'ha), quella
 *              dello spegnimento per una spenta, null per le altre
 */
public record ConsentRow(PhoneRead read, State state, Instant since) {

    public enum State {
        /** Si legge. */
        ON,
        /** Spenta dall'atleta: non si legge, e quello che è arrivato resta. */
        OFF,
        /** Mai concessa, o concessa a un testo che non vale più: l'interruttore apre il suo pop-up del consenso (25/10). */
        NOT_GIVEN,
        /** Accesa, ma con la lettura da cui dipende spenta ({@link PhoneRead#needs}): le calorie senza i passi. */
        WAITS
    }

    /** L'interruttore acceso. */
    public boolean on() {
        return state == State.ON;
    }

    /**
     * Senza il modulo che accende e spegne. Le calorie con i passi spenti hanno l'interruttore disegnato fermo, con la
     * riga che dice perché; una lettura mai concessa ha l'interruttore che apre il suo pop-up del consenso (25/10).
     */
    public boolean locked() {
        return state == State.NOT_GIVEN || state == State.WAITS;
    }
}
