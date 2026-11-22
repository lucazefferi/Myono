package app.myono.controller;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * Il contatore dei token del menu, ridisegnato quando il menu si apre.
 *
 * <p>Luca, 04/10: <i>«faccio un'azione che interroga il modello; se poi riapro il menu laterale o
 * ricarico la pagina, devo vedere il contatore con i token aggiornati»</i>. Ricaricando lo disegna il
 * layout; ma una risposta della chat arriva senza una pagina nuova, e il menu ha ancora le cifre di prima.
 * Quindi {@code app.js}, aprendo il menu, chiede di nuovo il frammento.
 *
 * <p>Le cifre le mette sul modello {@link AiAllowanceAdvice#spend}, come per ogni pagina: qui non si
 * legge niente due volte. Per chi non è admin ({@code ADMIN_ACCOUNTS}) non c'è niente da dire: 404.
 */
@Controller
public class AiSpendController {

    @GetMapping("/ai/spend")
    public String spend(Model model) {
        if (model.getAttribute("aiSpend") == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "fragments/ai-spend :: meter";
    }
}
