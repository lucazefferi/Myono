package app.koraei.controller;

import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.koraei.dto.DailyCheckInForm;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.DailyCheckInService;
import jakarta.validation.Valid;

/**
 * The single write boundary for the daily check-in.
 *
 * <p>There is intentionally no athlete id or date in the request contract: identity comes from the
 * authenticated session and the service chooses the athlete-local waking day. Spring Security's
 * CSRF protection applies to this ordinary form POST.
 */
@Controller
public class DailyCheckInController {

    private final DailyCheckInService checkIns;
    private final CurrentUserProvider currentUser;

    public DailyCheckInController(DailyCheckInService checkIns, CurrentUserProvider currentUser) {
        this.checkIns = checkIns;
        this.currentUser = currentUser;
    }

    @PostMapping("/check-in")
    public String save(
            @Valid @ModelAttribute("checkInForm") DailyCheckInForm form,
            BindingResult validation,
            RedirectAttributes redirect) {

        if (validation.hasErrors()) {
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", "checkin.error.invalid");
            return destination();
        }

        try {
            checkIns.saveToday(currentUser.get().id(), form);
            redirect.addFlashAttribute("checkInSaved", true);
        } catch (IllegalArgumentException invalid) {
            // Fail closed for malformed or tampered values without reflecting them into the page.
            redirect.addFlashAttribute("checkInForm", form);
            redirect.addFlashAttribute("checkInErrorKey", "checkin.error.invalid");
        }
        return destination();
    }

    private static String destination() {
        return "redirect:/dashboard#daily-check-in";
    }
}
