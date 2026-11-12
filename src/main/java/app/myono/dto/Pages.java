package app.myono.dto;

/**
 * Il numero di una pagina, da quello che arriva nella richiesta.
 *
 * <p>Il parametro lo scrive chi vuole: {@code ?page=214748365} per venti righe era un OFFSET negativo,
 * e un numero ancora più grande faceva lanciare a Spring Data «Page offset exceeds
 * Integer.MAX_VALUE» - un 500 (scan, giro 4). Sotto zero è la prima, sopra {@link #LAST} è
 * {@link #LAST}. Una pagina che non c'è la decide chi la mostra: gare, infortuni e record tornano
 * alla prima, e dicono di essere la prima; lo storico degli allenamenti la mostra vuota.
 */
public final class Pages {

    /** Diecimila pagine: oltre ogni storico, e per cento righe l'offset resta un int. */
    public static final int LAST = 10_000;

    private Pages() {
    }

    public static int within(Integer page) {
        return page == null ? 0 : Math.max(0, Math.min(page, LAST));
    }

    /**
     * Lo stesso, dal testo di un campo nascosto: i moduli dello storico rimandano la pagina da cui
     * partono (taglio 8, E5), e un valore scritto a mano che non è un numero è la prima pagina, non
     * una risposta 400.
     */
    public static int read(String typed) {
        if (typed == null || typed.isBlank() || typed.length() > 6
                || !typed.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return 0;
        }
        return within(Integer.valueOf(typed));
    }
}
