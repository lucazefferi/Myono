package app.myono.model;

/**
 * Chi ha collegato un esercizio della scheda al catalogo (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §7.3).
 *
 * <p>Serve a sapere da dove viene il collegamento: una scelta dalla lista, o un nome scritto a mano che il catalogo
 * riconosce. Lo decide il nome e basta (Luca, 05/10: <i>«se lo user seleziona un nome dal menu a tendina o scrive un
 * nome identico deve essere collegato automaticamente, se invece scrive un nome che non esiste deve essere trattato
 * come un esercizio a sé»</i>); il collegamento a mano dell'atleta, {@code ATHLETE}, è tolto con «Collega al
 * catalogo», e {@code V140} ha sciolto quelli che c'erano. Il {@code CHECK} di V139 lo ammette ancora: un valore in
 * più nel vincolo non rompe niente, e V139 è immutabile. Un nome libero non lo collega il modello: Luca, 05/10.
 */
public enum CatalogLinkedBy {

    /** L'atleta l'ha scelto dalla lista, e il nome è uno dei due del catalogo: si salva quello standard. */
    CHOICE,

    /**
     * Il nome scritto è un nome o un sinonimo univoco del catalogo, con qualunque maiuscola: l'ha collegato il server,
     * e dal 05/10 il nome si salva con quello standard (V140 per quelli di prima).
     */
    ALIAS
}
