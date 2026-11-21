package app.myono.config;

import org.springframework.security.web.header.HeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * La {@code Content-Security-Policy}, scelta dal percorso (21/11, Turnstile): ogni pagina quella di sempre, solo
 * {@code 'self'}; le pagine con la verifica di Cloudflare anche il suo script e il suo riquadro,
 * {@code https://challenges.cloudflare.com}, e nient'altro. Fedelix fa lo stesso: la CSP più larga solo sulle pagine del
 * widget.
 *
 * <p>Uno scrittore solo, come {@link PagePermissions}: quello di Spring scrive un valore per tutte le risposte, e uno
 * scrittore accanto non avrebbe potuto cambiarlo. Le pagine del widget sono la registrazione - la pagina, il suo invio
 * rifiutato e l'inoltro della registrazione scaduta - e, dal 21/11 sera, l'accesso: la pagina, il suo invio (ogni rifiuto
 * si disegna con un inoltro della stessa richiesta: l'intestazione la decide il percorso della richiesta che arriva, e
 * l'inoltro la tiene) e {@code /login/throttled} aperta a mano. E i due percorsi d'inoltro dei rifiuti,
 * {@code /login/refused} e {@code /login/throttled}, per nome (revisione del 21/11): la pagina disegnata da un inoltro passa
 * gli 8 KB del buffer, e l'intestazione si scrive mentre si disegna, quando il percorso è già quello dell'inoltro. Senza,
 * il widget non si sarebbe caricato proprio sulla pagina dove compare per la prima volta, dopo il decimo tentativo. Sull'accesso il widget c'è solo oltre i dieci tentativi
 * della rete ({@code SignInCheck}), ma la politica non lo sa, e non serve: apre a Cloudflare e a nient'altro.
 */
final class PageContentSecurity implements HeaderWriter {

    static final String HEADER = "Content-Security-Policy";

    /** Lo script e il riquadro di Turnstile: l'unica cosa che le pagine del widget aggiungono. */
    static final String TURNSTILE = "https://challenges.cloudflare.com";

    /** Le pagine che mostrano la verifica, con qualunque metodo. */
    static final RequestMatcher WITH_THE_CHECK = new OrRequestMatcher(
            PathPatternRequestMatcher.withDefaults().matcher("/register"),
            PathPatternRequestMatcher.withDefaults().matcher("/register/expired"),
            PathPatternRequestMatcher.withDefaults().matcher("/login"),
            PathPatternRequestMatcher.withDefaults().matcher("/login/throttled"),
            PathPatternRequestMatcher.withDefaults().matcher(app.myono.security.FailedLoginHandler.REFUSED_VIEW));

    private final String everywhere;
    private final String withTheCheck;

    PageContentSecurity(String everywhere) {
        this.everywhere = everywhere;
        this.withTheCheck = everywhere.replace("script-src 'self';", "script-src 'self' " + TURNSTILE + ";")
                + "; frame-src " + TURNSTILE;
        if (withTheCheck.equals(everywhere + "; frame-src " + TURNSTILE)) {
            throw new IllegalStateException("the policy has no \"script-src 'self';\" to widen for Turnstile");
        }
    }

    @Override
    public void writeHeaders(HttpServletRequest request, HttpServletResponse response) {
        if (!response.containsHeader(HEADER)) {
            response.setHeader(HEADER, WITH_THE_CHECK.matches(request) ? withTheCheck : everywhere);
        }
    }

    /** La politica delle pagine con la verifica, per le prove. */
    String withTheCheck() {
        return withTheCheck;
    }
}
