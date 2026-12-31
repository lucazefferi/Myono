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
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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
 * con il foglio aperto, come i fogli dello storico, e l'elenco può essere lungo senza un foglio per riga nel markup. L'id
 * del foglio porta quello della persona, o un'altra riga riaprirebbe il foglio già nella pagina. Lo
 * stesso per «Elimina l'account» ({@code ?elimina=<id>}, 22/11): dalla riga di pericolo in fondo al foglio del piano, o dalla
 * riga di chi il foglio del piano non ce l'ha (in attesa, sospeso); il foglio della conferma è nel markup anche quando
 * quello del piano è aperto, perché con lo script la riga di pericolo lo apre senza ricaricare.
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
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "piano", required = false) UUID sheet,
            @RequestParam(name = "elimina", required = false) UUID erase, Model model) {
        AdminUsersPage shown = users.page(currentUser.get().id(), page, query);
        model.addAttribute("users", shown);
        // Come funzionano i limiti (28/11), in cima alla pagina, con i numeri della configurazione.
        model.addAttribute("limits", users.limits());
        // Niente barra in basso sulle pagine degli admin (Luca, 22/11): si torna con «Indietro» in cima (layout.html).
        model.addAttribute("barHidden", true);
        if (sheet != null && erase == null) {
            shown.lines().stream().filter(line -> line.id().equals(sheet) && line.changeable()).findFirst()
                    .ifPresent(line -> {
                        model.addAttribute("sheetLine", line);
                        model.addAttribute("sheetChoices", AdminUsers.choicesFor(line.who()));
                        model.addAttribute("sheetChecked", AdminUsers.checkedFor(line.plan()));
                        if (line.deletable()) {
                            model.addAttribute("deleteLine", line);
                        }
                    });
        }
        if (erase != null) {
            shown.lines().stream()
                    .filter(line -> line.id().equals(erase) && line.deletable()).findFirst()
                    .ifPresent(line -> {
                        model.addAttribute("deleteLine", line);
                        model.addAttribute("deleteOpen", true);
                    });
        }
        return "admin/users";
    }

    /**
     * «Elimina l'account», con l'email dell'account riscritta ({@link AdminUsers#deleteAccount}). Sé stessi e l'altro admin
     * sono un 403, un id che non c'è un 404; una conferma sbagliata o il limite tornano al foglio con la frase e quello che
     * era scritto, senza toccare niente; un'eliminazione riuscita alla pagina, con la frase.
     */
    @PostMapping("/admin/utenti/{id}/elimina")
    public String delete(@PathVariable UUID id, @RequestParam(name = "email", required = false) String email,
            @RequestParam(name = "p", defaultValue = "0") int page,
            @RequestParam(name = "q", required = false) String query, RedirectAttributes flash) {
        AdminUsers.Deletion done;
        try {
            done = users.deleteAccount(currentUser.get().id(), id, email);
        } catch (AdminUsers.Refused refused) {
            throw statusOf(refused);
        }
        if (done == AdminUsers.Deletion.DELETED) {
            flash.addFlashAttribute("deleted", true);
            return back(page, query);
        }
        flash.addFlashAttribute("deleteError",
                done == AdminUsers.Deletion.TOO_MANY ? "admin.delete.tooMany" : "admin.delete.wrongEmail");
        if (email != null && email.length() <= app.myono.dto.TextLimits.EMAIL) {
            flash.addFlashAttribute("deleteTyped", email);
        }
        return back(page, query) + "&elimina=" + id + "#elimina-" + id;
    }

    /** Il piano scelto nel foglio. Un valore che non è un piano è un 400, l'altro admin un 403 ({@link AdminUsers}). */
    @PostMapping("/admin/utenti/{id}/piano")
    public String plan(@PathVariable UUID id, @RequestParam(name = "piano", required = false) String plan,
            @RequestParam(name = "p", defaultValue = "0") int page,
            @RequestParam(name = "q", required = false) String query) {
        try {
            users.changePlan(currentUser.get().id(), id, plan);
        } catch (AdminUsers.Refused refused) {
            throw statusOf(refused);
        }
        return back(page, query);
    }

    /** «OK, li ho visti» sotto «Nuovi utenti»: segna visti quelli che la pagina mostrava, solo per chi preme. */
    @PostMapping("/admin/utenti/visti")
    public String seen(@RequestParam(name = "fino") String until) {
        try {
            users.sawNewUsers(currentUser.get().id(), java.time.Instant.parse(until));
        } catch (java.time.format.DateTimeParseException notAnInstant) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, notAnInstant);
        }
        return "redirect:/admin/utenti";
    }

    /** «Attiva», su un account in attesa. L'altro admin è un 403. */
    @PostMapping("/admin/utenti/{id}/attiva")
    public String activate(@PathVariable UUID id, @RequestParam(name = "p", defaultValue = "0") int page,
            @RequestParam(name = "q", required = false) String query) {
        try {
            users.activate(currentUser.get().id(), id);
        } catch (AdminUsers.Refused refused) {
            throw statusOf(refused);
        }
        return back(page, query);
    }

    /**
     * Di nuovo alla pagina da cui si è partiti, con la sua ricerca (22/11): cambiato il piano di una riga trovata, si resta
     * fra i trovati. La ricerca si ripulisce come nella pagina, e si codifica: è testo scritto da chi guarda.
     */
    private static String back(int page, String query) {
        String search = AdminUsers.searched(query);
        return "redirect:/admin/utenti?p=" + Math.max(0, page)
                + (search == null ? "" : "&q=" + AdminUsersPage.encoded(search));
    }

    /** Il rifiuto del servizio, detto con il suo stato: la pagina «Accesso negato» o quella del modulo sbagliato. */
    private static ResponseStatusException statusOf(AdminUsers.Refused refused) {
        return new ResponseStatusException(refused.forbidden() ? HttpStatus.FORBIDDEN : HttpStatus.BAD_REQUEST);
    }
}
