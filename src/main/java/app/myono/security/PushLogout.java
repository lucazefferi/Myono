package app.myono.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

import app.myono.service.push.PushDevices;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * All'uscita il telefono smette di ricevere le notifiche di chi esce (27/11): la pagina mette nel modulo di «Esci» il codice
 * del telefono ({@code pushToken}, lo dà il plugin dell'app), e qui la sua riga se ne va - solo se è di chi esce. Senza il
 * codice (il browser, un'app di prima) non si fa niente: il prossimo atleta che entra dallo stesso telefono se lo prende
 * alla prima pagina dopo l'accesso ({@code PushDevices.register}; la pagina d'accesso cancella il giorno già fatto, app.js),
 * e la pulizia della notte toglie i telefoni fermi da sessanta giorni.
 */
@Component
public class PushLogout implements LogoutHandler {

    private final PushDevices devices;

    public PushLogout(PushDevices devices) {
        this.devices = devices;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        String token = request.getParameter("pushToken");
        if (token == null || token.isBlank() || token.length() > app.myono.model.PushPlatform.TOKEN_MOST || authentication == null
                || !(authentication.getPrincipal() instanceof CurrentUserPrincipal user)) {
            return;
        }
        devices.forget(user.userId(), token);
    }
}
