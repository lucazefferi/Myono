package app.myono.controller;

import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.security.CurrentUserProvider;
import app.myono.service.TrashService;

/**
 * Il Cestino (20/11, mock approvato da Davide): la pagina con quello che l'atleta ha eliminato negli ultimi trenta giorni,
 * per tipo, e i due comandi - «Ripristina» e «Svuota il cestino». Ogni comando è un modulo: senza script
 * funziona uguale, e torna alla pagina con la frase.
 *
 * <p>«Ripristina» risponde anche dalla frase che segue un'eliminazione, su qualunque pagina: torna dove l'atleta era quando
 * la cosa era stata eliminata non si sa più, quindi torna qui, con la frase di com'è andata.
 */
@Controller
public class TrashController {

    /** La frase di com'è andata, nel flash. */
    static final String SAID = "trashSaid";

    private final TrashService trash;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public TrashController(TrashService trash, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.trash = trash;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/cestino")
    public String page(Model model) {
        var entries = trash.list(currentUser.get().id());
        model.addAttribute("trashGroups", TrashGroups.of(entries, athlete.now().zone(),
                org.springframework.context.i18n.LocaleContextHolder.getLocale()));
        model.addAttribute("trashEmpty", entries.isEmpty());
        model.addAttribute("keptDays", TrashService.KEPT_DAYS);
        return "trash/index";
    }

    @PostMapping("/cestino/{id}/ripristina")
    public String restore(@PathVariable UUID id, RedirectAttributes redirect) {
        TrashService.Restored done = trash.restore(currentUser.get().id(), id);
        redirect.addFlashAttribute(SAID, switch (done) {
            case DONE -> "trash.restored";
            case GONE -> "trash.gone";
            case ALREADY_BACK -> "trash.alreadyBack";
            case ANOTHER_PLAN -> "trash.anotherPlan";
            case SAME_HOUR -> "trash.sameHour";
            case FAILED -> "trash.failed";
        });
        return "redirect:/cestino";
    }

    @PostMapping("/cestino/svuota")
    public String empty(RedirectAttributes redirect) {
        if (trash.empty(currentUser.get().id()) > 0) {
            redirect.addFlashAttribute(SAID, "trash.emptied");
        }
        return "redirect:/cestino";
    }
}
