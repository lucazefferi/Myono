package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.model.PlanInForce;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthletePlans;
import app.myono.service.PlanFeatures;

/**
 * «I piani»: Gratuito e Pro (il Premium se n'è andato il 24/11, DA-FARE §107), e quale vale per chi guarda (lotto 5 di DA-FARE §97; DECISIONI 2026-11-22 (10), punto
 * 5). Ci porta «Vedi i piani» al limite - in chat, sotto un bottone delle foto spento - e la carta dell'abbonamento in «I
 * tuoi consensi».
 *
 * <p><b>Nessun prezzo e niente da comprare</b>: i pagamenti sono un segnaposto (la regola della radice), e la pagina lo dice
 * in fondo - l'abbonamento arriva presto, oggi non si paga e il piano non si cambia da qui
 * ({@code TheSubscriptionDoesNotLookLikeItWorksTest}). <b>Nessun numero di domande o di foto</b>, dal 28/11: il limite di
 * un piano è la spesa, che la barra del menu mostra, e i contatori per azione sono spenti (DECISIONI 2026-11-28; fino ad
 * allora la pagina leggeva i numeri da {@code PlanCaps}, e con i contatori a zero avrebbe scritto «0 domande»). I giorni
 * della prova vengono dalla configurazione ({@code app.plan.trial-days}). Quello che ogni piano fa è delle decisioni 2026-11-21 (6) «I piani» e (7), nel pacchetto
 * dei messaggi ({@code plans.*}).
 *
 * <p><b>L'indirizzo è {@link PlanFeatures#PLANS_PAGE}</b>, lo stesso a cui portano le frasi delle funzioni chiuse (lotto 6)
 * e ogni «Vedi i piani» ({@code fragments/plan-needed :: seePlans}): una costante sola, perché il lotto 5 e il lotto 6
 * l'avevano scritta ognuno per sé, e un indirizzo cambiato in un posto solo è un collegamento a «Non trovato»
 * ({@code ThePlansPageTest.oneAddress}).
 */
@Controller
public class PlansController {

    private final AthletePlans plans;
    private final CurrentUserProvider currentUser;

    public PlansController(AthletePlans plans, CurrentUserProvider currentUser) {
        this.plans = plans;
        this.currentUser = currentUser;
    }

    /** La pagina, con il piano in vigore di chi guarda: «Il tuo piano», o per la prova «In prova fino al …» sul Pro. */
    @GetMapping(PlanFeatures.PLANS_PAGE)
    public String plans(Model model) {
        AthletePlans.InForce inForce = plans.inForce(currentUser.get().id());
        model.addAttribute("plan", inForce.plan());
        model.addAttribute("trialEndsAt", inForce.plan() == PlanInForce.TRIAL ? inForce.trialEndsAt() : null);
        model.addAttribute("trialDays", plans.trialDays());
        return "user/plans";
    }
}
