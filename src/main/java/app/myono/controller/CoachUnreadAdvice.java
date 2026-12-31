package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.security.CurrentUserProvider;
import app.myono.service.CoachUnread;

/**
 * Il pallino sul fumetto della barra in basso, che ogni pagina disegna (05/11): se il coach ha scritto dopo l'ultima apertura
 * della chat ({@link CoachUnread}). Un advice, come le riserve del cassetto ({@link AiAllowanceAdvice}), perché la barra è nel
 * guscio di ogni pagina. Una lettura sull'indice dei messaggi; niente per una richiesta HTMX, che risponde con un pezzo di
 * pagina senza la barra, e niente per chi non è entrato. La chat lo spegne da sé, dopo aver segnato l'apertura.
 */
@ControllerAdvice(annotations = Controller.class)
public class CoachUnreadAdvice {

    private final CurrentUserProvider currentUser;
    private final CoachUnread unread;
    private final AdminPagesAdvice admin;

    public CoachUnreadAdvice(CurrentUserProvider currentUser, CoachUnread unread, AdminPagesAdvice admin) {
        this.currentUser = currentUser;
        this.unread = unread;
        this.admin = admin;
    }

    @ModelAttribute("coachUnread")
    public boolean coachUnread(jakarta.servlet.http.HttpServletRequest request) {
        if (request != null && request.getHeader("HX-Request") != null) {
            return false;
        }
        return currentUser.find().map(user -> unread.any(user.id()) || aNewUserSince(user.id())).orElse(false);
    }

    /** For an admin, the notice of a new sign-up lights the same dot until the chat is opened (31/12). */
    private boolean aNewUserSince(java.util.UUID userId) {
        app.myono.dto.NewUsers fresh = admin.newUsers();
        return fresh.any() && unread.seenUntil(userId).filter(seen -> seen.isBefore(fresh.at())).isPresent();
    }
}
