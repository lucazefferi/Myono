package app.hybrx.model;

/**
 * Chi ha collegato un esercizio della scheda al catalogo (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §7.3).
 *
 * <p>Serve a sapere quanto vale il collegamento, e chi può cambiarlo: una scelta dalla lista è dell'atleta, un
 * sinonimo è del server, e il salvataggio di un nome che non è cambiato non deve sovrascrivere una correzione
 * dell'atleta. Il
 * {@code CHECK} di V139 è la sua copia dal lato del database. Un nome libero non lo collega il modello: Luca, 05/10.
 */
public enum CatalogLinkedBy {

    /** L'atleta l'ha scelto dalla lista, e il nome è uno dei due del catalogo: si salva quello standard. */
    CHOICE,

    /**
     * Il nome scritto è un nome o un sinonimo univoco del catalogo, con qualunque maiuscola: l'ha collegato il server,
     * e dal 05/10 il nome si salva con quello standard (V140 per quelli di prima).
     */
    ALIAS,

    /** L'atleta ha corretto il collegamento (lotto 5): un salvataggio non lo tocca, e il nome resta il suo. */
    ATHLETE
}
