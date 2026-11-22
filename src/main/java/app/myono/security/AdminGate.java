package app.myono.security;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import app.myono.exception.NotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Il cancello delle pagine degli admin: ogni richiesta sotto {@code /admin/}, di ogni metodo, passa di qui prima del suo
 * controller.
 *
 * <p><b>Per chi non è admin quelle pagine non esistono</b> (DECISIONI 2026-11-21 (8), regola 9: «per chiunque altro la
 * pagina non esiste (risponde «Non trovato»)»): la stessa pagina e lo stesso 404 di un indirizzo che non c'è, così una
 * pagina degli admin non dice nemmeno di esserci. Chi non ha fatto l'accesso non arriva qui: la sicurezza lo rimanda prima
 * alla pagina d'accesso, come per ogni pagina.
 *
 * <p><b>Un controllo solo, registrato sul percorso</b> ({@code LocaleConfig}), e non uno per metodo: una rotta nuova sotto
 * {@code /admin/} è chiusa senza che nessuno se ne ricordi. Chi è admin lo dice soltanto {@link AdminAccounts}, con l'id
 * della sessione: mai {@code hasRole("ADMIN")} (la colonna {@code users.role} non conta niente) e mai un valore che arriva
 * dalla richiesta. Il modello non vede queste pagine e non ha uno strumento che le apra (regola 10).
 *
 * <p>Una pagina con i dati degli altri non resta nella cache del browser né di nessuno in mezzo: {@code no-store}.
 */
@Component
public class AdminGate implements HandlerInterceptor {

    /** Il percorso che il cancello chiude. */
    public static final String PATHS = "/admin/**";

    private final CurrentUserProvider currentUser;
    private final AdminAccounts admins;

    public AdminGate(CurrentUserProvider currentUser, AdminAccounts admins) {
        this.currentUser = currentUser;
        this.admins = admins;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        boolean admin = currentUser.find().map(user -> admins.isAdmin(user.id())).orElse(false);
        if (!admin) {
            throw new NotFoundException("No admin page for this account");
        }
        response.setHeader("Cache-Control", "no-store");
        return true;
    }
}
