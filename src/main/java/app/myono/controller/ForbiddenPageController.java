package app.myono.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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
 * advices fill the layout as for any page. Every method a refused request can have, because it may be a POST: two
 * handlers, one for the methods that read and one for those that write, and not one that takes everything (13/11,
 * SpotBugs SPRING_CSRF_UNRESTRICTED_REQUEST_MAPPING). No TRACE.
 */
@Controller
public class ForbiddenPageController {

    @RequestMapping(value = "/error/403", method = {RequestMethod.GET, RequestMethod.HEAD, RequestMethod.OPTIONS})
    public String forbidden(HttpServletResponse response) {
        return page(response);
    }

    @RequestMapping(value = "/error/403",
            method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
    public String forbiddenWrite(HttpServletResponse response) {
        return page(response);
    }

    private static String page(HttpServletResponse response) {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        return "error/403";
    }
}
