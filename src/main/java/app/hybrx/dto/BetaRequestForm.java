package app.hybrx.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Somebody asking to be let into the closed beta.
 *
 * <p>One required answer and three optional ones. Everything here is bounded on the server as well
 * as in the markup — a maxlength attribute is a courtesy to the person typing, not a limit: the
 * request that matters is the one assembled by hand without ever opening the page.
 *
 * <p>The honeypot is the odd one out. It is a field the page hides and a person therefore never
 * fills; a script that fills every input it finds does. Rejecting a request that carries it costs
 * nothing, needs no third party, and is the only bot defence available to us — a CAPTCHA would ship
 * an external script that our Content-Security-Policy forbids and would send every visitor's IP
 * address to somebody else's server, which is a poor trade for a form that arrives twice a week.
 */
public class BetaRequestForm {

    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    @Size(max = 120)
    private String name;

    /** One of the {@code HeardAbout} ids. Anything else becomes "unspecified" rather than an error. */
    @Size(max = 24)
    private String heardAbout;

    @Size(max = 500)
    private String note;

    /** Must arrive empty. See the class comment. */
    @Size(max = 0)
    private String website = "";

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getHeardAbout() {
        return heardAbout;
    }

    public void setHeardAbout(String heardAbout) {
        this.heardAbout = heardAbout;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    /** Whether a script filled the field a person cannot see. */
    public boolean looksAutomated() {
        return website != null && !website.isBlank();
    }
}
