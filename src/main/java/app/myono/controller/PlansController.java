package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.model.PlanInForce;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthletePlans;
import app.myono.service.PlanCaps;

/**
 * «I piani»: Gratuito, Pro e Premium, e quale vale per chi guarda (lotto 5 di DA-FARE §97; DECISIONI 2026-11-22 (6), punto
 * 5). Ci porta «Vedi i piani» al limite - in chat, sotto un bottone delle foto spento - e la carta dell'abbonamento in «I
 * tuoi consensi».
 *
 * <p><b>Nessun prezzo e niente da comprare</b>: i pagamenti sono un segnaposto (la regola della radice), e la pagina lo dice
 * in fondo - l'abbonamento arriva presto, oggi non si paga e il piano non si cambia da qui
 * ({@code TheSubscriptionDoesNotLookLikeItWorksTest}). <b>I numeri vengono dai tetti veri</b> ({@link PlanCaps}, le
 * proprietà {@code app.ai.*}) e dalla prova ({@code app.plan.trial-days}): una pagina che li scrivesse a mano direbbe il
 * falso il giorno in cui un tetto cambia. Quello che ogni piano fa è delle decisioni 2026-11-21 (6) e (7), nel pacchetto
 * dei messaggi ({@code plans.*}).
 */
@Controller
public class PlansController {

    private final AthletePlans plans;
    private final PlanCaps caps;
    private final CurrentUserProvider currentUser;

    public PlansController(AthletePlans plans, PlanCaps caps, CurrentUserProvider currentUser) {
        this.plans = plans;
        this.caps = caps;
        this.currentUser = currentUser;
    }

    /** La pagina, con il piano in vigore di chi guarda: «Il tuo piano», o per la prova «In prova fino al …» sul Premium. */
    @GetMapping("/abbonamento")
    public String plans(Model model) {
        AthletePlans.InForce inForce = plans.inForce(currentUser.get().id());
        model.addAttribute("plan", inForce.plan());
        model.addAttribute("trialEndsAt", inForce.plan() == PlanInForce.TRIAL ? inForce.trialEndsAt() : null);
        model.addAttribute("freeCaps", caps.of(PlanInForce.FREE));
        model.addAttribute("proCaps", caps.of(PlanInForce.PRO));
        model.addAttribute("premiumCaps", caps.of(PlanInForce.PREMIUM));
        model.addAttribute("trialDays", plans.trialDays());
        return "user/plans";
    }
}
