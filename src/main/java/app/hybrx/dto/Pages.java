package app.hybrx.dto;

/**
 * Il numero di una pagina, da quello che arriva nella richiesta.
 *
 * <p>Il parametro lo scrive chi vuole: {@code ?page=214748365} per venti righe era un OFFSET negativo,
 * e un numero ancora più grande faceva lanciare a Spring Data «Page offset exceeds
 * Integer.MAX_VALUE» - un 500 (scan, giro 4). Sotto zero è la prima, sopra {@link #LAST} è
 * {@link #LAST}: una pagina che non c'è si mostra vuota, come le altre che non ci sono.
 */
public final class Pages {

    /** Diecimila pagine: oltre ogni storico, e per cento righe l'offset resta un int. */
    public static final int LAST = 10_000;

    private Pages() {
    }

    public static int within(Integer page) {
        return page == null ? 0 : Math.max(0, Math.min(page, LAST));
    }
}
