package app.myono.config;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.retry.NonTransientAiException;

import app.myono.util.OncePerWindow;

/**
 * Il credito del fornitore finito: riconoscerlo, non ritentarlo, e dirlo una volta (14/11).
 *
 * <p><b>Perché esiste.</b> Quando il credito prepagato di OpenAI finisce, o la spesa tocca il limite fisso del conto, ogni
 * chiamata risponde 429 con {@code insufficient_quota}: lo stesso stato del ritmo troppo alto. La strada della Responses
 * API lo prendeva per passeggero e chiedeva di nuovo ({@link AiConfig#worthAnotherTry}), e nessuna riga del registro
 * diceva la cosa vera: l'atleta vedeva «non disponibile» per tutto il giorno, e chi gestisce il servizio leggeva solo dei
 * WARN della chat, uno per risposta. Un 429 di credito non passa con un secondo tentativo, né domani: passa quando
 * qualcuno ricarica.
 *
 * <p><b>Cosa fa.</b> Una regola sola per le due strade al modello - l'SDK di OpenAI ({@link ModelCallLimits}) e la nostra
 * ({@link ResponsesChatModel}) - e per il ritentativo ({@link AiConfig#worthAnotherTry}, che non ritenta {@link Exhausted}
 * né un errore che porta uno dei codici). Una riga {@code SECURITY} WARN, «credito del fornitore finito», una volta per
 * finestra di ventiquattro ore e non una per chiamata. L'atleta riceve la frase di sempre: per lui è il coach che non
 * risponde, e il resto non lo riguarda.
 */
final class ProviderCredit {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /**
     * I codici d'errore di OpenAI per un credito o un limite di spesa finiti: {@code insufficient_quota} (il credito, o la
     * quota del mese), {@code billing_hard_limit_reached} (il tetto fisso del conto), {@code billing_not_active} (il conto
     * senza un metodo di pagamento valido). Fra virgolette, come stanno nel JSON: un nome dentro una frase non basta.
     */
    static final List<String> CODES = List.of("\"insufficient_quota\"", "\"billing_hard_limit_reached\"",
            "\"billing_not_active\"");

    /** La stessa per le due strade: l'allarme è uno, qualunque strada lo veda per prima. */
    static final ProviderCredit SHARED = new ProviderCredit();

    private final OncePerWindow said = new OncePerWindow(Duration.ofDays(1));

    /** Il fornitore ha detto che il credito è finito: non si ritenta, e l'atleta ha la frase di sempre. */
    static final class Exhausted extends NonTransientAiException {
        Exhausted(String message) {
            super(message);
        }
    }

    /** Se una risposta d'errore del fornitore dice che il credito o il limite di spesa sono finiti. */
    static boolean exhausted(int status, String body) {
        return status >= 400 && body != null && CODES.stream().anyMatch(body::contains);
    }

    /** Se un errore, in tutta la sua catena, è il credito finito: per tipo, o dal messaggio che porta il corpo. */
    static boolean exhausted(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof Exhausted) {
                return true;
            }
            String message = cause.getMessage();
            if (message != null && CODES.stream().anyMatch(code -> message.contains(code.replace("\"", "")))) {
                return true;
            }
        }
        return false;
    }

    /**
     * La riga, una volta per finestra: con la strada e lo stato, mai il corpo intero (dice del conto, non dell'atleta, ma
     * non serve) né la chiave.
     */
    void noticed(String road, int status) {
        if (said.firstSince("credit", Instant.now())) {
            securityLog.warn("AI credito del fornitore finito: {} answered {} with a credit or billing limit code; every "
                    + "model call fails until the account is topped up", road, status);
        }
    }
}
