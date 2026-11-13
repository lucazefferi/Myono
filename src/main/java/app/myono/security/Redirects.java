package app.myono.security;

import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;

/**
 * I rimandi a una pagina dell'applicazione fuori dai controller: filtri, gestori della sicurezza, l'interceptor
 * dell'ingresso (13/11, SpotBugs UNVALIDATED_REDIRECT). {@code response.sendRedirect(request.getContextPath() + x)}
 * metteva nel {@code Location} un valore letto dalla richiesta; questa strategia di Spring Security riceve il percorso
 * della pagina e ci aggiunge davanti quello dell'applicazione da sé. Lo stesso indirizzo, lo stesso 302.
 */
public final class Redirects {

    /** Il rimando a un percorso di questa applicazione, scritto senza il percorso dell'applicazione davanti. */
    public static final RedirectStrategy TO_THIS_SITE = new DefaultRedirectStrategy();

    private Redirects() {
    }
}
