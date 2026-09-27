package app.hybrx.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * The page a refusal of the security filters forwards to, for somebody who has signed in (taglio 9, E7,
 * 27/09).
 *
 * <p>{@code SecurityConfig} sends a refused request of a signed-in athlete - above all a CSRF token that
 * no longer matches, a page left open before signing in again in another tab, and then one of the three
 * buttons that cannot be undone - to {@code /error/403}. Nothing served that address: the forward found
 * no handler, and the athlete read «Non trovato», with a 404, instead of «Accesso negato». Nothing was
 * erased, but the page said the wrong thing at the worst moment.
 *
 * <p>A controller, not the exception handler's page: the forward is an ordinary request to here, so the
 * advices fill the layout as for any page. Every method, because the refused request may be a POST.
 */
@Controller
public class ForbiddenPageController {

    @RequestMapping("/error/403")
    public String forbidden(HttpServletResponse response) {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        return "error/403";
    }
}
