package app.hybrx.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriComponentsBuilder;

import app.hybrx.dto.LifestyleGrid;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.LifestyleService;

/**
 * «Stile di vita e orari»: la griglia delle fasce e le settimane in cui si ripete (docs/lavoro/DA-FARE.md §26).
 *
 * <p>Un modulo solo, e ogni comando della pagina lo manda: il salva, le frecce del mese e, nei turni, la settimana da compilare
 * ({@code vai}). Cosi' passare a un altro mese o a un'altra settimana non perde quello che si e' colorato, con e senza script.
 */
@Controller
public class LifestyleController {

    private final LifestyleService lifestyle;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;

    public LifestyleController(LifestyleService lifestyle, CurrentUserProvider currentUser, CurrentAthlete athlete) {
        this.lifestyle = lifestyle;
        this.currentUser = currentUser;
        this.athlete = athlete;
    }

    @GetMapping("/orari")
    public String page(@RequestParam(required = false) String mese, @RequestParam(required = false) String settimana,
            @RequestParam(required = false) String fascia, Model model) {
        LocalDate today = athlete.now().today();
        model.addAttribute("lifestyle", lifestyle.page(currentUser.get().id(), today, month(mese), date(settimana), "n".equals(fascia)));
        model.addAttribute("todayCol", today.getDayOfWeek().getValue() - 1);
        model.addAttribute("daySlots", LifestyleGrid.DAY_SLOTS);
        model.addAttribute("nightSlots", LifestyleGrid.NIGHT_SLOTS);
        return "user/lifestyle";
    }

    @PostMapping("/orari")
    public String save(@RequestParam MultiValueMap<String, String> params,
            @RequestParam(name = "settimane", required = false) List<String> chosen, RedirectAttributes redirect) {
        Map<String, String> form = new HashMap<>();
        params.forEach((name, values) -> form.put(name, values.isEmpty() ? "" : values.get(0)));
        LocalDate today = athlete.now().today();
        boolean saved = lifestyle.save(currentUser.get().id(), today, form, chosen == null ? List.of() : chosen).isPresent();

        String mese = form.get("mese");
        String settimana = form.get("settimana");
        String vai = form.getOrDefault("vai", "");
        if (vai.startsWith("mese:")) {
            mese = vai.substring(5);
        } else if (vai.startsWith("settimana:")) {
            settimana = vai.substring(10);
        }
        if (!saved) {
            redirect.addFlashAttribute("lifestyleError", "lifestyle.refused");
        } else if (vai.isEmpty()) {
            redirect.addFlashAttribute("successKey", "lifestyle.saved");
        }
        UriComponentsBuilder to = UriComponentsBuilder.fromPath("/orari");
        if (month(mese) != null) {
            to.queryParam("mese", month(mese).toString());
        }
        if (date(settimana) != null) {
            to.queryParam("settimana", date(settimana).toString());
        }
        if ("n".equals(form.get("fascia"))) {
            to.queryParam("fascia", "n");
        }
        return "redirect:" + to.build().toUriString();
    }

    private static YearMonth month(String value) {
        try {
            return value == null ? null : YearMonth.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static LocalDate date(String value) {
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
