package app.myono.exception;

/**
 * Il calcolo di una password non è partito: il posto era occupato da più di due secondi, o la stessa rete ne aveva già
 * uno in corso ({@code BoundedPasswordEncoder}, 14/11).
 *
 * <p>Diventa un 503 con {@code Retry-After: 5} e la frase «Troppe richieste in questo momento»: sul modulo di accesso
 * lo scrive {@code LoginThrottleFilter}, perché la password la controlla un filtro prima di ogni controller; altrove
 * {@link GlobalMvcExceptionHandler}. Non è un tentativo sbagliato: la password non è stata guardata.
 */
public class ServerBusyException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Quanto dice di aspettare il {@code Retry-After}: cinque secondi, il tempo di svuotare la fila di due secondi e di
     * un calcolo, come Fedelix.
     */
    public static final java.time.Duration RETRY_AFTER = java.time.Duration.ofSeconds(5);

    /** La frase della casa, sulla pagina di accesso e sulla pagina d'errore: «Troppe richieste in questo momento». */
    public static final String SENTENCE = "server.busy";

    public ServerBusyException(String message) {
        super(message, null, false, false);
    }
}
