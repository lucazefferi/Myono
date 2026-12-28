package app.myono.config;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import app.myono.security.CurrentUserProvider;
import app.myono.service.AppOpens;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Dice ad {@link AppOpens} ogni richiesta di un atleta che ha fatto l'accesso, e se è una pagina intera: le aperture
 * dell'app della pagina «Utenti» (V246, DECISIONI 2026-11-21 (8), regola 9).
 *
 * <p><b>Una pagina intera</b> è un {@code GET} che il browser apre come documento: non uno scambio di htmx
 * ({@code HX-Request}), non una pagina preparata in sottofondo ({@code X-Myono-Ahead}: guardarla non è aprirla,
 * src/main/resources/static/CLAUDE.md), non una richiesta dello script o un'immagine ({@code Sec-Fetch-Dest} diverso da
 * {@code document}; dove il browser non lo manda, la pagina è quella che chiede HTML). Le richieste che restano fuori del
 * tutto non passano di qui ({@link LocaleConfig}): i file statici, {@code /api}, che il telefono chiama anche a app chiusa
 * e che altrimenti terrebbe vivo il silenzio, e le pagine degli admin, che non sono un uso dell'app.
 *
 * <p>Non ferma mai niente: risponde sempre {@code true}, e un errore lo tiene {@link AppOpens}.
 */
@Component
public class AppOpenInterceptor implements HandlerInterceptor {

    /** I percorsi che non passano di qui, registrati in {@link LocaleConfig}. */
    static final List<String> NOT_AN_OPENING = List.of("/api/**", "/admin/**", "/error/**", "/css/**", "/js/**",
            "/vendor/**", "/fonts/**", "/img/**", "/audio/**", "/manifest*.json", "/favicon.ico", "/actuator/**");

    private static final Pattern APPLE = Pattern.compile("iPhone|iPad|iPod");

    private final AppOpens opens;
    private final CurrentUserProvider currentUser;

    public AppOpenInterceptor(AppOpens opens, CurrentUserProvider currentUser) {
        this.opens = opens;
        this.currentUser = currentUser;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        currentUser.find().ifPresent(user -> opens.heard(user.id(), isAPage(request), deviceOf(request)));
        return true;
    }

    /** Se la richiesta è una pagina intera aperta dal browser. */
    static boolean isAPage(HttpServletRequest request) {
        if (!"GET".equals(request.getMethod()) || request.getHeader("HX-Request") != null
                || request.getHeader("X-Myono-Ahead") != null) {
            return false;
        }
        String destination = request.getHeader("Sec-Fetch-Dest");
        if (destination != null) {
            return "document".equals(destination);
        }
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/html");
    }

    /** Da dove arriva: l'app di casa su un telefono Apple, l'app su Android, o il sito. */
    public static AppOpens.Device deviceOf(HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        // L'app di casa la riconosce il segno del suo User-Agent, uno solo per tutta l'applicazione.
        if (!app.myono.controller.NativeAppAdvice.isNative(agent)) {
            return AppOpens.Device.WEB;
        }
        return APPLE.matcher(agent).find() ? AppOpens.Device.IPHONE : AppOpens.Device.ANDROID;
    }
}
