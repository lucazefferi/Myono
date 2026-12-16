package app.myono.controller;

import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.security.CurrentUserProvider;
import app.myono.service.CoachActionTurns;
import app.myono.service.EffortAsk;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * «Quanto hai spinto?»: il tocco sulla barra, e «Dopo» (07/11, {@link EffortAsk}).
 *
 * <p>Il numero arriva come ogni tocco sotto una domanda ({@link CoachActionTurns#tapOf}) e vale solo da 1 a 10, su un
 * allenamento dell'atleta: un modulo scritto a mano torna indietro senza scrivere niente. Sulla Home la risposta è la carta
 * dell'allenamento dopo, se ce n'è un altro che aspetta, uno alla volta come i dolori; altrimenti la riga che dice cosa è
 * stato segnato. Sulla pagina di una seduta, sempre quella riga.
 *
 * <p>{@code back} dice dove torna un invio senza script: {@code home}, o l'id della seduta. Letto come un id o la parola,
 * mai rimesso nell'indirizzo così com'è arrivato.
 */
@Controller
public class EffortController {

    /** Gli allenamenti rimandati con «Dopo» in questa visita. */
    static final String LATER = "myono.effortLater";

    static final String HOME = "home";

    private final EffortAsk efforts;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final MessageSource messages;

    public EffortController(EffortAsk efforts, CurrentUserProvider currentUser, CurrentAthlete athlete,
            MessageSource messages) {
        this.efforts = efforts;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.messages = messages;
    }

    @PostMapping("/sforzo")
    public String rate(@RequestParam(required = false) String activity, @RequestParam(required = false) String decision,
            @RequestParam(required = false) String back, Model model, RedirectAttributes redirect,
            HttpServletRequest request, HttpServletResponse response, HttpSession session) {
        UUID userId = currentUser.get().id();
        Optional<UUID> which = idOf(activity);
        String tap = CoachActionTurns.tapOf(decision);
        int effort = tap == null || tap.isEmpty() || !tap.chars().allMatch(Character::isDigit) || tap.length() > 2
                ? 0 : Integer.parseInt(tap);
        String home = backTo(back);
        if (which.isEmpty() || !efforts.rate(userId, which.get(), effort)) {
            return HtmxRedirect.answer("redirect:" + home, redirect, request, response);
        }
        if (request.getHeader("HX-Request") == null) {
            return "redirect:" + home;
        }
        Locale locale = LocaleContextHolder.getLocale();
        if (HOME.equals(back)) {
            Optional<EffortAsk.Card> next = efforts.waiting(userId, athlete.now(), laterOf(session), locale);
            if (next.isPresent()) {
                model.addAttribute("effortAsk", next.get());
                model.addAttribute("effortBack", HOME);
                return "fragments/effort-ask :: effortAsk";
            }
        }
        if (!HOME.equals(back)) {
            return "fragments/effort-ask :: effortGone";
        }
        String band = "effort.band." + EffortAsk.bandOf(effort);
        boolean female = efforts.isFemale(userId);
        model.addAttribute("effortSaid", messages.getMessage(female && effort <= 3 ? band + ".female" : band, null,
                band, locale));
        return "fragments/effort-ask :: effortDone";
    }

    /** «Dopo»: l'allenamento esce da questa visita, e sulla Home viene quello prima, se aspetta anche lui. */
    @PostMapping("/sforzo/dopo")
    public String later(@RequestParam(required = false) String activity, @RequestParam(required = false) String back,
            Model model, RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response,
            HttpSession session) {
        Optional<UUID> which = idOf(activity);
        if (which.isPresent()) {
            Set<UUID> later = laterOf(session);
            later.add(which.get());
            session.setAttribute(LATER, later);
        }
        if (request.getHeader("HX-Request") == null) {
            return "redirect:" + backTo(back);
        }
        if (HOME.equals(back)) {
            Optional<EffortAsk.Card> next = efforts.waiting(currentUser.get().id(), athlete.now(), laterOf(session),
                    LocaleContextHolder.getLocale());
            if (next.isPresent()) {
                model.addAttribute("effortAsk", next.get());
                model.addAttribute("effortBack", HOME);
                return "fragments/effort-ask :: effortAsk";
            }
        }
        return "fragments/effort-ask :: effortGone";
    }

    /** I rimandati di questa visita, per la Home (DashboardController) e per qui. */
    @SuppressWarnings("unchecked")
    static Set<UUID> laterOf(HttpSession session) {
        Object kept = session == null ? null : session.getAttribute(LATER);
        // Al più qualche id: la carta ne mostra uno per volta, e la visita finisce con la sessione.
        return kept instanceof Set<?> set ? new HashSet<>((Set<UUID>) set) : new HashSet<>();
    }

    /** La carta della Home, se un allenamento aspetta lo sforzo: per {@code DashboardController}. */
    static Optional<EffortAsk.Card> forTheHome(EffortAsk efforts, UUID userId, AthleteNow now, HttpSession session,
            Boolean female) {
        return efforts.waiting(userId, now, laterOf(session), LocaleContextHolder.getLocale(), female);
    }

    private static String backTo(String back) {
        if (HOME.equals(back)) {
            return "/dashboard#sforzo";
        }
        return idOf(back).map(session -> "/sessions/" + session).orElse("/dashboard");
    }

    private static Optional<UUID> idOf(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(text.strip()));
        } catch (IllegalArgumentException notAnId) {
            return Optional.empty();
        }
    }
}
