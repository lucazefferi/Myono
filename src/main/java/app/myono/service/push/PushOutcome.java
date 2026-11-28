package app.myono.service.push;

/** Com'è andato un invio a un telefono: consegnato ad Apple o a Google, codice non più valido, o non riuscito. */
public enum PushOutcome {
    /** Preso in carico da Apple o da Google. */
    SENT,
    /** Il codice non vale più (l'app tolta, il permesso ritirato): la riga del telefono si cancella. */
    GONE,
    /** Non riuscito, anche dopo i nuovi tentativi: si scrive nel registro e basta. */
    FAILED
}
