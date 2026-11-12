package app.myono.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.myono.dto.AthleteProfile;
import app.myono.dto.SetupBanner;

/**
 * Builds the "still to do" banners the layout shows above every page: since 02/11 cards like «Imposta il tuo piano», each
 * with a title and a button that goes straight to where the thing is done.
 *
 * <p>Registration asks only for an email and a password, deliberately: nobody should have to fill a
 * form about their body before seeing what the product does. The cost lands later — a new athlete
 * gets a dashboard with no readiness, no training load and no activities, and nothing on screen
 * explains that the fix is on another page. These banners close that gap and disappear on their own
 * as each thing is done.
 *
 * <p>Restricted to {@code @Controller} so JSON endpoints do not pay for lookups they never render,
 * matching {@link ThemeAdvice}.
 *
 * <p>Both lookups come from {@link CurrentAthlete} now, so the banners cost nothing beyond what the
 * page was already reading. The trade documented here — that a cache would have to be invalidated
 * when the athlete fills the form or connects an account, and a missed invalidation leaves the
 * banner up after the work is done — is why the sharing lasts one request and no longer.
 */
@ControllerAdvice(annotations = Controller.class)
public class ProfileSetupAdvice {

    private final CurrentAthlete athlete;
    private final MessageSource messages;

    public ProfileSetupAdvice(CurrentAthlete athlete, MessageSource messages) {
        this.athlete = athlete;
        this.messages = messages;
    }

    /**
     * The athlete themselves, for the two things the layout decides rather than a page.
     *
     * <p>Today that is one: whether to offer the way back into the guided setup. It rides on the same
     * per-request read the banners below already do, so the menu costs nothing to draw. Null on the
     * anonymous pages, which have no menu either.
     */
    @ModelAttribute("athlete")
    public AthleteProfile athlete() {
        return athlete.profile().orElse(null);
    }

    /**
     * What is still missing, most consequential first.
     *
     * <p>Order is the message: an unfinished setup comes first, then a missing maximum heart rate, which means
     * nothing can be calculated at all, then an incomplete profile, which means the coach is guessing. Fixing them
     * in that order is fixing them in the order that helps.
     *
     * <p>All of them are shown at once rather than one at a time. A queue that reveals the next
     * task only after the previous one is done makes finishing feel like whack-a-mole, and hides
     * how much is left.
     */
    @ModelAttribute("setupBanners")
    public List<SetupBanner> setupBanners(HttpServletRequest request) {
        AthleteProfile profile = athlete.profile().orElse(null);
        if (profile == null) {
            return List.of();
        }

        // Never on the guided setup itself. The banner says "your profile is incomplete, open the
        // profile" on top of a screen that is about to ask for those very fields - two instructions
        // pointing at two different pages, on the athlete's first minute. Same reasoning as the
        // profile page below, and the same getRequestURI() detail: it carries the context path.
        if (request.getRequestURI().startsWith(request.getContextPath() + "/welcome")) {
            return List.of();
        }
        List<SetupBanner> banners = new ArrayList<>(2);

        // First, and above everything else: the guided setup is still open.
        //
        // Reported by Davide, from the step that sends the athlete to the schedule builder - "dopo
        // salva scheda rimane bloccato, manca bottone avanti". He was right: the setup deliberately
        // hands them over to real pages (the builder, the importer) and the only
        // way back was the menu entry, which is behind the hamburger. This is the way back, on every
        // page, for as long as the setup is unfinished.
        // /welcome and not the step where they stopped: the door of the setup shows every step with its state, and
        // knowing the open one here would cost the setup's queries on every page of whoever has not finished it.
        if (profile.onboardingPending()) {
            banners.add(new SetupBanner("setup.banner.onboarding.title",
                    "setup.banner.onboarding", "setup.banner.action.onboarding", "/welcome"));
        }

        // Not on the profile page itself: an invitation to go where you already are is noise, and
        // worse, it reads as though the form you are looking at did not save. getRequestURI()
        // includes the context path, so the comparison has to as well.
        boolean onProfilePage = request.getRequestURI().startsWith(request.getContextPath() + "/profile");
        if (profile.isIncomplete() && !onProfilePage) {
            banners.add(profile.cannotComputeTrainingLoad()
                    ? new SetupBanner("setup.banner.noMaxHr.title", "setup.banner.noMaxHr",
                            "setup.banner.action.profile", sheet(ProfileSheet.ETA))
                    : new SetupBanner("setup.banner.incomplete.title", "setup.banner.incomplete",
                            "setup.banner.action.profile", sheet(firstMissing(profile)), List.of(missing(profile))));
        }
        return banners;
    }

    /**
     * Dove porta l'avviso del profilo: il foglio di quello che manca, aperto dal server ({@code ?corpo=true#corpo}, come
     * le righe del profilo), e non la pagina in cima (Luca, 02/11: <i>«con link diretto alla sezione appropriata»</i>).
     * Senza data di nascita né frequenza massima, il foglio dell'età: la frase dice prima la data di nascita, che tutti
     * sanno, e la riga della frequenza è subito sotto.
     */
    private static String sheet(ProfileSheet sheet) {
        return "/profile?" + sheet.id() + "=true#" + sheet.id();
    }

    /**
     * Il foglio del primo che manca fra quelli che la frase nomina, nel suo ordine ({@link #missing}): il peso e l'altezza
     * sono «Corpo», il sesso «Età e sesso», quanto ti muovi «Attività». Chiamato solo con il profilo incompleto e la
     * frequenza massima calcolabile, quindi uno dei quattro manca.
     */
    private static ProfileSheet firstMissing(AthleteProfile profile) {
        if (profile.weightKg() == null || profile.heightCm() == null) {
            return ProfileSheet.CORPO;
        }
        if (profile.sex() == null) {
            return ProfileSheet.ETA;
        }
        return ProfileSheet.ATTIVITA;
    }

    /**
     * What the profile still lacks for the estimates, in the athlete's words: «quanto ti muovi», «il peso,
     * l'altezza e quanto ti muovi».
     *
     * <p>The banner said «Aggiungi peso, altezza e obiettivi» to everybody with an incomplete profile: to an athlete
     * who had weight and height and lacked only how active she is, on every page, the error pages included - and
     * goals are not even part of what makes a profile incomplete, they have their own reminder on the home
     * (verifiche del taglio 9, 27/09). The four fields of {@link AthleteProfile#isIncomplete} other than the heart
     * rate, which has its own banner.
     */
    private String missing(AthleteProfile profile) {
        Locale locale = LocaleContextHolder.getLocale();
        List<String> words = new ArrayList<>(4);
        if (profile.weightKg() == null) {
            words.add(messages.getMessage("setup.missing.weight", null, locale));
        }
        if (profile.heightCm() == null) {
            words.add(messages.getMessage("setup.missing.height", null, locale));
        }
        if (profile.sex() == null) {
            words.add(messages.getMessage("setup.missing.sex", null, locale));
        }
        if (profile.lifestyle() == null) {
            words.add(messages.getMessage("setup.missing.lifestyle", null, locale));
        }
        if (words.size() <= 1) {
            return words.isEmpty() ? "" : words.get(0);
        }
        String allButLast = String.join(", ", words.subList(0, words.size() - 1));
        return messages.getMessage("setup.missing.last", new Object[] {allButLast, words.get(words.size() - 1)}, locale);
    }
}
