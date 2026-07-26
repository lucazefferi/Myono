package app.koraei.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Puts the support address into every rendered page, when there is one.
 *
 * <p>The Strava API Agreement requires applications to provide easily accessible contact
 * information for end-user support, and an athlete who cannot reach anyone is badly served
 * regardless of what any agreement says. The footer is where people look for it.
 *
 * <p>It comes from configuration rather than the source, because it is deployment-specific: the
 * address that answers for one installation is not the address for another, and hardcoding one
 * would ship a link to somebody else's inbox. Unset is a valid state — the footer simply omits the
 * line — which keeps local runs and the test suite free of a mandatory environment variable.
 *
 * <p>Restricted to {@code @Controller} so JSON endpoints do not pay for a model attribute they
 * never render, matching {@link ThemeAdvice}.
 */
@ControllerAdvice(annotations = Controller.class)
public class SupportContactAdvice {

    private final String supportEmail;

    public SupportContactAdvice(@Value("${app.support.email:}") String supportEmail) {
        this.supportEmail = supportEmail == null || supportEmail.isBlank() ? null : supportEmail.trim();
    }

    @ModelAttribute("supportEmail")
    public String supportEmail() {
        return supportEmail;
    }
}
