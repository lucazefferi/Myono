package app.myono.controller;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Le pagine a cui {@code UploadGate} manda un caricamento che non prende (14/11): troppo grande per lo spool intero
 * (413, la pagina delle foto troppo grandi), o lo spool pieno e un altro caricamento dello stesso atleta in corso (503).
 *
 * <p>Un controller e non la pagina del gestore delle eccezioni, come {@link ForbiddenPageController}: il cancello sta
 * prima di ogni lettura del corpo e manda qui una richiesta che non è più un multipart e che è un {@code GET}, perché la
 * pagina si disegni senza che niente legga le parti - un forward di un multipart al DispatcherServlet le avrebbe scritte
 * nello spool, la cosa che il cancello evita. Solo {@code GET}: è il metodo che il cancello dà al forward.
 */
@Controller
public class UploadRefusedPageController {

    @GetMapping("/error/413")
    public String tooLarge(HttpServletResponse response) {
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        return "error/413";
    }

    @GetMapping("/error/503")
    public String busy(HttpServletResponse response) {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        return "error/503";
    }
}
