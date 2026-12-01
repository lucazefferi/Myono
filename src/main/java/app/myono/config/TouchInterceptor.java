package app.myono.config;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteTouches;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Scrive in {@link AthleteTouches} ogni gesto dell'atleta che salva qualcosa: ogni richiesta che non è una lettura.
 *
 * <p>Tranne quelle che la pagina fa da sola, che non sono un tocco (04/11): i consigli della home che si scrivono
 * ({@code /dashboard/comment/}), la sincronizzazione del telefono e la corsa dal vivo ({@code /api/}), il controllo del
 * mattino che la home chiede aprendosi ({@code /oggi/mattino}). Contate qui, ogni apertura dell'app avrebbe spostato di
 * cinque minuti il primo consiglio della giornata. <b>I passi e il sonno del telefono sono un tocco lo stesso</b> (01/12),
 * ma lo scrive {@code HealthSyncController} dopo averli salvati, non questo filtro: arrivano uno alla volta e ognuno
 * riscriveva il consiglio, e un tocco ritarda solo un consiglio di oggi che c'è già, mai il primo della giornata. Il contesto
 * della lettura e gli allenamenti no.
 *
 * <p>E il check-up non è un tocco: è il contrario (04/11, Luca: <i>«Dopo check-up deve sempre aggiornarsi immediatamente il
 * consiglio in testa»</i>). Salvarlo cancella i tocchi di prima, e tornando sulla home il consiglio si riscrive subito.
 */
@Component
public class TouchInterceptor implements HandlerInterceptor {

    /** Le richieste che partono senza un gesto dell'atleta. */
    static final List<String> NOT_A_TOUCH = List.of("/dashboard/comment/", "/api/", "/oggi/mattino");

    /** Il check-up, dalle due porte: dopo, il consiglio non aspetta. */
    static final List<String> SETTLES = List.of("/check-in", "/check-up");

    /**
     * Anche «Termina allenamento» e «Quanto hai spinto?» chiudono il tocco (Davide, 18/11: <i>«Voglio capire perché il
     * commento in home non si è aggiornato immediatamente dopo aver finito la sessione»</i>): erano tocchi come gli altri, e
     * la home teneva il consiglio di prima per altri cinque minuti - quando l'atleta, uscito dalla seduta, la riapre
     * proprio per leggere quello nuovo. Sono i due gesti che cambiano quello che il consiglio deve dire.
     */
    static final java.util.regex.Pattern SETTLING_GESTURE =
            java.util.regex.Pattern.compile("/sessions/[^/]+/finish|/sforzo(/dopo)?|/referti|/referti/[^/]+/(modifica|elimina)");

    private final AthleteTouches touches;
    private final CurrentUserProvider currentUser;

    public TouchInterceptor(AthleteTouches touches, CurrentUserProvider currentUser) {
        this.touches = touches;
        this.currentUser = currentUser;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            return true;
        }
        String path = request.getRequestURI();
        if (NOT_A_TOUCH.stream().anyMatch(path::startsWith)) {
            return true;
        }
        if (SETTLES.contains(path) || SETTLING_GESTURE.matcher(path).matches()) {
            currentUser.find().ifPresent(user -> touches.settled(user.id()));
            return true;
        }
        currentUser.find().ifPresent(user -> touches.touched(user.id(), Instant.now()));
        return true;
    }
}
