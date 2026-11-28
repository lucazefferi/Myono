package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.dto.AiSpend;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.AiSpendMeter;

/**
 * L'AI del piano per il menu e per le pagine che la dicono: la barra di consumo (28/11), le foto spente, l'avviso all'80%.
 *
 * <p>Nel menu, che sta nel layout: per questo è un advice e non una riga in un controller. <b>Dal 28/11 per tutti</b> (<i>«un
 * unica barra di consumo per tutti gli utenti, stile Claude»</i>; DECISIONI 2026-11-28): fino ad allora il contatore «Uso
 * adesso» era solo degli admin (DECISIONI 2026-11-22 (10), punto 6), con due barre, le domande e i commenti, e agli altri
 * l'utilizzo si diceva solo all'80% della settimana e al limite. La lettura è una per pagina ({@link AiLimits}), la stessa
 * delle foto e dell'avviso.
 *
 * <p>Since 04/10 the drawer also says what the model calls have cost, in tokens and dollars, to the admins
 * ({@code ADMIN_ACCOUNTS}) ({@link #spend}); and it says it again each time the drawer opens, through
 * {@link AiSpendController}, because a chat reply arrives without a new page.
 *
 * <p>Null for anybody not signed in, which is also every page that has no drawer to draw. Restricted to
 * {@code @Controller} so the JSON endpoints do not pay for a figure they never render, matching {@link ThemeAdvice}.
 */
@ControllerAdvice(annotations = Controller.class)
public class AiAllowanceAdvice {

    private final CurrentUserProvider currentUser;
    private final AiBudgetGuard budget;
    private final AiSpendMeter spend;
    private final CurrentAthlete athlete;

    public AiAllowanceAdvice(CurrentUserProvider currentUser, AiBudgetGuard budget, AiSpendMeter spend,
            CurrentAthlete athlete) {
        this.currentUser = currentUser;
        this.budget = budget;
        this.spend = spend;
        this.athlete = athlete;
    }

    /**
     * L'AI del piano per le pagine che la dicono - la barra del menu, le foto spente, l'avviso all'80% - letta una volta,
     * alla prima che la chiede ({@link AiLimits}); null per chi non è entrato.
     */
    @ModelAttribute("aiLimits")
    public AiLimits limits() {
        return currentUser.find().map(user -> new AiLimits(() -> budget.allowance(user.id()))).orElse(null);
    }

    /**
     * I token spesi e quanto costano, oggi e nel mese, sotto le due riserve: solo per gli account di
     * {@code ADMIN_ACCOUNTS} (04/10), null per tutti gli altri, che non pagano nessuna query.
     */
    @ModelAttribute("aiSpend")
    public AiSpend spend() {
        return currentUser.find().map(user -> spend.forDrawer(user.id(), athlete.now())).orElse(null);
    }
}
