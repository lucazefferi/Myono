package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.dto.AiSpend;
import app.myono.security.AdminAccounts;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AiBudgetGuard;
import app.myono.service.AiSpendMeter;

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
 * <p>Since 04/10 the drawer also says what the model calls have cost, in tokens and dollars, to the
 * admins ({@code ADMIN_ACCOUNTS}) ({@link #spend}); and it says it again each time the drawer
 * opens, through {@link AiSpendController}, because a chat reply arrives without a new page.
 *
 * <p><b>Dal 22/11 sera solo agli admin</b> (DECISIONI 2026-11-22 (10), punto 6; lotto 5): per gli altri nessun contatore
 * e nessuna lettura - l'utilizzo si dice solo quando serve, con l'avviso all'80% della settimana e la frase al limite
 * (regola 5 della 2026-11-21 (8): chi vede che ne usa poco è spinto a consumare). Quelli li legge {@link AiLimits}, solo
 * sulle pagine che li mostrano. Chi è admin lo dice {@link AdminAccounts}, in memoria dopo la prima lettura.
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
    private final AdminAccounts admins;

    public AiAllowanceAdvice(CurrentUserProvider currentUser, AiBudgetGuard budget, AiSpendMeter spend,
            CurrentAthlete athlete, AdminAccounts admins) {
        this.currentUser = currentUser;
        this.budget = budget;
        this.spend = spend;
        this.athlete = athlete;
        this.admins = admins;
    }

    /** «Rimasti oggi» nel menu: solo per gli admin, null per tutti gli altri, che non pagano la lettura. */
    @ModelAttribute("aiAllowance")
    public AiBudgetGuard.Allowance allowance() {
        return currentUser.find().filter(user -> admins.isAdmin(user.id()))
                .map(user -> budget.allowance(user.id())).orElse(null);
    }

    /**
     * L'AI del piano per le pagine che la dicono - le foto spente, l'avviso all'80% - letta solo se una la chiede
     * ({@link AiLimits}); null per chi non è entrato.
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
