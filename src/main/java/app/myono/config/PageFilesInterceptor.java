package app.myono.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.resource.ResourceUrlProvider;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Tells a page, with every piece it asks for, which style sheet and script that piece goes with: the addresses of app.css and
 * app.js, with the fingerprints of their content, as the layout writes them.
 *
 * <p>29/12, Davide, one minute after a release and an hour into a workout: the card a tick brought back was the new one, in the
 * style sheet of before, with its commands scattered. app.js compares the two and reloads the workout («A workout open while
 * Myono is released»). Only on what htmx asks: a whole page brings its own files.
 */
@Component
public class PageFilesInterceptor implements HandlerInterceptor {

    static final String HEADER = "X-Page-Files";

    private final ObjectProvider<ResourceUrlProvider> urls;

    /**
     * Asked for at each request: it is made by the same MVC configuration that asks for the interceptors. Not {@code @Lazy}: its
     * methods are final, the proxy answers with nothing inside, and every piece asked by htmx was a 500.
     */
    public PageFilesInterceptor(ObjectProvider<ResourceUrlProvider> urls) {
        this.urls = urls;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (request.getHeader("HX-Request") != null) {
            ResourceUrlProvider files = urls.getObject();
            response.setHeader(HEADER, files.getForLookupPath("/css/app.css") + " " + files.getForLookupPath("/js/app.js"));
        }
        return true;
    }
}
