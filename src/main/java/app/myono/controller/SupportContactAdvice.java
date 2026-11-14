package app.myono.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Puts the support address into every rendered page, when there is one.
 *
 * <p>An athlete who cannot reach anyone is badly served, and the footer is where people look for
 * it.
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

    /**
     * The address the privacy notice names, for a deployment that names no other. It was the mailbox of the old name
     * until 12/11, when the app had already changed its name and the new mailbox existed (Luca: <i>«Ho creato
     * info@myono.it, sostituisci la vecchia email con questa»</i>). The notice went to version 1.28 and the
     * terms to 1.3 with it: the address is part of what they say.
     */
    static final String PRIVACY_DEFAULT = "info@myono.it";

    private final String supportEmail;
    private final String privacyEmail;

    public SupportContactAdvice(@Value("${app.support.email:}") String supportEmail,
            @Value("${app.privacy.email:" + PRIVACY_DEFAULT + "}") String privacyEmail) {
        this.supportEmail = supportEmail == null || supportEmail.isBlank() ? null : supportEmail.trim();
        this.privacyEmail = privacyEmail == null || privacyEmail.isBlank()
                ? PRIVACY_DEFAULT : privacyEmail.trim();
    }

    @ModelAttribute("supportEmail")
    public String supportEmail() {
        return supportEmail;
    }

    /**
     * Where the rights of the privacy notice are exercised - a copy of the data, access, portability:
     * one address for the notice and the terms, and for any page that asks for one of those rights
     * (taglio 9, 27/09).
     *
     * <p>It was written by hand four times in the legal pages, and a page asking for a copy of the data
     * would have been a fifth, or would have used the support address above - two addresses for the
     * same right (critica al piano). From configuration, with {@link #PRIVACY_DEFAULT} as the default, so
     * a deployment that sets nothing names the address the notice names.
     */
    @ModelAttribute("privacyEmail")
    public String privacyEmail() {
        return privacyEmail;
    }
}
