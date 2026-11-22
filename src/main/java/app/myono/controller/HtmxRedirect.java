package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * La risposta di un modulo che finisce su un'altra pagina: un {@code redirect:} a un invio normale, {@code HX-Redirect}
 * con un 204 a HTMX - mai un {@code redirect:} a HTMX (la regola è in {@code src/main/resources/templates/CLAUDE.md}).
 *
 * <p>Un posto solo perché sono due le cose da non dimenticare: il 204, perché l'XHR un 302 lo segue e la pagina
 * intera finisce nel bersaglio; e il flash, che Spring salva solo per una vista {@code redirect:} e qui si salva a mano
 * per la strada e i parametri che HTMX sta per chiedere. Era scritto in {@code MemoryController}; dal 06/10 lo usano
 * anche i moduli delle foto (la dieta, la scheda da importare, il profilo, l'ingresso), mandati con HTMX perché
 * l'invio si veda (DA-FARE §35). E dal 08/11 una terza: verso la stessa pagina con un'altra ancora anche
 * {@code HX-Refresh}, o il browser non la carica ({@link #samePage}).
 */
final class HtmxRedirect {

    private HtmxRedirect() {
    }

    /**
     * @param view la vista che l'handler darebbe a un invio normale: {@code "redirect:/diet/piano#piano"}; una vista che non
     *             è un redirect torna com'è
     * @return la stessa vista senza HTMX, o null con l'{@code HX-Redirect} già scritto nella risposta
     */
    static String answer(String view, RedirectAttributes redirect, HttpServletRequest request,
            HttpServletResponse response) {
        if (view == null || !view.startsWith("redirect:") || request.getHeader("HX-Request") == null) {
            return view;
        }
        String location = request.getContextPath() + view.substring("redirect:".length());
        RequestContextUtils.getOutputFlashMap(request).putAll(redirect.getFlashAttributes());
        RequestContextUtils.saveOutputFlashMap(location, request, response);
        response.setHeader("HX-Redirect", location);
        if (samePage(location, request.getHeader("HX-Current-URL"))) {
            // htmx segue HX-Redirect con location.href, e verso la stessa pagina con un'altra ancora il browser scorre e
            // basta: «Sto leggendo il tuo allenamento…» restava acceso per sempre, e la scheda letta arrivava solo
            // ricaricando a mano (Luca, 08/11). Con HX-Refresh htmx ricarica dopo aver cambiato l'indirizzo.
            response.setHeader("HX-Refresh", "true");
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }

    /**
     * Se il rimando porta alla pagina da cui è partito l'invio, a meno dell'ancora: il percorso e i parametri uguali. Il
     * browser, allora, non carica niente. Senza la pagina di partenza (una richiesta che non la dice) si dice di no: il
     * rimando resta com'era.
     */
    static boolean samePage(String location, String currentUrl) {
        if (location == null || currentUrl == null || currentUrl.isBlank()) {
            return false;
        }
        try {
            java.net.URI from = java.net.URI.create(currentUrl.strip());
            java.net.URI to = from.resolve(location);
            return java.util.Objects.equals(from.getRawPath(), to.getRawPath())
                    && java.util.Objects.equals(from.getRawQuery(), to.getRawQuery());
        } catch (IllegalArgumentException unreadable) {
            return false;
        }
    }
}
