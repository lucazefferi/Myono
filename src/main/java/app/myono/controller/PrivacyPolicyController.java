package app.myono.controller;

import java.util.Locale;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * The privacy notice, and the one page here that anybody may read without an account.
 *
 * <p>It has to be public, and that is not a preference: the sign-up form asks for a tick against "I
 * accept the privacy notice", and a consent given against a document behind a password is not
 * informed consent. The notice was reachable only from inside the application, which meant the one
 * moment it exists for — before somebody hands over their data — was the one moment it could not be
 * read.
 *
 * <p>The terms of service live here too: same audience, same "must be readable without an account"
 * rule, same two-file-not-two-hundred-keys reasoning.
 *
 * <p>Not to be confused with {@link PrivacyController}, which is the signed-in athlete's own data:
 * the page that deletes the account. That page is the rights being <em>exercised</em>; this
 * one is the information those rights are exercised against. The export is not a page: it is
 * answered by hand with {@code scripts/export-athlete.sql} (scan S-034, {@code OPERAZIONI.md}).
 *
 * <p>The version the notice prints at the top is {@code UserAccount.POLICY_VERSION}, which every new
 * account records as the text it consented to.
 *
 * <p>Two templates rather than one with message keys. A notice is four thousand words of prose whose
 * paragraphs have to hold together as an argument, and chopped into two hundred bundle keys it stops
 * being reviewable by the person who has to sign it off — which for a legal document is the only
 * review that counts.
 */
@Controller
public class PrivacyPolicyController {

    /**
     * The notice in the reader's language, defaulting to Italian.
     *
     * <p>Italian and not English, unlike the rest of the application: the athletes are here, the
     * supervisory authority named at the foot of it is the Garante, and a notice read in a second
     * language is a notice half understood.
     */
    @GetMapping("/privacy-policy")
    public String policy(Locale locale) {
        return "en".equals(locale.getLanguage()) ? "legal/privacy-policy-en" : "legal/privacy-policy-it";
    }

    /**
     * The terms, public for the same reason and in the same two languages.
     *
     * <p>Conditions readable only after signing up are conditions accepted blind — and the one thing
     * these have to say before somebody trains on this application's advice is section 4: it is not a
     * doctor, and the figures are estimates.
     */
    @GetMapping("/terms")
    public String terms(Locale locale) {
        return "en".equals(locale.getLanguage()) ? "legal/terms-en" : "legal/terms-it";
    }

    /**
     * Where to ask for help (02/01): the address the App Store card gives, which must lead to a real contact. Public, as
     * somebody who cannot sign in is exactly who needs it.
     */
    @GetMapping("/assistenza")
    public String support() {
        return "legal/support";
    }
}
