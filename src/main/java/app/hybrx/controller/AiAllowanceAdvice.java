package app.hybrx.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.hybrx.dto.AiSpend;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.AiBudgetGuard;
import app.hybrx.service.AiSpendMeter;

/**
 * What is left of the two daily allowances, for the drawer that every page draws.
 *
 * <p>It lives in the menu — "mettilo nel menu laterale in cima, ovviamente sempre con il ?" — and
 * the menu is in the layout, so the figures have to be on the model of every rendered page rather
 * than of the home alone. That is what makes this an advice and not a line in one controller.
 *
 * <p>Two counts on an indexed column per page, and they are counts rather than rows. The cheaper
 * alternative — read it only where the menu is opened — does not exist: a {@code <details>} in the
 * drawer opens with no request, which is the whole reason the menu works with a blocked script.
 *
 * <p>Since 04/10 the drawer also says what the model calls have cost, in tokens and euros, to the
 * accounts of {@code AI_CONTEXT_ACCOUNTS} ({@link #spend}); and it says it again each time the drawer
 * opens, through {@link AiSpendController}, because a chat reply arrives without a new page.
 *
 * <p>Null for anybody not signed in, which is also every page that has no drawer to draw.
 * Restricted to {@code @Controller} so the JSON endpoints do not pay for a figure they never
 * render, matching {@link ThemeAdvice}.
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

    @ModelAttribute("aiAllowance")
    public AiBudgetGuard.Allowance allowance() {
        return currentUser.find().map(user -> budget.allowance(user.id())).orElse(null);
    }

    /**
     * I token spesi e quanto costano, oggi e nel mese, sotto le due riserve: solo per gli account di
     * {@code AI_CONTEXT_ACCOUNTS} (04/10), null per tutti gli altri, che non pagano nessuna query.
     */
    @ModelAttribute("aiSpend")
    public AiSpend spend() {
        return currentUser.find().map(user -> spend.forDrawer(user.id(), athlete.now())).orElse(null);
    }
}
