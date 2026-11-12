package app.myono.controller;

import java.util.Locale;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.security.CurrentUserProvider;
import app.myono.service.MorningCheck;
import app.myono.service.PainFollowUp;

/**
 * La carta del controllo del mattino sulla home (fase C della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §5.3).
 *
 * <p>La carta arriva dopo la pagina, con una richiesta sua: la home non aspetta il calcolo, e non conta le sue letture
 * ({@code TheHomeCountsItsQueriesIT}). Una {@code POST} e mai una {@code GET}, come i commenti della home: la prima della
 * giornata può pagare una chiamata al modello. «Approva» e «Lascia com'è» rispondono con la carta (o con niente) a una
 * richiesta HTMX, e senza script tornano alla home con la frase.
 */
@Controller
public class MorningCheckController {

    private final MorningCheck morning;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final PainFollowUp pains;

    public MorningCheckController(MorningCheck morning, CurrentUserProvider currentUser, CurrentAthlete athlete,
            PainFollowUp pains) {
        this.morning = morning;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.pains = pains;
    }

    /**
     * La carta di stamattina, o il posto vuoto quando non c'è niente da cambiare - o quando «Come va?» chiede ancora un
     * dolore: la home allora non chiede la carta, e una pagina rimasta aperta da prima non la fa calcolare lo stesso
     * (Luca, 14/10, per i consigli della home: «evitiamo il doppio calcolo»).
     */
    @PostMapping("/oggi/mattino")
    public String card(Model model, Locale locale) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        model.addAttribute("morning",
                pains.askDue(userId, now) ? null : morning.card(userId, now, locale).orElse(null));
        return "fragments/morning-card :: card";
    }

    /**
     * «Approva»: i passi, tutti o nessuno, se la giornata è ancora quella che la carta mostrava; con «Il piano non torna»,
     * la soluzione scelta ({@code soluzione}, un codice dell'elenco chiuso che il server ricalcola).
     */
    @PostMapping("/oggi/mattino/approva")
    public String approve(@RequestParam(required = false) String visto, @RequestParam(required = false) String soluzione,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, Locale locale,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        return answer(morning.approve(userId, now, visto, soluzione, locale), "morning.done.approved", userId, now, htmx, model, locale,
                redirect);
    }

    /** «Lascia com'è»: la giornata resta come il piano. */
    @PostMapping("/oggi/mattino/lascia")
    public String keep(@RequestParam(required = false) String visto,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model, Locale locale,
            RedirectAttributes redirect) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        return answer(morning.keep(userId, now, visto), "morning.done.kept", userId, now, htmx, model, locale, redirect);
    }

    /**
     * Com'è andata. Fatto: la frase al posto della carta. Rifiutato: la carta com'è adesso, con la frase sopra - una giornata
     * cambiata nel frattempo si rimostra invece di applicare quello che l'atleta non ha visto.
     */
    private String answer(String problem, String doneKey, UUID userId, AthleteNow now, String htmx, Model model,
            Locale locale, RedirectAttributes redirect) {
        if (htmx == null) {
            redirect.addFlashAttribute(problem == null ? "successKey" : "morningError", problem == null ? doneKey : problem);
            return "redirect:/dashboard";
        }
        if (problem == null) {
            model.addAttribute("morningDone", doneKey);
        } else {
            model.addAttribute("morningError", problem);
            model.addAttribute("morning", morning.card(userId, now, locale).orElse(null));
        }
        return "fragments/morning-card :: card";
    }
}
