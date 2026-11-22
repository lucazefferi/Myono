package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import app.myono.config.AppOpenInterceptor;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AppOpens;

/**
 * Il ritorno in primo piano, per le aperture dell'app (22/11 sera, DECISIONI 2026-11-22 (10)): nell'app per iPhone e Android
 * (WKWebView, la WebView di Android) tornare dal multitasking non ricarica la pagina, quindi {@code AppOpenInterceptor}, che
 * guarda le pagine intere, non lo vedeva mai, e Davide, entrato sei o sette volte, risultava entrato una. Lo script lo dice
 * qui quando la pagina torna visibile dopo almeno mezz'ora nascosta ({@code app.js}, «Il ritorno all'app»).
 *
 * <p><b>Una porta sola</b>: la mezz'ora la decide {@link AppOpens#heard}, come per una pagina intera, e il dispositivo lo
 * stesso {@link AppOpenInterceptor#deviceOf}. L'atleta è quello della sessione, il corpo è vuoto: dal browser non arriva
 * niente da leggere. Sotto {@code /api}, che il gettone CSRF lo chiede nell'intestazione, come ogni chiamata dello script.
 * Il limite è il silenzio stesso: una richiesta che non è un'apertura non scrive niente.
 */
@Controller
public class AppOpenController {

    private final AppOpens opens;
    private final CurrentUserProvider currentUser;

    public AppOpenController(AppOpens opens, CurrentUserProvider currentUser) {
        this.opens = opens;
        this.currentUser = currentUser;
    }

    @PostMapping("/api/apertura")
    @ResponseBody
    public ResponseEntity<Void> backInFront(HttpServletRequest request) {
        opens.heard(currentUser.get().id(), true, AppOpenInterceptor.deviceOf(request));
        return ResponseEntity.noContent().build();
    }
}
