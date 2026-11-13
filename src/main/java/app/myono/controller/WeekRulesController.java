package app.myono.controller;

import java.time.format.TextStyle;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.security.CurrentUserProvider;
import app.myono.service.UserService;
import app.myono.service.WeekHabits;
import app.myono.service.WeekRearrangementService;

/**
 * «Organizza», le regole con cui si riorganizza la settimana (30/10).
 *
 * <p>Luca: <i>«Nel menu laterale non è ancora presente la voce "organizza" con le voci per gestire organizzazione
 * settimanale, preferenze nei piani e negli stili di allenamento»</i>. Fino al 30/10 la scelta su corsa e palestra era un
 * foglio di «Attività programmate» («Come organizzi»), e le regole fisse non le diceva nessuna pagina. Qui ci sono le due
 * scelte a un tocco, le regole che valgono per tutti e quello che lo storico ha capito, con la porta a «Riorganizza la
 * settimana» (fino al 13/11 agli orari).
 */
@Controller
public class WeekRulesController {

    private final UserService users;
    private final WeekRearrangementService rearrangements;
    private final CurrentUserProvider currentUserProvider;

    public WeekRulesController(UserService users, WeekRearrangementService rearrangements,
            CurrentUserProvider currentUserProvider) {
        this.users = users;
        this.rearrangements = rearrangements;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * La pagina: quello che l'atleta ha scelto, e quello che lo storico dice al posto suo - «dal tuo storico» non è «l'hai
     * scelto tu», e la riga in cima lo dice.
     */
    @GetMapping("/organizza")
    public String page(Locale locale, Model model) {
        UUID userId = currentUserProvider.get().id();
        UserService.WeekPreferences stated = users.getWeekPreferences(userId);
        WeekHabits.Learned learned = rearrangements.learned(userId);
        String apart;
        if (stated.separateRunAndGym() != null) {
            apart = stated.separateRunAndGym() ? "statedApart" : "statedTogether";
        } else if (learned.apart() != null) {
            apart = learned.apart() ? "learnedApart" : "learnedTogether";
        } else {
            apart = "unknown";
        }
        model.addAttribute("habitsApart", apart);
        model.addAttribute("habitsStated", stated.separateRunAndGym() == null ? ""
                : stated.separateRunAndGym() ? "apart" : "together");
        model.addAttribute("alikeChoice", stated.alikeChoice() == null ? UserService.ALIKE_YES : stated.alikeChoice());
        model.addAttribute("habitsOftenLabel", learned.oftenSkipped().stream().sorted()
                .map(day -> day.getDisplayName(TextStyle.FULL, locale))
                .collect(Collectors.joining(", ")));
        return "user/organize";
    }

    /**
     * Le due scelte, salvate a ogni tocco (lo script di «Le scelte a un tocco» invia il modulo) o dal bottone senza script.
     *
     * <p>Il modulo manda sempre tutte e due: un valore sconosciuto per corsa e palestra vale «non l'ho detto», e per le
     * attività uguali {@code mai} vale «mai», {@code chiedi} «Quando approvo io» (05/11), il resto «si può». Sono impostazioni, non testo libero, e il coach le legge come fatti.
     */
    @PostMapping("/organizza")
    public String save(@RequestParam(required = false) String apart, @RequestParam(required = false) String alike,
            RedirectAttributes redirect) {
        UUID userId = currentUserProvider.get().id();
        users.updateWeekPreferences(userId, runAndGym(apart));
        users.updateAlike(userId, alike);
        redirect.addFlashAttribute("successKey", "organize.saved");
        return "redirect:/organizza";
    }

    /**
     * Il foglio «Come organizzi» di «Attività programmate», fino al 30/10: una pagina aperta prima del rilascio lo manda
     * ancora, e porta solo corsa e palestra. L'altra scelta non si tocca, o un invio vecchio la cancellerebbe.
     */
    @PostMapping("/planned/abitudini")
    public String saveFromTheOldSheet(@RequestParam(required = false) String apart, RedirectAttributes redirect) {
        users.updateWeekPreferences(currentUserProvider.get().id(), runAndGym(apart));
        redirect.addFlashAttribute("successKey", "organize.saved");
        return "redirect:/organizza";
    }

    private static Boolean runAndGym(String apart) {
        return "apart".equals(apart) ? Boolean.TRUE : "together".equals(apart) ? Boolean.FALSE : null;
    }
}
