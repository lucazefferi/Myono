package app.myono.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import app.myono.dto.AdminUsersPage;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AdminUsers;

/**
 * La pagina «Utenti», solo per gli admin (DECISIONI 2026-11-21 (8), regola 9; lotto 2 di DA-FARE §97), come nella cattura
 * approvata: chi è in attesa con «Attiva», gli iscritti con il piano in vigore, la spesa dell'AI e le aperture, e il
 * foglio dal basso del piano.
 *
 * <p><b>Chi arriva qui è admin</b>: lo controlla {@code AdminGate} per ogni rotta sotto {@code /admin/}, prima di questo
 * controller, e per chiunque altro la pagina non esiste. Le regole su chi si può cambiare stanno in {@link AdminUsers}, nel
 * server: la riga dell'altro admin senza il foglio è solo il disegno.
 *
 * <p><b>Il foglio lo sceglie il server</b> ({@code ?piano=<id>}), uno per pagina: la riga è un collegamento all'indirizzo
 * con il foglio aperto, come i fogli dello storico, e l'elenco può essere lungo senza un foglio per riga nel markup.
 */
@Controller
public class AdminUsersController {

    private final AdminUsers users;
    private final CurrentUserProvider currentUser;

    public AdminUsersController(AdminUsers users, CurrentUserProvider currentUser) {
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping("/admin/utenti")
    public String page(@RequestParam(name = "p", defaultValue = "0") int page,
            @RequestParam(name = "piano", required = false) UUID sheet, Model model) {
        AdminUsersPage shown = users.page(currentUser.get().id(), page);
        model.addAttribute("users", shown);
        if (sheet != null) {
            shown.members().stream().filter(line -> line.id().equals(sheet) && line.changeable()).findFirst()
                    .ifPresent(line -> {
                        model.addAttribute("sheetLine", line);
                        model.addAttribute("sheetChoices", AdminUsers.choicesFor(line.who()));
                        model.addAttribute("sheetChecked", AdminUsers.checkedFor(line.plan()));
                    });
        }
        return "admin/users";
    }

    /** Il piano scelto nel foglio. Un valore che non è un piano è un 400, l'altro admin un 403 ({@link AdminUsers}). */
    @PostMapping("/admin/utenti/{id}/piano")
    public String plan(@PathVariable UUID id, @RequestParam(name = "piano", required = false) String plan,
            @RequestParam(name = "p", defaultValue = "0") int page) {
        try {
            users.changePlan(currentUser.get().id(), id, plan);
        } catch (AdminUsers.Refused refused) {
            throw statusOf(refused);
        }
        return "redirect:/admin/utenti?p=" + Math.max(0, page);
    }

    /** «Attiva», su un account in attesa. L'altro admin è un 403. */
    @PostMapping("/admin/utenti/{id}/attiva")
    public String activate(@PathVariable UUID id, @RequestParam(name = "p", defaultValue = "0") int page) {
        try {
            users.activate(currentUser.get().id(), id);
        } catch (AdminUsers.Refused refused) {
            throw statusOf(refused);
        }
        return "redirect:/admin/utenti?p=" + Math.max(0, page);
    }

    /** Il rifiuto del servizio, detto con il suo stato: la pagina «Accesso negato» o quella del modulo sbagliato. */
    private static ResponseStatusException statusOf(AdminUsers.Refused refused) {
        return new ResponseStatusException(refused.forbidden() ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST);
    }
}
