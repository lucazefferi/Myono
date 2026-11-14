package app.myono.security;

import java.util.function.Predicate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/**
 * Dove sta il gettone CSRF - in un cookie, {@link #COOKIE}, non nella sessione - e l'unica richiesta che non ne riceve
 * uno: un modulo mandato da un altro sito (14/11, «fai come Fedelix»).
 *
 * <p><b>Prima</b> il gettone stava nella sessione, e una sessione costa memoria finché non scade, mezz'ora dopo. Chi non
 * era entrato ne apriva una a ogni modulo disegnato, a ogni {@code POST} senza cookie (il deposito di Spring salvava il
 * gettone generato per scoprire che mancava: S-238), e alla registrazione scaduta che tornava con un flash; un ciclo da
 * un indirizzo solo riempiva la memoria. Le pezze - un conto per rete delle visite che aprivano una sessione (S-202), un
 * predicato che diceva chi poteva aprirla - contavano la memoria invece di non spenderla. Ora chi non è entrato non ha
 * una sessione: il gettone viaggia nel cookie, e il server non tiene niente. E il gettone sopravvive alla sessione: dopo
 * trenta minuti fermi, con «Mantieni l'accesso», il primo invio di una pagina rimasta aperta passa.
 *
 * <p><b>Il cookie</b> è {@code __Host-} (il browser lo accetta solo {@code Secure}, con {@code Path=/} e senza dominio:
 * un sottodominio non lo può scrivere), {@code HttpOnly} (lo script legge il gettone dal {@code <meta name="_csrf">}
 * della pagina, mai dal cookie), {@code SameSite=Lax}, e dura fino alla chiusura del browser. L'intestazione resta
 * {@code X-CSRF-TOKEN}, quella del deposito di prima: la pagina la scrive nel {@code <meta name="_csrf_header">}, e
 * htmx e gli script la leggono da lì. Il gettone nella pagina è mascherato come sempre (il gestore XOR di Spring), e
 * cambia all'accesso con la password, non al rientro del «ricordami» ({@code SecurityConfig.rotateAtSignIn}).
 *
 * <p><b>Un modulo da un altro sito non riceve un cookie</b> (S-238, la stessa regola di {@code StaleVisit}): il cookie
 * {@code SameSite=Lax} dell'atleta non parte con lui, il gettone manca, e il gettone nuovo che Spring genera per il
 * confronto, scritto nella risposta, prenderebbe il posto del suo - ogni pagina che lei ha aperta direbbe «scaduta» al
 * primo invio. Il rifiuto lo risponde {@code StaleVisit}, 403 dov'è, senza {@code Set-Cookie}.
 */
public final class FormTokens implements CsrfTokenRepository {

    /** Il nome del cookie, con il prefisso che il browser fa rispettare. */
    public static final String COOKIE = "__Host-XSRF";

    /** L'intestazione con cui htmx e gli script mandano il gettone: quella di sempre. */
    public static final String HEADER = "X-CSRF-TOKEN";

    private final CookieCsrfTokenRepository cookie = new CookieCsrfTokenRepository();
    private final Predicate<HttpServletRequest> fromElsewhere;

    /** @param fromElsewhere whether a request says another site sent it ({@code StaleVisit.fromElsewhere}) */
    public FormTokens(Predicate<HttpServletRequest> fromElsewhere) {
        this.fromElsewhere = fromElsewhere;
        cookie.setCookieName(COOKIE);
        cookie.setHeaderName(HEADER);
        // "/" e non il percorso dell'applicazione: un cookie __Host- con un altro Path il browser lo scarta.
        cookie.setCookiePath("/");
        cookie.setCookieCustomizer(written -> written.secure(true).httpOnly(true).sameSite("Lax"));
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return cookie.generateToken(request);
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        if (token != null && aWriteFromElsewhere(request)) {
            return;
        }
        cookie.saveToken(token, request, response);
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        return cookie.loadToken(request);
    }

    /** Una richiesta che scrive, mandata da un altro sito: un link da un altro sito è un GET, e quello passa. */
    private boolean aWriteFromElsewhere(HttpServletRequest request) {
        String method = request.getMethod();
        boolean reading = "GET".equals(method) || "HEAD".equals(method);
        return !reading && fromElsewhere.test(request);
    }
}
