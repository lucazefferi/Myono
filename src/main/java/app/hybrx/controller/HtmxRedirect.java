package app.hybrx.controller;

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
 * l'invio si veda (DA-FARE §35).
 */
final class HtmxRedirect {

    private HtmxRedirect() {
    }

    /**
     * @param view la vista che l'handler darebbe a un invio normale: {@code "redirect:/diet#piano"}; una vista che non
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
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }
}
