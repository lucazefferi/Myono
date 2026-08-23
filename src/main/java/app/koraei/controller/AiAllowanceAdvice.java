package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.security.CurrentUserProvider;
import app.koraei.service.AiBudgetGuard;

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
 * <p>Null for anybody not signed in, which is also every page that has no drawer to draw.
 * Restricted to {@code @Controller} so the JSON endpoints do not pay for a figure they never
 * render, matching {@link ThemeAdvice}.
 */
@ControllerAdvice(annotations = Controller.class)
public class AiAllowanceAdvice {

    private final CurrentUserProvider currentUser;
    private final AiBudgetGuard budget;

    public AiAllowanceAdvice(CurrentUserProvider currentUser, AiBudgetGuard budget) {
        this.currentUser = currentUser;
        this.budget = budget;
    }

    @ModelAttribute("aiAllowance")
    public AiBudgetGuard.Allowance allowance() {
        return currentUser.find().map(user -> budget.allowance(user.id())).orElse(null);
    }
}
