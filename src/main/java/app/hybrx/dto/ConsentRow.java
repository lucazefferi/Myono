package app.hybrx.dto;

import java.time.Instant;

import app.hybrx.model.PhoneRead;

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
        /** Mai concessa, o concessa a un testo che non vale più: si concede da Sincronizzazioni, non da qui. */
        NOT_GIVEN,
        /** Accesa, ma con la lettura da cui dipende spenta ({@link PhoneRead#needs}): le calorie senza i passi. */
        WAITS
    }

    /** L'interruttore acceso. */
    public boolean on() {
        return state == State.ON;
    }

    /**
     * L'interruttore fermo: non c'è niente da accendere da qui. Disegnato spento e senza modulo, con la riga che dice
     * perché; mai concesso, la riga e l'interruttore portano alla carta «Salute» di Sincronizzazioni (25/10).
     */
    public boolean locked() {
        return state == State.NOT_GIVEN || state == State.WAITS;
    }
}
