package app.myono.security;

import java.time.Duration;

import org.springframework.stereotype.Component;

import app.myono.util.RateLimiter;

/**
 * Gli accessi di una rete in un quarto d'ora, in tre gradini (21/11, DA-FARE §95, come il pannello di Fedelix): i primi
 * {@link #FREE} passano come sempre; dall'undicesimo il modulo porta la verifica di Cloudflare ({@link Turnstile}), e senza
 * un gettone che Cloudflare conferma la password non si guarda; dal {@link #MOST}-esimo più uno la rete aspetta la fine
 * del quarto d'ora.
 *
 * <p>Perché serve: i limiti al minuto ({@code LoginThrottleFilter}) fermano la raffica, ma un programma che prova le password
 * piano ci sta sotto, e quando li supera chiude l'accesso a tutti quelli della stessa rete, una palestra o un ufficio. Con la
 * verifica, chi supera i dieci tentativi è una persona che passa o un programma che si ferma.
 *
 * <p>Una classe e non due righe del filtro perché la stessa domanda la fanno due posti: il filtro, che conta e chiede il
 * gettone, e la pagina, che disegna il widget solo quando il prossimo invio lo dovrà portare ({@code AuthController}).
 * Con la verifica spenta (senza le chiavi) il gradino di mezzo non c'è, e restano i trenta.
 */
@Component
public class SignInCheck {

    /** Gli accessi di una rete in {@link #WINDOW} senza la verifica. */
    public static final int FREE = 10;
    /** Gli accessi di una rete in {@link #WINDOW}, con la verifica: oltre, la rete aspetta. */
    public static final int MOST = 30;
    /** Il quarto d'ora; il secchio si riempie tutto alla fine, come ogni secchio di {@link RateLimiter}. */
    public static final Duration WINDOW = Duration.ofMinutes(15);

    private final RateLimiter rateLimiter;
    private final Turnstile turnstile;

    public SignInCheck(RateLimiter rateLimiter, Turnstile turnstile) {
        this.rateLimiter = rateLimiter;
        this.turnstile = turnstile;
    }

    private static String key(String network) {
        return "login:quarter:" + network;
    }

    /**
     * Se il prossimo accesso della rete deve portare la verifica: i primi {@link #FREE} del quarto d'ora sono spesi, e la
     * verifica è accesa. Legge e basta: la pagina lo chiede a ogni visita.
     */
    public boolean asked(String network) {
        return turnstile.enabled() && rateLimiter.available(key(network), MOST, WINDOW) <= MOST - FREE;
    }

    /** La chiave pubblica per la pagina quando il prossimo invio porta la verifica; vuota, e niente widget, altrimenti. */
    public String siteKeyFor(String network) {
        return asked(network) ? turnstile.siteKey() : "";
    }

    /** Conta un accesso della rete: rifiutato oltre {@link #MOST} nel quarto d'ora. */
    RateLimiter.Answer count(String network) {
        return rateLimiter.consume(key(network), MOST, WINDOW);
    }

    /** Restituisce l'accesso contato, quando la password non si è guardata (il BCrypt occupato). */
    void giveBack(String network) {
        rateLimiter.giveBack(key(network), WINDOW);
    }

    /** Chiede a Cloudflare del gettone del modulo; {@code clientIp} è quello di {@code ClientIpResolver}. */
    Turnstile.Result check(String token, String clientIp) {
        return turnstile.check(token, clientIp);
    }
}
