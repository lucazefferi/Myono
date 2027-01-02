package app.myono.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;

import app.myono.security.CurrentUserProvider;
import app.myono.service.LandingTryout;

/**
 * The public front door.
 *
 * <p>Until now the address of the application was the dashboard: somebody who had never signed up
 * typed the domain, was bounced to the sign-in form, and never read a single sentence about what
 * Myono does. A product that has to be explained before it is worth an account cannot have a
 * password box as its first page.
 *
 * <p>So "/" belongs to whoever is not signed in. It says what the application does, where it
 * deliberately stops, what it costs, and offers the two ways in — sign in, or create an account.
 * An athlete who already has an account has no use for any of that and goes to their own week.
 *
 * <p>The question asked is "is there an athlete behind this request", not "did somebody type a
 * password just now": a remembered device is authenticated without having signed in on this visit,
 * and it must land on the dashboard like any other. {@link CurrentUserProvider#find()} is the one
 * place in the application that answers it, so it answers it here too.
 *
 * <p>Inside the app the same address is a door, not the shop window (02/01): who has installed the app needs no pitch, and
 * the prices of plans that cannot be bought yet and the name of the other store must not be the first screen App Review
 * meets. The site in a browser is unchanged.
 */
@Controller
public class LandingController {

    private final CurrentUserProvider currentUserProvider;

    public LandingController(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * The public page, with the card a visitor can try; in the app the two ways in; or a step aside for somebody who is
     * already signed in. The User-Agent decides what is drawn and never what is allowed ({@link NativeAppAdvice}).
     */
    @GetMapping("/")
    public String landing(Model model, @RequestHeader(value = "User-Agent", required = false) String userAgent) {
        if (currentUserProvider.find().isPresent()) {
            return "redirect:/dashboard";
        }
        if (NativeAppAdvice.isNative(userAgent)) {
            model.addAttribute("footerHidden", true);
            return "auth/entrance";
        }
        model.addAttribute("card", LandingTryout.card());
        return "landing";
    }
}
