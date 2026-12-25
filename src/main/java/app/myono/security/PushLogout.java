package app.myono.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

import app.myono.model.PushPlatform;
import app.myono.service.push.PushDevices;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * At sign-out the phone stops getting the notifications (27/11): the page puts the phone's code in the «Esci» form
 * ({@code pushToken}, from the app's plugin), and its row goes here. Whoever is signed in does not matter: the code is that
 * phone's alone and only the phone knows it, and with the session already expired the phone went on getting the athlete's
 * messages (security audit, 25/12). The CSRF filter comes first. Without the code (the browser, an older app) nothing is
 * done: the next athlete to sign in on the phone takes the row at the first page ({@code PushDevices.register}), and the
 * nightly cleaning removes the phones silent for sixty days.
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
        if (token != null && !token.isBlank() && token.length() <= PushPlatform.TOKEN_MOST) {
            devices.forgetToken(token);
        }
    }
}
