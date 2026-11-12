package app.myono.config;

import app.myono.util.ClientIpResolver;
import app.myono.util.RateLimiter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Quante volte al minuto una rete può chiedere le pagine di salute: {@code /actuator/health} e le sue due sonde,
 * con un secchio solo per le tre.
 *
 * <p><b>Perché.</b> Dal 12/11 le pagine di salute sono quelle di Actuator, sulla porta del sito e senza accesso (Luca:
 * <i>«Toglierei healthz e userei /actuator/health con la config che ti ho detto e con un rate limit»</i>). Quella di
 * prima, {@code /healthz}, si difendeva ricordando la risposta per un secondo, perché interrogava il database; questa
 * il database non lo interroga, ma è pur sempre una pagina che chiunque può chiamare in un ciclo, e ogni chiamata
 * attraversa i filtri e occupa un thread. Un tetto per rete la rende una pagina che non vale la pena di martellare.
 *
 * <p><b>Il tetto non ferma il deploy.</b> Railway chiama {@code /actuator/health/readiness} finché non risponde, e le chiamate fatte prima che
 * l'applicazione ascolti non arrivano fin qui: la prima che arriva trova il secchio pieno.
 *
 * <p><b>Per rete e non per indirizzo</b> ({@link ClientIpResolver#networkOf}), come ogni conto fatto su sconosciuti:
 * da un /64 ogni richiesta può avere un indirizzo nuovo. Registrato dopo i due filtri delle intestazioni inoltrate
 * ({@code SecurityConfig}), o l'indirizzo sarebbe quello del proxy per tutti. Non è la salute del telefono: quella
 * ha il suo {@code HealthRateLimiter}.
 */
public class HealthPageThrottle extends OncePerRequestFilter {

    /**
     * Le tre pagine di salute, le stesse che apre Fedelix: lo stato, e le due sonde. Railway chiama l'ultima a ogni
     * deploy. Gli altri sotto-percorsi ({@code /actuator/health/db}) non sono aperti.
     */
    public static final java.util.List<String> PAGES =
            java.util.List.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness");

    /** Trenta al minuto fra le tre pagine: un controllo esterno ogni pochi secondi ci sta largo, un ciclo no. */
    static final int PER_MINUTE = 30;

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final RateLimiter limiter;
    private final ClientIpResolver clientIp;

    public HealthPageThrottle(RateLimiter limiter, ClientIpResolver clientIp) {
        this.limiter = limiter;
        this.clientIp = clientIp;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String network = ClientIpResolver.networkOf(clientIp.resolve(request));
        if (limiter.tryConsume("health-page:" + network, PER_MINUTE, WINDOW)) {
            chain.doFilter(request, response);
            return;
        }
        // Senza corpo: un rifiuto non spiega niente a chi sta provando quanto regge.
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
        response.setHeader("Cache-Control", "no-store");
    }
}
