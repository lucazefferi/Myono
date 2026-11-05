package app.hybrx.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.CoachUnread;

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

    public CoachUnreadAdvice(CurrentUserProvider currentUser, CoachUnread unread) {
        this.currentUser = currentUser;
        this.unread = unread;
    }

    @ModelAttribute("coachUnread")
    public boolean coachUnread(jakarta.servlet.http.HttpServletRequest request) {
        if (request != null && request.getHeader("HX-Request") != null) {
            return false;
        }
        return currentUser.find().map(user -> unread.any(user.id())).orElse(false);
    }
}
